package dev.apoc.raid.noise;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.GunshotLoudness;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Gunshots of the players' side ({@link PlayerSide}), out of whatever gun mods are installed ({@code dev.apoc.raid.compat}).
 * A quieter round's shot is heard less far: as far as lib's {@link GunshotLoudness} says it was loud, as a share of an
 * ordinary one's (apoc-guns tells it for TaCZ's guns: a subsonic round's is half; any other shot is ordinary). Each shooter
 * is heard once a second, however fast they fire, but at once when a shot is louder than the last one heard (the silencer
 * off, an ordinary round after a subsonic one).
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Gunshots {
    public static final ResourceLocation GUNSHOT = ApocRaid.id("gunshot");
    /** Ticks for which a shooter's further shots are part of the one heard. */
    static final int EVERY = 20;

    private record Heard(long at, double loudness) {}

    /** The last shot heard from each shooter. */
    private static final Map<UUID, Heard> HEARD = new HashMap<>();

    private Gunshots() {}

    /** {@code shooter} fired a gun, just now: as the gun mod says it went off. Server thread only. */
    public static void shot(Entity shooter, boolean silenced) {
        if (shooter.level() instanceof ServerLevel level) shot(shooter, silenced, level.getServer().getTickCount());
    }

    /** {@link #shot(Entity, boolean)} at server tick {@code now}. */
    public static void shot(Entity shooter, boolean silenced, long now) {
        if (!(shooter.level() instanceof ServerLevel level) || !PlayerSide.is(shooter)) return;
        NoiseRules rules = RaidConfig.noise();
        double loudness = (silenced ? rules.silencedGunshot() : rules.gunshot()) * GunshotLoudness.get().of(shooter);
        Heard last = HEARD.get(shooter.getUUID());
        if (loudness <= 0 || last != null && now - last.at() < EVERY && loudness <= last.loudness()) return;
        HEARD.put(shooter.getUUID(), new Heard(now, loudness));
        NoiseEvent.post(level, shooter.getEyePosition(), (float) loudness, GUNSHOT, shooter);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        HEARD.clear();
    }
}
