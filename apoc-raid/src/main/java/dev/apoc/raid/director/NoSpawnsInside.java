package dev.apoc.raid.director;

import dev.apoc.raid.ApocRaid;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Buildings with nobody in any of their rooms but whom their own spawn markers bring (the icebreaker's four sleepers are four), those in
 * {@code #apoc_raid:no_spawns_inside}: wherever there is something overhead, or right beside such a place (a gangway along
 * an open hatch), the director places nothing ({@link SpawnZones#forbid}), nor does the world spawn monsters there. On the
 * open decks and roofs of such a building and round it they come as anywhere, and may walk in.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class NoSpawnsInside {
    public static final TagKey<Structure> BUILDINGS = TagKey.create(Registries.STRUCTURE, ApocRaid.id("no_spawns_inside"));
    /** Something so far over one's feet is a roof: what is lower one stands in, or on. */
    private static final int HEADROOM = 2;

    private NoSpawnsInside() {}

    /** Whether who stands at {@code pos} is in a room of such a building, or at the edge of one. */
    static boolean covers(ServerLevel level, BlockPos pos) {
        if (!roofed(level, pos) && Direction.Plane.HORIZONTAL.stream().noneMatch(side -> roofed(level, pos.relative(side)))) return false;
        return level.structureManager().getStructureWithPieceAt(pos, BUILDINGS).isValid();
    }

    private static boolean roofed(ServerLevel level, BlockPos pos) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY() + HEADROOM;
    }

    @SubscribeEvent
    static void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
        if (event.getMobCategory() == MobCategory.MONSTER && event.getLevel() instanceof ServerLevel level && covers(level, event.getPos())) event.setCanceled(true);
    }
}
