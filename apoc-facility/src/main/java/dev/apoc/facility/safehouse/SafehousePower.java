package dev.apoc.facility.safehouse;

import dev.apoc.facility.FacilityConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Power, wherever a safehouse is on ({@link Safehouses}): the gates shut, the mesh fences are live and the repellers run
 * (design doc, safehouses). A generator that starts or falls tells everything in its reach that is loaded; what was not
 * finds out when it is next touched, or looks.
 */
public final class SafehousePower {
    private SafehousePower() {}

    /** Whether there is power at {@code pos}. Never on the client, which only sees what the blocks show. */
    public static boolean at(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return false;
        var on = Safehouses.of(server).on;
        if (on.isEmpty()) return false;
        for (var i = on.iterator(); i.hasNext();) {
            if (Safehouses.safehouse(BlockPos.of(i.nextLong())).reaches(pos)) return true;
        }
        return false;
    }

    /** The generator at {@code generator} started, or fell, or is gone: everything in its reach hears of it. */
    static void tell(ServerLevel level, BlockPos generator) {
        int radius = FacilityConfig.safehouseRadius();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int cx = SectionPos.blockToSectionCoord(generator.getX() - radius); cx <= SectionPos.blockToSectionCoord(generator.getX() + radius); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(generator.getZ() - radius); cz <= SectionPos.blockToSectionCoord(generator.getZ() + radius); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int s = 0; s < chunk.getSectionsCount(); s++) {
                    LevelChunkSection section = chunk.getSection(s);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof SafehousePowered)) continue;
                    int bottom = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(s));
                    for (int i = 0; i < 4096; i++) {
                        int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                        BlockState state = section.getBlockState(x, y, z);
                        if (!(state.getBlock() instanceof SafehousePowered powered)) continue;
                        at.set(SectionPos.sectionToBlockCoord(cx, x), bottom + y, SectionPos.sectionToBlockCoord(cz, z));
                        powered.power(level, at.immutable(), state, at(level, at));
                    }
                }
            }
        }
    }
}
