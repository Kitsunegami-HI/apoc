package dev.apoc.facility.client.spring;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.client.SoftSheet;
import dev.apoc.facility.spring.Springs;
import dev.apoc.fx.client.ShaderPacks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A puff of steam off hot water: it comes up out of nothing, swells as it rises, leans with the air and is gone. */
final class Steam extends TextureSheetParticle {
    /** How thick it is at most, and over which part of its life it gets there. */
    private static final float THICK = 0.36f, COMES = 0.25f;
    /** So much of its size it lies over where it came from: only the thin rim of it dips into the water, which would cut off more of it in a straight line. */
    private static final float OVER = 0.7f;
    private final float small, large, turns;

    private Steam(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        pickSprite(sprites);
        // Under a shader pack white steam in the sun is so bright that the thinnest of it still hides what is behind, and each puff has an edge where the pack leaves off drawing it. Grey, a little cold, it is soft.
        if (ShaderPacks.inUse()) setColor(0.42f, 0.44f, 0.47f);
        lifetime = 70 + random.nextInt(70);
        small = 0.35f + 0.2f * random.nextFloat();
        large = 1.2f + 0.9f * random.nextFloat();
        turns = (random.nextFloat() - 0.5f) * 0.02f;
        oRoll = roll = random.nextFloat() * Mth.TWO_PI;
        hasPhysics = false;
        xd = (random.nextDouble() - 0.5) * 0.008;
        zd = (random.nextDouble() - 0.5) * 0.008;
        yd = 0.004 + 0.012 * random.nextDouble();
        alpha = 0;
        quadSize = small;
        setPos(x, y + OVER * small, z);
        yo = this.y;
    }

    @Override
    public void tick() {
        super.tick();
        float t = (float) age / lifetime;
        // All of it over a pool leans one way, and that goes round slowly.
        double air = level.getGameTime() * 0.004;
        xd += Math.cos(air) * 0.00012;
        zd += Math.sin(air) * 0.00012;
        oRoll = roll;
        roll += turns;
        float was = quadSize;
        quadSize = Mth.lerp(Mth.sqrt(t), small, large);
        move(0, OVER * (quadSize - was), 0);
        alpha = THICK * (t < COMES ? t / COMES : 1 - (t - COMES) / (1 - COMES));
    }

    @Override
    protected void renderRotatedQuad(VertexConsumer buffer, Quaternionf turned, float x, float y, float z, float partial) {
        Vector3f corner = new Vector3f();
        float size = getQuadSize(partial);
        int light = getLightColor(partial);
        for (int i = 0; i < 4; i++) {
            float right = i < 2 ? 1 : -1, up = i == 1 || i == 2 ? 1 : -1;
            corner.set(right, up, 0).rotate(turned).mul(size);
            buffer.addVertex(x + corner.x, y + corner.y, z + corner.z).setUv(right > 0 ? getU1() : getU0(), up > 0 ? getV0() : getV1()).setColor(rCol, gCol, bCol, alpha).setLight(light).setNormal(0, 1, 0);
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return SoftSheet.SOFT;
    }

    @EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
    static final class Register {
        private Register() {}

        @SubscribeEvent
        static void particles(RegisterParticleProvidersEvent event) {
            event.registerSpriteSet(Springs.STEAM.get(), sprites -> (type, level, x, y, z, dx, dy, dz) -> new Steam(level, x, y, z, sprites));
        }
    }
}
