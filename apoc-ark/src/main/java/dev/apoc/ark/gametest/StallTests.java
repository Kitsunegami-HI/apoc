package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.moving.MovingKind;
import dev.apoc.ark.moving.MovingKinds;
import dev.apoc.ark.moving.MovingSites;
import dev.apoc.ark.moving.MovingState;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The shop in the landing area ({@link MovingKinds#STALL}, as its data file has it), with a stand-in template ({@value #STAND_IN_PATH}: a yellow slab
 * three wide and seven long on the lane of a fourth, two data markers, an armor stand that keeps shop and one that does
 * not), on the flat overworld, whose grass is at y {@value #GRASS}; each test has ground of its own, far out. Neither
 * apoc-trade nor apoc-companion is here.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class StallTests {
    private static final String ROOM = "gametest/room";
    static final String STALL = "apoc_ark.stall";
    private static final String STAND_IN_PATH = "gametest/stall";
    private static final ResourceLocation STAND_IN = ApocArk.id(STAND_IN_PATH);
    private static final int GRASS = -61;
    /** As the camp's tests: the ground has to be generated first, and each tick waiting rests ({@link Waits#eachTick}). */
    private static final int TIMEOUT = 12000;
    private static final int RADIUS = 200, DISTANCE = 128;
    /** Where the stand-in's markers are, and what they say. */
    private static final BlockPos KEEPER = new BlockPos(2, 1, 4), BYSTANDER = new BlockPos(2, 1, 2);

    private StallTests() {}

    /** The kind {@code id} as its data file has it, of other templates. */
    static MovingKind like(ResourceLocation id, ResourceLocation... templates) {
        MovingKind k = MovingKinds.loaded(id).orElseThrow();
        return new MovingKind(List.of(templates), k.footing(), k.movesWith(), k.count(), k.order(), k.distance(), k.gap(), k.quiet(), k.step(), k.easedStep(),
                k.depth(), k.height(), k.highGround(), k.staysWithout(), k.processors(), k.asSaved(), k.oneOf());
    }

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    /** The stand-in stall: 4 × 3 × 7, its truck yellow concrete on the bottom layer of x 1–3, the markers over it. */
    static StructureTemplate standIn(ServerLevel level) {
        StructureTemplate template = level.getStructureManager().getOrCreate(STAND_IN);
        if (template.getSize().getX() == 4) return template;
        CompoundTag nbt = new CompoundTag();
        nbt.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        ListTag size = new ListTag();
        for (int s : new int[] {4, 3, 7}) size.add(IntTag.valueOf(s));
        nbt.put("size", size);
        ListTag palette = new ListTag();
        palette.add(state("minecraft:air", null));
        palette.add(state("minecraft:yellow_concrete", null));
        palette.add(state("minecraft:structure_block", "data"));
        nbt.put("palette", palette);
        ListTag blocks = new ListTag();
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 7; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    int state = p.equals(KEEPER) || p.equals(BYSTANDER) ? 2 : y == 0 && x >= 1 ? 1 : 0;
                    CompoundTag b = new CompoundTag();
                    ListTag pos = new ListTag();
                    pos.add(IntTag.valueOf(x));
                    pos.add(IntTag.valueOf(y));
                    pos.add(IntTag.valueOf(z));
                    b.put("pos", pos);
                    b.putInt("state", state);
                    if (state == 2) {
                        CompoundTag marker = new CompoundTag();
                        marker.putString("id", "minecraft:structure_block");
                        marker.putString("mode", "DATA");
                        marker.putString("metadata", p.equals(KEEPER)
                                ? "apoc_ark:entity minecraft:armor_stand west {Tags:[\"" + MovingKinds.KEEPS_SHOP + "\"],Invulnerable:1b}"
                                : "apoc_ark:entity minecraft:armor_stand west {Invulnerable:1b}");
                        b.put("nbt", marker);
                    }
                    blocks.add(b);
                }
            }
        }
        nbt.put("blocks", blocks);
        nbt.put("entities", new ListTag());
        template.load(level.registryAccess().lookupOrThrow(Registries.BLOCK), nbt);
        return template;
    }

    private static CompoundTag state(String name, @Nullable String mode) {
        CompoundTag s = new CompoundTag();
        s.putString("Name", name);
        if (mode != null) {
            CompoundTag props = new CompoundTag();
            props.put("mode", StringTag.valueOf(mode));
            s.put("Properties", props);
        }
        return s;
    }

    // ---- The rules, each on ground of its own.

    /**
     * A landing area far out, elsewhere each run (the test world is kept), and a site 150 blocks east of its anchor that
     * will do: the flat world has villages, so a spot near one is passed over.
     */
    private record Ground(LandingArea area, MovingSites.Site site) {}

    private static Ground ground(GameTestHelper h, Rotation rotation) {
        RandomSource random = h.getLevel().getRandom();
        for (int tries = 0; ; tries++) {
            int x = 500_000 + random.nextInt(2_000_000), z = 500_000 + random.nextInt(2_000_000);
            LandingArea area = new LandingArea(Level.OVERWORLD, x, z, RADIUS);
            MovingSites.Site site = MovingSites.site(standIn(h.getLevel()), MovingKind.Footing.FLAT, x + 150, GRASS + 1, z, rotation);
            site.chunks().forEach(c -> surface(h).getChunk(c.x, c.z));
            Ground g = new Ground(area, site);
            if (why(h, g, false).isEmpty() || tries == 8) return g;
        }
    }

    private static Optional<String> why(GameTestHelper h, Ground g, boolean eased) {
        MovingKind kind = like(MovingKinds.STALL, STAND_IN);
        return MovingSites.far(surface(h), g.area(), kind, g.site(), List.of(), false).or(() -> MovingSites.ground(surface(h), kind, g.site(), eased).reason());
    }

    private static void expect(GameTestHelper h, Ground g, @Nullable String reason, boolean eased) {
        expect(h, g, reason, eased, "");
    }

    private static void expect(GameTestHelper h, Ground g, @Nullable String reason, boolean eased, String what) {
        Optional<String> why = why(h, g, eased);
        h.assertTrue(reason == null ? why.isEmpty() : why.equals(Optional.of(reason)),
                what + ": the site " + (reason == null ? "will not do: " + why : "will do, or for another reason: " + why));
    }

    /** Level dry grass far from the anchor and from anything else will do, turned any way; its pad is its footprint and a block round it. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void levelGroundWillDo(GameTestHelper h) {
        for (Rotation r : Rotation.values()) {
            Ground g = ground(h, r);
            expect(h, g, null, false);
            BoundingBox box = g.site().box(), pad = g.site().pad();
            h.assertTrue(pad.minX() == box.minX() - 1 && pad.maxX() == box.maxX() + 1 && pad.minZ() == box.minZ() - 1 && pad.maxZ() == box.maxZ() + 1
                    && pad.minY() == box.minY() - 1 && pad.getYSpan() == 1, "the pad is not the footprint and a block round it: " + pad + " " + box);
        }
        h.succeed();
    }

    /** Nearer the anchor than its distance it will not do; outside the landing area, nor. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notNearTheAnchor(GameTestHelper h) {
        Ground g = ground(h, Rotation.NONE);
        LandingArea near = new LandingArea(Level.OVERWORLD, g.site().centerX() - DISTANCE + 2, g.site().centerZ(), RADIUS);
        expect(h, new Ground(near, g.site()), "anchor", false);
        LandingArea far = new LandingArea(Level.OVERWORLD, g.site().centerX() - DISTANCE - 2, g.site().centerZ(), RADIUS);
        expect(h, new Ground(far, g.site()), null, false);
        LandingArea small = new LandingArea(Level.OVERWORLD, g.area().centerX(), g.area().centerZ(), 152);
        expect(h, new Ground(small, g.site()), "outside", false);
        h.succeed();
    }

    /** Nearer a safehouse that is on than its distance it will not do. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notNearASafehouse(GameTestHelper h) {
        Ground g = ground(h, Rotation.NONE);
        BlockPos middle = new BlockPos(g.site().centerX(), GRASS, g.site().centerZ());
        try {
            Safehouses.setTestQuery(query(middle.offset(0, 0, DISTANCE - 2)));
            expect(h, g, "safehouse", false);
            Safehouses.setTestQuery(query(middle.offset(0, 0, DISTANCE + 2)));
            expect(h, g, null, false);
        } finally {
            Safehouses.setTestQuery(null);
        }
        h.succeed();
    }

    private static SafehouseQuery query(BlockPos generator) {
        return new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel level) {
                return List.of(new Safehouse(generator, 16));
            }

            @Override
            public boolean hit(ServerLevel level, BlockPos at, float damage, @Nullable Entity by) {
                return false;
            }
        };
    }

    /**
     * A structure whose bounding box comes within 32 blocks of the pad (a village here, a desert pyramid's piece standing in
     * for its houses) will not do; one underground ({@code #apoc_ark:not_charted}, a mineshaft) does not count, nor one
     * further off.
     */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notNearAStructure(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        Structure village = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        Structure mineshaft = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        int gap = MovingSites.STRUCTURE_GAP;
        // A structure whose bounding box's west edge is (gap - 1) blocks east of the pad, then (gap + 1).
        expect(h, g, null, false, "with none");
        withStart(level, village, g.site().pad().maxX() + gap - 1, g.site().centerZ(), () -> expect(h, g, "structure", false, "a village near"));
        withStart(level, mineshaft, g.site().pad().maxX() + gap - 1, g.site().centerZ(), () -> expect(h, g, null, false, "a mineshaft near"));
        withStart(level, village, g.site().pad().maxX() + gap + 1, g.site().centerZ(), () -> expect(h, g, null, false, "a village further off"));
        // Eased: by its houses, whose edge is 12 blocks further in than its box's.
        int near = MovingSites.EASED_STRUCTURE_GAP - 12;
        withStart(level, village, g.site().pad().maxX() + near - 1, g.site().centerZ(), () -> expect(h, g, "structure", true, "a village beside it, eased"));
        withStart(level, village, g.site().pad().maxX() + near + 1, g.site().centerZ(), () -> expect(h, g, null, true, "a village near, eased"));
        h.succeed();
    }

    /**
     * With {@code structure} standing so that its bounding box's west edge is at {@code x} and its north edge at {@code z}
     * (a village's box is its houses' grown by 12 blocks, for the ground it shapes round them), referenced in every chunk
     * its box reaches into: {@code check}.
     */
    private static void withStart(ServerLevel level, Structure structure, int x, int z, Runnable check) {
        DesertPyramidPiece probe = new DesertPyramidPiece(RandomSource.create(1), 0, 0);
        BoundingBox grown = structure.adjustBoundingBox(probe.getBoundingBox());
        DesertPyramidPiece piece = new DesertPyramidPiece(RandomSource.create(1), x - grown.minX(), z - grown.minZ());
        BoundingBox box = structure.adjustBoundingBox(piece.getBoundingBox());
        ChunkPos start = new ChunkPos(new BlockPos(piece.getBoundingBox().minX(), 0, piece.getBoundingBox().minZ()));
        List<ChunkPos> touched = ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
        Map<ChunkPos, Map<Structure, it.unimi.dsi.fastutil.longs.LongSet>> refs = new HashMap<>();
        LevelChunk startChunk = level.getChunk(start.x, start.z);
        Map<Structure, StructureStart> starts = Map.copyOf(startChunk.getAllStarts());
        try {
            StructureStart made = new StructureStart(structure, start, 0, new PiecesContainer(List.of(piece)));
            if (made.getBoundingBox().minX() != x) throw new IllegalStateException("the structure's box is not where it was put: " + made.getBoundingBox());
            startChunk.setStartForStructure(structure, made);
            for (ChunkPos c : touched) {
                LevelChunk chunk = level.getChunk(c.x, c.z);
                Map<Structure, it.unimi.dsi.fastutil.longs.LongSet> had = new HashMap<>();
                chunk.getAllReferences().forEach((s, set) -> had.put(s, new it.unimi.dsi.fastutil.longs.LongOpenHashSet(set)));
                refs.put(c, had);
                chunk.addReferenceForStructure(structure, start.toLong());
            }
            check.run();
        } finally {
            startChunk.setAllStarts(starts);
            refs.forEach((c, had) -> level.getChunk(c.x, c.z).setAllReferences(had));
        }
    }

    /** Water on its pad, or in the ring round that, it will not do on; nor water in the row behind the truck its rear doors swing into. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notOnWater(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        BoundingBox pad = g.site().pad();
        BlockPos inside = new BlockPos(pad.minX() + 2, GRASS, pad.minZ() + 3), ring = new BlockPos(pad.maxX() + 1, GRASS, pad.maxZ());
        for (BlockPos p : List.of(inside, ring)) {
            level.setBlock(p, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            expect(h, g, "water", true);
            level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        expect(h, g, null, false);
        h.succeed();
    }

    /**
     * The room behind the truck (its template's back, as the truck's rear doors open) is on its pad whichever way it is
     * turned: water in the middle of the row behind its back, and it will not do.
     */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void roomForTheDoors(GameTestHelper h) {
        ServerLevel level = surface(h);
        StructureTemplate template = standIn(h.getLevel());
        for (Rotation r : Rotation.values()) {
            Ground g = ground(h, r);
            // The middle of the template's back row, one further back, as the template is turned.
            BlockPos behind = StructureTemplate.transform(new BlockPos(template.getSize().getX() / 2, 0, template.getSize().getZ()), Mirror.NONE, r, BlockPos.ZERO)
                    .offset(g.site().origin()).atY(GRASS);
            h.assertTrue(g.site().pad().isInside(behind.atY(g.site().pad().minY())) && !g.site().box().isInside(behind.atY(g.site().box().minY())),
                    "the row behind the back is not on the pad, turned " + r);
            level.setBlock(behind, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            expect(h, g, "water", true);
            level.setBlock(behind, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        h.succeed();
    }

    /** Ground under the pad rising more than 2 it will not do on; up to 4 eased. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notOnSteepGround(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        BoundingBox pad = g.site().pad();
        // A mound in the pad's corner: 2 high, then 3, then 5.
        for (int high : new int[] {2, 3, 5}) {
            for (int x = pad.minX(); x <= pad.minX() + 2; x++) {
                for (int z = pad.minZ(); z <= pad.minZ() + 2; z++) {
                    for (int up = 1; up <= high; up++) {
                        level.setBlock(new BlockPos(x, GRASS + up - 1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                        level.setBlock(new BlockPos(x, GRASS + up, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
            if (high == 2) expect(h, g, null, false);
            if (high == 3) {
                expect(h, g, "steep", false);
                expect(h, g, null, true);
            }
            if (high == 5) expect(h, g, "steep", true);
        }
        h.succeed();
    }

    /** A tree on its pad it will not do on, by the rules; eased, it will (the tree is cut down). */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notOnATree(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        BlockPos trunk = new BlockPos(g.site().centerX(), GRASS + 1, g.site().centerZ());
        for (int up = 0; up < 4; up++) level.setBlock(trunk.above(up), Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
        expect(h, g, "trees", false);
        expect(h, g, null, true);
        h.succeed();
    }

    // ---- By itself, once.

    @BeforeBatch(batch = STALL)
    public static void arkWithAStall(ServerLevel level) {
        RandomSource random = level.getRandom();
        int x = -3_000_000 - random.nextInt(2_000_000), z = 3_000_000 + random.nextInt(2_000_000);
        standIn(level);
        MovingJobs.forgetAll(level.getServer());
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, x, z, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        MovingKinds.override(Map.of(MovingKinds.STALL, like(MovingKinds.STALL, STAND_IN)));
    }

    @AfterBatch(batch = STALL)
    public static void afterStall(ServerLevel level) {
        MovingKinds.override(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    /** The one that stands, whole, if one does; never more than one. */
    private static Optional<MovingState.Standing> stall(MinecraftServer server) {
        List<MovingState.Standing> all = MovingState.get(server).standing(MovingKinds.STALL);
        if (all.size() > 1) throw new IllegalStateException("more than one: " + all);
        return all.stream().filter(MovingState.Standing::whole).findFirst();
    }

    /** The stand-in stands as the record says: on level ground, far enough from the anchor, its keepers in, the pad clear. */
    private static void stands(GameTestHelper h, LandingArea area, MovingState.Standing s) {
        ServerLevel level = surface(h);
        BoundingBox box = s.box();
        long dx = (box.minX() + box.maxX()) / 2 - area.centerX(), dz = (box.minZ() + box.maxZ()) / 2 - area.centerZ();
        h.assertTrue(dx * dx + dz * dz >= (long) (DISTANCE - 2) * (DISTANCE - 2), "the stall is too near the anchor: " + box);
        h.assertTrue(area.contains(box.minX(), box.minZ()) && area.contains(box.maxX(), box.maxZ()), "the stall is outside the landing area: " + box);
        int yellow = 0;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(p).is(Blocks.YELLOW_CONCRETE)) yellow++;
            h.assertFalse(level.getBlockState(p).is(Blocks.STRUCTURE_BLOCK), "a marker is left at " + p);
        }
        h.assertTrue(yellow == 21, "the stand-in's truck is not all there: " + yellow);
        // Its pad, a block round it, is level and clear: the customers' side and the doors' room.
        for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) {
            for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                h.assertTrue(level.getBlockState(new BlockPos(x, box.minY() - 1, z)).blocksMotion(), "a hole in the pad at " + x + " " + z);
                boolean inside = x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ();
                if (!inside) {
                    for (int y = box.minY(); y <= box.maxY(); y++) h.assertTrue(level.getBlockState(new BlockPos(x, y, z)).isAir(), "the ring round it is not clear at " + x + " " + y + " " + z);
                }
            }
        }
        h.assertTrue(s.occupants().size() == 2, "its markers did not put in two: " + s.occupants());
    }

    /**
     * Once the landing area is ready a stall comes in it by itself, once; when the ark moves (here once the old stall's
     * chunks have unloaded) it goes, its blocks cleared and the stand-in who keeps shop with it, the one who does not
     * left; and one comes in the new area. Only ever one.
     */
    @GameTest(template = ROOM, batch = STALL, timeoutTicks = TIMEOUT)
    public static void oneStallMovesWithTheArk(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel level = surface(h);
        LandingArea first = LandingArea.current(server).orElseThrow();
        MovingState.Standing[] old = new MovingState.Standing[1];
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(stall(server).filter(s -> s.cycle().equals(first.key())).isPresent() && !MovingJobs.busy(),
                        "no stall in the landing area")))
                .thenExecute(() -> {
                    old[0] = stall(server).orElseThrow();
                    stands(h, first, old[0]);
                })
                .thenExecuteAfter(40, () -> h.assertTrue(stall(server).equals(Optional.of(old[0])) && !MovingJobs.busy(), "the stall moved by itself in the same area"))
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(level.getChunkSource().hasChunk(old[0].origin().getX() >> 4, old[0].origin().getZ() >> 4),
                        "the old stall's chunk is still loaded")))
                .thenExecute(() -> {
                    // Whom it takes along goes by what its data said as it came: a data pack may have put its own over that.
                    MovingKind k = like(MovingKinds.STALL, STAND_IN);
                    MovingKinds.override(Map.of(MovingKinds.STALL, new MovingKind(k.templates(), k.footing(), k.movesWith(), k.count(), k.order(), k.distance(), k.gap(),
                            k.quiet(), k.step(), k.easedStep(), k.depth(), k.height(), k.highGround(), Optional.empty(), k.processors(), k.asSaved(), k.oneOf())));
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, first.centerX() + 5000, first.centerZ(), RADIUS));
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(stall(server).filter(s -> !s.cycle().equals(first.key())).isPresent() && !MovingJobs.busy(),
                        "no stall in the new landing area")))
                .thenExecute(() -> {
                    stands(h, LandingArea.current(server).orElseThrow(), stall(server).orElseThrow());
                    BoundingBox box = old[0].box();
                    for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                        h.assertTrue(level.getBlockState(p).isAir(), "the old stall left " + level.getBlockState(p) + " at " + p);
                    }
                    // The ground levelled for it is as it was, too.
                    for (int x = box.minX() - 4; x <= box.maxX() + 4; x++) {
                        for (int z = box.minZ() - 4; z <= box.maxZ() + 4; z++) {
                            BlockPos p = new BlockPos(x, GRASS, z);
                            h.assertTrue(level.getBlockState(p).is(Blocks.GRASS_BLOCK), "the ground it stood on is " + level.getBlockState(p) + " at " + p);
                        }
                    }
                    keep(level, box, true);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(entitiesIn(level, old[0].box()), "the old stall's entities have not loaded")))
                .thenExecute(() -> {
                    List<Entity> left = level.getEntities((Entity) null, net.minecraft.world.phys.AABB.of(old[0].box()).inflate(4), e -> old[0].occupants().contains(e.getUUID()));
                    h.assertTrue(left.size() == 1 && !left.getFirst().getTags().contains(MovingKinds.KEEPS_SHOP),
                            "not only the one who does not keep shop stayed: " + left.stream().map(Entity::getTags).toList());
                    keep(level, old[0].box(), false);
                })
                .thenSucceed();
    }

    private static void keep(ServerLevel level, BoundingBox box, boolean on) {
        level.setChunkForced(box.minX() >> 4, box.minZ() >> 4, on);
        level.setChunkForced(box.maxX() >> 4, box.maxZ() >> 4, on);
    }

    private static boolean entitiesIn(ServerLevel level, BoundingBox box) {
        return level.areEntitiesLoaded(ChunkPos.asLong(box.minX() >> 4, box.minZ() >> 4)) && level.areEntitiesLoaded(ChunkPos.asLong(box.maxX() >> 4, box.maxZ() >> 4));
    }
}
