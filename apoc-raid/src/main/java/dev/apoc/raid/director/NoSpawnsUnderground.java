package dev.apoc.raid.director;

import dev.apoc.raid.ApocRaid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Buildings with nobody underground but whom their own spawn markers bring (a boss in his bunker), those in
 * {@code #apoc_raid:no_spawns_underground}: from the ground floor down the director places nothing
 * ({@link SpawnZones#forbid}), nor does the world spawn monsters there. On top of such a building and round it they come as
 * anywhere, and may walk in.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class NoSpawnsUnderground {
    public static final TagKey<Structure> BUILDINGS = TagKey.create(Registries.STRUCTURE, ApocRaid.id("no_spawns_underground"));

    private NoSpawnsUnderground() {}

    /** Whether {@code pos} is in such a building, no higher than its ground floor. */
    static boolean covers(ServerLevel level, BlockPos pos) {
        StructureStart building = level.structureManager().getStructureWithPieceAt(pos, BUILDINGS);
        return building.isValid() && pos.getY() <= groundFloor(building);
    }

    /** The layer of a building that is level with the ground, as apoc-facility puts it there: its first piece says which. */
    private static int groundFloor(StructureStart building) {
        StructurePiece first = building.getPieces().getFirst();
        return first.getBoundingBox().minY() + (first instanceof PoolElementStructurePiece p ? p.getGroundLevelDelta() - 1 : 0);
    }

    @SubscribeEvent
    static void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() == MobCategory.MONSTER && event.getLevel() instanceof ServerLevel level && covers(level, event.getPos())) event.setCanceled(true);
    }
}
