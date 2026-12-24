package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.crow.CrowFlock;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.crow.FlockPlaces;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.SwampHutPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The marker of a flock ({@link CrowFlock}): what it keeps, who puts one down, and where the world gets its own. Where the birds are, {@code RingTest} has. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class CrowFlockGameTests {
    private static final CrowFlock.Settings ODD = new CrowFlock.Settings(31.5F, 17, 55, 4.5F, 0.41F, true);

    private CrowFlockGameTests() {}

    /** Saved and read, and put into a template and set down out of it, it is the flock it was. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "flock-keeps")
    public static void itKeepsItsNumbers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        CrowFlock flock = CrowFlock.place(level, at, ODD, 1234567, false);
        h.assertTrue(flock != null && flock.settings().equals(ODD) && flock.seed() == 1234567, "it is not set down as told");
        CompoundTag tag = new CompoundTag();
        flock.save(tag);
        CrowFlock read = (CrowFlock) EntityType.create(tag, level).orElseThrow();
        h.assertTrue(read.settings().equals(ODD) && read.seed() == 1234567, "read again it is " + read.settings() + ", seed " + read.seed());
        // What a template does not say is as usual, and each gets birds of its own.
        CompoundTag bare = new CompoundTag();
        bare.putString("id", Crows.FLOCK.getId().toString());
        bare.putInt("count", 7);
        CrowFlock.Settings usual = CrowFlock.Settings.USUAL;
        CrowFlock seven = (CrowFlock) EntityType.create(bare, level).orElseThrow(), other = (CrowFlock) EntityType.create(bare, level).orElseThrow();
        h.assertTrue(seven.settings().equals(usual.with(usual.height(), usual.radius(), 7)), "one of seven birds is " + seven.settings());
        h.assertTrue(seven.seed() != other.seed(), "two flocks are the same birds");

        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, BlockPos.containing(at).offset(-1, 0, -1), new Vec3i(3, 2, 3), true, Blocks.STRUCTURE_VOID);
        CompoundTag file = template.save(new CompoundTag());
        flock.discard();
        StructureTemplate loaded = new StructureTemplate();
        loaded.load(level.holderLookup(Registries.BLOCK), file);
        BlockPos to = h.absolutePos(new BlockPos(0, 1, 0));
        loaded.placeInWorld(level, to, to, new StructurePlaceSettings(), level.random, 2);
        h.runAfterDelay(2, () -> {
            List<CrowFlock> there = about(level, Vec3.atCenterOf(to), 4);
            h.assertTrue(there.size() == 1 && there.getFirst().settings().equals(ODD) && there.getFirst().seed() == 1234567, "out of a template there are " + there.size());
            CrowFlock f = there.getFirst();
            h.assertTrue(f.getType().getCategory() == MobCategory.MISC && !f.hurt(level.damageSources().generic(), 100) && !f.isPickable() && !f.isRemoved(), "somebody can touch it");
            f.discard();
            h.succeed();
        });
    }

    /** The command puts one down with its numbers, and takes the nearest away. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "flock-command")
    public static void theCommandPutsOneDownAndTakesItAway(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        CommandSourceStack source = level.getServer().createCommandSourceStack().withLevel(level).withPosition(at).withSuppressedOutput();
        run(source, "apoc_mobs crows flock ~ ~2 ~ 33 18 25");
        run(source, "apoc_mobs crows flock ~8 ~ ~");
        run(source, "summon apoc_mobs:crow_flock ~4 ~ ~ {height: 12f, radius: 10f, count: 9, always: 1b}");
        List<CrowFlock> there = about(level, at, 12);
        h.assertTrue(there.size() == 3, there.size() + " flocks");
        CrowFlock.Settings usual = CrowFlock.Settings.USUAL;
        h.assertTrue(there.stream().anyMatch(f -> f.settings().equals(usual.with(33, 18, 25)) && Math.abs(f.getY() - at.y - 2) < 1e-6), "none as told");
        h.assertTrue(there.stream().anyMatch(f -> f.settings().equals(usual)), "none as usual");
        h.assertTrue(there.stream().anyMatch(f -> f.settings().equals(new CrowFlock.Settings(12, 10, 9, usual.spread(), usual.speed(), true))), "none as summoned");
        for (int left = 2; left >= 0; left--) {
            run(source, "apoc_mobs crows remove");
            h.assertTrue(about(level, at, 12).size() == left, about(level, at, 12).size() + " left, not " + left);
        }
        h.succeed();
    }

    private static void run(CommandSourceStack source, String command) {
        source.getServer().getCommands().performPrefixedCommand(source, command);
    }

    /** A file gives one to a structure: at the place it says, with its numbers, the same whenever it is asked. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "flock-file")
    public static void aFileGivesOneToAStructure(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(1, 1, 1));
        ChunkPos chunk = new ChunkPos(at);
        SwampHutPiece hut = new SwampHutPiece(level.random, chunk.getMinBlockX(), chunk.getMinBlockZ());
        StructureStart start = new StructureStart(level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.SWAMP_HUT), chunk, 0, new PiecesContainer(List.of(hut)));
        BlockPos middle = hut.getBoundingBox().getCenter().atY(hut.getBoundingBox().minY());
        Vec3 there = Vec3.atBottomCenterOf(middle.offset(3, 2, -4));
        FlockPlaces.made(level, chunk, List.of(start));
        List<CrowFlock> first = about(level, there, 1);
        h.assertTrue(first.size() == 1 && first.getFirst().position().equals(there), first.size() + " flocks at the hut");
        CrowFlock.Settings s = first.getFirst().settings();
        h.assertTrue(s.equals(new CrowFlock.Settings(19, 9, 12, 3, 0.3F, true)), "it is " + s);
        int seed = first.getFirst().seed();
        first.getFirst().discard();
        FlockPlaces.made(level, chunk, List.of(start));
        List<CrowFlock> again = about(level, there, 1);
        h.assertTrue(again.size() == 1 && again.getFirst().seed() == seed, "the same hut has other birds the second time");
        again.forEach(CrowFlock::discard);
        FlockPlaces.made(level, chunk, List.of());
        h.assertTrue(about(level, there, 1).isEmpty(), "a chunk with nothing in it has a flock");
        h.succeed();
    }

    /**
     * About a third of the towns have one, by the seed; it is put there as the chunk is made that lies nearest to the centre in the
     * thick of the town, not over the bay the centre lies in.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "flock-town", timeoutTicks = 8000)
    public static void aThirdOfTheTownsHaveOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ResourceLocation rule = ApocMobs.id("town");
        int with = 0;
        for (int i = 0; i < 3000; i++) if (FlockPlaces.has(level, rule, new ChunkPos(i * 7 - 9000, i * 13 - 20000), 0.33F)) with++;
        h.assertTrue(with > 880 && with < 1100, with + " of 3000 towns have a flock");
        // A new chunk far from everything, and the town is there.
        ChunkPos at = new ChunkPos(h.absolutePos(BlockPos.ZERO).offset(2000, 0, 2000));
        while (!FlockPlaces.has(level, rule, at, 0.33F)) at = new ChunkPos(at.x + 3, at.z);
        ChunkPos centre = at, heart = new ChunkPos(centre.x + 3, centre.z);
        CrowStandIns.centre = centre;
        CrowStandIns.town = c -> c.x >= centre.x + 2 && c.getChessboardDistance(centre) < 8;
        h.assertTrue(FlockPlaces.heart(level, new TownQuery.Town(centre, 120, Component.literal("gametest"))).equals(heart), "the heart of the town is elsewhere");
        for (ChunkPos c : List.of(centre, heart)) {
            level.setChunkForced(c.x, c.z, true);
            level.getChunk(c.x, c.z);
        }
        Vec3 over = Vec3.atCenterOf(heart.getMiddleBlockPosition(-55));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!about(level, over, 20).isEmpty(), "no flock over the town"))
                .thenIdle(5)
                .thenExecute(() -> {
                    List<CrowFlock> there = about(level, over, 20);
                    CrowFlock.Settings s = there.getFirst().settings();
                    h.assertTrue(there.size() == 1 && s.count() == 60 && s.height() == 40, there.size() + " flocks, the first " + s);
                    there.forEach(CrowFlock::discard);
                    h.assertTrue(about(level, Vec3.atCenterOf(centre.getMiddleBlockPosition(-55)), 12).isEmpty(), "there is one over the bay");
                    level.setChunkForced(centre.x, centre.z, false);
                    level.setChunkForced(heart.x, heart.z, false);
                    CrowStandIns.clear();
                })
                .thenSucceed();
    }

    /** One the world put there goes up over a tower that stands under it; a shot under it has it burst apart, one far off does not. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "flock-clears", timeoutTicks = 200)
    public static void itClearsTheRoofsAndHearsAShot(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        // The marker looks at every third block or so: a tower as wide as a house.
        BlockPos foot = h.absolutePos(new BlockPos(0, 0, 0));
        for (int y = 0; y < 30; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) level.setBlock(foot.offset(x, y, z), Blocks.STONE.defaultBlockState(), 2);
        CrowFlock.Settings low = new CrowFlock.Settings(20, 6, 20, 2, 0.36F, false);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 0, 1.5));
        CrowFlock flock = CrowFlock.place(level, at, low, 5, true), stays = CrowFlock.place(level, at, low, 5, false);
        ResourceLocation shot = ResourceLocation.fromNamespaceAndPath("apoc_raid", "gunshot");
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(flock.settings().height() >= 30 + 2, "it stays at " + flock.settings().height() + " with a tower of thirty under it"))
                .thenExecute(() -> {
                    h.assertTrue(stays.settings().equals(low), "one put there by hand moves by itself");
                    NoiseEvent.post(level, at.add(120, 0, 0), 64, shot, null);
                    NoiseEvent.post(level, at, 12, shot, null);
                    h.assertTrue(flock.startled() == Long.MIN_VALUE, "it starts at a shot far off, or at a step");
                    NoiseEvent.post(level, at.add(30, 0, 0), 64, shot, null);
                    h.assertTrue(flock.startled() == level.getGameTime(), "a shot under it does not start it");
                    flock.discard();
                    stays.discard();
                    for (int y = 0; y < 30; y++) for (int x = 0; x < 3; x++) for (int z = 0; z < 3; z++) level.setBlock(foot.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                })
                .thenSucceed();
    }

    private static List<CrowFlock> about(ServerLevel level, Vec3 at, double far) {
        return level.getEntitiesOfClass(CrowFlock.class, new AABB(at, at).inflate(far));
    }
}
