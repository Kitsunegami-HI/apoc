package dev.apoc.raid.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.SpawnMarkerBlockEntity;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.nest.GlandBlock;
import dev.apoc.raid.nest.Nest;
import dev.apoc.raid.nest.NestKind;
import dev.apoc.raid.nest.NestMarkerBlockEntity;
import dev.apoc.raid.nest.Nesting;
import dev.apoc.raid.nest.Nests;
import java.io.IOException;
import java.io.Reader;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The wild nests ({@code tools/structures/build_wild_nest.py}): what apoc-ark puts down from apoc-raid's data files,
 * which it cannot read here, so those are read as they are.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class WildNestGameTests {
    /** Which of its layers, counted from below, is the ground's own top. */
    private static final Map<String, Integer> GROUND = Map.of("mound", 0, "pit", 10);

    private WildNestGameTests() {}

    /**
     * Each of both kinds, as it is put down: its own blocks alone; one marker, of its own kind of nest, with room for the
     * core there; egg sacs, each behind a membrane that has joined up with what is beside it; monsters; glands alight on
     * what holds them.
     */
    @GameTest(template = "gametest/empty")
    public static void eachIsWhole(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO).offset(6400, 40, 0);
        for (String kind : GROUND.keySet()) {
            JsonObject file = read(h, "apoc_ark/moving_structure/nest_" + kind);
            h.assertTrue(file.has("depth") && file.get("depth").getAsInt() == GROUND.get(kind) + 1, kind + " is " + file.get("depth") + " deep");
            h.assertTrue(NestKind.LOADER.entries().containsKey(ApocRaid.id(kind)), "no kind of nest " + kind);
            h.assertTrue(file.getAsJsonArray("templates").size() == 2, kind + " has " + file.get("templates"));
            // Turned as it comes, too.
            for (var one : file.getAsJsonArray("templates")) for (Rotation turn : Rotation.values()) {
                at = at.offset(0, 0, 64);
                stands(h, level, kind, ResourceLocation.parse(one.getAsString()), at, turn);
            }
        }
        h.succeed();
    }

    private static void stands(GameTestHelper h, ServerLevel level, String kind, ResourceLocation id, BlockPos origin, Rotation turn) {
        StructureTemplate template = level.getStructureManager().get(id).orElseThrow(() -> new GameTestAssertException("no template " + id));
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(turn);
        BoundingBox box = template.getBoundingBox(settings, origin);
        BlockPos at = new BlockPos(box.minX(), box.minY(), box.minZ()), to = new BlockPos(box.maxX(), box.maxY(), box.maxZ());
        for (int x = at.getX() >> 4; x <= to.getX() >> 4; x++) for (int z = at.getZ() >> 4; z <= to.getZ() >> 4; z++) level.getChunk(x, z);
        template.placeInWorld(level, origin, origin, settings, level.getRandom(), Block.UPDATE_CLIENTS);
        Set<BlockPos> nests = new HashSet<>();
        int sacs = 0, monsters = 0, glands = 0;
        for (BlockPos p : BlockPos.betweenClosed(at, to)) {
            BlockState state = level.getBlockState(p);
            BlockEntity its = level.getBlockEntity(p);
            if (its instanceof NestMarkerBlockEntity marker) {
                nests.add(p.immutable());
                h.assertTrue(marker.kind().equals(ApocRaid.id(kind)), id + ": its marker is of " + marker.kind());
            } else if (its instanceof SpawnMarkerBlockEntity) {
                monsters++;
            } else if (its instanceof LootContainerBlockEntity sac) {
                sacs++;
                h.assertTrue(sac.type().equals(ApocRaid.id("egg_sac")), id + ": a " + sac.type());
                Direction front = state.getValue(HorizontalDirectionalBlock.FACING);
                BlockState skin = level.getBlockState(p.relative(front, 2));
                h.assertTrue(level.getBlockState(p.relative(front)).isAir() && skin.is(Nesting.MEMBRANE.get()), id + ": before the sac at " + p.subtract(at).toShortString() + " is " + skin);
                h.assertTrue(skin.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(front.getClockWise()))
                        && skin.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(front.getCounterClockWise())), id + ": a membrane hangs loose: " + skin);
            } else if (state.is(Nesting.GLAND.get())) {
                glands++;
                h.assertTrue(state.getValue(GlandBlock.LIT) && level.getBlockState(p.relative(state.getValue(GlandBlock.FACING).getOpposite())).is(Nesting.FLESH.get()), id + " turned " + turn + ": a gland on nothing, or out");
            } else {
                h.assertTrue(state.isAir() || state.getBlock().builtInRegistryHolder().key().location().getNamespace().equals(ApocRaid.MODID), id + ": " + state);
            }
        }
        h.assertTrue(nests.size() == 1 && sacs >= 2 && monsters >= 1 && glands >= 4, id + " has " + nests.size() + " nests, " + sacs + " sacs, " + monsters + " markers of monsters, " + glands + " glands");
        BlockPos core = nests.iterator().next();
        level.setBlock(core, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        Nest nest = Nests.get(level).come(level, ApocRaid.id(kind), core).orElseThrow(() -> new GameTestAssertException(id + ": its core has no room"));
        Nests.get(level).remove(level, nest);
        for (BlockPos p : BlockPos.betweenClosed(at, to)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static JsonObject read(GameTestHelper h, String path) {
        try (Reader in = h.getLevel().getServer().getResourceManager().openAsReader(ApocRaid.id(path + ".json"))) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new GameTestAssertException("no " + path);
        }
    }
}
