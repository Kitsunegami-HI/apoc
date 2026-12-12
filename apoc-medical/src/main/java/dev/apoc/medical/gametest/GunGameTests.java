package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Gunfire;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Injuries;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Gunfire ({@link Gunfire}), with stand-ins for what gun mods do: a bullet's damage types are the tests' own, half of it
 * passing armour; what they fire is llama spit. Both by tag, as the mods' own are.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class GunGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A bullet, fast and from far off, hits the part its path crosses, or passes nearest. */
    @GameTest(template = EMPTY)
    public static void bulletsHitWhereTheyStrike(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hits(h, player, 1.7, 0, Part.HEAD);
        hits(h, player, 1.2, 0, Part.CHEST);
        hits(h, player, 0.9, 0, Part.ABDOMEN);
        hits(h, player, 1.2, 0.4, Part.RIGHT_ARM);
        hits(h, player, 0.3, -0.1, Part.LEFT_LEG);
        // Past where the player is now, as one that makes up for lag may be.
        hits(h, player, 1.2, 1.5, Part.RIGHT_ARM);
        hits(h, player, 2.6, 0, Part.HEAD);
        Arrow slanting = bullet(player, 2.5, 1);
        slanting.setPos(slanting.getX(), slanting.getY(), player.getZ() + 8);
        slanting.setDeltaMovement(0, -11, -40);
        hits(h, player, slanting, Part.RIGHT_LEG);
        leave(player);
        h.succeed();
    }

    /** A shot that hurts twice over wounds with the odds of the one shot it is; two shots, each with their own. */
    @GameTest(template = EMPTY)
    public static void oneShotOneWound(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        // A heavy bleed takes 5 on one part: 4 never gives one, and 8 gives 29 in a hundred.
        int whole = heavyBleeds(h, player, 400, false), apart = heavyBleeds(h, player, 400, true);
        h.assertTrue(whole > 75 && whole < 160, "400 shots of 4 and 4 gave " + whole + " heavy bleeds; about 116 expected");
        h.assertTrue(apart == 0, "800 shots of 4 gave " + apart + " heavy bleeds; none expected");
        leave(player);
        h.succeed();
    }

    /** A shot that knocks the player down with the first of its damage does the rest where it struck, not to their head as they drop. */
    @GameTest(template = EMPTY)
    public static void oneShotOnePlace(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Arrow bullet = bullet(player, 1.2, 0);
        hurt(player, source(h, "bullet", bullet), 20);
        h.assertTrue(body.downed() && player.getBbHeight() < 1, "20 in the chest did not knock the player down");
        hurt(player, source(h, "bullet_through", bullet), 20);
        h.assertTrue(body.hp(Part.HEAD) == body.max(Part.HEAD) && !player.isDeadOrDying(), "the rest of the shot hit the head");
        leave(player);
        h.succeed();
    }

    /**
     * In the coma (the head at zero) only a new hit on the head kills: the rest of the shot that emptied the head does not,
     * nor a shot in the legs; another shot in the head does.
     */
    @GameTest(template = EMPTY)
    public static void theComaDiesOfANewHeadShot(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Arrow bullet = bullet(player, 1.7, 0);
        hurt(player, source(h, "bullet", bullet), 10);
        h.assertTrue(body.unconscious() && !player.isDeadOrDying(), "10 in the head did not put the player in the coma: " + body);
        hurt(player, source(h, "bullet_through", bullet), 10);
        h.assertFalse(player.isDeadOrDying(), "the rest of the shot that emptied the head killed");
        // Lying flat the box is half a block high: its lowest fifth is the legs, its top quarter the head.
        hurt(player, source(h, "bullet", bullet(player, 0.05, 0)), 3);
        h.assertFalse(player.isDeadOrDying(), "a shot in the legs killed in the coma");
        hurt(player, source(h, "bullet", bullet(player, 0.45, 0)), 1);
        h.assertTrue(player.isDeadOrDying(), "a new shot in the head did not kill in the coma");
        leave(player);
        h.succeed();
    }

    /** Nobody fires who is down or has no arm to; one arm disabled throws a shot off, and a sound player's goes where aimed. */
    @GameTest(template = EMPTY)
    public static void whoCanFire(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Vec3 aim = new Vec3(0, 0, 0.001);
        h.assertTrue(aim.equals(fire(h, player, aim)), "a sound player's shot went off its aim");
        body.set(Part.LEFT_ARM, 0);
        boolean off = false;
        for (int i = 0; i < 20; i++) {
            Vec3 went = fire(h, player, aim);
            h.assertTrue(went != null, "one arm disabled, and the shot did not go off");
            double angle = Math.toDegrees(Math.acos(Math.min(1, went.normalize().dot(aim.normalize()))));
            h.assertTrue(angle < 4.01 && Math.abs(went.length() - aim.length()) < 1e-6, "thrown off by " + angle + " degrees, as fast as " + went.length());
            off |= angle > 0.5;
        }
        h.assertTrue(off, "one arm disabled did not throw any of 20 shots off");
        body.set(Part.RIGHT_ARM, 0);
        h.assertTrue(Gunfire.refused(player) && fire(h, player, aim) == null, "both arms disabled, and the shot went off");
        for (Part arm : new Part[] {Part.LEFT_ARM, Part.RIGHT_ARM}) body.set(arm, body.max(arm));
        Downed.enter(player, body, player.damageSources().generic());
        h.assertTrue(Gunfire.refused(player) && fire(h, player, aim) == null, "a downed player's shot went off");
        leave(player);
        h.succeed();
    }

    /** Fires a shot; the way it went, or null if it did not. */
    private static @Nullable Vec3 fire(GameTestHelper h, ServerPlayer shooter, Vec3 aim) {
        Projectile shot = new LlamaSpit(EntityType.LLAMA_SPIT, h.getLevel());
        shot.setOwner(shooter);
        shot.setPos(shooter.getEyePosition());
        shot.setDeltaMovement(aim);
        if (!h.getLevel().addFreshEntity(shot)) return null;
        Vec3 went = shot.getDeltaMovement();
        shot.discard();
        return went;
    }

    private static int heavyBleeds(GameTestHelper h, ServerPlayer player, int shots, boolean apart) {
        Body body = Bodies.of(player);
        int given = 0;
        for (int i = 0; i < shots; i++) {
            for (Part part : Part.ALL) body.set(part, body.max(part));
            body.removeWoundsIf((id, wound) -> true);
            Bodies.apply(player, body);
            Arrow bullet = bullet(player, 1.2, 0);
            hurt(player, source(h, "bullet", bullet), 4);
            hurt(player, source(h, "bullet_through", apart ? bullet(player, 1.2, 0) : bullet), 4);
            if (body.wound(Part.CHEST, Injuries.HEAVY_BLEED) != null) given++;
        }
        return given;
    }

    private static void hits(GameTestHelper h, ServerPlayer player, double height, double side, Part expected) {
        hits(h, player, bullet(player, height, side), expected);
    }

    private static void hits(GameTestHelper h, ServerPlayer player, Arrow bullet, Part expected) {
        Body body = Bodies.of(player);
        for (Part part : Part.ALL) body.set(part, body.max(part));
        Bodies.apply(player, body);
        hurt(player, source(h, "bullet", bullet), 1);
        List<Part> hit = new ArrayList<>();
        for (Part part : Part.ALL) if (body.hp(part) < body.max(part)) hit.add(part);
        h.assertTrue(hit.equals(List.of(expected)), "a bullet from " + bullet.position().subtract(player.position()) + " hit " + hit + ", expected " + expected);
    }

    /** One coming from thirty blocks in front of the player, at forty blocks a tick. */
    private static Arrow bullet(ServerPlayer target, double height, double side) {
        Arrow bullet = new Arrow(EntityType.ARROW, target.level());
        bullet.setPos(target.getX() - side, target.getY() + height, target.getZ() + 30);
        bullet.setDeltaMovement(0, 0, -40);
        return bullet;
    }

    private static DamageSource source(GameTestHelper h, String type, Projectile bullet) {
        return new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("gametest/" + type))), bullet, null);
    }
}
