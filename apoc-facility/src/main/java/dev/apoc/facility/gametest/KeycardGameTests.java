package dev.apoc.facility.gametest;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.commercial.TallMachineBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.ContainerBlock;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.IndustrialShelfBlock;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.FacilityKeycardItem;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.site.KeycardDrop;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.DimensionPadding;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Where keycards are come by ({@link KeycardDrop}): in every container of every sort of building, each built far off. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class KeycardGameTests {
    private static final String EMPTY = "gametest/empty", BATCH = "keycards";
    private static final String NONE = "no lock", GREEN = "military_common", YELLOW = "military_hospital", BLUE = "modern_base", RED = "bunker_core",
            PURPLE = "magitech_containment", STORAGE = "military_storage", ARMORY = "military_armory",
            IND_OPS = "industrial_ops", IND_CUSTOMS = "industrial_customs", IND_DIRECTOR = "industrial_director";
    /** Rolls enough for one in three hundred and thirty-three (the mall's yellow card) to turn up: that it does not is one in 10^26. */
    private static final int ROLLS = 20000;

    private KeycardGameTests() {}

    /** The containers behind one sort of lock: how many the building has, and the cards that may be in each, with the chance. */
    private record Room(int containers, Map<? extends Supplier<? extends Item>, Double> cards) {
        Map<Item, Double> odds() {
            return cards.entrySet().stream().collect(Collectors.toMap(e -> e.getKey().get(), Map.Entry::getValue));
        }
    }

    private static final Room NOTHING = new Room(0, Map.of());

    private static Room room(int containers) {
        return new Room(containers, Map.of());
    }

    /** The operators' {@code givecard} knows every card there is, the ticket and the badges too, and refuses what is none. */
    @GameTest(template = EMPTY)
    public static void everyCardCanBeGiven(GameTestHelper h) {
        ServerPlayer player = h.makeMockServerPlayerInLevel();
        var server = h.getLevel().getServer();
        var source = player.createCommandSourceStack().withPermission(2).withSuppressedOutput();
        Set<Item> cards = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof FacilityKeycardItem).collect(Collectors.toSet());
        cards.add(FacilityItems.UNDERGROUND_WHITE_KEYCARD.get());
        try {
            for (String tier : List.of("white", "green", "yellow", "blue", "red", "purple", "black", "worker", "customs", "master")) {
                server.getCommands().performPrefixedCommand(source, "apoc_facility givecard @s " + tier + " none");
            }
            Set<Item> given = player.getInventory().items.stream().filter(s -> !s.isEmpty()).map(ItemStack::getItem).collect(Collectors.toSet());
            h.assertTrue(given.equals(cards), "given " + given + " of " + cards);
            player.getInventory().clearContent();
            server.getCommands().performPrefixedCommand(source, "apoc_facility givecard @s golden none");
            h.assertTrue(player.getInventory().isEmpty(), "a card there is not: " + player.getInventory().items);
        } finally {
            h.getLevel().getServer().getPlayerList().remove(player);
        }
        h.succeed();
    }

    /** In the base: the doors up to the blue one, each with the card to the next behind it. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theBaseLeadsFromGreenToRed(GameTestHelper h) {
        check(h, 0, "military_base", "military_base/woodland/start", "base_anchor", Map.of(
                NONE, new Room(28, Map.of(FacilityItems.MILITARY_GREEN_KEYCARD, 0.06, FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.02)),
                GREEN, new Room(3, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.3)),
                YELLOW, new Room(2, Map.of(FacilityItems.BASE_BLUE_KEYCARD, 0.25)),
                BLUE, new Room(5, Map.of(FacilityItems.BUNKER_RED_KEYCARD, 0.5)),
                STORAGE, room(3), ARMORY, room(4)));
        h.succeed();
    }

    /** In the bunker: the red card to its core, and the purple one in it. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theBunkerLeadsFromRedToPurple(GameTestHelper h) {
        check(h, 1, "bunker", "bunker/woodland/start", "bunker_anchor", Map.of(
                NONE, new Room(53, Map.of(FacilityItems.BUNKER_RED_KEYCARD, 0.02)),
                RED, new Room(5, Map.of(FacilityItems.CONTAINMENT_PURPLE_KEYCARD, 0.35)),
                PURPLE, room(4), STORAGE, room(6), ARMORY, room(5)));
        h.succeed();
    }

    /** In the general hospital: the yellow card about it and in its storeroom, and the blue one behind the yellow door. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theHospitalLeadsFromYellowToBlue(GameTestHelper h) {
        check(h, 7, "general_hospital", "general_hospital/woodland/start", "hospital_anchor", Map.of(
                NONE, new Room(30, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.02)),
                STORAGE, new Room(4, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.3)),
                YELLOW, new Room(5, Map.of(FacilityItems.BASE_BLUE_KEYCARD, 0.25)),
                BLUE, room(4), ARMORY, room(4)));
        h.succeed();
    }

    /** In the bio-lab: the yellow card as in the hospital, the red one behind the yellow door and the purple behind the red. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theBioLabLeadsFromYellowToPurple(GameTestHelper h) {
        check(h, 8, "bio_lab", "bio_lab/woodland/start", "biolab_anchor", Map.of(
                NONE, new Room(17, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.02)),
                STORAGE, new Room(4, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.3)),
                YELLOW, new Room(5, Map.of(FacilityItems.BUNKER_RED_KEYCARD, 0.35)),
                RED, new Room(5, Map.of(FacilityItems.CONTAINMENT_PURPLE_KEYCARD, 0.35)),
                PURPLE, room(5)));
        h.succeed();
    }

    /**
     * In the mall: the yellow card about it, seldom in each of its many containers, and in its storeroom; the blue one behind
     * the yellow door (the pharmacy), the red one behind the blue (the gun shop). Nothing behind the red door or the armoury's.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theMallLeadsFromYellowToRed(GameTestHelper h) {
        check(h, 9, "mega_mall", "mega_mall/woodland/start", "mall_anchor", Map.of(
                NONE, new Room(304, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.003)),
                STORAGE, new Room(3, Map.of(FacilityItems.HOSPITAL_YELLOW_KEYCARD, 0.3)),
                YELLOW, new Room(4, Map.of(FacilityItems.BASE_BLUE_KEYCARD, 0.25)),
                BLUE, new Room(4, Map.of(FacilityItems.BUNKER_RED_KEYCARD, 0.5)),
                RED, room(6), ARMORY, room(3)));
        h.succeed();
    }

    /** In the small coastal buildings: the worker card everywhere, including the lighthouse's storeroom. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theSmallCoastalBuildingsHaveTheWorkerCard(GameTestHelper h) {
        check(h, 10, "fishing_pier", "fishing_pier/start", null, Map.of(
                NONE, new Room(11, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04))));
        check(h, 11, "coastal_lighthouse", "coastal_lighthouse/start", null, Map.of(
                NONE, new Room(13, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04)),
                STORAGE, new Room(3, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04))));
        h.succeed();
    }

    /** In the cargo wharf: the worker card about it, and the customs card behind the worker door. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theCargoWharfLeadsFromWorkerToCustoms(GameTestHelper h) {
        check(h, 12, "cargo_wharf", "cargo_wharf/start", "wharf_anchor", Map.of(
                NONE, new Room(35, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.03)),
                IND_OPS, new Room(5, Map.of(FacilityItems.INDUSTRIAL_CUSTOMS_CARD, 0.3))));
        h.succeed();
    }

    /** In the container port: worker -> customs -> master card, with nothing behind the director door. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theContainerPortLeadsFromWorkerToMaster(GameTestHelper h) {
        check(h, 13, "container_port", "container_port/start", "port_anchor", Map.of(
                NONE, new Room(134, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.03)),
                IND_OPS, new Room(7, Map.of(FacilityItems.INDUSTRIAL_CUSTOMS_CARD, 0.3)),
                IND_CUSTOMS, new Room(5, Map.of(FacilityItems.INDUSTRIAL_MASTER_CARD, 0.35)),
                IND_DIRECTOR, room(6)));
        h.succeed();
    }

    /** In the small factories: the worker badge everywhere, including the substation's storeroom. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theSmallFactoriesHaveTheWorkerCard(GameTestHelper h) {
        check(h, 14, "town_workshop", "town_workshop/start", null, Map.of(
                NONE, new Room(12, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04))));
        check(h, 15, "relay_substation", "relay_substation/start", null, Map.of(
                NONE, new Room(17, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04)),
                STORAGE, new Room(3, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.04))));
        h.succeed();
    }

    /** In the precision assembly plant: the worker badge about it, and the customs badge behind the worker door. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theAssemblyPlantLeadsFromWorkerToCustoms(GameTestHelper h) {
        check(h, 16, "assembly_plant", "assembly_plant/start", "assembly_plant_anchor", Map.of(
                NONE, new Room(40, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.03)),
                IND_OPS, new Room(6, Map.of(FacilityItems.INDUSTRIAL_CUSTOMS_CARD, 0.3))));
        h.succeed();
    }

    /** In the chemical plant: worker -> customs -> master badge, with nothing behind the director door. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theChemicalPlantLeadsFromWorkerToMaster(GameTestHelper h) {
        check(h, 17, "chemical_plant", "chemical_plant/start", "chemical_plant_anchor", Map.of(
                NONE, new Room(108, Map.of(FacilityItems.INDUSTRIAL_WORKER_CARD, 0.03)),
                IND_OPS, new Room(8, Map.of(FacilityItems.INDUSTRIAL_CUSTOMS_CARD, 0.3)),
                IND_CUSTOMS, new Room(6, Map.of(FacilityItems.INDUSTRIAL_MASTER_CARD, 0.35)),
                IND_DIRECTOR, room(6)));
        h.succeed();
    }

    /** In the small ones: the first card, whether the room is locked or not; but none in a safehouse. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 400)
    public static void theSmallBuildingsHaveTheFirst(GameTestHelper h) {
        int nth = 2;
        for (String kind : List.of("watch_outpost", "road_outpost", "small_camp", "strongpoint", "safehouse")) {
            check(h, nth++, kind, kind + "/woodland", null, null);
        }
        h.succeed();
    }

    /** A card is never behind the door it opens, though its file says nothing of doors. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void noCardIsBehindItsOwnDoor(GameTestHelper h) {
        Site site = new Site(ApocFacility.id("site/test"), "T0T-00", ApocFacility.id("military_base"), new BoundingBox(BlockPos.ZERO));
        KeycardDrop anywhere = new KeycardDrop(FacilityItems.MILITARY_GREEN_KEYCARD.get(), List.of(site.kind()), Optional.empty(), 1);
        h.assertTrue(anywhere.fits(site, Set.of()), "it is not where there is no door");
        h.assertTrue(anywhere.fits(site, Set.of(lock(YELLOW, LockMode.KEYCARD_ONLY))), "it is not behind another door");
        h.assertTrue(anywhere.fits(site, Set.of(lock(GREEN, LockMode.KEY_ONLY))), "it is not behind a door that takes a key alone");
        h.assertFalse(anywhere.fits(site, Set.of(lock(YELLOW, LockMode.KEYCARD_ONLY), lock(GREEN, LockMode.EITHER))), "it is behind its own door");
        KeycardDrop unlocked = new KeycardDrop(anywhere.card(), anywhere.structures(), Optional.of(List.of()), 1);
        // A door that is for one building and names no category is locked all the same.
        h.assertFalse(unlocked.fits(site, Set.of(new AccessLock(Optional.of(ApocFacility.id("here")), List.of(), LockMode.KEY_ONLY, 0))), "behind a lock it is where there is none");
        h.succeed();
    }

    private static AccessLock lock(String category, LockMode mode) {
        return new AccessLock(Optional.empty(), List.of(ApocFacility.id(category)), mode, 0);
    }

    /** The files name cards and buildings there are, the desert's with the woodland's. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theFilesNameWhatThereIs(GameTestHelper h) {
        Set<ResourceLocation> structures = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).keySet();
        KeycardDrop.LOADER.entries().forEach((id, drop) -> {
            h.assertTrue(drop.card() instanceof FacilityKeycardItem, id + " is of no keycard: " + drop.card());
            for (ResourceLocation kind : drop.structures()) {
                ResourceLocation twin = kind.withPath(path -> path.endsWith("_desert") ? path.substring(0, path.length() - "_desert".length()) : path + "_desert");
                h.assertTrue(structures.contains(kind), id + " names no structure: " + kind);
                if (structures.contains(twin)) {
                    h.assertTrue(drop.structures().contains(twin), id + " has " + kind + " but not " + twin);
                }
            }
        });
        h.succeed();
    }

    /** Keys stay rare; white card is epic; green/yellow/blue are legendary; red/purple/black are mythic. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void keycardQualityTagsMatchTiers(GameTestHelper h) {
        var rare = net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_raid", "quality/rare"));
        var epic = net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_raid", "quality/epic"));
        var legendary = net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_raid", "quality/legendary"));
        var mythic = net.minecraft.tags.TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("apoc_raid", "quality/mythic"));

        h.assertTrue(new ItemStack(FacilityItems.STOREROOM_KEY.get()).is(rare), "storeroom key not rare");
        h.assertTrue(new ItemStack(FacilityItems.ARMORY_KEY.get()).is(rare), "armory key not rare");
        h.assertTrue(new ItemStack(FacilityItems.UNDERGROUND_WHITE_KEYCARD.get()).is(epic), "white card not epic");
        h.assertTrue(new ItemStack(FacilityItems.MILITARY_GREEN_KEYCARD.get()).is(legendary), "green card not legendary");
        h.assertTrue(new ItemStack(FacilityItems.HOSPITAL_YELLOW_KEYCARD.get()).is(legendary), "yellow card not legendary");
        h.assertTrue(new ItemStack(FacilityItems.BASE_BLUE_KEYCARD.get()).is(legendary), "blue card not legendary");
        h.assertTrue(new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get()).is(mythic), "red card not mythic");
        h.assertTrue(new ItemStack(FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get()).is(mythic), "purple card not mythic");
        h.assertTrue(new ItemStack(FacilityItems.UNDERGROUND_BLACK_KEYCARD.get()).is(mythic), "black card not mythic");
        h.assertTrue(new ItemStack(FacilityItems.INDUSTRIAL_WORKER_CARD.get()).is(epic), "industrial worker card not epic");
        h.assertTrue(new ItemStack(FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get()).is(legendary), "industrial customs card not legendary");
        h.assertTrue(new ItemStack(FacilityItems.INDUSTRIAL_MASTER_CARD.get()).is(mythic), "industrial master card not mythic");
        h.succeed();
    }

    /**
     * Builds a {@code kind} of building and looks in all its containers: what may be in each, and what is, rolled over and over.
     *
     * @param rooms what is behind its locks; null: the first card anywhere, or nothing in a safehouse
     */
    private static void check(GameTestHelper h, int nth, String kind, String pool, String anchor, Map<String, Room> rooms) {
        ServerLevel level = h.getLevel();
        Map<String, Integer> containers = new TreeMap<>();
        BoundingBox box = build(h, nth, kind, pool, anchor);
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (!isContainer(level.getBlockState(p))) continue;
            BlockPos at = p.immutable();
            Site site = Sites.at(level, at).orElseThrow(() -> new AssertionError("a container of the " + kind + " is in no site: " + at));
            h.assertTrue(site.kind().equals(ApocFacility.id(kind)), "the " + kind + " is a " + site.kind());
            String behind = SiteKeys.locksRound(level, site, at).stream().flatMap(lock -> lock.allowedCategories().stream()).map(ResourceLocation::getPath)
                    .collect(Collectors.toCollection(TreeSet::new)).stream().collect(Collectors.collectingAndThen(Collectors.joining(" "), s -> s.isEmpty() ? NONE : s));
            Map<Item, Double> odds = rooms != null ? rooms.getOrDefault(behind, NOTHING).odds()
                    : kind.equals("safehouse") ? Map.of() : Map.of(FacilityItems.MILITARY_GREEN_KEYCARD.get(), 0.04);
            Map<Item, Double> found = KeycardDrop.at(level, at).stream().collect(Collectors.toMap(KeycardDrop::card, KeycardDrop::chance));
            h.assertTrue(found.equals(odds), "in the " + kind + ", behind " + behind + ": " + found + ", not " + odds);
            // Every one of a room is alike, so one of them is rolled.
            if (containers.merge(behind, 1, Integer::sum) == 1) {
                Set<Item> rolled = rolled(level, at, odds.keySet());
                h.assertTrue(rolled.equals(odds.keySet()), "in the " + kind + ", behind " + behind + " there lay " + rolled + ", not " + odds.keySet());
            }
        }
        if (rooms == null) {
            h.assertFalse(containers.isEmpty(), "the " + kind + " has no container");
        } else {
            Map<String, Integer> counts = new TreeMap<>();
            rooms.forEach((behind, room) -> counts.put(behind, room.containers));
            h.assertTrue(containers.equals(counts), "the " + kind + "'s containers are " + containers + ", not " + counts);
        }
    }

    /** The keycards in chests' worth of loot rolled at {@code at}: at least twenty, until all those {@code wanted} turned up. */
    private static Set<Item> rolled(ServerLevel level, BlockPos at, Set<Item> wanted) {
        LootTable chest = level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        Set<Item> cards = new HashSet<>();
        for (int i = 0; i < ROLLS && (i < 20 || !cards.containsAll(wanted)); i++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(at)).create(LootContextParamSets.CHEST);
            for (ItemStack stack : chest.getRandomItems(params)) {
                if (stack.getItem() instanceof FacilityKeycardItem) cards.add(stack.getItem());
            }
        }
        return cards;
    }

    /** What raid lets players search. */
    static boolean isContainer(BlockState state) {
        if (state.is(MilitaryBlocks.INDUSTRIAL_SHELF.get())
                || state.is(MedicalBlocks.PHARMACY_GLASS_CABINET.get())
                || state.is(CommercialBlocks.SUPERMARKET_SHELF.get())
                || state.is(CommercialBlocks.HARDWARE_SHELF.get())
                || state.is(CommercialBlocks.ELECTRONICS_SHELF.get())
                || state.is(CoastalBlocks.CARGO_RACK.get())) {
            return state.getValue(IndustrialShelfBlock.CONDITION) == IndustrialShelfBlock.Condition.STOCKED;
        }
        if (state.getBlock() instanceof TallMachineBlock) return state.getValue(TallMachineBlock.HALF) == DoubleBlockHalf.LOWER;
        if (state.getBlock() instanceof BigContainerBlock big) return state.getValue(big.part()) == big.main();
        if (state.getBlock() instanceof ContainerBlock) {
            return !state.hasProperty(Look.SHELF.property()) || state.getValue(Look.SHELF.property()) == Look.Condition.STOCKED;
        }
        return List.<Supplier<? extends Block>>of(MilitaryBlocks.EQUIPMENT_CRATE, MilitaryBlocks.AMMO_CRATE, MilitaryBlocks.WEAPON_CASE_LEFT,
                MilitaryBlocks.TRANSIT_CASE, MilitaryBlocks.TALL_LOCKER_BOTTOM, MilitaryBlocks.STEEL_FOOTLOCKER, MilitaryBlocks.FIRST_AID_KIT,
                MilitaryBlocks.RATION_BOX, MilitaryBlocks.AMMO_SHELF, MilitaryBlocks.MEDICINE_CABINET,
                MilitaryBlocks.STEEL_WARDROBE, MedicalBlocks.MEDICAL_REFRIGERATOR, MedicalBlocks.CRASH_CART,
                MedicalBlocks.MEDICAL_FILE_CABINET,
                CommercialBlocks.CHEST_FREEZER, CommercialBlocks.CASH_REGISTER_COUNTER, CommercialBlocks.COMMERCIAL_SAFE,
                CommercialBlocks.PALLET_CARGO, CoastalBlocks.INDUSTRIAL_TOOLBOX, CoastalBlocks.MECHANICAL_PARTS_CRATE,
                CoastalBlocks.MARINE_JUNCTION_CABINET, CoastalBlocks.SHIPPING_CRATE, CoastalBlocks.EXPORT_SUPPLY_PALLET,
                CoastalBlocks.CREW_LOCKER, CoastalBlocks.CUSTOMS_FILE_CABINET, CoastalBlocks.CONTRABAND_CASE).stream().anyMatch(block -> state.is(block.get()));
    }

    /** Builds a {@code kind} of building, high enough to dig down from, with the chunks remembering it, and says where it is. */
    static BoundingBox build(GameTestHelper h, int nth, String kind, String pool, String anchor) {
        ServerLevel level = h.getLevel();
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id(kind)));
        ChunkPos at = new ChunkPos(300 + 16 * nth, 300);
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        Structure.GenerationContext context = new Structure.GenerationContext(level.registryAccess(), generator, generator.getBiomeSource(),
                level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, level, biome -> true);
        PiecesContainer pieces = JigsawPlacement.addPieces(context, level.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL).getHolderOrThrow(
                        ResourceKey.create(Registries.TEMPLATE_POOL, ApocFacility.id(pool))), Optional.ofNullable(anchor).map(ApocFacility::id), 7,
                new BlockPos(at.getMinBlockX(), 80, at.getMinBlockZ()), false, Optional.empty(), 116, PoolAliasLookup.EMPTY, DimensionPadding.ZERO,
                LiquidSettings.APPLY_WATERLOGGING).orElseThrow(() -> new AssertionError("no " + kind)).getPiecesBuilder().build();
        StructureStart start = new StructureStart(structure, at, 0, pieces);
        BoundingBox box = pieces.calculateBoundingBox();
        ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())), new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).forEach(c -> {
            start.placeInChunk(level, level.structureManager(), generator, level.getRandom(), new BoundingBox(c.getMinBlockX(), level.getMinBuildHeight(),
                    c.getMinBlockZ(), c.getMaxBlockX(), level.getMaxBuildHeight(), c.getMaxBlockZ()), c);
            level.getChunk(c.x, c.z).addReferenceForStructure(structure, at.toLong());
        });
        level.getChunk(at.x, at.z).setStartForStructure(structure, start);
        return box;
    }
}
