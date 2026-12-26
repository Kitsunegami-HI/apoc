package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.anatomy;
import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.strike;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.LyingPart;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * An infected that lies, crawling or playing dead, is struck all along its body ({@link LyingPart}; the lead, 2026-12-27:
 * once down nothing below its neck could be hit). Aimed as a player's client does it, by the boxes there are to be met.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class LyingGameTests {
    /** Before it, and beside its legs once it lies (its head to the north). */
    private static final Vec3 PLAYER = new Vec3(8.5, 1, 4.9), BESIDE = new Vec3(10.6, 1, 8.7);

    private LyingGameTests() {}

    /** A shambler with its left leg off, lying at the target by now. */
    private static Infected crawler(GameTestHelper h, ServerPlayer p) {
        Infected t = target(h, Archetype.SHAMBLER);
        TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
        strike(h, p, t, e -> onBody(e, -0.12, 0.4, 0.3), true);
        h.assertTrue(state(t).limb(Limb.LEFT_LEG).gone() && t.isLying(), "it is not down on a stump");
        t.setHealth(t.getMaxHealth());
        return t;
    }

    /** What {@code p} meets first looking from {@code from} at {@code at}. */
    private static @Nullable Entity met(ServerPlayer p, Vec3 from, Vec3 at) {
        Vec3 to = from.add(at.subtract(from).scale(1.2));
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, from, to, new AABB(from, to).inflate(1), e -> !e.isSpectator() && e.isPickable(), 100);
        return hit == null ? null : hit.getEntity();
    }

    private static List<Entity> partsOf(Infected t) {
        return t.level().getEntities((Entity) null, t.getBoundingBox().inflate(3), e -> e instanceof LyingPart part && part.getParent() == t);
    }

    /** Down on a stump, a blow to the leg it has left takes that off; where the other was there is nothing to strike. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theLegItCrawlsOnCanBeTakenOff(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        Infected t = crawler(h, p);
        h.runAfterDelay(2, () -> {
            try {
                AnatomyGameTests.place(h, t);
                p.moveTo(h.absoluteVec(BESIDE));
                Vec3 above = onBody(t, 0.13, 1.8, -1.2);
                h.assertTrue(met(p, above, onBody(t, 0.2, 0.1, -1.2)) instanceof LyingPart leg && leg.limb() == Limb.RIGHT_LEG, "over its right leg one meets " + met(p, above, onBody(t, 0.2, 0.1, -1.2)));
                h.assertTrue(met(p, onBody(t, -0.25, 1.8, -1.2), onBody(t, -0.25, 0.1, -1.2)) == null, "there is something to strike where its left leg was");
                h.assertTrue(met(p, onBody(t, 0, 1.8, -0.5), onBody(t, 0, 0.1, -0.5)) instanceof LyingPart trunk && trunk.limb() == null, "its trunk is not met");
                Entity leg = met(p, p.getEyePosition(), onBody(t, 0.15, 0.2, -1.2));
                h.assertTrue(leg instanceof LyingPart, "from where they stand the leg is not met, but " + leg);
                TestPlayers.charge(p, true);
                TestPlayers.aim(p, onBody(t, 0.15, 0.2, -1.2));
                p.attack(leg);
                h.assertTrue(state(t).limb(Limb.RIGHT_LEG).gone(), "an axe to the leg left it " + state(t).limb(Limb.RIGHT_LEG) + ", health " + t.getHealth());
                h.assertTrue(t.getHealth() < t.getMaxHealth() && t.isAlive(), "it was not hurt by it, or died: " + t.getHealth());
                h.assertTrue(met(p, above, onBody(t, 0.2, 0.1, -1.2)) == null, "there is something to strike where its right leg was");
            } finally {
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    /** An arrow in the leg of one playing dead strikes the leg, and wakes it. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void anArrowFindsTheLegOfOnePlayingDead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        t.fallDormant();
        h.assertTrue(t.dormancy() == Infected.LYING, "it does not lie: " + t.dormancy());
        h.runAfterDelay(2, () -> {
            Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
            Vec3 from = onBody(t, 0.13, 2.4, -1.2), to = onBody(t, 0.13, 0, -1.2);
            arrow.setPos(from);
            Vec3 way = to.subtract(from);
            arrow.shoot(way.x, way.y, way.z, 1, 0);
            h.getLevel().addFreshEntity(arrow);
        });
        h.succeedWhen(() -> {
            h.assertTrue(state(t).limbHealth(anatomy(t), Limb.RIGHT_LEG) < 8, "the arrow has not struck the leg (yet)");
            h.assertFalse(t.isDormant(), "it sleeps on with an arrow in its leg");
        });
    }

    /**
     * One round that meets several of its boxes counts once, as does a blast; the next round counts again, and so does the
     * blast of a round that struck it. No piece is struck near where its eyes would be: TaCZ would call that a headshot.
     */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aRoundCountsOnce(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        Infected t = crawler(h, p);
        h.runAfterDelay(2, () -> {
            try {
                List<Entity> parts = partsOf(t);
                h.assertTrue(parts.size() == LyingPart.pieces(), parts.size() + " pieces of it are found");
                Arrow one = new Arrow(EntityType.ARROW, h.getLevel()), two = new Arrow(EntityType.ARROW, h.getLevel());
                DamageSource first = h.getLevel().damageSources().arrow(one, p), second = h.getLevel().damageSources().arrow(two, p);
                t.invulnerableTime = 0;
                h.assertTrue(parts.getFirst().hurt(first, 1), "the round does not hurt it");
                t.invulnerableTime = 0;
                h.assertFalse(parts.getLast().hurt(first, 1) || t.hurt(first, 1), "the same round hurts it in another place too");
                h.assertTrue(parts.getLast().hurt(second, 1), "another round does not");
                t.invulnerableTime = 0;
                DamageSource blast = h.getLevel().damageSources().explosion(two, p);
                h.assertFalse(parts.getFirst().hurt(blast, 1), "a blast hurts a piece of it");
                h.assertTrue(t.hurt(blast, 1), "the blast of the round that struck it does not hurt it");
                for (Entity part : parts) {
                    h.assertTrue(part.getY() + part.getEyeHeight() - 0.25 > part.getBoundingBox().maxY, "struck in " + ((LyingPart) part).limb() + ", TaCZ would call it a headshot: its eyes are " + part.getEyeHeight() + " up");
                }
            } finally {
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    /** The pieces are there only while it lies: none of one standing, none once it is up again, or gone. Nor does a search by kind find them. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void onlyWhileItLies(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        h.assertTrue(partsOf(t).isEmpty(), "one standing has pieces");
        t.fallDormant();
        h.runAfterDelay(2, () -> {
            h.assertTrue(partsOf(t).size() == LyingPart.pieces(), "one lying has " + partsOf(t).size());
            h.assertTrue(t.level().getEntities(t.getType(), t.getBoundingBox().inflate(3), e -> true).size() == 1, "a search for its kind finds its pieces too");
            t.wake();
        });
        h.runAfterDelay(5, () -> {
            h.assertTrue(partsOf(t).isEmpty(), "up again it still has pieces");
            t.fallDormant();
        });
        h.runAfterDelay(8, () -> {
            AABB there = t.getBoundingBox().inflate(3);
            h.assertTrue(partsOf(t).size() == LyingPart.pieces(), "down again it has " + partsOf(t).size());
            t.discard();
            h.assertTrue(h.getLevel().getEntities((Entity) null, there, e -> e instanceof LyingPart).isEmpty(), "gone, it left its pieces");
            h.succeed();
        });
    }
}
