package dev.apoc.raid.noise;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Music is heard, by the infected too: what a player plays on the instruments of Starbloom Orchestra, and what an instrument or an orchestra there plays by
 * itself from a roll. That mod tells nobody, so {@code dev.apoc.raid.mixin.InstrumentsMixin} and {@code InstrumentPlaysMixin} say so; without it nothing is ever told here.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Music {
    public static final ResourceLocation MUSIC = ApocRaid.id("music");
    /** Ticks for which a player's further notes are part of what was heard. */
    static final int EVERY = 40;
    /** When each player was last heard. */
    private static final Map<UUID, Integer> HEARD = new HashMap<>();

    private Music() {}

    /** {@code player} plays, just now. Server thread only. */
    public static void played(ServerPlayer player) {
        int now = player.server.getTickCount();
        Integer last = HEARD.get(player.getUUID());
        if (last != null && now - last < EVERY || player.isSpectator()) return;
        HEARD.put(player.getUUID(), now);
        double loudness = RaidConfig.noise().music();
        if (loudness > 0) NoiseEvent.post(player.serverLevel(), player.getEyePosition(), (float) loudness, MUSIC, player);
    }

    /** {@code instrument}, of that mod, tells how it stands: if it plays by itself it is heard. Whoever set it going may be far away by now. */
    public static void plays(BlockEntity instrument) {
        double loudness = RaidConfig.noise().music();
        if (loudness <= 0 || !(instrument.getLevel() instanceof ServerLevel level)) return;
        try {
            if (!(boolean) instrument.getClass().getMethod("isPlaying").invoke(instrument)) return;
        } catch (ReflectiveOperationException e) {
            return; // another version of it, that has no such thing
        }
        NoiseEvent.post(level, instrument.getBlockPos().getCenter(), (float) loudness, MUSIC, null);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        HEARD.clear();
    }
}
