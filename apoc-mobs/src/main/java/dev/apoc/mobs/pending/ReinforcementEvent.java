package dev.apoc.mobs.pending;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Stand-in for the contract requested in #106 until apoc-lib has it; then this goes and the lib's takes its place.
 *
 * <p>A leader calling for help asks whoever directs spawning (apoc-raid's director) for a small visit near {@link #pos()}:
 * at most {@link #size()}, within that director's own budget and caps, never on top of them. The receiver writes how many
 * it spawned to {@link #setGranted(int)}. Without a receiver nothing comes and {@link #granted()} stays 0. Server side,
 * on {@link NeoForge#EVENT_BUS}.
 */
public class ReinforcementEvent extends Event {
    private final ServerLevel level;
    private final BlockPos pos;
    private final int size;
    private final LivingEntity caller;
    private final @Nullable LivingEntity target;
    private final ResourceLocation cause;
    private int granted;

    public ReinforcementEvent(ServerLevel level, BlockPos pos, int size, LivingEntity caller, @Nullable LivingEntity target,
                              ResourceLocation cause) {
        this.level = level;
        this.pos = pos;
        this.size = size;
        this.caller = caller;
        this.target = target;
        this.cause = cause;
    }

    /** Posts the request and returns how many the receiver granted. */
    public static int post(ServerLevel level, BlockPos pos, int size, LivingEntity caller, @Nullable LivingEntity target, ResourceLocation cause) {
        ReinforcementEvent event = new ReinforcementEvent(level, pos, size, caller, target, cause);
        NeoForge.EVENT_BUS.post(event);
        return event.granted();
    }

    public ServerLevel level() {
        return level;
    }

    /** Where the call came from. */
    public BlockPos pos() {
        return pos;
    }

    /** How many it asks for, at most. */
    public int size() {
        return size;
    }

    public LivingEntity caller() {
        return caller;
    }

    /** What the caller is fighting, if anything (usually a player). */
    public @Nullable LivingEntity target() {
        return target;
    }

    /** Who asks, for data conditions and logs (such as {@code apoc_mobs:elite_call}). */
    public ResourceLocation cause() {
        return cause;
    }

    public int granted() {
        return granted;
    }

    /** For the receiver: how many it spawned. */
    public void setGranted(int granted) {
        this.granted = granted;
    }
}
