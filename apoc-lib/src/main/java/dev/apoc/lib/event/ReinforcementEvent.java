package dev.apoc.lib.event;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

/**
 * A leader calls for reinforcements: apoc-mobs posts it when an elite infected ({@code #apoc:elite}) calls out, and
 * other mods' leader monsters may too. apoc-raid's director takes it as one small visit near {@link #pos()}: at most
 * {@link #size()} spawns by its usual rules (out of sight, not into no-spawn zones), still within its budget and its
 * per-player, per-region and server caps, so a call never adds monsters the director would not have spent anyway. It
 * writes how many it spawned into {@link #granted()}. Like vanilla's zombie reinforcements, the answering side
 * finalizes what it spawns as {@link net.minecraft.world.entity.MobSpawnType#REINFORCEMENT} and sets their target to
 * {@link #target()}; monsters that lie dormant when spawned otherwise (apoc-mobs' infected) stay awake for it.
 *
 * <p>Server side, on the game bus; not cancellable, as the call has been made. Without apoc-raid nobody answers and
 * {@code granted} stays 0; the caller does its own part (apoc-mobs wakes and draws the infected already nearby).
 * Contract request #106, lib 1.2.0.
 */
public class ReinforcementEvent extends Event {
    private final ServerLevel level;
    private final BlockPos pos;
    private final int size;
    private final LivingEntity caller;
    @Nullable
    private final LivingEntity target;
    private final ResourceLocation cause;
    private int granted;

    /**
     * @param pos    where the call was made (the caller's position)
     * @param size   how many the caller asks for
     * @param target what the caller is fighting, usually a player, if anything
     * @param cause  who calls, for data conditions and logs (such as {@code apoc_mobs:elite_call})
     */
    public ReinforcementEvent(ServerLevel level, BlockPos pos, int size, LivingEntity caller, @Nullable LivingEntity target,
                              ResourceLocation cause) {
        this.level = level;
        this.pos = pos.immutable();
        this.size = Math.max(0, size);
        this.caller = caller;
        this.target = target;
        this.cause = cause;
    }

    public ServerLevel level() {
        return level;
    }

    public BlockPos pos() {
        return pos;
    }

    public int size() {
        return size;
    }

    public LivingEntity caller() {
        return caller;
    }

    @Nullable
    public LivingEntity target() {
        return target;
    }

    public ResourceLocation cause() {
        return cause;
    }

    /** How many the answering side spawned; 0 when nobody answered. */
    public int granted() {
        return granted;
    }

    /** For the answering side: how many it spawned for this call, from 0 to {@link #size()}. */
    public void setGranted(int granted) {
        this.granted = Math.clamp(granted, 0, size);
    }
}
