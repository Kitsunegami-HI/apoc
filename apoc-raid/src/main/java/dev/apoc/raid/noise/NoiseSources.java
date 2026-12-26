package dev.apoc.raid.noise;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.Skills;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The noises raid hears for itself and posts as lib {@link NoiseEvent}s (design doc: noise and looting), so the
 * director's noise heat has sources with no other mod installed: sprinting (8 blocks), a block broken (12), an
 * explosion or a flare (96). A wind charge's burst is not an explosion here. Only the players' side makes noise ({@link PlayerSide}); a creeper going off is not heard.
 * Gunshots are {@link Gunshots}.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class NoiseSources {
    public static final ResourceLocation SPRINT = ApocRaid.id("sprint");
    public static final ResourceLocation BLOCK_BREAK = ApocRaid.id("block_break");
    public static final ResourceLocation EXPLOSION = ApocRaid.id("explosion");
    public static final ResourceLocation FLARE = ApocRaid.id("flare");

    private NoiseSources() {}

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        NoiseRules rules = RaidConfig.noise();
        MinecraftServer server = event.getServer();
        if (rules.sprint() <= 0 || server.getTickCount() % Math.max(1, rules.sprintIntervalTicks()) != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sprint(player, rules);
    }

    /** A sprinting player is heard: on foot, not swimming or gliding or riding; the less far, the better they are at stealth (lib 1.55.0). */
    public static void sprint(ServerPlayer player, NoiseRules rules) {
        if (!player.isSprinting() || !player.isAlive() || player.isSpectator() || player.isSwimming() || player.isFallFlying()
                || player.isPassenger()) {
            return;
        }
        post(player.serverLevel(), player.position(), rules.sprint() * Skills.get().times(player, Skills.SNEAKING, Skills.FOOTSTEPS), SPRINT, player);
    }

    /** Lowest priority and only if not cancelled: a break someone refused makes no noise. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !PlayerSide.is(event.getPlayer())) return;
        post(level, Vec3.atCenterOf(event.getPos()), RaidConfig.noise().blockBreak(), BLOCK_BREAK, event.getPlayer());
    }

    /** A burst that only pushes and sets off blocks (a wind charge, a breeze) is not an explosion's noise. */
    @SubscribeEvent
    static void onExplosion(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Explosion explosion = event.getExplosion();
        if (explosion.getBlockInteraction() == Explosion.BlockInteraction.TRIGGER_BLOCK) return;
        Entity behind = explosion.getIndirectSourceEntity() != null ? explosion.getIndirectSourceEntity() : explosion.getDirectSourceEntity();
        if (!PlayerSide.is(explosion.getDirectSourceEntity()) && !PlayerSide.is(behind)) return;
        post(level, explosion.center(), RaidConfig.noise().explosion(), EXPLOSION, behind);
    }

    /** A firework sent up by the players' side, as it is launched; not one that boosts a glide. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getEntity() instanceof FireworkRocketEntity rocket)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Entity owner = rocket.getOwner();
        if (!PlayerSide.is(owner) || (owner instanceof LivingEntity living && living.isFallFlying())) return;
        post(level, rocket.position(), RaidConfig.noise().flare(), FLARE, owner);
    }

    private static void post(ServerLevel level, Vec3 pos, double loudness, ResourceLocation kind, @Nullable Entity source) {
        if (loudness > 0) NoiseEvent.post(level, pos, (float) loudness, kind, source);
    }
}
