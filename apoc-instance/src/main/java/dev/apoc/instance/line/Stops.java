package dev.apoc.instance.line;

import dev.apoc.instance.ApocInstance;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** The stops of the last tram that are drawn ({@code data/apoc_instance/structure/stop}, by {@code tools/structures/build_stops.py}): in them the tram goes east, the platform on its right. */
public final class Stops {
    /** By shallow water under a cherry tree, over the sea, between the backs of houses. */
    public static final List<String> NAMES = List.of("mirror", "fishing", "backstreet");

    private Stops() {}

    /** Puts up the one called {@code name} along {@code way}, the middle of its platform over {@code ground}. Where the track lies; empty if there is none of that name. */
    public static Optional<BlockPos> build(ServerLevel level, BlockPos ground, Direction way, String name) {
        StructureTemplate drawn = level.getStructureManager().get(ApocInstance.id("stop/" + name)).orElse(null);
        if (drawn == null) return Optional.empty();
        StructurePlaceSettings settings = new StructurePlaceSettings().setKnownShape(true).setRotation(switch (way) {
            case SOUTH -> Rotation.CLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_180;
            case NORTH -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        });
        StructureTemplate.StructureBlockInfo clock = drawn.filterBlocks(BlockPos.ZERO, settings, TramStops.BLOCK.get()).getFirst();
        // Its track lies in the block over the ground.
        BlockPos track = ground.above().relative(way.getClockWise(), -3);
        BlockPos at = track.below(TramStops.Clock.under(clock.nbt())).subtract(clock.pos());
        drawn.placeInWorld(level, at, at, settings, level.getRandom(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        return Optional.of(track);
    }
}
