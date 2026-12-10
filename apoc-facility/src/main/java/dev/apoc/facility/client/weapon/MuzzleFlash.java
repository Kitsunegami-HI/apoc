package dev.apoc.facility.client.weapon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;

/** The fire at a machine gun's muzzle. */
final class MuzzleFlash extends TextureSheetParticle {
    MuzzleFlash(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z);
        pickSprite(sprites);
        lifetime = 2;
        quadSize = 0.22F + random.nextFloat() * 0.1F;
        roll = oRoll = random.nextFloat() * 6.28F;
        setColor(1, 0.8F, 0.4F);
        setAlpha(0.9F);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
