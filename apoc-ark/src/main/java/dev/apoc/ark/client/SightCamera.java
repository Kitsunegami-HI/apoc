package dev.apoc.ark.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.apoc.ark.battery.SurfaceCamera;
import dev.apoc.ark.landing.LandingArea;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

/** One camera, in surface coordinates. A small independently meshed view keeps the ark renderer, player and chunk cache intact. */
final class SightCamera extends Camera implements AutoCloseable {
    static final int RANGE = 34;
    private static int serial;
    private final ScopeWorld world;
    private final BlockPos seat;
    private final Map<Integer, Actor> actors = new HashMap<>();
    private final Minecraft mc = Minecraft.getInstance();
    private int session, quiet, pulse, age, lastFrame;
    private Object atlas;
    boolean live;

    SightCamera(LandingArea area, BlockPos seat) {
        this.seat = seat;
        world = new ScopeWorld(area);
    }

    void update(GunneryView sight, boolean sweeping) {
        age++;
        if (sight.distance > RANGE || sweeping || mc.player == null || mc.options.hideGui) {
            close();
            return;
        }
        if (quiet++ < 4) return;
        if (session == 0) {
            session = ++serial;
            pulse = 0;
        }
        if (--pulse <= 0) {
            PacketDistributor.sendToServer(new SurfaceCamera.Look(seat, world.area, sight.x, sight.z, session));
            pulse = 5;
        }
        for (var a : actors.values()) a.tick();
        if (age - lastFrame > 12) actors.clear();
    }

    void accept(SurfaceCamera.Column packet) {
        if (packet.session() == session && session != 0) world.accept(packet);
    }

    void accept(SurfaceCamera.Motion packet) {
        if (packet.session() != session || session == 0) return;
        lastFrame = age;
        world.trim(packet.cx(), packet.cz());
        for (var track : packet.actors()) {
            Actor a = actors.get(track.id());
            var type = BuiltInRegistries.ENTITY_TYPE.byId(track.kind());
            if (a == null || a.mob.getType() != type) {
                if (type == null || !(type.create(mc.level) instanceof Mob mob)) continue;
                a = new Actor(mob, track);
                actors.put(track.id(), a);
            }
            a.sample(track, age);
        }
        actors.values().removeIf(a -> a.received != age);
    }

    private static final class Actor {
        final Mob mob;
        Vec3 from, to, pos;
        int received, step;
        float yaw, head, pitch;

        Actor(Mob mob, SurfaceCamera.Track t) {
            this.mob = mob;
            pos = new Vec3(t.x(), t.y(), t.z());
            mob.setPos(pos);
            mob.setOldPosAndRot();
            mob.yBodyRot = t.yaw();
            mob.yHeadRot = t.head();
            mob.setXRot(t.pitch());
        }

        void sample(SurfaceCamera.Track t, int now) {
            received = now;
            from = pos;
            to = new Vec3(t.x(), t.y(), t.z());
            if (from.distanceToSqr(to) > 64) from = to;
            yaw = t.yaw();
            head = t.head();
            pitch = t.pitch();
            if (mob.isBaby() != t.baby()) mob.setBaby(t.baby());
            step = 0;
        }

        void tick() {
            mob.tickCount++;
            mob.setOldPosAndRot();
            mob.yBodyRotO = mob.yBodyRot;
            mob.yHeadRotO = mob.yHeadRot;
            float f = 1f / Math.max(1, SurfaceCamera.INTERVAL - step);
            mob.yBodyRot = Mth.rotLerp(f, mob.yBodyRot, yaw);
            mob.yHeadRot = Mth.rotLerp(f, mob.yHeadRot, head);
            mob.setXRot(Mth.lerp(f, mob.getXRot(), pitch));
            mob.setYRot(mob.yBodyRot);
            Vec3 next = from.lerp(to, Math.min(1, ++step / (double) SurfaceCamera.INTERVAL));
            mob.walkAnimation.update(Math.min(1, (float) next.subtract(pos).horizontalDistance() * 4), .55f);
            pos = next;
            mob.setPos(pos);
        }
    }

