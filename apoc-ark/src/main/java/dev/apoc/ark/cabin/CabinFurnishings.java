package dev.apoc.ark.cabin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The starter kit is given only once. Existing rooms are never cleared or refilled on growth or login. */
final class CabinFurnishings {
    private CabinFurnishings() {}

    static void welcome(ServerLevel level, BlockPos centre) {
        CabinLayout.welcome(level, centre);
    }
}
