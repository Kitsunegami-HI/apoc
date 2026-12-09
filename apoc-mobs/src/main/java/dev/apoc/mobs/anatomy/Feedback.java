package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.MobsSounds;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What a hit on the core or a limb sounds and looks like (design doc, mobs: no health bar; the core's glow, the sound of
 * the hit and crystal splinters at the cut tell the player how it is going). The glow is the renderer's, from the synced
 * share of the core left; this is the sound and the splinters, for every entity with an anatomy.
 */
final class Feedback {
    private static final ItemParticleOption SPLINTER = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.AMETHYST_SHARD));

    private Feedback() {}

    /** A core hit rings, higher the less is left; a shattering one breaks with a burst of splinters. */
    static void core(LivingEntity target, Anatomy anatomy, boolean shattered) {
        if (!(target.level() instanceof ServerLevel level)) return;
        Vec3 at = HitLocator.coreCentre(target, anatomy.core());
        if (shattered) {
            level.playSound(null, at.x, at.y, at.z, MobsSounds.CORE_SHATTER.get(), SoundSource.HOSTILE, 1.2F, 0.8F);
            level.sendParticles(SPLINTER, at.x, at.y, at.z, 16, 0.1, 0.1, 0.1, 0.15);
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 6, 0.05, 0.05, 0.05, 0.08);
        } else {
            float left = Anatomies.state(target).core(anatomy) / anatomy.core().health();
            level.playSound(null, at.x, at.y, at.z, MobsSounds.CORE_HIT.get(), SoundSource.HOSTILE, 1.0F, 0.8F + 0.8F * (1 - left));
            level.sendParticles(SPLINTER, at.x, at.y, at.z, 4, 0.05, 0.05, 0.05, 0.08);
        }
    }

    /** A limb cut off: a snap, and splinters where it was. */
    static void severed(LivingEntity target, Limb limb) {
        if (!(target.level() instanceof ServerLevel level)) return;
        AABB box = target.getBoundingBox();
        double side = (limb == Limb.RIGHT_ARM || limb == Limb.RIGHT_LEG ? 1 : -1) * box.getXsize() * (limb.isArm() ? 0.5 : 0.2);
        double up = box.getYsize() * (limb.isArm() ? 0.6 : 0.2);
        Vec3 at = target.position().add(HitLocator.alongBody(target.yBodyRot, new Vec3(side, up, 0)));
        level.playSound(null, at.x, at.y, at.z, MobsSounds.SEVER.get(), SoundSource.HOSTILE, 1.0F, 0.9F);
        level.sendParticles(SPLINTER, at.x, at.y, at.z, 10, 0.1, 0.15, 0.1, 0.1);
    }
}
