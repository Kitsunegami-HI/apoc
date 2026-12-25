package dev.apoc.facility.crossing;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.town.TownBlocks;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Level crossings that ring by themselves, now and then, as if a train came; none does. A crossing is all the signals that
 * stand within {@link #APART} blocks of one another, wherever somebody has put them; they ring together. It does nothing but
 * sound and shine: no noise for whoever hunts by ear, no harm, no word.
 */
public final class Crossings {
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocFacility.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    @SuppressWarnings("DataFlowIssue")
    public static final Supplier<BlockEntityType<CrossingSignalBlockEntity>> SIGNAL = BLOCK_ENTITIES.register("level_crossing_signal",
            () -> BlockEntityType.Builder.of(CrossingSignalBlockEntity::new, TownBlocks.LEVEL_CROSSING_SIGNAL.get(), LandBlocks.LEVEL_CROSSING_SIGNAL_SNOW.get()).build(null));

    public static final DeferredHolder<SoundEvent, SoundEvent> BELL = sound("bell"), STROKE = sound("stroke"), RELAY = sound("relay"), RAILS = sound("rails"), GUST = sound("gust");

    /** Signals no further apart than this are of one crossing. */
    public static final int APART = 16;

    private Crossings() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register("crossing." + name, () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("crossing." + name)));
    }

    public static void register(IEventBus modBus) {
        BLOCK_ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }

    /** All signals of the crossing that {@code one} belongs to, as far as they are loaded, always in the same order. */
    public static List<CrossingSignalBlockEntity> of(ServerLevel level, CrossingSignalBlockEntity one) {
        List<CrossingSignalBlockEntity> all = new ArrayList<>(List.of(one));
        for (int i = 0; i < all.size(); i++) for (CrossingSignalBlockEntity other : round(level, all.get(i).getBlockPos(), APART)) if (!all.contains(other)) all.add(other);
        all.sort(Comparator.comparingLong(s -> s.getBlockPos().asLong()));
        return all;
    }

    /** The signals within {@code reach} of there, the nearest first. */
    public static List<CrossingSignalBlockEntity> round(ServerLevel level, BlockPos at, int reach) {
        List<CrossingSignalBlockEntity> all = new ArrayList<>();
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
            if (chunk != null) for (BlockEntity entity : chunk.getBlockEntities().values()) if (entity instanceof CrossingSignalBlockEntity signal && !signal.isRemoved() && signal.getBlockPos().closerThan(at, reach)) all.add(signal);
        }
        all.sort(Comparator.comparingDouble(s -> s.getBlockPos().distSqr(at)));
        return all;
    }

    /** They all ring, from now on, and then not again by themselves for ten to twenty minutes (config). */
    public static void ring(ServerLevel level, List<CrossingSignalBlockEntity> signals, Ringing ringing) {
        int least = FacilityConfig.crossingLeastRest(), most = Math.max(least, FacilityConfig.crossingMostRest());
        long rests = ringing.start() + ringing.length() + 1200L * least + Mth.nextInt(level.random, 0, 1200 * (most - least));
        for (int i = 0; i < signals.size(); i++) signals.get(i).ring(ringing, i, rests);
    }
}
