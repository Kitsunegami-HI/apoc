package dev.apoc.land.gametest;

import dev.apoc.land.ApocLand;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.Plan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.Vec3;

/**
 * A few plain places for the tests, made here and not in files, so that they need nobody's scene: of each sort of ground one.
 * Their structures are in the tests' data, and find themselves in no plan but that of the levels made for them.
 */
final class TestPlaces {
    static final ResourceLocation YARD = id("yard"), SLOPE = id("slope"), OWN = id("own"), WALLED = id("walled"), HUT = id("hut"), LEDGE = id("ledge");
    /** How high the slope's ground is over its front, row by row from the back. */
    static final int LONG = 48, WIDE = 28;

    private TestPlaces() {}

    static ResourceLocation id(String name) {
        return ApocLand.id("gametest/" + name);
    }

    /** One of the levels with these places in its land, and no others. */
    static ServerLevel level(MinecraftServer server, ResourceKey<Level> which) {
        boolean fresh = server.getLevel(which) == null;
        ServerLevel level = TestLand.level(server, which);
        if (fresh) Plan.test(level, all(level));
        return level;
    }

    static int climb(int z) {
        return z < 16 ? 9 : z >= 34 ? 0 : (34 - z) / 2;
    }

    static Map<ResourceLocation, Place> all(ServerLevel level) {
        StructureTemplateManager templates = level.getStructureManager();
        Map<ResourceLocation, Place> all = new LinkedHashMap<>();
        Place.Rim climbing = Place.Rim.level(WIDE, LONG);
        Arrays.fill(climbing.north(), 9);
        for (int z = 0; z < LONG; z++) climbing.west()[z] = climbing.east()[z] = climb(z);

        Drawing yard = new Drawing(72, 2, 56).ground();
        all.put(YARD, place(level, Place.Size.LARGE, 7, level(14), Place.Trees.OFF, List.of(), List.of(), false, null, part(yard.write(templates, "yard"), 0, 0, Place.Rim.level(72, 56), Place.Seat.ONE)));

        // The ground climbs; over its foot a gate with grass under it, on its top a roof.
        Drawing slope = new Drawing(WIDE, 24, LONG);
        for (int x = 0; x < WIDE; x++) for (int z = 0; z < LONG; z++) {
            for (int y = 0; y < climb(z); y++) slope.put(x, y, z, Blocks.DIRT.defaultBlockState());
            slope.put(x, climb(z), z, Blocks.GRASS_BLOCK.defaultBlockState());
            for (int y = climb(z) + 1; y < climb(z) + 8; y++) slope.put(x, y, z, Blocks.AIR.defaultBlockState());
        }
        slope.roof(8, 1, 12, 10, 9).roof(10, 38, 8, 4, 0);
        // One comes to it by a paved way along the slope.
        Place.Lead lead = new Place.Lead(ApocLand.id("flagstone"), List.of(13, LONG - 1), Direction.SOUTH, 4, Optional.of(Direction.EAST), List.of(40, 48), Optional.of(ApocLand.id("choishi")));
        all.put(SLOPE, place(level, Place.Size.MIDDLE, 5, new Place.Site(Place.Kind.SLOPE, 0, 24, List.of(8, 18), 5, 4, Optional.empty(), false, Optional.empty(), Optional.empty()), Place.Trees.UNDER, List.of(lead), List.of(),
                List.of(new Place.View(new Vec3(14, 1.6, 54), new Vec3(14, 14, 8), 16)), List.of(new Place.Herald(id("stone"), Direction.WEST, List.of(24, 40), 1)), true, null,
                part(slope.write(templates, "slope"), 0, 0, climbing, Place.Seat.ONE)));
        new Drawing(3, 3, 3).ground().put(1, 1, 1, stone()).write(templates, "stone");

        Drawing house = new Drawing(12, 8, 12).ground().roof(2, 2, 8, 8, 0);
        ResourceLocation its = house.write(templates, "house");
        // Trodden from door to door where the ground lets one.
        List<Place.Track> tracks = List.of(new Place.Track(ApocLand.id("trodden"), List.of(0, 11, 6), List.of(1, 0, 6)), new Place.Track(ApocLand.id("trodden"), List.of(0, 6, 11), List.of(2, 5, 0)));
        all.put(OWN, place(level, Place.Size.MIDDLE, 3, level(6), Place.Trees.OFF, List.of(), tracks, List.of(), List.of(), false, null, part(its, 0, 0, Place.Rim.level(12, 12), Place.Seat.OWN), part(its, 18, 3, Place.Rim.level(12, 12), Place.Seat.OWN),
                part(its, 4, 22, Place.Rim.level(12, 12), Place.Seat.OWN)));

        // Cut into the land at its back, which a wall of its own holds there.
        Drawing walled = new Drawing(20, 14, 20).ground();
        for (int x = 0; x < 20; x++) for (int y = 0; y < 14; y++) walled.put(x, y, 0, stone());
        all.put(WALLED, place(level, Place.Size.MIDDLE, 2, level(9), Place.Trees.OFF, List.of(), List.of(), false, YARD, part(walled.write(templates, "walled"), 0, 0, Place.Rim.level(20, 20), Place.Seat.ONE, Direction.NORTH)));

        all.put(HUT, place(level, Place.Size.SMALL, 5, level(6), Place.Trees.OFF, List.of(), List.of(new Place.Herald(id("stone"), Direction.SOUTH, List.of(24, 40), 1)), false, null, part(its, 0, 0, Place.Rim.level(12, 12), Place.Seat.ONE)));
        all.put(LEDGE, place(level, Place.Size.SMALL, 4, new Place.Site(Place.Kind.LEVEL, 3, 24, List.of(0, 0), 0, 0, Optional.empty(), false, Optional.of(new Place.Open(Optional.empty(), 16, 97, 4, false)), Optional.empty()), Place.Trees.OFF, List.of(), List.of(), true, null,
                part(its, 0, 0, Place.Rim.level(12, 12), Place.Seat.ONE)));
        return all;
    }

