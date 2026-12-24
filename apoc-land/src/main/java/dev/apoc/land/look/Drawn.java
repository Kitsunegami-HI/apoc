package dev.apoc.land.look;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** A small template as it was drawn, turned: its blocks by where they are from the middle of its lowest layer. */
record Drawn(Map<BlockPos, BlockState> blocks, int high) {
    private static final Map<StructureTemplate, Map<Rotation, Drawn>> READ = Collections.synchronizedMap(new WeakHashMap<>());

    /** With nothing in it if there is no such template. */
    static Drawn of(WorldGenLevel level, ResourceLocation id, Rotation turn) {
        return READ.computeIfAbsent(level.getLevel().getStructureManager().getOrCreate(id), Drawn::read).get(turn);
    }

    private static Map<Rotation, Drawn> read(StructureTemplate template) {
        CompoundTag all = template.save(new CompoundTag());
        ListTag palette = all.getList("palette", Tag.TAG_COMPOUND), blocks = all.getList("blocks", Tag.TAG_COMPOUND);
        BlockPos middle = new BlockPos(template.getSize().getX() / 2, 0, template.getSize().getZ() / 2);
        Map<Rotation, Drawn> turned = new EnumMap<>(Rotation.class);
        for (Rotation turn : Rotation.values()) {
            Map<BlockPos, BlockState> its = new LinkedHashMap<>();
            for (int i = 0; i < blocks.size(); i++) {
                CompoundTag one = blocks.getCompound(i);
                BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), palette.getCompound(one.getInt("state")));
                if (state.isAir() || state.is(Blocks.STRUCTURE_VOID)) continue;
                ListTag at = one.getList("pos", Tag.TAG_INT);
                its.put(StructureTemplate.transform(new BlockPos(at.getInt(0), at.getInt(1), at.getInt(2)).subtract(middle), Mirror.NONE, turn, BlockPos.ZERO).immutable(), state.rotate(turn));
            }
            turned.put(turn, new Drawn(its, template.getSize().getY()));
        }
        return turned;
    }
}
