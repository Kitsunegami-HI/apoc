package dev.apoc.raid.director;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.raid.ApocRaid;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.LongStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Which blocks players built with, so the director can tell a player's building from a ruin or a cave the world made
 * (decision 17, #31). A player placing a structural block ({@link #isStructural}) sets a bit for it in its chunk. The bit
 * goes once the block is really gone, however it went (broken, blown up, burnt, a zombie breaking a door, sand falling,
 * a piston, {@code /setblock}): any change there that leaves something not structural clears it. An explosion that
 * destroys nothing (a creeper with mobGriefing off, a wind charge) leaves it. Bits live in a chunk attachment
 * ({@code apoc_raid:player_placed}), one bitmap per 16-block section that has any, saved with the chunk.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class PlacedBlocks {
    /** Structural blocks that are not full cubes: doors, trapdoors, panes, fences, walls, slabs, stairs. */
    public static final TagKey<Block> BUILDING_BLOCKS = TagKey.create(Registries.BLOCK, ApocRaid.id("building_blocks"));

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    /** On chunks: the blocks players placed. Saved only when it holds any. */
    public static final Supplier<AttachmentType<Sections>> PLACED = ATTACHMENTS.register("player_placed",
            () -> AttachmentType.builder(Sections::new).serialize(Sections.CODEC, s -> !s.isEmpty()).build());

    private PlacedBlocks() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    /**
     * Whether a block counts towards a building when a player places it: a full cube (stone, planks, glass, dirt) or one in
     * {@link #BUILDING_BLOCKS}. Torches, ladders, rails, carpets and the like do not.
     */
    public static boolean isStructural(BlockState state, BlockGetter level, BlockPos pos) {
        return !state.isAir() && (state.is(BUILDING_BLOCKS) || state.isCollisionShapeFullBlock(level, pos));
    }

    /**
     * Whether a player placed the block at {@code pos}: its bit is set and what stands there now is structural (a bit
     * left behind by a change nobody announced does not count for whatever stands there after). False in chunks that are
     * not loaded.
     */
    public static boolean isPlaced(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        LevelChunk chunk = level.getChunkAt(pos);
        return chunk.hasData(PLACED) && chunk.getData(PLACED).get(pos) && isStructural(chunk.getBlockState(pos), level, pos);
    }

    /** Whether the bit for {@code pos} is set, whatever stands there now (for tests and audits). */
    public static boolean marked(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        LevelChunk chunk = level.getChunkAt(pos);
        return chunk.hasData(PLACED) && chunk.getData(PLACED).get(pos);
    }

    /** Records whether a player placed the block at {@code pos}. Does nothing in chunks that are not loaded. */
    public static void mark(Level level, BlockPos pos, boolean placed) {
        if (!level.isLoaded(pos)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        if (!placed && !chunk.hasData(PLACED)) return;
        if (chunk.getData(PLACED).set(pos, placed)) chunk.setUnsaved(true);
    }

    /** After every other listener, and only if nobody refused the placement. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof Player) || !(event.getLevel() instanceof Level level) || level.isClientSide()) return;
        List<BlockSnapshot> placed = event instanceof BlockEvent.EntityMultiPlaceEvent multi
                ? multi.getReplacedBlockSnapshots() : List.of(event.getBlockSnapshot());
        for (BlockSnapshot snapshot : placed) {
            BlockPos pos = snapshot.getPos();
            mark(level, pos, isStructural(level.getBlockState(pos), level, pos));
        }
    }

    /**
     * A block changed and told its neighbours (every change made with block updates: breaking, explosions, fire, falling
     * blocks, pistons, {@code /setblock}). If what stands there now is not structural, a player's block is gone: its bit
     * goes. Cheap for the many changes in chunks with no bits. Heard even if another listener cancelled the
     * notification, since the block changed all the same.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void onChange(BlockEvent.NeighborNotifyEvent event) {
        if (!(event.getLevel() instanceof Level level) || level.isClientSide()) return;
        BlockPos pos = event.getPos();
        if (!level.isLoaded(pos)) return;
        LevelChunk chunk = level.getChunkAt(pos);
        if (!chunk.hasData(PLACED) || !chunk.getData(PLACED).get(pos)) return;
        if (!isStructural(event.getState(), level, pos)) mark(level, pos, false);
    }

    /** One chunk's bits: for each section (by section y) that has any, 4096 bits as 64 longs. */
    public static final class Sections {
        private record Section(int y, long[] bits) {
            static final Codec<Section> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Codec.INT.fieldOf("y").forGetter(Section::y),
                    Codec.LONG_STREAM.xmap(LongStream::toArray, LongStream::of).fieldOf("bits").forGetter(Section::bits)
            ).apply(i, Section::new));
        }

        public static final Codec<Sections> CODEC = Section.CODEC.listOf().xmap(Sections::of, Sections::list);

        private final Int2ObjectMap<long[]> bySection = new Int2ObjectOpenHashMap<>();

        public Sections() {}

        private static Sections of(List<Section> list) {
            Sections s = new Sections();
            for (Section section : list) if (section.bits().length == 64) s.bySection.put(section.y(), section.bits().clone());
            return s;
        }

        private List<Section> list() {
            List<Section> out = new ArrayList<>();
            for (Int2ObjectMap.Entry<long[]> e : bySection.int2ObjectEntrySet()) out.add(new Section(e.getIntKey(), e.getValue().clone()));
            return out;
        }

        public boolean isEmpty() {
            return bySection.isEmpty();
        }

        public boolean get(BlockPos pos) {
            long[] bits = bySection.get(SectionPos.blockToSectionCoord(pos.getY()));
            if (bits == null) return false;
            int i = index(pos);
            return (bits[i >>> 6] & (1L << (i & 63))) != 0;
        }

        /** Sets or clears the bit; returns whether it changed. A section left with no bits is dropped. */
        public boolean set(BlockPos pos, boolean on) {
            int y = SectionPos.blockToSectionCoord(pos.getY());
            long[] bits = bySection.get(y);
            if (bits == null) {
                if (!on) return false;
                bits = new long[64];
                bySection.put(y, bits);
            }
            int i = index(pos);
            long mask = 1L << (i & 63);
            boolean was = (bits[i >>> 6] & mask) != 0;
            if (was == on) return false;
            bits[i >>> 6] ^= mask;
            if (!on && LongStream.of(bits).allMatch(b -> b == 0)) bySection.remove(y);
            return true;
        }

        private static int index(BlockPos pos) {
            return ((pos.getY() & 15) << 8) | ((pos.getZ() & 15) << 4) | (pos.getX() & 15);
        }
    }
}
