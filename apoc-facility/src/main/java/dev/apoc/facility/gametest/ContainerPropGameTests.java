package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.ContainerShellBlockEntity;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The containers other mods search (apoc-raid, by facility's {@code apoc_raid/searchable_block} data): each has a block
 * entity that keeps what is put on it (raid's loot marks, a data component) in the world, in structure templates turned
 * and mirrored, and on the client (for a creative pick-block); and the pairs that data makes one container (a tall
 * locker's top on its bottom, a long case's right half to the left of its left half) stand so in every structure.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class ContainerPropGameTests {
    private static final String EMPTY = "gametest/empty";

    private ContainerPropGameTests() {}

    private static List<Block> containers() {
        return List.<Supplier<? extends Block>>of(MilitaryBlocks.EQUIPMENT_CRATE, MilitaryBlocks.AMMO_CRATE, MilitaryBlocks.WEAPON_CASE_LEFT,
                MilitaryBlocks.WEAPON_CASE_RIGHT, MilitaryBlocks.TRANSIT_CASE, MilitaryBlocks.TALL_LOCKER_BOTTOM, MilitaryBlocks.TALL_LOCKER_TOP,
                MilitaryBlocks.RATION_BOX, MilitaryBlocks.FIRST_AID_KIT, MilitaryBlocks.STEEL_FOOTLOCKER, MilitaryBlocks.AMMO_SHELF,
                MilitaryBlocks.MEDICINE_CABINET, MilitaryBlocks.STEEL_WARDROBE, MilitaryBlocks.INDUSTRIAL_SHELF,
                MedicalBlocks.PHARMACY_GLASS_CABINET, MedicalBlocks.MEDICAL_REFRIGERATOR, MedicalBlocks.CRASH_CART,
                MedicalBlocks.MEDICAL_FILE_CABINET, CommercialBlocks.SUPERMARKET_SHELF, CommercialBlocks.HARDWARE_SHELF,
                CommercialBlocks.ELECTRONICS_SHELF, CommercialBlocks.DISPLAY_COOLER, CommercialBlocks.VENDING_MACHINE,
                CommercialBlocks.CHEST_FREEZER, CommercialBlocks.CASH_REGISTER_COUNTER, CommercialBlocks.COMMERCIAL_SAFE,
                CommercialBlocks.PALLET_CARGO).stream().map(Supplier::get).map(b -> (Block) b).toList();
    }

    /** Every container, its parts and the shelf have a shell block entity, which keeps what is put on it through saving and to the client. */
    @GameTest(template = EMPTY)
    public static void containersKeepWhatIsPutOnThem(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = new BlockPos(1, 1, 1);
        DataComponentMap kept = DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal("marked")).build();
        for (Block block : containers()) {
            BlockState state = block.defaultBlockState();
            if (block instanceof IndustrialShelfBlock) state = state.setValue(IndustrialShelfBlock.CONDITION, IndustrialShelfBlock.Condition.STOCKED);
            h.setBlock(at, state);
            BlockEntity entity = level.getBlockEntity(h.absolutePos(at));
            h.assertTrue(entity instanceof ContainerShellBlockEntity, block + " has no shell but " + entity);
            entity.setComponents(kept);
            CompoundTag saved = entity.saveWithFullMetadata(level.registryAccess());
            BlockEntity loaded = BlockEntity.loadStatic(h.absolutePos(at), state, saved, level.registryAccess());
            h.assertTrue(loaded != null && kept.equals(loaded.components()), block + " loaded keeps " + (loaded == null ? null : loaded.components()));
            ContainerShellBlockEntity client = new ContainerShellBlockEntity(entity.getBlockPos(), state);
            client.handleUpdateTag(entity.getUpdateTag(level.registryAccess()), level.registryAccess());
            h.assertTrue(kept.equals(client.components()), block + "'s client gets " + client.components());
        }
        h.succeed();
    }

    /** In a structure template turned and mirrored every way, a container keeps what was put on it. */
    @GameTest(template = EMPTY)
    public static void containersKeepItInStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, MilitaryBlocks.TALL_LOCKER_BOTTOM.get());
        DataComponentMap kept = DataComponentMap.builder().set(DataComponents.CUSTOM_NAME, Component.literal("marked")).build();
        level.getBlockEntity(h.absolutePos(at)).setComponents(kept);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, h.absolutePos(at), new Vec3i(1, 1, 1), false, null);
        BlockPos to = h.absolutePos(new BlockPos(1, 2, 1));
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                level.removeBlock(to, false);
                template.placeInWorld(level, to, to, new StructurePlaceSettings().setMirror(mirror).setRotation(rotation), RandomSource.create(0), Block.UPDATE_CLIENTS);
                BlockEntity entity = level.getBlockEntity(to);
                h.assertTrue(entity instanceof ContainerShellBlockEntity && kept.equals(entity.components()),
                        "after " + mirror + ", " + rotation + " it keeps " + (entity == null ? null : entity.components()));
            }
        }
        h.succeed();
    }

    /** Where a part's main block is, by the data's word (raid's {@code SearchableBlock.Side}); null for a word it does not know. */
    static BlockPos main(BlockPos part, Direction facing, String side) {
        return switch (side) {
            case "up" -> part.above();
            case "down" -> part.below();
            case "front" -> part.relative(facing);
            case "back" -> part.relative(facing.getOpposite());
            case "left" -> part.relative(facing.getClockWise());
            case "right" -> part.relative(facing.getCounterClockWise());
            default -> null;
        };
    }

    /** Whether {@code state} is what the data names: a block, or one in the states written behind it ({@code id[half=lower]}). */
    private static boolean fits(String name, BlockState state) {
        int at = name.indexOf('[');
        if (!state.is(block(name))) return false;
        if (at < 0) return true;
        for (String pair : name.substring(at + 1, name.length() - 1).split(",")) {
            String[] sides = pair.split("=");
            Property<?> property = state.getBlock().getStateDefinition().getProperty(sides[0]);
            if (property == null || !value(state, property).equals(sides[1])) return false;
        }
        return true;
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }

    /** The block the data names, without the states it is named in. */
    private static Block block(String name) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(name.split("\\[")[0]));
    }

    /**
     * Every part facility's searchable-block data names stands, in every structure facility has, where the data says its
     * main block is ({@code side}, as written): the block its {@code main} names, which is one of the blocks of the same
     * file, facing the same way.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void pairsStandAsTheDataSays(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        int parts = 0, found = 0;
        Map<ResourceLocation, Resource> files = level.getServer().getResourceManager().listResources("apoc_raid/searchable_block",
                id -> id.getNamespace().equals(ApocFacility.MODID) && id.getPath().endsWith(".json"));
        List<StructureTemplate> templates = new ArrayList<>();
        for (ResourceLocation id : level.getServer().getResourceManager().listResources("structure",
                file -> file.getNamespace().equals(ApocFacility.MODID) && file.getPath().endsWith(".nbt") && !file.getPath().contains("gametest")).keySet()) {
            String path = id.getPath().substring("structure/".length(), id.getPath().length() - ".nbt".length());
            templates.add(level.getStructureManager().get(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), path)).orElseThrow());
        }
        h.assertTrue(templates.size() > 10, "only " + templates.size() + " structures");
        for (Resource file : files.values()) {
            JsonObject entry;
            try (Reader reader = file.openAsReader()) {
                entry = JsonParser.parseReader(reader).getAsJsonObject();
            }
            if (!entry.has("parts")) continue;
            List<String> mains = new ArrayList<>();
            for (JsonElement block : entry.getAsJsonArray("blocks")) mains.add(block.getAsString());
            for (JsonElement p : entry.getAsJsonArray("parts")) {
                parts++;
                String part = p.getAsJsonObject().get("block").getAsString(), named = p.getAsJsonObject().get("main").getAsString();
                // One block of several cells: those are where they are by its own doing (KitBlockGameTests).
                if (block(part) instanceof BigContainerBlock) continue;
                String side = p.getAsJsonObject().get("side").getAsString();
                h.assertTrue(mains.contains(named), part + "'s main block " + named + " is none of its file's blocks " + mains);
                for (StructureTemplate template : templates) {
                    Map<BlockPos, BlockState> states = new HashMap<>();
                    for (Block block : new HashSet<>(List.of(block(part), block(named)))) {
                        for (StructureTemplate.StructureBlockInfo info : template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), block)) {
                            states.put(info.pos(), info.state());
                        }
                    }
                    for (Map.Entry<BlockPos, BlockState> e : states.entrySet()) {
                        if (!fits(part, e.getValue())) continue;
                        found++;
                        Direction facing = e.getValue().getValue(BlockStateProperties.HORIZONTAL_FACING);
                        BlockPos main = main(e.getKey(), facing, side);
                        BlockState there = main == null ? null : states.get(main);
                        h.assertTrue(there != null && fits(named, there)
                                && there.getValue(BlockStateProperties.HORIZONTAL_FACING) == facing, part + " at " + e.getKey() + " facing " + facing
                                + " has no main block " + side + " of it, but " + there);
                    }
                }
            }
        }
        h.assertTrue(parts >= 2 && found > 10, parts + " parts in the data, " + found + " in the structures");
        h.succeed();
    }
}
