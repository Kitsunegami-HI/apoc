package dev.apoc.raid.collectible;

import dev.apoc.raid.collectible.CollectibleSpec.Behavior;
import java.util.Locale;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Rarity;

/** The dearest of the biological and medical loot ({@link dev.apoc.raid.loot.MedicalLoot}): each stands on a table and does something. */
public final class MedicalCollectibles {
    /** Opens and shuts. */
    public static final Collectibles.Entry PROGENITOR_STRAIN_CASE = Collectibles.add(new CollectibleSpec("progenitor_strain_case", Rarity.EPIC, CollectibleSpec.GPU, true, 0, 12, 5f, 0, 7, strainCase(5f)));
    /** Spins up for a few seconds. */
    public static final Collectibles.Entry ARTIFICIAL_HEART = Collectibles.add(new CollectibleSpec("artificial_heart", Rarity.EPIC, CollectibleSpec.TALL, false, 80, 20, 4f, 0, 5, heart(4f)));
    /** Runs for a few seconds, and reads out what flows through it. */
    public static final Collectibles.Entry ECMO_MACHINE = Collectibles.add(new CollectibleSpec("ecmo_machine", Rarity.EPIC, CollectibleSpec.TALL, false, 100, 20, 10f, 0, 8, ecmo(10f)));

    private MedicalCollectibles() {}

    /** Adds them to {@link Collectibles}: before those are registered. */
    public static void load() {}

    private static Behavior strainCase(float noise) {
        return (level, pos, player, wasActive) -> {
            if (wasActive) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 1.5f);
                return noise;
            }
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.5f, 1.5f);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.2f, 1.7f);
            level.sendParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y, pos.z, 12, 0.25, 0.05, 0.2, 0.01);
            CollectibleSpec.tell(player, Component.translatable("apoc_raid.collectible.strain_case.open"));
            return noise;
        };
    }

    private static Behavior heart(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.CONDUIT_AMBIENT_SHORT, SoundSource.BLOCKS, 0.6f, 1.6f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y + 0.1, pos.z, 4, 0.2, 0.15, 0.2, 0.01);
            CollectibleSpec.tell(player, Component.translatable("apoc_raid.collectible.artificial_heart.reading",
                    2100 + level.random.nextInt(200), 1850 + level.random.nextInt(200)));
            return noise;
        };
    }

    private static Behavior ecmo(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.7f, 1.6f);
            if (level.random.nextInt(6) == 0) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.6f, 0.8f);
                CollectibleSpec.broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.ecmo.no_patient"));
            } else {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 0.4f, 1.6f);
                String flow = String.format(Locale.ROOT, "%.1f", 3.8 + level.random.nextDouble() * 0.8);
                CollectibleSpec.broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.ecmo.reading", flow, 96 + level.random.nextInt(4)));
            }
            return noise;
        };
    }
}
