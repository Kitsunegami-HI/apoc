package dev.apoc.lib.event;

import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * A noise the player's side made: a player, their projectile, explosion, pet, familiar or maid. apoc-raid turns it
 * into heat that draws monsters and raises miasma; monsters' own sounds are not noise. Each third-party source (such as
 * a gun's shot) is posted by one mod only, so it is not counted twice. Server side, on {@link NeoForge#EVENT_BUS}.
 */
public class NoiseEvent extends Event {
    private final ServerLevel level;
    private final Vec3 pos;
    private final float loudness;
    private final ResourceLocation kind;
    private final @Nullable Entity source;

    /**
     * @param loudness how far it carries, in blocks (sprinting 8, breaking a block 12, a gunshot 64)
     * @param kind     what it was, for data and logs (such as {@code apoc_raid:sprint})
     * @param source   who made it, if anyone
     */
    public NoiseEvent(ServerLevel level, Vec3 pos, float loudness, ResourceLocation kind, @Nullable Entity source) {
        this.level = level;
        this.pos = pos;
        this.loudness = loudness;
        this.kind = kind;
        this.source = source;
    }

    /** Posts a noise, as loud as {@link Making} leaves it; one nothing is left of is not posted. */
    public static void post(ServerLevel level, Vec3 pos, float loudness, ResourceLocation kind, @Nullable Entity source) {
        Making making = NeoForge.EVENT_BUS.post(new Making(level, pos, loudness, kind, source));
        if (making.loudness() > 0) NeoForge.EVENT_BUS.post(new NoiseEvent(level, pos, making.loudness(), kind, source));
    }

    /**
     * A noise about to be made: whatever makes the noises made somewhere, or by someone, louder or quieter says so here
     * (a nest's veins underfoot, a relic carried nearby). Each {@link #scale} multiplies with the others', so the order
     * they come in does not matter. Posted before every noise; server side, on {@link NeoForge#EVENT_BUS}. Lib 1.40.0.
     */
    public static class Making extends Event {
        private final ServerLevel level;
        private final Vec3 pos;
        private final ResourceLocation kind;
        private final @Nullable Entity source;
        private float loudness;

        public Making(ServerLevel level, Vec3 pos, float loudness, ResourceLocation kind, @Nullable Entity source) {
            this.level = level;
            this.pos = pos;
            this.loudness = loudness;
            this.kind = kind;
            this.source = source;
        }

        /** Makes it {@code by} times as loud: 1.5 is half as loud again, 0 is not heard at all. */
        public void scale(float by) {
            loudness *= Math.max(0, by);
        }

        public ServerLevel level() {
            return level;
        }

        public Vec3 pos() {
            return pos;
        }

        /** How loud it is so far. */
        public float loudness() {
            return loudness;
        }

        public ResourceLocation kind() {
            return kind;
        }

        public @Nullable Entity source() {
            return source;
        }
    }

    public ServerLevel level() {
        return level;
    }

    public Vec3 pos() {
        return pos;
    }

    public float loudness() {
        return loudness;
    }

    public ResourceLocation kind() {
        return kind;
    }

    public @Nullable Entity source() {
        return source;
    }
}
