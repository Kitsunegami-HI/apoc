package dev.apoc.mobs.bandit;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.ApocMobs;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Companion hound management for bosses with {@link BanditTier#hound}: keeps one enlarged hostile wolf in the field,
 * steers it onto the boss's target without friendly fire, respawns it on a cooldown after death, and permanently stops
 * respawning once any foe closes within {@link BanditTier.Hound#stopWithin}. A hound goes with its boss ({@link #watch}).
 */
public final class Hounds {
    public static final String TAG = "apoc_mobs.hound";
    public static final ResourceLocation CAUSE = ApocMobs.id("alpha_wolf_hound");
    /** How often each hound looks to its boss (ticks). */
    private static final int WATCH_EVERY = 20;
    /** Further than this from every player (blocks), a hound without its boss goes: as far as a monster goes at once. */
    private static final int FAR = MobCategory.MONSTER.getDespawnDistance();

    private Hounds() {}

    static void tick(Bandit bandit) {
        Optional<BanditTier.Hound> maybe = bandit.tier().hound();
        if (maybe.isEmpty() || !(bandit.level() instanceof ServerLevel level)) return;
        BanditTier.Hound spec = maybe.get();
        long now = level.getGameTime();

        if (!bandit.houndStopped() && spec.stopWithin() > 0) {
            double stop2 = spec.stopWithin() * spec.stopWithin();
            LivingEntity target = bandit.getTarget();
            boolean near = target != null && bandit.isFoe(target) && bandit.distanceToSqr(target) <= stop2;
            if (!near) {
                for (Player player : level.players()) {
                    if (bandit.isFoe(player) && bandit.distanceToSqr(player) <= stop2) {
                        near = true;
                        break;
                    }
                }
            }
            if (near) bandit.stopHounds();
        }

        Wolf wolf = bandit.resolveHound(level, spec.respawnTicks());

        if (wolf != null && (bandit.tickCount + bandit.getId()) % 10 == 0) {
            if (wolf.getTarget() instanceof Bandit) {
                wolf.setTarget(null);
                wolf.stopBeingAngry();
            }
            LivingEntity foe = bandit.getTarget();
            if (foe != null && foe.isAlive() && bandit.isFoe(foe)) {
                wolf.setTarget(foe);
                wolf.setPersistentAngerTarget(foe.getUUID());
                wolf.setRemainingPersistentAngerTime(400);
            } else if (wolf.getTarget() == null && wolf.distanceToSqr(bandit) > 10 * 10) {
                wolf.getNavigation().moveTo(bandit, 1.1);
            }
        }

        // The first comes with it however near a foe is; the others only till one has come near.
        if (wolf == null && (!bandit.hadHound() || !bandit.houndStopped() && bandit.houndDue(now))) {
            summon(level, bandit, spec);
        }
    }

    /**
     * Now and then, on each hound. Its boss there and alive: it is that boss's, taken up again if the boss had given it up
     * for gone (it was in a chunk not loaded, say); the boss having another by now, it goes. Its boss dead or not in the
     * level: it fights on, and goes once no player is within {@link #FAR}, as a monster would; a wolf never goes of itself.
     */
    static void watch(Wolf wolf) {
        if (!(wolf.level() instanceof ServerLevel level) || (wolf.tickCount + wolf.getId()) % WATCH_EVERY != 0 || !wolf.isAlive()
                || !wolf.getTags().contains(TAG)) return;
        Entity boss = SpawnOrigin.get(wolf).parent().map(level::getEntity).orElse(null);
        if (boss instanceof Bandit bandit && bandit.isAlive()) {
            UUID own = bandit.houndId();
            if (own == null) bandit.attachHound(wolf);
            else if (!own.equals(wolf.getUUID())) wolf.discard();
        } else if (level.getNearestPlayer(wolf, FAR) == null) {
            wolf.discard();
        }
    }

    /** Summons a companion hound beside {@code bandit}, applies stats and name, and attaches it to {@code bandit}. */
    public static @Nullable Wolf summon(ServerLevel level, Bandit bandit, BanditTier.Hound spec) {
        Wolf wolf = EntityType.WOLF.create(level);
        if (wolf == null) return null;
        Vec3 pos = spotNear(level, bandit, wolf);
        wolf.moveTo(pos.x, pos.y, pos.z, bandit.getYRot(), 0);
        SpawnOrigin.mark(wolf, SpawnOrigin.of(SpawnOrigin.Kind.SUMMONED, CAUSE, bandit.getUUID()));
        wolf.addTag(TAG);
        wolf.setPersistenceRequired();
        wolf.skipDropExperience();

        setAttribute(wolf, Attributes.MAX_HEALTH, spec.health());
        wolf.setHealth(spec.health());
        setAttribute(wolf, Attributes.MOVEMENT_SPEED, spec.speed());
        setAttribute(wolf, Attributes.ATTACK_DAMAGE, spec.damage());
        setAttribute(wolf, Attributes.SCALE, spec.scale());
        setAttribute(wolf, Attributes.FOLLOW_RANGE, 64);
        spec.name().ifPresent(key -> wolf.setCustomName(Component.translatable(key)));

        LivingEntity foe = bandit.getTarget();
        if (foe != null && foe.isAlive() && bandit.isFoe(foe)) {
            wolf.setTarget(foe);
            wolf.setPersistentAngerTarget(foe.getUUID());
            wolf.setRemainingPersistentAngerTime(400);
        }
        level.addFreshEntity(wolf);
        bandit.attachHound(wolf);
        return wolf;
    }

    private static void setAttribute(Wolf wolf, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double value) {
        AttributeInstance inst = wolf.getAttribute(attr);
        if (inst != null) inst.setBaseValue(value);
    }

    private static Vec3 spotNear(ServerLevel level, Bandit bandit, Wolf wolf) {
        BlockPos origin = bandit.blockPosition();
        for (int attempt = 0; attempt < 12; attempt++) {
            double angle = bandit.getRandom().nextDouble() * Math.PI * 2;
            double dist = 2.0 + bandit.getRandom().nextDouble() * 2.0;
            int x = (int) Math.floor(bandit.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(bandit.getZ() + Math.sin(angle) * dist);
            for (int dy = 2; dy >= -2; dy--) {
                BlockPos at = new BlockPos(x, origin.getY() + dy, z);
                BlockPos below = at.below();
                if (!level.isLoaded(at)) continue;
                if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                        && level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
                    Vec3 candidate = Vec3.atBottomCenterOf(at);
                    if (level.noCollision(wolf, wolf.getType().getSpawnAABB(candidate.x, candidate.y, candidate.z))) {
                        return candidate;
                    }
                }
            }
        }
        return bandit.position();
    }

    /** Returns true if either side is a companion hound and the other is a bandit or boss. */
    static boolean isFriendlyFire(LivingEntity victim, @Nullable Entity attacker) {
        if (attacker == null) return false;
        return (victim instanceof Bandit && attacker.getTags().contains(TAG))
                || (victim.getTags().contains(TAG) && attacker instanceof Bandit);
    }
}
