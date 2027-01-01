package dev.apoc.raid.noise;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Music is heard, by the infected too: what a player or a companion plays on the instruments of Starbloom Orchestra, and what an instrument, an orchestra, a jam
 * session or a music box there plays by itself from a roll. That mod tells nobody, so {@code dev.apoc.raid.mixin.InstrumentsMixin}, {@code PerformerAccessMixin},
 * {@code InstrumentPlaysMixin} and {@code JamSessionMixin} say so; without it nothing is ever told here.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Music {
    public static final ResourceLocation MUSIC = ApocRaid.id("music");
    /** Ticks for which somebody's further notes are part of what was heard. */
    static final int EVERY = 40;
    /** When each who plays was last heard; of a jam session by its own id. */
    private static final Map<UUID, Integer> HEARD = new HashMap<>();

    private Music() {}

    /** {@code musician}, a player or one of theirs, plays, just now. Server thread only. */
    public static void played(LivingEntity musician) {
        if (musician.level() instanceof ServerLevel level && !musician.isSpectator() && again(level, musician.getUUID()))
            NoiseEvent.post(level, musician.getEyePosition(), (float) RaidConfig.noise().music(), MUSIC, musician);
    }

    /** Whether who plays there is to be heard now: not if they just were. */
    private static boolean again(ServerLevel level, UUID who) {
        int now = level.getServer().getTickCount();
        Integer last = HEARD.get(who);
        if (last != null && now - last < EVERY || RaidConfig.noise().music() <= 0) return false;
        HEARD.put(who, now);
        return true;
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

    /** {@code session}, of that mod, tells how it stands: if it has a roll and plays it is heard from its middle. What its players play themselves is heard from them. */
    public static void jams(Object session) {
        try {
            if (!(boolean) field(session, "playing") || field(session, "info") == null) return;
            ServerLevel level = (ServerLevel) field(session, "level");
            if (again(level, (UUID) field(session, "id"))) NoiseEvent.post(level, ((BlockPos) field(session, "center")).getCenter(), (float) RaidConfig.noise().music(), MUSIC, null);
        } catch (ReflectiveOperationException | ClassCastException e) {
            // another version of it, that has it otherwise
        }
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        Field field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        HEARD.clear();
    }
}
