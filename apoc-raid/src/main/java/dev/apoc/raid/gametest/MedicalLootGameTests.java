package dev.apoc.raid.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.collectible.CollectibleBlock;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.collectible.MedicalCollectibles;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.loot.LootPrize;
import dev.apoc.raid.loot.LootValues;
import dev.apoc.raid.loot.MedicalLoot;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** The biological and medical loot: what a budget buys of it, where it lies, and what the dearest three do. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class MedicalLootGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";

    private MedicalLootGameTests() {}

    /** All of it has a name and a line to say for itself, and is found somewhere; but the living sample, which is drawn. */
    @GameTest(template = EMPTY)
    public static void medicalLootIsNamedAndFound(GameTestHelper h) {
        Set<Item> found = Stream.concat(LootPool.LOADER.entries().values().stream().map(LootPool::items), LootPrize.LOADER.entries().values().stream().map(LootPrize::items))
                .flatMap(List::stream).map(e -> e.item().getItem()).collect(Collectors.toSet());
        MedicalLoot.all().forEach(item -> {
            String key = item.get().getDescriptionId();
            h.assertTrue(Language.getInstance().has(key) && Language.getInstance().has(key + ".desc"), key + " is not in the languages");
            h.assertTrue(found.contains(item.get()) == (item != MedicalLoot.LIVING_SAMPLE), key + (found.contains(item.get()) ? " is found" : " is nowhere"));
        });
        h.assertTrue(MedicalLoot.BIOLOGICAL.size() == 9 && MedicalLoot.MEDICAL.size() == 10, "there are " + MedicalLoot.BIOLOGICAL.size() + " and " + MedicalLoot.MEDICAL.size());
        h.assertTrue(new ItemStack(MedicalLoot.SAMPLING_NEEDLE.get()).getMaxStackSize() == 16, "needles do not stack");
        h.assertTrue(Quality.of(new ItemStack(MedicalLoot.LIVING_SAMPLE.get())) == Quality.LEGENDARY, "a living sample is " + Quality.of(new ItemStack(MedicalLoot.LIVING_SAMPLE.get())));
        h.succeed();
    }

    /** What a nest's core does: a budget of its own buys specimens and nothing else, about as much as it is, and the better ones only if it is that big. */
    @GameTest(template = EMPTY)
    public static void aBudgetBuysSpecimensAlone(GameTestHelper h) {
        Set<Item> specimens = MedicalLoot.BIOLOGICAL.stream().map(item -> item.get()).collect(Collectors.toSet());
        specimens.add(BuiltInRegistries.ITEM.get(ApocRaid.id("pathogen_sample")));
        specimens.add(MedicalCollectibles.PROGENITOR_STRAIN_CASE.item().get());
        List<LootPool.Entry> pool = LootPool.at(h.getLevel(), h.absolutePos(BlockPos.ZERO), List.of(MedicalLoot.BIOLOGICAL_SORT));
        Map<Double, Quality> best = new LinkedHashMap<>();
        best.put(39.0, Quality.UNCOMMON);
        best.put(119.0, Quality.RARE);
        best.put(299.0, Quality.EPIC);
        best.put(549.0, Quality.LEGENDARY);
        best.put(800.0, Quality.MYTHIC);
        RandomSource random = RandomSource.create(1);
        best.forEach((budget, quality) -> {
            Set<Quality> seen = EnumSet.noneOf(Quality.class);
            double sum = 0;
            for (int i = 0; i < 500; i++) {
                List<ItemStack> bought = LootByValue.roll(h.getLevel(), h.absolutePos(BlockPos.ZERO), budget, List.of(MedicalLoot.BIOLOGICAL_SORT), random);
                for (ItemStack stack : bought) {
                    h.assertTrue(specimens.contains(stack.getItem()), "for " + budget + " there is " + stack);
                    seen.add(Quality.of(stack));
                }
                sum += LootValueGameTests.worth(bought, pool);
            }
            h.assertTrue(seen.stream().max(Comparator.naturalOrder()).orElseThrow() == quality, "for " + budget + " there are " + seen);
            h.assertTrue(sum / 500 > budget * 0.65 && sum / 500 < budget * 1.05, "for " + budget + " one gets " + sum / 500 + " on average");
        });
        h.succeed();
    }

    /** What the cabinets of the medical buildings hold, at the budgets they really have: the dearer the instrument, the better the room. */
    @GameTest(template = EMPTY)
    public static void dearInstrumentsAreInGoodRooms(GameTestHelper h) {
        Map<ResourceLocation, LootPool> pools = LootPool.LOADER.entries();
        List<LootPool.Entry> cabinets = Stream.of("military/medicine", "medical/cabinets").flatMap(name -> pools.get(ApocRaid.id(name)).items().stream()).toList();
        Set<Item> instruments = Stream.concat(MedicalLoot.MEDICAL.stream().map(item -> item.get()),
                Stream.of(MedicalCollectibles.ARTIFICIAL_HEART, MedicalCollectibles.ECMO_MACHINE).map(entry -> entry.item().get())).collect(Collectors.toSet());
        RandomSource random = RandomSource.create(1);
        // The best of them such a cabinet has, and in how many of a thousand at least.
        record Best(Quality quality, int least) {}
        Map<Double, Best> rooms = new LinkedHashMap<>();
        rooms.put(24.0, new Best(Quality.UNCOMMON, 40)); // a clinic's
        rooms.put(150.0, new Best(Quality.EPIC, 60)); // a hospital's behind yellow
        rooms.put(380.0, new Best(Quality.LEGENDARY, 60)); // the bio lab's behind red
        rooms.put(805.0, new Best(Quality.MYTHIC, 20)); // and behind purple, in a region of tier 5
        rooms.forEach((budget, best) -> {
            Map<Quality, Integer> of = new EnumMap<>(Quality.class);
            for (int i = 0; i < 1000; i++) {
                LootByValue.spend(budget, cabinets, random).stream().filter(stack -> instruments.contains(stack.getItem())).map(Quality::of).distinct().forEach(q -> of.merge(q, 1, Integer::sum));
            }
            h.assertTrue(of.keySet().stream().max(Comparator.naturalOrder()).orElseThrow() == best.quality, "for " + budget + " there are " + of);
            h.assertTrue(of.get(best.quality) >= best.least, "of a thousand cabinets with " + budget + " there are " + of);
        });
        h.succeed();
    }

    /** A prize that names structures is won in those alone, lock or no lock. */
    @GameTest(template = EMPTY)
    public static void somePrizesAreForSomeStructures(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        BlockPos village = LootValueGameTests.stands(level, at.offset(4400, 0, 800), BuiltinStructures.VILLAGE_PLAINS);
        BlockPos pyramid = LootValueGameTests.stands(level, at.offset(4000, 0, 800), BuiltinStructures.DESERT_PYRAMID);
        RandomSource random = RandomSource.create(1);
        List<ItemStack> won = LootByValue.prizes(level, village, List.of("gametest"), Set.of(), random);
        h.assertTrue(won.size() == 1 && won.getFirst().is(Items.WET_SPONGE), "in a village one wins " + won);
        for (BlockPos elsewhere : List.of(at, pyramid)) {
            won = LootByValue.prizes(level, elsewhere, List.of("gametest"), Set.of(), random);
            h.assertTrue(won.isEmpty(), "out of the village one wins " + won);
        }
        h.succeed();
    }

    /** The dearest three stand on a table, are heard, light up, and drop as they were; the case stays open till it is shut, the machines run down. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void theDearestThreeStandAndRun(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Map<Collectibles.Entry, BlockPos> at = new LinkedHashMap<>();
        at.put(MedicalCollectibles.PROGENITOR_STRAIN_CASE, h.absolutePos(new BlockPos(0, 1, 2)));
        at.put(MedicalCollectibles.ARTIFICIAL_HEART, h.absolutePos(new BlockPos(1, 1, 2)));
        at.put(MedicalCollectibles.ECMO_MACHINE, h.absolutePos(new BlockPos(2, 1, 2)));
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 0.5);
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        try {
            at.forEach((entry, pos) -> {
                level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(pos, entry.block().get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH));
                noises.clear();
                use(level, pos, player);
                h.assertTrue(active(level, pos), entry.spec().id() + " does nothing");
                h.assertTrue(level.getBlockState(pos).getLightEmission(level, pos) > 0, entry.spec().id() + " gives no light");
                h.assertTrue(noises.stream().anyMatch(noise -> noise.loudness() == entry.spec().noiseLoudness()), entry.spec().id() + " is not heard");
                List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(pos), level, pos, null);
                h.assertTrue(drops.size() == 1 && drops.getFirst().is(entry.item().get()), entry.spec().id() + " drops " + drops);
                h.assertTrue(Quality.of(drops.getFirst()) == Quality.MYTHIC, entry.spec().id() + " is " + Quality.of(drops.getFirst()));
            });
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            RaidTestPlayers.leave(player);
        }
        h.runAfterDelay(120, () -> {
            h.assertTrue(active(level, at.get(MedicalCollectibles.PROGENITOR_STRAIN_CASE)), "the case shut by itself");
            h.assertFalse(active(level, at.get(MedicalCollectibles.ARTIFICIAL_HEART)), "the heart runs on");
            h.assertFalse(active(level, at.get(MedicalCollectibles.ECMO_MACHINE)), "the ECMO runs on");
            ServerPlayer again = RaidTestPlayers.at(h, 1.5, 1, 0.5);
            try {
                use(level, at.get(MedicalCollectibles.PROGENITOR_STRAIN_CASE), again);
            } finally {
                RaidTestPlayers.leave(again);
            }
            h.assertFalse(active(level, at.get(MedicalCollectibles.PROGENITOR_STRAIN_CASE)), "the case does not shut");
            h.succeed();
        });
    }

    private static void use(ServerLevel level, BlockPos pos, ServerPlayer player) {
        level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
    }

    private static boolean active(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getValue(CollectibleBlock.ACTIVE);
    }

    // ------------------------------------------------------------------------------------------------------ measuring

    private static final int ROLLS = 600;

    /** What a lot of containers alike came to. */
    private static final class Tally {
        int containers;
        double budget, value;
        /** How many of the rolls had something of this quality, and how many things of it there were. */
        final Map<Quality, Integer> with = new EnumMap<>(Quality.class);
        final Map<Quality, Integer> things = new EnumMap<>(Quality.class);
        final Map<String, Integer> names = new HashMap<>();
        /** The chance that none of them has something of this quality. */
        final Map<Quality, Double> none = new EnumMap<>(Quality.class);

        void add(double budget, List<List<ItemStack>> rolls) {
            containers++;
            this.budget += budget;
            Map<Quality, Integer> here = new EnumMap<>(Quality.class);
            for (List<ItemStack> roll : rolls) {
                Set<Quality> seen = EnumSet.noneOf(Quality.class);
                for (ItemStack stack : roll) {
                    value += value(stack) / rolls.size();
                    Quality quality = Quality.of(stack);
                    seen.add(quality);
                    things.merge(quality, 1, Integer::sum);
                    names.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), 1, Integer::sum);
                }
                seen.forEach(quality -> here.merge(quality, 1, Integer::sum));
            }
            here.forEach((quality, times) -> with.merge(quality, times, Integer::sum));
            for (Quality quality : Quality.values()) none.merge(quality, 1 - here.getOrDefault(quality, 0) / (double) rolls.size(), (a, b) -> a * b);
        }

        String line() {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "%d\t%.0f\t%.0f", containers, budget / containers, value / containers));
            for (Quality quality : Quality.values()) line.append(String.format(Locale.ROOT, "\t%.1f%%", 100.0 * with.getOrDefault(quality, 0) / containers / ROLLS));
            return line.toString();
        }

        String whole() {
            StringBuilder line = new StringBuilder(String.format(Locale.ROOT, "%d\t%.0f", containers, value));
            for (Quality quality : Quality.values()) line.append(String.format(Locale.ROOT, "\t%.2f (%.0f%%)", things.getOrDefault(quality, 0) / (double) ROLLS, 100 * (1 - none.getOrDefault(quality, 1.0))));
            return line.toString();
        }

        String commonest() {
            return names.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .map(e -> String.format(Locale.ROOT, "%s %.3f", e.getKey(), e.getValue() / (double) ROLLS)).collect(Collectors.joining(", "));
        }
    }

    /** What the whole stack is worth. */
    private static double value(ItemStack stack) {
        double value = ItemValues.of(stack);
        if (value > 0) return value;
        return stack.getCount() * LootPool.LOADER.entries().values().stream().flatMap(pool -> pool.items().stream())
                .filter(e -> ItemStack.isSameItemSameComponents(e.item(), stack)).findFirst().map(LootByValue::worth).orElse(0.0);
    }

    /**
     * Not a test: with {@code -PlootMeasure}, and apoc-facility's jar in {@code run/mods} (apoc-trade's and apoc-medical's
     * too, for the real prices and drugs), it builds every medical building and the military base and logs what each of
     * their containers holds at tier 1, {@link #ROLLS} rolls each, by the lock and the kind of container.
     */
    @GameTest(template = EMPTY, timeoutTicks = 2000)
    public static void measureMedicalBuildings(GameTestHelper h) {
        if (System.getProperty("apoc.raid.loot_measure") != null) {
            BlockPos at = h.absolutePos(BlockPos.ZERO).offset(8000, 0, 0);
            for (String name : List.of("clinic", "triage_camp", "quarantined_building", "general_hospital", "bio_lab", "military_base")) {
                Registry<Structure> structures = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
                Optional<Holder.Reference<Structure>> structure = structures.getHolder(ResourceLocation.fromNamespaceAndPath("apoc_facility", name));
                if (structure.isEmpty()) continue;
                measure(h.getLevel(), at, name, structure.get().value());
                at = at.offset(800, 0, 0);
            }
        }
        h.succeed();
    }

    private static void measure(ServerLevel level, BlockPos at, String name, Structure structure) {
        StructureStart start = built(level, at, structure);
        if (start == null) {
            LOG.warn("MEDLOOT\t{}\tnot built", name);
            return;
        }
        Map<String, Tally> rooms = new TreeMap<>();
        Tally whole = new Tally();
        Set<BlockPos> done = new HashSet<>();
        RandomSource random = RandomSource.create(1);
        BoundingBox box = start.getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || done.contains(pos)) continue;
            List<BlockPos> blocks = SearchableBlocks.blocksOf(level, pos, state);
            if (blocks.isEmpty()) continue;
            done.addAll(blocks);
            BlockPos main = blocks.getFirst();
            ContainerType kind = ContainerTypes.get(SearchableBlocks.kindAnywhere(level, pos, state).orElseThrow()).orElseThrow();
            LootMarks marks = SearchableBlocks.marksAt(level, pos, state);
            LootByValue.Budget budget = LootByValue.Budget.of(level, main, kind, 1, marks);
            List<List<ItemStack>> rolls = new ArrayList<>();
            for (int i = 0; i < ROLLS; i++) rolls.add(LootByValue.roll(level, main, kind, 1, marks, random));
            String lock = budget.locks().stream().max(Comparator.comparingDouble(one -> LootValues.behind(Set.of(one)))).map(ResourceLocation::getPath).orElse("-");
            String block = BuiltInRegistries.BLOCK.getKey(level.getBlockState(main).getBlock()).getPath();
            rooms.computeIfAbsent(String.format(Locale.ROOT, "%.1f %s\t%s", budget.lock(), lock, block), key -> new Tally()).add(budget.total(), rolls);
            whole.add(budget.total(), rolls);
            LOG.info("MEDMARK\t{}\t{}\t{}\t{}\t{}", name, block, lock, budget.total(), main.subtract(new BlockPos(box.minX(), box.minY(), box.minZ())).toShortString());
        }
        rooms.forEach((room, tally) -> {
            LOG.info("MEDLOOT\t{}\t{}\t{}", name, room, tally.line());
            LOG.info("MEDTOP\t{}\t{}\t{}", name, room, tally.commonest());
        });
        LOG.info("MEDWHOLE\t{}\t{}", name, whole.whole());
        LOG.info("MEDALL\t{}\t{}", name, whole.commonest());
    }

    /**
     * Builds one as the world would, and has its chunks remember it. The test world is flat, its ground four blocks from
     * its bottom, and a structure's rooms that would lie lower are left out: so on ground 120 blocks higher, that is, in the air.
     */
    private static @Nullable StructureStart built(ServerLevel level, BlockPos at, Structure structure) {
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        Holder<Biome> biome = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        FlatLevelSource ground = new FlatLevelSource(new FlatLevelGeneratorSettings(Optional.empty(), biome, List.of())
                .withBiomeAndLayers(List.of(new FlatLayerInfo(120, Blocks.STONE)), Optional.empty(), biome));
        StructureStart start = structure.generate(level.registryAccess(), ground, ground.getBiomeSource(), level.getChunkSource().randomState(),
                level.getStructureManager(), level.getSeed(), new ChunkPos(at), 0, level, any -> true);
        if (!start.isValid()) return null;
        BoundingBox box = start.getBoundingBox();
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
        chunks.forEach(chunk -> level.getChunk(chunk.x, chunk.z));
        chunks.forEach(chunk -> start.placeInChunk(level, level.structureManager(), generator, level.getRandom(),
                new BoundingBox(chunk.getMinBlockX(), level.getMinBuildHeight(), chunk.getMinBlockZ(), chunk.getMaxBlockX(), level.getMaxBuildHeight(), chunk.getMaxBlockZ()), chunk));
        level.getChunk(start.getChunkPos().x, start.getChunkPos().z).setStartForStructure(structure, start);
        chunks.forEach(chunk -> level.getChunk(chunk.x, chunk.z).addReferenceForStructure(structure, start.getChunkPos().toLong()));
        return start;
    }
}
