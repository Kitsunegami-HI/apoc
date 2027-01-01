package dev.apoc.fx.client;

import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFlash;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.ScreenStun;
import dev.apoc.fx.client.atmosphere.AtmosphereState;
import dev.apoc.fx.client.dissolve.Dissolves;
import dev.apoc.fx.client.light.FlashBurstClient;
import dev.apoc.fx.client.smoke.ColumnRenderer;
import dev.apoc.fx.client.smoke.SmokeClouds;
import dev.apoc.fx.client.smoke.SmokeColumn;
import dev.apoc.fx.client.title.Titles;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Where the server's payloads land on the client (on the main thread). Also the client-side way in: a client feature
 * can play the same effects for its own player without the server.
 */
public final class FxClient {
    private FxClient() {}

    public static void play(CameraShot shot) {
        CameraDirector.play(shot);
    }

    public static void stopShot() {
        CameraDirector.stop();
    }

    public static void cover(ScreenCover cover) {
        ScreenState.cover(cover);
    }

    public static void blur(ScreenBlur blur) {
        ScreenState.blur(blur);
    }

    public static void focus(ScreenFocus focus) {
        ScreenState.focus(focus);
    }

    public static void flash(ScreenFlash flash) {
        ScreenState.flash(flash);
    }

    public static void stun(ScreenStun stun) {
        ScreenState.stun(stun);
    }

    public static void flashBurst(double x, double y, double z, float radius, float intensity, int durationTicks) {
        FlashBurstClient.add(x, y, z, radius, intensity, durationTicks);
    }

    public static void clearScreen() {
        ScreenState.clear();
    }

    /**
     * From the server: the entity with this id, if this client has it, {@code elapsed} ticks into a dissolve of
     * {@code ticks}; {@code takenAway}: the server removes it at the end (see {@link dev.apoc.fx.Dissolving}).
     */
    public static void dissolveEntity(int id, DissolveShape shape, int ticks, int color, int elapsed, boolean takenAway) {
        Dissolves.entity(id, shape, ticks, color, elapsed, takenAway);
    }

    /**
     * Dissolves an entity on this client only: it is hidden at the end, but nothing takes it away. For a client-side
     * effect; to make something vanish for everyone use {@link dev.apoc.fx.Dissolving#entity} on the server.
     */
    public static void dissolveEntity(Entity entity, DissolveShape shape, int ticks, int color) {
        Dissolves.entity(entity, shape, ticks, color);
    }

    /**
     * The other way round: out of nothing {@code entity} comes together, {@code elapsed} ticks into it already, and is there as
     * ever once it is over. On this client only.
     */
    public static void formEntity(Entity entity, DissolveShape shape, int ticks, int color, int elapsed) {
        Dissolves.form(entity, shape, ticks, color, elapsed);
    }

    /**
     * Ghosts of blocks the server has just taken out (or replaced, {@code covering}) start dissolving: one group, or a
     * part of one whose whole extent is {@code min}–{@code max}. {@code states} are the blocks' state ids before.
     */
    public static void dissolveBlocks(BlockPos min, BlockPos max, List<BlockPos> positions, List<Integer> states, DissolveShape shape,
                                      int ticks, int color, boolean covering) {
        Dissolves.blocks(min, max, positions, states, shape, ticks, color, covering);
    }

    /** Ends every dissolve now: whatever was dissolving shows whole again. */
    public static void clearDissolves() {
        Dissolves.clear();
    }

    /**
     * From the server, or a client feature for its own player: {@code source} puts the atmosphere {@code profile} on
     * (see {@link dev.apoc.fx.Atmosphere#set}).
     */
    public static void atmosphere(ResourceLocation source, ResourceLocation profile, float strength, int ticks, int priority, AtmosphereOptions options) {
        Minecraft mc = Minecraft.getInstance();
        AtmosphereState.set(source, profile, strength, ticks, priority, options, FxClock.now(), mc.level == null ? null : mc.level.dimension());
    }

    /** {@code source}'s atmosphere moves to {@code strength}; with options that differ, it eases to them in place. */
    public static void atmosphereStrength(ResourceLocation source, float strength, int ticks, @Nullable AtmosphereOptions options) {
        AtmosphereState.strength(source, strength, ticks, options, FxClock.now());
    }

    /** Fades out {@code source}'s atmosphere, or every one (null). */
    public static void clearAtmosphere(@Nullable ResourceLocation source, int ticks) {
        AtmosphereState.clear(source, ticks, FxClock.now());
    }

    /** Shows a title card ({@link dev.apoc.fx.client.title.TitleCards}): after those that wait, or at once if it goes over everything. */
    public static void title(ResourceLocation id) {
        Titles.play(id);
    }

    /** Clears all active synced smoke clouds and columns on the client. */
    public static void clearSmokes() {
        SmokeClouds.clear();
        ColumnRenderer.clear();
    }

    /** Adds a server-synced smoke cloud timeline. */
    public static void addSmoke(
            int id, double x, double y, double z, float radius, float height, int color,
            float density, float seed, long startGameTime, int durationTicks) {
        Minecraft mc = Minecraft.getInstance();
        SmokeClouds.addSynced(
                id, new Vec3(x, y, z), radius, height, color, density, seed,
                startGameTime, durationTicks, mc.level == null ? null : mc.level.dimension());
    }

    /** Removes a synced smoke cloud early. */
    public static void removeSmoke(int id) {
        SmokeClouds.removeSynced(id);
    }

    /** A tall column of smoke, burning from one game time to another ({@link dev.apoc.fx.SmokeColumns}). */
    public static void addColumn(int id, double x, double y, double z, float height, float radius, int color, float seed, long since, long until) {
        ColumnRenderer.add(id, new SmokeColumn(new Vec3(x, y, z), height, radius, color, seed), since, until);
    }

    /** A column of smoke is put out at the game time {@code until}. */
    public static void endColumn(int id, long until) {
        ColumnRenderer.end(id, until);
    }

    /**
     * Ends the camera and screen effects at once: leaving the world, logging in, respawning after death. Dissolves end
     * with the level; atmospheres with the level or the dimension (they outlast a respawn).
     */
    public static void reset() {
        Malaise.jump(Malaise.NONE);
        ScreenState.clear();
        FlashBurstClient.clear();
        CameraDirector.reset();
    }

    /**
     * A change of dimension (a new level and player object, not after a death). What points into the old world ends
     * (the camera shot, depth of field); what only lies over the screen (the cover, the blur) runs on to its end, so a
     * cover can hide a move to another dimension and fade out on the far side.
     */
    public static void changeLevel() {
        ScreenState.changeLevel();
        clearSmokes();
        FlashBurstClient.clear();
        CameraDirector.reset();
    }
}
