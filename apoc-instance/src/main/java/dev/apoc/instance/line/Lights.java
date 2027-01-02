package dev.apoc.instance.line;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instance;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * All the lamps of a station of the dream that are off ({@link #LAMPS}), each on the box nearest to it: once that is on
 * they go on one after the other, from it outwards and up, windows as well as lamps. Looked for chunk by chunk as those are
 * there; what has gone on is in the world, so after a restart it goes on where it was.
 */
final class Lights {
    static final TagKey<Block> LAMPS = tag("dream_lamps"), BOXES = tag("power_boxes");

    /** @param far how far it is from its box: with windows high up that is further */
    private record Dark(BlockPos pos, String box, double far) {}

    private final Set<ChunkPos> seen = new HashSet<>();
    private final List<Dark> dark = new ArrayList<>();
    /** Those that go on now, and how many at a time. */
    private final Deque<Dark> going = new ArrayDeque<>();
    private int atOnce = 1;

    private static TagKey<Block> tag(String name) {
        return TagKey.create(Registries.BLOCK, ApocInstance.id(name));
    }

    /**
     * @param on     the boxes that are
     * @param spread how long those of one box take, in ticks
     */
    void tick(ServerLevel level, Instance instance, List<String> boxes, Set<String> on, int spread) {
        if (on.isEmpty()) return;
        if (going.isEmpty()) {
            look(level, instance, boxes);
            List<Dark> next = dark.stream().filter(one -> on.contains(one.box)).sorted(Comparator.comparingDouble(Dark::far)).toList();
            if (next.isEmpty()) return;
            dark.removeAll(new HashSet<>(next));
            going.addAll(next);
            atOnce = Mth.positiveCeilDiv(next.size(), spread);
        }
        for (int i = 0; i < atOnce && !going.isEmpty(); i++) {
            BlockPos pos = going.poll().pos;
            BlockState state = level.getBlockState(pos);
            if (off(state)) level.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), Block.UPDATE_ALL);
        }
    }

    private static boolean off(BlockState state) {
        return state.is(LAMPS) && state.hasProperty(BlockStateProperties.LIT) && !state.getValue(BlockStateProperties.LIT);
    }

    /** Those of the chunks that have come since. */
    private void look(ServerLevel level, Instance instance, List<String> boxes) {
        instance.chunks().filter(pos -> !seen.contains(pos)).forEach(pos -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk == null) return;
            seen.add(pos);
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                LevelChunkSection section = chunk.getSection(i);
                if (section.hasOnlyAir() || !section.maybeHas(Lights::off)) continue;
                BlockPos corner = pos.getBlockAt(0, chunk.getSectionYFromSectionIndex(i) << 4, 0);
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    if (off(section.getBlockState(x, y, z))) add(instance, boxes, corner.offset(x, y, z));
                }
            }
        });
    }

    private void add(Instance instance, List<String> boxes, BlockPos pos) {
        String nearest = null;
        double least = Double.MAX_VALUE;
        for (String box : boxes) {
            BlockPos at = instance.place(box).orElse(null);
            double far = at == null ? Double.MAX_VALUE : Mth.lengthSquared(at.getX() - pos.getX(), at.getZ() - pos.getZ());
            if (far < least) {
                least = far;
                nearest = box;
            }
        }
        if (nearest != null) dark.add(new Dark(pos, nearest, Math.sqrt(least) + Math.abs(instance.place(nearest).orElseThrow().getY() - pos.getY())));
    }
}
