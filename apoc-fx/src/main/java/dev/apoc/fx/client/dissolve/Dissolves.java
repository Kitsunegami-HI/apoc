package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.client.FxClock;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.joml.Matrix4f;

/**
 * What is dissolving on this client, and the sparks it throws. The server starts a dissolve with
 * {@link dev.apoc.fx.Dissolving}; a client feature can start one with {@link dev.apoc.fx.client.FxClient}.
 *
 * <p>A dissolving entity's renderer draws into {@link DissolveBuffers}; what it drew is cut and only the cells still
 * there go on to vanilla's buffers, so textures and a shader pack's lighting stay. The glowing band and the sparks are
 * drawn after the world by {@link DissolveOverlay}. When the dissolve is over the entity stays hidden a little while
 * the server takes it away. An entity removed before the end (a mob dead for 20 ticks) is kept as a ghost and drawn
 * frozen until the end.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class Dissolves {
    /** Ticks a finished entity stays hidden, waiting for the server to take it away. */
    private static final int LINGER = 40;
    private static final int MAX_MOTES = 1500;

    private static final Int2ObjectMap<Dissolve> ENTITIES = new Int2ObjectOpenHashMap<>();
    private static final Int2ObjectMap<Entity> GHOSTS = new Int2ObjectOpenHashMap<>();
    private static final List<Mote> MOTES = new ArrayList<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static long frame;
    private static boolean inLevel;
    private static @Nullable Level shown;

    private Dissolves() {}

    // ---- starting ----------------------------------------------------------------------------------------------

    /** Starts dissolving the entity with this id, if this client has it. */
    public static void entity(int id, DissolveShape shape, int ticks, int color) {
        Level level = Minecraft.getInstance().level;
        Entity entity = level == null ? null : level.getEntity(id);
        if (entity != null) entity(entity, shape, ticks, color);
    }

    /** An entity and everything it draws; its feet are the pattern's origin. A point in the world is made relative. */
    public static void entity(Entity entity, DissolveShape shape, int ticks, int color) {
        Vec3 at = entity.position();
        if (shape.kind() == DissolveShape.Kind.POINT) {
            shape = new DissolveShape(shape.kind(), shape.x() - (float) at.x, shape.y() - (float) at.y, shape.z() - (float) at.z,
                    shape.inward(), shape.rough());
        }
        Dissolve d = new Dissolve(shape, FxClock.tick(), ticks, color);
        float w = entity.getBbWidth() / 2, h = entity.getBbHeight();
        d.include(-w, 0, -w);
        d.include(w, h, w);
        d.scale = Mth.clamp(Mth.sqrt(8 * w * w + h * h) / 1.5f, 0.3f, 1);
        ENTITIES.put(entity.getId(), d);
        GHOSTS.remove(entity.getId());
    }

    /**
     * Ghosts of blocks the server has just taken out of the world (or replaced: {@code covering}); one group, or part
     * of one whose whole extent is {@code min}–{@code max}. A point in the world is made relative to {@code min}.
     */
    public static void blocks(BlockPos min, BlockPos max, List<BlockPos> positions, List<Integer> states, DissolveShape shape, int ticks,
                              int color, boolean covering) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        List<BlockState> blockStates = new ArrayList<>(states.size());
        for (int id : states) blockStates.add(Block.stateById(id));
        GhostBlocks.start(level, min, max, positions, blockStates, shape, ticks, color, covering);
    }

    /** Whether anything is dissolving or sparking: the overlay and the depth copy are needed this frame. */
    public static boolean active() {
        return !ENTITIES.isEmpty() || !MOTES.isEmpty() || GhostBlocks.active();
    }

    /** Entities dissolving (for development scenes). */
    public static int count() {
        return ENTITIES.size();
    }

    /** Ghost blocks dissolving, and the cells they drew last frame (for development scenes). */
    public static int ghostBlocks() {
        return GhostBlocks.ghosts();
    }

    public static int ghostCellsLastFrame() {
        return GhostBlocks.cellsLastFrame();
    }

    public static int motes() {
        return MOTES.size();
    }

    public static boolean dissolving(Entity entity) {
        return !ENTITIES.isEmpty() && ENTITIES.containsKey(entity.getId());
    }

    /** Ends every dissolve at once. */
    public static void clear() {
        ENTITIES.clear();
        GHOSTS.clear();
        MOTES.clear();
        GhostBlocks.clear();
        DissolveMesh.clear();
        DissolveGlow.clear();
    }

    // ---- drawing -----------------------------------------------------------------------------------------------

    /** The world starts or stops drawing: entities drawn outside it (in a screen) are not cut. */
    public static void inLevel(boolean drawing) {
        inLevel = drawing;
    }

    /** A dissolve that is over: the entity draws nothing at all, not even its shadow. */
    public static boolean hidden(Entity entity) {
        if (ENTITIES.isEmpty()) return false;
        Dissolve d = ENTITIES.get(entity.getId());
        return d != null && d.gone(FxClock.now());
    }

    /**
     * Draws an entity through {@code draw}, which renders it into the buffers it is given. A dissolving entity draws
     * into captures that are cut afterwards. {@code pose} is the entity's pose: when it is a plain translation, the
     * positions drawn are camera-relative world coordinates and the glowing band is gathered; otherwise (a shader
     * pack's shadow pass, drawn from the sun) the cut is coarser and nothing glows.
     */
    public static void render(Entity entity, PoseStack pose, MultiBufferSource buffers, Consumer<MultiBufferSource> draw) {
        Dissolve d = inLevel && !ENTITIES.isEmpty() ? ENTITIES.get(entity.getId()) : null;
        if (d == null) {
            draw.accept(buffers);
            return;
        }
        DissolveBuffers captures = new DissolveBuffers(buffers);
        try {
            draw.accept(captures);
        } catch (RuntimeException | Error e) {
            captures.release();
            throw e;
        }
        Matrix4f m = pose.last().pose();
        boolean main = translationOnly(m);
        DissolveCapture.Glow glow = null;
        if (main) {
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            glow = new DissolveCapture.Glow(camera.x, camera.y, camera.z, frame, FxClock.tick());
        }
        captures.flush(d, new Matrix4f(m).invert(), FxClock.now(), main, glow);
    }

    private static boolean translationOnly(Matrix4f m) {
        float e = 1e-4f;
        return Math.abs(m.m00() - 1) < e && Math.abs(m.m11() - 1) < e && Math.abs(m.m22() - 1) < e
                && Math.abs(m.m01()) < e && Math.abs(m.m02()) < e && Math.abs(m.m10()) < e
                && Math.abs(m.m12()) < e && Math.abs(m.m20()) < e && Math.abs(m.m21()) < e;
    }

    @SubscribeEvent
    static void frameStart(RenderFrameEvent.Pre event) {
        frame++;
        DissolveGlow.clear();
    }

    /**
     * After the other entities: entities removed before their dissolve ended, drawn where they were, and the ghosts of
     * dissolving blocks. Both go into the same buffers as the entities, so a shader pack lights them like entities.
     */
    @SubscribeEvent
    static void afterEntities(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (GHOSTS.isEmpty() && !GhostBlocks.active()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        GhostBlocks.render(buffers, camera, frame);
        for (Entity ghost : GHOSTS.values()) {
            if (!dispatcher.shouldRender(ghost, event.getFrustum(), camera.x, camera.y, camera.z)) continue;
            // A partial tick of 1: the ghost is no longer ticked, so it stays exactly as it was last.
            dispatcher.render(ghost, ghost.getX() - camera.x, ghost.getY() - camera.y, ghost.getZ() - camera.z, ghost.getYRot(), 1,
                    pose, buffers, dispatcher.getPackedLightCoords(ghost, 1));
        }
    }

    /** An entity removed while it is still dissolving is kept to be drawn until the end. */
    @SubscribeEvent
    static void left(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || ENTITIES.isEmpty()) return;
        Entity entity = event.getEntity();
        Dissolve d = ENTITIES.get(entity.getId());
        if (d != null && !d.gone(FxClock.now()) && entity != Minecraft.getInstance().player) GHOSTS.put(entity.getId(), entity);
    }

    // ---- every tick --------------------------------------------------------------------------------------------

    /** Called at the end of each client tick, after the clock. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != shown) {
            clear();
            DissolveSkin.clear();
            shown = mc.level;
        }
        if (mc.level == null || mc.isPaused()) return;
        long now = FxClock.tick();
        ENTITIES.values().removeIf(d -> now > d.start + d.ticks + LINGER);
        GHOSTS.int2ObjectEntrySet().removeIf(e -> {
            Dissolve d = ENTITIES.get(e.getIntKey());
            return d == null || d.gone(now);
        });
        for (Dissolve d : ENTITIES.values()) {
            if (!d.gone(now) && d.visible(now)) spray(d);
        }
        GhostBlocks.tick(now);
        MOTES.removeIf(m -> !m.tick());
    }

    /** A block too many to draw as a ghost: a few sparks where it was, so the wave still reads as one. */
    static void puff(BlockPos pos, int color) {
        Vec3 at = pos.getCenter();
        for (int i = 0; i < 3 && MOTES.size() < MAX_MOTES; i++) {
            Vec3 v = new Vec3((RANDOM.nextFloat() - 0.5f) * 0.03f, 0.02f + RANDOM.nextFloat() * 0.03f, (RANDOM.nextFloat() - 0.5f) * 0.03f);
            MOTES.add(new Mote(at.add((RANDOM.nextFloat() - 0.5f) * 0.8f, 0.3f, (RANDOM.nextFloat() - 0.5f) * 0.8f), v, i == 0, color,
                    i == 0 ? 6 + RANDOM.nextInt(4) : 14 + RANDOM.nextInt(16), i == 0 ? 0.12f : 0.03f));
        }
    }

    static Collection<Mote> motesInAir() {
        return MOTES;
    }

    /**
     * Sparks from the glowing band, as a dissolve's two emitters: soft glows stuck to the edge (most of the look of
     * burning) and sparks drifting off on curling paths.
     */
    static void spray(Dissolve d) {
        if (MOTES.size() >= MAX_MOTES) return;
        int halos = Math.round(Math.min(4 + d.sampled / 12, 36) * d.scale * d.scale);
        int sparks = Math.max(1, Math.round(Math.min(1 + d.sampled / 40, 12) * d.scale));
        float[] s = d.samples;
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (int i = 0; i < halos + sparks && MOTES.size() < MAX_MOTES; i++) {
            int o = RANDOM.nextInt(d.sampled) * 6;
            boolean halo = i < halos;
            Vec3 at = new Vec3(s[o], s[o + 1], s[o + 2]);
            // Close to the camera they must be small and slow.
            float near = Mth.clamp((float) camera.distanceTo(at) / 4, 0.15f, 1) * d.scale;
            float speed = (halo ? 0.002f : 0.012f + RANDOM.nextFloat() * 0.035f) * near;
            Vec3 v = new Vec3(s[o + 3], s[o + 4], s[o + 5]).scale(speed)
                    .add((RANDOM.nextFloat() - 0.5f) * speed, (RANDOM.nextFloat() - 0.5f) * speed + (halo ? 0 : 0.012f * near), (RANDOM.nextFloat() - 0.5f) * speed);
            MOTES.add(new Mote(at, v, halo, d.color, halo ? 3 + RANDOM.nextInt(4) : 14 + RANDOM.nextInt(22),
                    (halo ? 0.07f + RANDOM.nextFloat() * 0.07f : 0.018f + RANDOM.nextFloat() * 0.022f) * near));
        }
    }

    /** A glow stuck to the edge ({@code halo}) or a spark drifting off. */
    static final class Mote {
        Vec3 pos, last, vel;
        final boolean halo;
        final int color, life;
        final float size;
        int age;

        Mote(Vec3 pos, Vec3 vel, boolean halo, int color, int life, float size) {
            this.pos = last = pos;
            this.vel = vel;
            this.halo = halo;
            this.color = color;
            this.life = life;
            this.size = size;
        }

        boolean tick() {
            last = pos;
            pos = pos.add(vel);
            vel = vel.scale(0.95);
            if (!halo) {
                // Curl noise, stood in for by a slowly turning field of sines.
                double t = (age + life) * 0.08;
                vel = vel.add(Math.sin(pos.y * 3 + t) * 0.0025, 0.0012 + Math.sin(pos.z * 3.3 + t) * 0.001, Math.sin(pos.x * 3.2 - t) * 0.0025);
            }
            return ++age < life;
        }
    }
}