    boolean prepare(GunneryView sight, float yaw, float pitch, float retreat) {
        live = false;
        setRotation(yaw, Mth.clamp(pitch, 36, 90), 0);
        setPosition(new Vec3(sight.focusX, sight.y, sight.focusZ).subtract(new Vec3(getLookVector()).scale(sight.distance)));
        if (session == 0 || sight.distance > RANGE || world.columns.isEmpty() || age - lastFrame > 18) return false;
        Object current = mc.getBlockRenderer().getBlockModel(Blocks.STONE.defaultBlockState());
        if (atlas != current) {
            atlas = current;
            world.columns.values().forEach(c -> { c.dispose(); c.dirty = true; });
        }
        // Build at most one column per frame, nearest missing one first. Hold the previous mesh until replacement.
        var pending = world.columns.values().stream().filter(c -> c.dirty).min(Comparator.comparingDouble(c ->
                (c.mesh == null ? 0 : 1000000) + Mth.square(c.x * 16 + 8 - sight.x) + Mth.square(c.z * 16 + 8 - sight.z)));
        pending.ifPresent(c -> {
            var mesh = new ScopeMesh(world, c);
            c.dispose();
            c.mesh = mesh;
            c.dirty = false;
        });
        var c = world.at(sight.x, sight.z);
        if (c == null || c.mesh == null) return false;
        int ground = c.height(sight.x, sight.z);
        if (ground <= c.bottom * 16) return false;
        Vec3 aim = new Vec3(sight.focusX, ground, sight.focusZ);
        Vec3 direction = new Vec3(getLookVector());
        Vec3 eye = aim.subtract(direction.scale(sight.distance + retreat));
        // Never position the observer inside a neighbouring roof when pitching toward a street.
        var overhead = world.at(Mth.floor(eye.x), Mth.floor(eye.z));
        if (overhead != null) {
            int roof = overhead.height(Mth.floor(eye.x), Mth.floor(eye.z));
            if (eye.y < roof + .75) eye = eye.subtract(direction.scale((roof + .75 - eye.y) / -direction.y));
        }
        setPosition(eye);
        // A nearer roof or wall may intercept the centre ray. Use its real column for both HUD and shot.
        var hit = world.clip(new ClipContext(getPosition(), aim.add(direction.scale(.05)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos p = hit.getBlockPos();
            sight.x = p.getX();
            sight.z = p.getZ();
            sight.focusX = sight.x + .5;
            sight.focusZ = sight.z + .5;
            ground = world.at(sight.x, sight.z).height(sight.x, sight.z);
        }
        sight.y = ground;
        sight.ready = world.area.contains(sight.x, sight.z);
        live = true;
        return true;
    }

    void draw(GuiGraphics gui, float partial, GunneryView sight) {
        gui.flush();
        var previous = RenderSystem.getProjectionMatrix();
        var sorting = RenderSystem.getVertexSorting();
        var stack = RenderSystem.getModelViewStack();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        var projection = new Matrix4f().perspective(2 * (float) Math.atan(.5 / .94),
                (float) gui.guiWidth() / gui.guiHeight(), .1f, live ? 192f : 640f);
        var rotation = rotation().conjugate(new Quaternionf());
        var view = new Matrix4f().rotation(rotation);
        stack.pushMatrix().identity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        RenderSystem.depthMask(true);
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        RenderSystem.setShaderFogStart(live ? 60 : 540);
        RenderSystem.setShaderFogEnd(live ? 94 : 630);
        var dispatcher = mc.getEntityRenderDispatcher();
        var savedOrientation = dispatcher.cameraOrientation();
        try {
            RenderSystem.enableDepthTest();
            if (live) drawBlocks(view, projection, false);
            dispatcher.overrideCameraOrientation(rotation());
            if (live) for (var a : actors.values()) {
                var mob = a.mob;
                var pos = mob.getPosition(partial);
                var column = world.at(Mth.floor(pos.x), Mth.floor(pos.z));
                if (column == null || column.mesh == null) continue;
                Vec3 d = pos.subtract(getPosition());
                var poses = new PoseStack();
                poses.mulPose(rotation);
                poses.translate(d.x, d.y, d.z);
                dispatcher.getRenderer(mob).render(mob, mob.getYRot(), partial, poses, gui.bufferSource(),
                        LevelRenderer.getLightColor(world, mob.blockPosition()));
            }
            gui.flush();
            if (live) drawBlocks(view, projection, true);
            if (BatteryEffects.observing(sight)) {
                var poses = new PoseStack();
                poses.mulPose(rotation);
                Lighting.setupLevel();
                try {
                    BatteryEffects.draw(poses, gui.bufferSource(), this, world.area.surface(), partial, sight);
                } finally {
                    Lighting.setupFor3DItems();
                }
            }
        } finally {
            dispatcher.overrideCameraOrientation(savedOrientation);
            RenderSystem.setShaderFogStart(start);
            RenderSystem.setShaderFogEnd(end);
            RenderSystem.depthMask(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.setProjectionMatrix(previous, sorting);
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
        }
    }

    private void drawBlocks(Matrix4f view, Matrix4f projection, boolean glass) {
        var eye = getPosition();
        var layer = glass ? RenderType.translucent() : RenderType.cutoutMipped();
        var list = new ArrayList<>(world.columns.values());
        if (glass) list.sort(Comparator.comparingDouble(c -> -Mth.square(c.x * 16 + 8 - eye.x) - Mth.square(c.z * 16 + 8 - eye.z)));
        layer.setupRenderState();
        try {
            for (var c : list) {
                if (c.mesh != null) c.mesh.draw(view, projection, RenderSystem.getShader(), glass,
                        c.x * 16 - eye.x, eye.y, c.z * 16 - eye.z);
            }
        } finally {
            VertexBuffer.unbind();
            layer.clearRenderState();
        }
    }

    @Override public void close() {
        if (session != 0 && mc.getConnection() != null && mc.player != null && mc.player.isPassenger())
            PacketDistributor.sendToServer(new SurfaceCamera.Look(seat, world.area, 0, 0, 0));
        session = quiet = pulse = 0;
        live = false;
        actors.clear();
        world.close();
    }
}
