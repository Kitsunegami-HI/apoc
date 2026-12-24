package dev.apoc.facility.broadcast;

import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.town.TownBlocks;
import it.unimi.dsi.fastutil.HashCommon;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/** The loudspeakers there are, and how one is heard from where one stands. */
public final class Speakers {
    /** How far the horns on a pole are heard, in blocks, and how much sooner the small ones on a wall fade. */
    public static final int REACH = 160, SMALLER = 4;
    /** How many are heard at once: the rest is lost in them. */
    public static final int MOST = 5;
    /** The last of a town speaks so many ticks after the first: the most by how far it is from the middle, the rest its own. */
    private static final int BY_DISTANCE = 12, ITS_OWN = 6;
    /** Up to here it is heard as it is, and from there on only its echo. */
    private static final double PLAIN = 12, ECHO = 76;

    /** @param small one that hangs on a wall */
    public record Speaker(BlockPos at, boolean small) {
        /** Where the sound comes from. */
        public Vec3 mouth() {
            return Vec3.atCenterOf(small ? at : at.above());
        }

        /** How far off it seems to one at {@code ear}. */
        double seems(Vec3 ear) {
            return ear.distanceTo(mouth()) * (small ? SMALLER : 1);
        }
    }

    private Speakers() {}

    /** Whether something comes out of the block: horns whose pole stands, or a small one that is not broken. */
    public static boolean speaks(Level level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        return horns(state) ? !level.getBlockState(at.below()).isAir() : small(state);
    }

    /** The lower half of the horns on a pole. */
    private static boolean horns(BlockState state) {
        return state.is(TownBlocks.VILLAGE_SPEAKER.get()) && state.getValue(TownBlocks.VILLAGE_SPEAKER.get().part()) == 0;
    }

    private static boolean small(BlockState state) {
        return state.is(MilitaryBlocks.BROADCAST_SPEAKER.get()) && state.getValue(PowerState.STATE) != PowerState.BROKEN;
    }

    /**
     * Those of the town round {@code centre} that are heard at {@code ear}, the loudest first. It looks through the chunks
     * that are loaded, but only into those pieces of them that have such a block.
     */
    public static List<Speaker> round(Level level, Vec3 ear, ChunkPos centre, int radius) {
        List<Speaker> found = new ArrayList<>();
        BlockPos middle = centre.getMiddleBlockPosition(0);
        for (int cx = SectionPos.blockToSectionCoord(ear.x - REACH); cx <= SectionPos.blockToSectionCoord(ear.x + REACH); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(ear.z - REACH); cz <= SectionPos.blockToSectionCoord(ear.z + REACH); cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int i = 0; i < chunk.getSectionsCount(); i++) {
                    LevelChunkSection section = chunk.getSection(i);
                    if (section.hasOnlyAir() || !section.maybeHas(state -> horns(state) || small(state))) continue;
                    int y = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                    for (int n = 0; n < 4096; n++) {
                        BlockState state = section.getBlockState(n & 15, n >> 8, n >> 4 & 15);
                        if (!horns(state) && !small(state)) continue;
                        Speaker one = new Speaker(chunk.getPos().getBlockAt(n & 15, y + (n >> 8), n >> 4 & 15), small(state));
                        if (one.seems(ear) < REACH && Math.hypot(one.at.getX() - middle.getX(), one.at.getZ() - middle.getZ()) <= radius + 16 && speaks(level, one.at)) found.add(one);
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(s -> s.seems(ear)));
        return found;
    }

    /** How many ticks after the first the one at {@code at} speaks: up to nine tenths of a second. The same for everybody. */
    public static int late(BlockPos at, ChunkPos centre, int radius) {
        BlockPos middle = centre.getMiddleBlockPosition(0);
        double out = Math.min(1, Math.hypot(at.getX() - middle.getX(), at.getZ() - middle.getZ()) / Math.max(1, radius));
        return (int) Math.round(out * BY_DISTANCE) + (int) Math.floorMod(HashCommon.murmurHash3(at.asLong()), (long) ITS_OWN + 1);
    }

    /** How loud one is that seems so far off, 0 to 1. */
    public static float loud(double off) {
        double left = Mth.clamp(1 - off / REACH, 0, 1);
        return (float) (Math.pow(left, 0.8) / (1 + Math.max(0, off - 8) / 60));
    }

    /** How much of that is heard as it is, 0 to 1; the rest is dull, and echo. */
    public static float plain(double off) {
        double t = Mth.clamp((off - PLAIN) / (ECHO - PLAIN), 0, 1);
        return (float) (1 - t * t * (3 - 2 * t));
    }
}
