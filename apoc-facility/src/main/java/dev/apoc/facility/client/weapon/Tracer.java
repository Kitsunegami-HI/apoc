package dev.apoc.facility.client.weapon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A round's streak of light, from the muzzle to where it struck. */
final class Tracer extends TextureSheetParticle {
    /** Blocks a tick, and how long and how thick the streak is. */
    private static final double SPEED = 24, LENGTH = 7, HALF_WIDTH = 0.035;

    private final Vec3 from, on;
    private final double far;

    Tracer(ClientLevel level, Vec3 from, Vec3 to, SpriteSet sprites) {
        super(level, from.x, from.y, from.z);
        pickSprite(sprites);
        this.from = from;
        this.far = from.distanceTo(to);
        this.on = to.subtract(from).normalize();
        lifetime = (int) Math.ceil((far + LENGTH) / SPEED);
    }

    @Override
    public void tick() {
        if (age++ >= lifetime) remove();
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTick) {
        double head = (age + partialTick) * SPEED, tail = Math.max(0, head - LENGTH);
        head = Math.min(head, far);
        if (tail >= head) return;
        Vec3 eye = from.subtract(camera.getPosition()), a = eye.add(on.scale(tail)), b = eye.add(on.scale(head));
        // Turned about its length to face the eye; thicker far off, or it would be lost.
        Vec3 middle = a.add(b).scale(0.5);
        Vec3 side = on.cross(middle).normalize().scale(HALF_WIDTH * (1 + middle.length() / 24));
        Vec3[] corners = {a.add(side), a.subtract(side), b.subtract(side), b.add(side)};
        float[] u = {getU0(), getU1(), getU1(), getU0()}, v = {getV0(), getV0(), getV1(), getV1()};
        // Both ways round: either may be its face.
        for (int i = 0; i < 4; i++) corner(buffer, corners[i], u[i], v[i]);
        for (int i = 3; i >= 0; i--) corner(buffer, corners[i], u[i], v[i]);
    }

    private static void corner(VertexConsumer buffer, Vec3 at, float u, float v) {
        buffer.addVertex((float) at.x, (float) at.y, (float) at.z).setUv(u, v).setColor(1, 0.85F, 0.5F, 0.9F).setLight(0xF000F0);
    }

    @Override
    public AABB getRenderBoundingBox(float partialTick) {
        return new AABB(from, from.add(on.scale(far))).inflate(1);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
