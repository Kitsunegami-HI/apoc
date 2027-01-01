package dev.apoc.mobs.anatomy;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.TendrilPose;
import dev.apoc.mobs.entity.WreckMimic;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

/**
 * What a hit on the core or a limb sounds and looks like (design doc, mobs: no health bar; the core's glow, the sound of
 * the hit and crystal splinters at the cut tell the player how it is going). The glow is the renderer's, from the synced
 * share of the core left; this is the sound, the splinters and the ash, for every entity with an anatomy, and the parts
 * that fall off this mod's own ({@link FallenPart}). There is no blood and no flesh: they are ash and crystal inside.
 *
 * <p>What came off a body is shown as the tick ends, when all of a shot has landed: a leg that the first pellet took off
 * and the last one burst has burst.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Feedback {
    private static final ItemParticleOption SPLINTER = new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.AMETHYST_SHARD));
    private static final BlockParticleOption CLINKER = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.LIGHT_GRAY_CONCRETE_POWDER.defaultBlockState());
    private static final DustParticleOptions ASH = new DustParticleOptions(new Vector3f(0.62F, 0.61F, 0.59F), 2.2F);

    /** Those who lost something this tick, and their limbs before it ({@link AnatomyState#limbBits()}). */
    private static final Map<LivingEntity, Integer> LOST = new LinkedHashMap<>();

    private Feedback() {}

    public static void clump(ServerLevel level, Vec3 at) {
        sound(level, at, MobsSounds.SPLASH.get(), 1.5F, 0.65F);
        cloud(level, at, 0.5, 0.3, 1);
    }

    public static void plate(ServerLevel level, Vec3 at) {
        sound(level, at, MobsSounds.BULWARK_PLATE.get(), 1.5F, 1);
        send(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at, 12, 0.3, 0.4, 0.14);
    }

    public static void knee(ServerLevel level, Vec3 at, boolean broken) {
        if (broken) sound(level, at, MobsSounds.BULWARK_KNEE.get(), 2, 1);
        send(level, SPLINTER, at, broken ? 24 : 6, 0.12, 0.12, 0.12);
    }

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

    /** What is before a core is struck, and rings or breaks. */
    static void cover(LivingEntity target, Anatomy anatomy, boolean broken) {
        if (!(target.level() instanceof ServerLevel level)) return;
        Vec3 at = HitLocator.coreCentre(target, anatomy.core()).add(HitLocator.alongBody(target.yBodyRot, new Vec3(0, 0, 0.2)));
        sound(level, at, broken ? MobsSounds.GLASS_BREAK.get() : MobsSounds.GLASS_HIT.get(), 1.4F, broken ? 0.7F : 1.1F);
        send(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GLASS.defaultBlockState()), at, broken ? 24 : 5, 0.12, 0.12, 0.1);
    }

    /** {@code target}'s limbs are no longer as {@code before}. */
    public static void lost(LivingEntity target, int before) {
        LOST.putIfAbsent(target, before);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (LOST.isEmpty()) return;
        Map<LivingEntity, Integer> now = new LinkedHashMap<>(LOST);
        LOST.clear();
        now.forEach(Feedback::show);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        LOST.clear();
    }

    private static void show(LivingEntity target, int before) {
        if (target instanceof WreckMimic car && car.level() instanceof ServerLevel server) {
            int lost = car.lost() & ~before;
            for (int i = 0; i < TendrilPose.COUNT; i++) {
                if ((lost & (1 << i)) == 0) continue;
                Vec3 at = car.tendrilCentre(i);
                if (car.shattered(i)) {
                    sound(server, at, MobsSounds.BURST.get(), 1, 1);
                    cloud(server, at, 0.3, 0.3, 1);
                } else {
                    sound(server, at, MobsSounds.SEVER.get(), 1, 0.9F);
                    send(server, SPLINTER, at, 10, 0.1, 0.15, 0.1);
                    FallenPart.drop(server, car, i < TendrilPose.SUPPORTS ? Limb.RIGHT_LEG : Limb.RIGHT_ARM, at, false);
                }
            }
            return;
        }
        Anatomy anatomy = Anatomies.of(target.getType());
        if (anatomy == null || !(target.level() instanceof ServerLevel level)) return;
        AnatomyState state = Anatomies.state(target);
        boolean burst = state.burst();
        if (burst) {
            // All of it goes up at once; what was still on it is flung off.
            Vec3 middle = target.getBoundingBox().getCenter();
            sound(level, middle, MobsSounds.BURST.get(), 1.6F, 0.75F);
            cloud(level, middle, target.getBbWidth() * 0.45, target.getBbHeight() * 0.28, 4);
        }
        for (Limb limb : Limb.ALL) {
            Limb.State now = state.limb(limb);
            if (AnatomyState.limbFromBits(before, limb).gone() || !now.gone() && !burst) continue;
            Vec3 at = HitLocator.centre(target, anatomy, limb);
            if (now == Limb.State.BURST) {
                if (!burst) sound(level, at, MobsSounds.BURST.get(), 1.0F, 1.0F);
                cloud(level, at, 0.12, limb == Limb.HEAD ? 0.12 : 0.2, 1);
                continue;
            }
            if (!burst) {
                sound(level, at, MobsSounds.SEVER.get(), 1.0F, 0.9F);
                level.sendParticles(SPLINTER, at.x, at.y, at.z, 10, 0.1, 0.15, 0.1, 0.1);
            }
            if (target instanceof Infected infected) FallenPart.drop(level, infected, limb, at, burst);
        }
    }

    /** A puff of ash that hangs, clinkers and splinters that fall: {@code size} times as much as one limb gives. */
    private static void cloud(ServerLevel level, Vec3 at, double wide, double high, int size) {
        send(level, ASH, at, 14 * size, wide, high, 0.02);
        send(level, ParticleTypes.WHITE_ASH, at, 20 * size, wide * 1.5, high, 0.02);
        send(level, ParticleTypes.POOF, at, 3 * size, wide, high, 0.03);
        send(level, CLINKER, at, 12 * size, wide, high, 0.15);
        send(level, SPLINTER, at, 9 * size, wide, high, 0.18);
    }

    private static void send(ServerLevel level, ParticleOptions what, Vec3 at, int count, double wide, double high, double speed) {
        level.sendParticles(what, at.x, at.y, at.z, count, wide, high, wide, speed);
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
    }
}
