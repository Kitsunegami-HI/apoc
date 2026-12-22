package dev.apoc.raid.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.DoorJams;
import dev.apoc.raid.ApocRaid;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-facility's {@link DoorJams} as raid's GameTests need it, provided when apoc-facility is not there: it knows
 * vanilla's tall doors and what jams each, and holds none of them shut.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocRaid.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInDoors implements DoorJams {
    private static final Map<BlockPos, ResourceLocation> JAMS = new ConcurrentHashMap<>();

    private StandInDoors() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_facility")) ApocServices.provide(DoorJams.KEY, new StandInDoors(), ApocRaid.MODID);
    }

    @Override
    public Optional<BlockPos> door(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock)) return Optional.empty();
        return Optional.of(state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos.immutable());
    }

    @Override
    public Optional<ResourceLocation> by(Level level, BlockPos pos) {
        return door(level, pos).map(JAMS::get);
    }

    @Override
    public boolean jam(ServerLevel level, BlockPos pos, ResourceLocation cause, int ticks) {
        Optional<BlockPos> door = door(level, pos);
        door.ifPresent(d -> JAMS.put(d, cause));
        return door.isPresent();
    }

    @Override
    public boolean free(ServerLevel level, BlockPos pos, ResourceLocation cause) {
        return JAMS.remove(door(level, pos).orElse(pos), cause);
    }
}
