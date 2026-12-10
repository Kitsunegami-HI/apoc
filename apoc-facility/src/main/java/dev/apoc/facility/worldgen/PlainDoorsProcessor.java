package dev.apoc.facility.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.EmergencyExitButtonBlock;
import dev.apoc.facility.security.SecurityDoorBlock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * Makes the key rooms of some buildings rooms like any other, as they are generated: each door that wants a key is a
 * plain {@code door} there, with no lock, and the exit buttons beside it are gone. Put before {@link RuinProcessor},
 * which takes the room for part of the ruin then.
 *
 * <p>{@code {"processor_type": "apoc_facility:plain_doors", "chance": 0.35, "door": "minecraft:spruce_door"}}
 */
public final class PlainDoorsProcessor extends StructureProcessor {
    private static final Codec<DoorBlock> DOOR = BuiltInRegistries.BLOCK.byNameCodec().comapFlatMap(
            block -> block instanceof DoorBlock door ? DataResult.success(door) : DataResult.error(() -> "Not a door: " + block), door -> door);
    public static final MapCodec<PlainDoorsProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.doubleRange(0, 1).fieldOf("chance").forGetter(p -> p.chance),
            DOOR.fieldOf("door").forGetter(p -> p.door)
    ).apply(i, PlainDoorsProcessor::new));

    /** So that which buildings these are has nothing to do with how the ruin of one fares. */
    private static final long SALT = 0x5EC2E7D002L;
    /** An exit button is this near its door. */
    private static final int BESIDE = 3;

    private final double chance;
    private final DoorBlock door;

    public PlainDoorsProcessor(double chance, DoorBlock door) {
        this.chance = chance;
        this.door = door;
    }

    /** Whether the building put down at {@code offset} is one of those. */
    public boolean takes(BlockPos offset) {
        return RandomSource.create(Mth.getSeed(offset) ^ SALT).nextDouble() < chance;
    }

    @Override
    public List<StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos offset, BlockPos pos, List<StructureBlockInfo> template,
                                                       List<StructureBlockInfo> placed, StructurePlaceSettings settings) {
        // The building is placed a chunk at a time, and all of it comes by here each time: it must fare the same.
        if (!takes(offset)) return placed;
        Set<BlockPos> doors = new HashSet<>();
        for (StructureBlockInfo info : placed) {
            if (!wantsKey(info)) continue;
            doors.add(info.pos());
            doors.add(info.pos().above());
        }
        List<StructureBlockInfo> out = new ArrayList<>(placed.size());
        for (StructureBlockInfo info : placed) {
            BlockState state = info.state();
            if (state.getBlock() instanceof SecurityDoorBlock && doors.contains(info.pos())) {
                out.add(new StructureBlockInfo(info.pos(), door.withPropertiesOf(state), null));
            } else if (state.getBlock() instanceof EmergencyExitButtonBlock && doors.stream().anyMatch(d -> d.closerThan(info.pos(), BESIDE))) {
                out.add(new StructureBlockInfo(info.pos(), Blocks.AIR.defaultBlockState(), null));
            } else {
                out.add(info);
            }
        }
        return out;
    }

    /** Whether it is a security door's half that has a lock a key opens: the lower one. */
    private static boolean wantsKey(StructureBlockInfo info) {
        return info.state().getBlock() instanceof SecurityDoorBlock && info.nbt() != null
                && AccessLock.CODEC.parse(NbtOps.INSTANCE, info.nbt().getCompound("lock")).result().filter(lock -> !lock.keyRooms().isEmpty()).isPresent();
    }

    @Override
    protected StructureProcessorType<?> getType() {
        return FacilityProcessors.PLAIN_DOORS.get();
    }
}
