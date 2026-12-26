package dev.apoc.meme.client;

import dev.apoc.meme.ApocMeme;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

@EventBusSubscriber(modid = ApocMeme.MODID, value = Dist.CLIENT)
public final class BathClient {
    private BathClient() {}

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ApocMeme.SEAT.get(), NoopRenderer::new);
        event.registerEntityRenderer(ApocMeme.GUNNER.get(), GunnerRenderer::new);
        event.registerBlockEntityRenderer(ApocMeme.TANK.get(), ctx -> new WaterSurface());
    }

    @SubscribeEvent
    static void colors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> layer == 0
                ? 0xff000000 | stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getColor()
                : -1, ApocMeme.BOTTLE.get(), ApocMeme.CAT_BOTTLE.get(), ApocMeme.COMPANION_BOTTLE.get());
    }

    @SubscribeEvent
    static void bubbles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ApocMeme.BUBBLE.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new Bubble(level, x, y, z, sprites));
    }

    private static final class Bubble extends TextureSheetParticle {
        Bubble(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
            super(level, x, y, z);
            pickSprite(sprites);
            hasPhysics = false;
            lifetime = 14 + random.nextInt(13);
            quadSize = .04f + .08f * random.nextFloat();
            friction = .98f;
            yd = .07 + .05 * random.nextDouble();
            xd = (random.nextDouble() - .5) * .026;
            zd = (random.nextDouble() - .5) * .026;
        }

        @Override public ParticleRenderType getRenderType() { return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT; }

        @Override public void tick() {
            super.tick();
            alpha = Math.min(1f, (lifetime - age) / 6f);
        }
    }
}
