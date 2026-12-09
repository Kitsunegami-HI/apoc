package dev.apoc.ark.ship;

import com.mojang.serialization.Codec;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.service.ArkQuery;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The pack's rules for coming aboard (#130), both off on their own ({@code [aboard]}):
 *
 * <ul>
 *   <li>{@code respawnAboard}: a player with no valid respawn point respawns aboard, in the infirmary, or the arrivals
 *   hall while the infirmary is out of action ({@link ArkQueryImpl#INFIRMARY}). Valid means set, its block still
 *   there (vanilla's check: a bed, an anchor with charge, or a free spot for a forced one), and in one of the ark's
 *   dimensions; aboard, only the infirmary's beds set one ({@link ArkRules}). A bed on the surface does not count.
 *   Only respawning after death: the way out of the End (through the exit portal, after the credits) goes where vanilla
 *   sends it, or it would be a free way off the surface, loot and all.</li>
 *   <li>{@code startAboard}: a player joining the server for the first time starts aboard, in the arrivals hall, with a
 *   permit from {@link #START_ISSUER}. The first time is told by {@link #BEEN_HERE}, saved with the player's data.</li>
 * </ul>
 *
 * Neither does anything without a hull. Coming back from a sortie is apoc-raid's ({@link ArkQuery#returnPoint}), as
 * before.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkRespawns {
    /** Who issues the permit for a first arrival. */
    public static final ResourceLocation START_ISSUER = ApocArk.id("start_aboard");

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocArk.MODID);

    /**
     * On players: they have been on this server with apoc-ark, set when they first log in, whatever {@code startAboard}
     * says. It is saved in the player's data, with their inventory, so a player whose data was saved is never a first
     * arrival again, even if the server went down before they left it (vanilla's leave-game count would still be 0).
     * Kept through death.
     */
    public static final Supplier<AttachmentType<Boolean>> BEEN_HERE = ATTACHMENTS.register("been_here",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL, b -> b).copyOnDeath().build());

    private ArkRespawns() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /** Late, and only if nobody has moved the respawn already: another mod's choice stands. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onRespawnPosition(PlayerRespawnPositionEvent event) {
        if (!ArkConfig.aboard().respawnAboard() || event.isFromEndFight() || !(event.getEntity() instanceof ServerPlayer player)) return;
        DimensionTransition original = event.getOriginalDimensionTransition();
        if (event.getDimensionTransition() != original || validRespawnAboard(player, original)) return;
        ServerLevel ark = ArkDimension.level(player.server);
        Optional<ArkState.Spot> spot = respawnSpot(player.server);
        if (ark == null || spot.isEmpty()) return;
        event.setDimensionTransition(new DimensionTransition(ark, Vec3.atBottomCenterOf(spot.get().pos()), Vec3.ZERO, spot.get().yaw(), 0,
                original.missingRespawnBlock(), original.postDimensionTransition()));
    }

    /** Whether {@code player} respawns at a point of their own aboard: set, still there, in an ark dimension. */
    static boolean validRespawnAboard(ServerPlayer player, DimensionTransition original) {
        return player.getRespawnPosition() != null
                && !original.missingRespawnBlock()
                && ArkConfig.rules().isArk(player.getRespawnDimension())
                && original.newLevel().dimension().equals(player.getRespawnDimension());
    }

    /** Where a player with no valid respawn point respawns: the infirmary if it works, otherwise the arrivals hall. */
    public static Optional<ArkState.Spot> respawnSpot(MinecraftServer server) {
        if (ArkDimension.level(server) == null) return Optional.empty();
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return Optional.empty();
        Optional<ArkState.Spot> infirmary = ArkQuery.get().moduleAvailable(server, ArkQueryImpl.INFIRMARY) ? state.spot(ArkPoint.INFIRMARY) : Optional.empty();
        return infirmary.or(() -> state.spot(ArkPoint.ARRIVALS));
    }

    @SubscribeEvent
    static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        boolean firstTime = firstTime(player);
        player.setData(BEEN_HERE, true);
        if (!firstTime || !ArkConfig.aboard().startAboard()) return;
        ArkQueryImpl.spot(player.server, ArkQuery.Return.EXTRACTED).ifPresent(arrivals -> ArkTravel.bringAboard(player, arrivals, START_ISSUER));
    }

    /**
     * Whether this is the first time {@code player} is on the server: their data carries no {@link #BEEN_HERE}, and
     * they have never played here (a player from before apoc-ark was added has play time).
     */
    static boolean firstTime(ServerPlayer player) {
        return !player.getData(BEEN_HERE) && player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0;
    }
}
