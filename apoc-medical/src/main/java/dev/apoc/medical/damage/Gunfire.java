package dev.apoc.medical.damage;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.ClientBody;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/**
 * Shots fired from guns, any mod's: the entity types in {@link MedicalTags#GUNFIRE}. Nobody fires one who is down or has
 * both arms disabled; one disabled arm throws it off (#112). And what the same shot deals in more than one go, as guns
 * do to have some of it pass through armour, lands in one place, even if the first of it knocks the player down, and
 * gives the wounds of one shot.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Gunfire {
    /** What a projectile last hit: whom, in which tick, where, and what it has dealt them by part. */
    private record Shot(int player, int tick, float[] where, float[] dealt) {}

    private static final Map<Projectile, Shot> SHOTS = Collections.synchronizedMap(new WeakHashMap<>());

    private Gunfire() {}

    /** Whether {@code player} is in no state to fire: down, out cold, or with both arms disabled. Either side; a client knows only its own player's arms. */
    public static boolean refused(Player player) {
        return Downed.is(player) || Downed.out(player) || disabledArms(player) == 2;
    }

    private static int disabledArms(Player player) {
        int arms = 0;
        for (Part arm : new Part[] {Part.LEFT_ARM, Part.RIGHT_ARM}) {
            if (player instanceof ServerPlayer) {
                Body body = Bodies.peek(player);
                if (body != null && body.disabled(arm)) arms++;
            } else if (player.isLocalPlayer()) {
                BodyState state = ClientBody.get();
                if (state != null && state.parts().get(arm.ordinal()).disabled()) arms++;
            }
        }
        return arms;
    }

    /** A shot on its way: not at all, or off its aim. Guns whose mod has events to stop it by have been stopped before this. */
    @SubscribeEvent
    static void fired(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk() || !event.getEntity().getType().is(MedicalTags.GUNFIRE)
                || !(event.getEntity() instanceof Projectile shot) || !(shot.getOwner() instanceof ServerPlayer shooter)) return;
        if (refused(shooter)) {
            event.setCanceled(true);
        } else {
            double spread = disabledArms(shooter) == 1 ? MedicalConfig.value(MedicalConfig.ONE_ARM_SPREAD) : 0;
            Body body = Bodies.peek(shooter);
            if (body != null) {
                float pain = Conditions.pain(body);
                if (pain >= 3f) spread += Math.min(1f, (pain - 2f) / 4f) * MedicalConfig.value(MedicalConfig.PAIN_SPREAD);
            }
            if (spread > 0) throwOff(shot, spread, shooter.getRandom());
        }
    }

    /** Turns {@code shot} by up to {@code degrees} any way. */
    private static void throwOff(Projectile shot, double degrees, RandomSource random) {
        Vec3 aim = shot.getDeltaMovement(), dir = aim.normalize();
        double most = Math.tan(degrees * Mth.DEG_TO_RAD), by = most * Math.sqrt(random.nextDouble()), turn = random.nextDouble() * Mth.TWO_PI;
        Vec3 side = dir.cross(Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize(), up = side.cross(dir);
        shot.setDeltaMovement(dir.add(side.scale(by * Math.cos(turn))).add(up.scale(by * Math.sin(turn))).normalize().scale(aim.length()));
    }

    /** Where a hit from {@code source} lands: where the same shot already has this tick, or else {@link HitLocation#of}. */
    static float[] where(LivingEntity player, DamageSource source) {
        Shot shot = shot(player, source);
        return shot != null ? shot.where : HitLocation.of(player, source);
    }

    /**
     * What the shot behind {@code source} has already dealt {@code player} this tick, by part, and notes that it deals
     * {@code perPart} now. Nothing for anything but a shot.
     */
    static float[] already(LivingEntity player, DamageSource source, float[] perPart) {
        Shot shot = shot(player, source);
        if (shot == null) return new float[Part.COUNT];
        float[] before = shot.dealt.clone();
        for (int i = 0; i < Part.COUNT; i++) shot.dealt[i] += perPart[i];
        return before;
    }

    private static @Nullable Shot shot(LivingEntity player, DamageSource source) {
        if (!(source.getDirectEntity() instanceof Projectile projectile) || !source.is(MedicalTags.HITS_WHERE_STRUCK)) return null;
        int tick = player.getServer().getTickCount();
        Shot shot = SHOTS.get(projectile);
        if (shot == null || shot.player != player.getId() || shot.tick != tick) {
            shot = new Shot(player.getId(), tick, HitLocation.of(player, source), new float[Part.COUNT]);
            SHOTS.put(projectile, shot);
        }
        return shot;
    }
}
