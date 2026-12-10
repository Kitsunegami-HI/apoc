package dev.apoc.raid.milestone;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.PickupEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.sortie.SortieSummary;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * The firsts of a player's that apoc-raid knows of, each an advancement (the lib's {@link Milestones}): what quests and
 * guide books hang on.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class RaidMilestones {
    /** Extracted from a sortie. */
    public static final ResourceLocation EXTRACTED = ApocRaid.id("extracted");
    /** Extracted with intel of that sortie's. */
    public static final ResourceLocation INTEL = ApocRaid.id("intel");
    /** Called a pickup. */
    public static final ResourceLocation PICKUP = ApocRaid.id("pickup");
    /** Out on the surface, and alive, from the beginning of a surge's waves to their end. */
    public static final ResourceLocation SURGE = ApocRaid.id("surge");
    /** Out on the surface, and alive, while an ash storm was in full force, and in it as it began to ease. */
    public static final ResourceLocation ASH_STORM = ApocRaid.id("ash_storm");
    /** Back from the dead with something in the secure box. */
    public static final ResourceLocation SECURE_BOX = ApocRaid.id("secure_box");

    /** Who has lived through what is on ({@link #SURGE}, {@link #ASH_STORM}) so far, since it began. */
    private static final Map<ResourceLocation, Set<UUID>> OUT = new HashMap<>();

    private RaidMilestones() {}

    /** {@code player} extracted: {@code summary} says with what. */
    public static void extracted(ServerPlayer player, SortieSummary summary) {
        Milestones.grant(player, EXTRACTED);
        if (summary.intelCount() > 0) Milestones.grant(player, INTEL);
    }

    @SubscribeEvent
    static void onPickup(PickupEvent.Called event) {
        Milestones.grant(event.by(), PICKUP);
    }

    @SubscribeEvent
    static void onSurge(SurgeEvent.PhaseChanged event) {
        if (event.to() == SurgePhase.WAVE) begin(event.server(), SURGE);
        else if (event.to() == SurgePhase.EBB) end(event.server(), SURGE);
        else OUT.remove(SURGE); // called off
    }

    @SubscribeEvent
    static void onDisaster(DisasterEvent.PhaseChanged event) {
        if (!event.disaster().equals(Disasters.ASH_STORM)) return;
        if (event.to() == DisasterEvent.Phase.ACTIVE) begin(event.server(), ASH_STORM);
        else if (event.to() == DisasterEvent.Phase.EASING) end(event.server(), ASH_STORM);
    }

    private static boolean out(Player player) {
        return player instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && Regions.tracks(p.serverLevel());
    }

    private static void begin(MinecraftServer server, ResourceLocation what) {
        Set<UUID> out = new HashSet<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (out(player)) out.add(player.getUUID());
        OUT.put(what, out);
    }

    private static void end(MinecraftServer server, ResourceLocation what) {
        Set<UUID> out = OUT.remove(what);
        if (out == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!out.contains(player.getUUID()) || !out(player)) continue;
            if (what.equals(ASH_STORM) && Disasters.here(player.serverLevel(), player.getX(), player.getZ()).isEmpty()) continue;
            Milestones.grant(player, what);
        }
    }

    /** {@code player} did not stay out through it. */
    private static void gone(Player player) {
        OUT.values().forEach(out -> out.remove(player.getUUID()));
    }

    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        // Home from the End is a change of dimension, not a death.
        if (event.isEndConquered()) {
            if (!out(event.getEntity())) gone(event.getEntity());
            return;
        }
        gone(event.getEntity());
        if (event.getEntity() instanceof ServerPlayer player && !SecureBox.of(player).isEmpty()) Milestones.grant(player, SECURE_BOX);
    }

    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!out(event.getEntity())) gone(event.getEntity());
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        gone(event.getEntity());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        OUT.clear();
    }
}