    /** The yard and the walled place alone, that in every cell its kind has: with the yard for its kin or without. */
    static Map<ResourceLocation, Place> kin(ServerLevel level, boolean kin) {
        Map<ResourceLocation, Place> all = all(level);
        all.keySet().retainAll(List.of(YARD, WALLED));
        Place its = all.get(WALLED);
        all.put(WALLED, place(level, its.size(), 10, its.site(), its.trees(), List.of(), List.of(), false, kin ? YARD : null, its.parts().toArray(Place.Part[]::new)));
        return all;
    }

    /** The walled place as a long one, where there is town land within 96 blocks; and once more as a middle one, anywhere. */
    static Map<ResourceLocation, Place> byATown(ServerLevel level) {
        Map<ResourceLocation, Place> all = kin(level, false);
        all.keySet().retainAll(List.of(WALLED));
        Place its = all.get(WALLED);
        all.put(OWN, its);
        Place.Site site = new Place.Site(Place.Kind.LEVEL, 9, 24, List.of(0, 0), 0, 0, Optional.empty(), false, Optional.empty(), Optional.of(96));
        all.put(WALLED, place(level, Place.Size.LONG, 10, site, its.trees(), List.of(), List.of(), false, null, its.parts().toArray(Place.Part[]::new)));
        return all;
    }

    private static BlockState stone() {
        return Blocks.STONE_BRICKS.defaultBlockState();
    }

    private static Place.Site level(int slope) {
        return new Place.Site(Place.Kind.LEVEL, slope, 24, List.of(0, 0), 0, 0, Optional.empty(), false, Optional.empty(), Optional.empty());
    }

    private static Place.Part part(ResourceLocation template, int x, int z, Place.Rim rim, Place.Seat seat, Direction... walls) {
        return new Place.Part(List.of(new Place.Template(template, 1, Optional.empty(), rim)), new BlockPos(x, 0, z), seat, 1, List.of(walls), List.of(0, 0), Optional.empty(), false);
    }

    private static Place place(ServerLevel level, Place.Size size, int weight, Place.Site site, Place.Trees trees, List<Place.View> views, List<Place.Herald> heralds, boolean quiet, ResourceLocation kin, Place.Part... parts) {
        return place(level, size, weight, site, trees, List.of(), List.of(), views, heralds, quiet, kin, parts);
    }

    private static Place place(ServerLevel level, Place.Size size, int weight, Place.Site site, Place.Trees trees, List<Place.Lead> leads, List<Place.Track> tracks, List<Place.View> views, List<Place.Herald> heralds, boolean quiet, ResourceLocation kin, Place.Part... parts) {
        return new Place(size, Map.of(level.registryAccess().registryOrThrow(Registries.BIOME).getTag(TagKey.create(Registries.BIOME, ApocLand.id("land"))).orElseThrow(), weight), site, List.of(parts), trees, leads, heralds, tracks, views, quiet,
                Optional.ofNullable(kin), List.of(), Optional.empty(), List.of(), List.of());
    }

    /** What a template is of, block by block; what nobody puts leaves the land as it is. */
    private static final class Drawing {
        private final int wide, high, deep;
        private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

        Drawing(int wide, int high, int deep) {
            this.wide = wide;
            this.high = high;
            this.deep = deep;
        }

        Drawing put(int x, int y, int z, BlockState state) {
            blocks.put(new BlockPos(x, y, z), state);
            return this;
        }

        /** Grass all over, and air over it. */
        Drawing ground() {
            for (int x = 0; x < wide; x++) for (int z = 0; z < deep; z++) for (int y = 0; y < high; y++) put(x, y, z, (y == 0 ? Blocks.GRASS_BLOCK : Blocks.AIR).defaultBlockState());
            return this;
        }

        /** Four posts and a roof on them, over the ground at {@code y}. */
        Drawing roof(int x, int z, int wide, int deep, int y) {
            for (int i = 0; i < wide; i++) for (int k = 0; k < deep; k++) put(x + i, y + 5, z + k, stone());
            for (int up = 1; up < 5; up++) for (int i : new int[] {0, wide - 1}) for (int k : new int[] {0, deep - 1}) put(x + i, y + up, z + k, stone());
            return this;
        }

        ResourceLocation write(StructureTemplateManager templates, String name) {
            CompoundTag tag = new CompoundTag();
            tag.put("size", list(wide, high, deep));
            List<BlockState> palette = new ArrayList<>();
            ListTag states = new ListTag(), all = new ListTag();
            blocks.forEach((at, state) -> {
                if (!palette.contains(state)) {
                    palette.add(state);
                    states.add(NbtUtils.writeBlockState(state));
                }
                CompoundTag block = new CompoundTag();
                block.put("pos", list(at.getX(), at.getY(), at.getZ()));
                block.putInt("state", palette.indexOf(state));
                all.add(block);
            });
            tag.put("palette", states);
            tag.put("blocks", all);
            tag.put("entities", new ListTag());
            templates.getOrCreate(id(name)).load(BuiltInRegistries.BLOCK.asLookup(), tag);
            return id(name);
        }

        private static ListTag list(int... of) {
            ListTag list = new ListTag();
            for (int i : of) list.add(IntTag.valueOf(i));
            return list;
        }
    }
}
