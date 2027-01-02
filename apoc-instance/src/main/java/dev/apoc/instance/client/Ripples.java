package dev.apoc.instance.client;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.world.Shallows;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.joml.Quaternionf;

/** On the {@link Shallows}: rings where a foot is set down, drops when it is in a hurry, and now and then a ring that nobody made. */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
final class Ripples {
    /** How far from the camera, in blocks; how far apart steps are; and how far a ring that nobody made is looked for. */
    private static final double SEEN = 28, STRIDE = 0.85;
    private static final int ABOUT = 14;
    /** So far over the water a ring lies: a shader pack moves that up and down a little. */
    private static final double OVER = 0.035;

    /** Where somebody last set a foot down, and which. */
    private record Step(Vec3 at, boolean left) {}

    private static final Map<Entity, Step> STEPS = new WeakHashMap<>();

    private Ripples() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        for (Entity one : level.entitiesForRendering()) {
            if (!(one instanceof LivingEntity) || one.isSpectator() || one.distanceToSqr(eye) > SEEN * SEEN || !Shallows.under(one)) continue;
            Step last = STEPS.get(one);
            if (last != null && last.at.distanceToSqr(one.position()) < STRIDE * STRIDE) continue;
            boolean left = last == null || !last.left;
            STEPS.put(one, new Step(one.position(), left));
            if (last == null) continue;
            Vec3 way = one.position().subtract(last.at);
            double fast = way.horizontalDistance(), side = (left ? 0.14 : -0.14) * one.getBbWidth() / 0.6;
            double x = one.getX() + way.z / fast * side, z = one.getZ() - way.x / fast * side, y = Mth.floor(one.getY()) + 1;
            level.addParticle(Shallows.RING.get(), x, y + OVER, z, 0, 0, 0);
            if (!one.isSprinting() && one.getDeltaMovement().horizontalDistanceSqr() < 0.03) continue;
            for (int i = 0; i < 4; i++) level.addParticle(ParticleTypes.SPLASH, x + (level.random.nextDouble() - 0.5) * 0.3, y + 0.05, z + (level.random.nextDouble() - 0.5) * 0.3, way.x * 0.1, 0.1, way.z * 0.1);
        }
        RandomSource random = level.random;
        if (random.nextInt(18) != 0) return;
        BlockPos at = BlockPos.containing(eye).offset(random.nextIntBetweenInclusive(-ABOUT, ABOUT), 0, random.nextIntBetweenInclusive(-ABOUT, ABOUT));
        for (int down = 0; down < 12; down++, at = at.below()) {
            if (level.getBlockState(at).isAir()) continue;
            if (level.getBlockState(at).is(Shallows.BLOCK.get())) level.addParticle(Shallows.RING.get(), at.getX() + random.nextDouble(), at.getY() + 1 + OVER, at.getZ() + random.nextDouble(), 0, 0, 0);
            return;
        }
    }

    @SubscribeEvent
    static void providers(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(Shallows.RING.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Ring(level, x, y, z, sprites));
    }

    private static final class Ring extends TextureSheetParticle {
        /** Flat on the water, face up. */
        private static final Quaternionf FLAT = new Quaternionf().rotationX(-Mth.HALF_PI);
        private final SpriteSet sprites;

        Ring(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
            super(level, x, y, z);
            this.sprites = sprites;
            lifetime = 22 + random.nextInt(6);
            quadSize = 0.75f;
            hasPhysics = false;
            setSpriteFromAge(sprites);
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (age++ >= lifetime) {
                remove();
                return;
            }
            setSpriteFromAge(sprites);
            alpha = 0.3f * (1 - (float) age / lifetime);
        }

        @Override
        public void render(com.mojang.blaze3d.vertex.VertexConsumer buffer, Camera camera, float partial) {
            renderRotatedQuad(buffer, camera, FLAT, partial);
        }

        @Override
        public ParticleRenderType getRenderType() {
            return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
        }
    }
}
