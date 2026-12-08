package dev.apoc.raid.gametest;

import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Loot containers (design doc: apoc-raid, noise and looting; decided item 21). The tests use the kind
 * {@code apoc_raid:gametest/fixed}: one row, three stone, and a diamond from tier 3 on. Players opening a container are
 * not ticked, so the tests move the search themselves, one call per tick of game time.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class LootGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation FIXED = ApocRaid.id("gametest/fixed");
    private static final BlockPos AT = new BlockPos(1, 1, 1);

    private LootGameTests() {}

    private static RegionQuery.Info region(int tier, float depletion, long epoch) {
        return new RegionQuery.Info(0, depletion, tier, Optional.empty(), SurgePhase.CALM, false, epoch);
    }

    private static LootContainerBlockEntity container(GameTestHelper h, ResourceLocation type) {
        h.setBlock(AT, Loot.BLOCK.get());
        LootContainerBlockEntity container = h.getBlockEntity(AT);
        container.setType(type);
        return container;
    }

    private static int count(SearchState search, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < search.size(); i++) if (search.item(i).is(item)) n += search.item(i).getCount();
        return n;
    }

    /** Searches until every slot is revealed; returns the game time it got to. */
    private static long searchAll(SearchState search, List<? extends Player> searchers, long from) {
        long now = from;
        for (int guard = 0; guard < 10_000; guard++) {
            boolean all = true;
            for (int i = 0; i < search.size(); i++) all &= search.revealed(i);
            if (all) break;
            search.advance(now++, searchers);
        }
        return now;
    }

    /** Nothing is rolled until a player opens it; then the loot is there but hidden, from the player and from the world. */
    @GameTest(template = EMPTY)
    public static void rollsWhenOpenedAndHides(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        h.assertFalse(container.rolled(), "rolled before anyone opened it");
        h.assertTrue(container.getContainerSize() == 0, "holds slots before anyone opened it");
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            container.open(player);
            SearchState search = container.search();
            h.assertTrue(container.rolled(), "opening did not roll");
            h.assertTrue(search.size() == 9, "one row has " + search.size() + " slots");
            h.assertTrue(count(search, Items.STONE) == 3, "rolled " + count(search, Items.STONE) + " stone, not 3");
            h.assertTrue(count(search, Items.DIAMOND) == 0, "a neutral region (tier 1) rolled the tier-3 diamond");
            h.assertTrue(player.containerMenu instanceof SearchMenu, "the search screen did not open: " + player.containerMenu);
            SearchMenu menu = (SearchMenu) player.containerMenu;
            menu.broadcastChanges();
            for (int i = 0; i < 9; i++) {
                h.assertTrue(menu.getSlot(i).getItem().isEmpty(), "slot " + i + " shows " + menu.getSlot(i).getItem() + " before it was searched");
                h.assertFalse(menu.getSlot(i).mayPickup(player), "slot " + i + " can be taken before it was searched");
                h.assertTrue(menu.isHidden(i), "slot " + i + " is not marked hidden");
            }
            h.assertTrue(container.isEmpty(), "the world sees items before the search");
            h.assertTrue(h.getBlockState(AT).getAnalogOutputSignal(h.getLevel(), h.absolutePos(AT)) == 0, "a comparator reads the unsearched loot");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The search goes slot by slot in order, each slot taking its quality's time (an empty one two ticks). */
    @GameTest(template = EMPTY)
    public static void searchRevealsInOrder(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            container.open(player);
            SearchState search = container.search();
            List<ServerPlayer> searchers = search.searchers();
            h.assertTrue(searchers.equals(List.of(player)), "the searchers are " + searchers);
            long now = 1_000;
            for (int i = 0; i < search.size(); i++) {
                int ticks = search.ticksToReveal(i);
                int expected = search.item(i).isEmpty() ? SearchState.EMPTY_SLOT_TICKS : Quality.of(search.item(i)).ticks();
                h.assertTrue(ticks == expected, "slot " + i + " takes " + ticks + " ticks, not " + expected);
                for (int t = 1; t < ticks; t++) {
                    h.assertFalse(search.advance(now++, searchers), "slot " + i + " revealed after " + t + " of " + ticks + " ticks");
                    h.assertTrue(search.cursor() == i, "searching slot " + search.cursor() + " while slot " + i + " is next");
                    h.assertFalse(search.advance(now - 1, searchers), "a second step in the same tick moved the search");
                }
                h.assertTrue(search.advance(now++, searchers), "slot " + i + " not revealed after " + ticks + " ticks");
                for (int j = 0; j < search.size(); j++) h.assertTrue(search.revealed(j) == (j <= i), "after slot " + i + ", slot " + j + " revealed: " + search.revealed(j));
            }
            SearchMenu menu = (SearchMenu) player.containerMenu;
            menu.broadcastChanges();
            for (int i = 0; i < 9; i++) {
                h.assertTrue(ItemStack.matches(menu.getSlot(i).getItem(), search.item(i)), "slot " + i + " shows " + menu.getSlot(i).getItem() + " once searched");
                h.assertFalse(menu.isHidden(i), "slot " + i + " still marked hidden");
            }
            h.assertFalse(container.isEmpty(), "the searched stone is not there for the world");
            h.assertTrue(Quality.COMMON.ticks() == 10 && Quality.LEGENDARY.ticks() == 100, "qualities take " + Quality.COMMON.ticks() + "-" + Quality.LEGENDARY.ticks() + " ticks, not 0.5-5 s");
            for (int q = 1; q < Quality.values().length; q++) {
                h.assertTrue(Quality.values()[q].ticks() > Quality.values()[q - 1].ticks(), Quality.values()[q] + " is not slower than " + Quality.values()[q - 1]);
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Things only come out: not by click, shift-click or a hopper above. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void nothingGoesIn(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            container.open(player);
            searchAll(search, search.searchers(), 0);
            SearchMenu menu = (SearchMenu) player.containerMenu;
            menu.broadcastChanges();
            int stone = -1;
            int empty = -1;
            for (int i = 0; i < 9; i++) {
                if (search.item(i).is(Items.STONE) && stone < 0) stone = i;
                if (search.item(i).isEmpty() && empty < 0) empty = i;
            }
            menu.clicked(stone, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().is(Items.STONE), "could not take a searched stone: carrying " + menu.getCarried());
            menu.clicked(empty, 0, ClickType.PICKUP, player);
            h.assertTrue(search.item(empty).isEmpty(), "a stone went into an empty slot by click");
            h.assertTrue(menu.getCarried().is(Items.STONE), "the click took the carried stone away");
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().setItem(0, new ItemStack(Items.DIRT));
            int hotbar0 = 9 + 27;
            h.assertTrue(menu.quickMoveStack(player, hotbar0).isEmpty(), "shift-click moved something");
            menu.clicked(hotbar0, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(count(search, Items.DIRT) == 0, "shift-click put dirt in");
            h.assertFalse(container.canPlaceItem(empty, new ItemStack(Items.DIRT)), "the container takes items");
        } finally {
            RaidTestPlayers.leave(player);
        }
        BlockPos above = AT.above();
        h.setBlock(above, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        HopperBlockEntity hopper = h.getBlockEntity(above);
        hopper.setItem(0, new ItemStack(Items.DIRT));
        h.runAfterDelay(40, () -> {
            h.assertTrue(hopper.getItem(0).is(Items.DIRT), "the hopper above gave its dirt away");
            h.assertTrue(count(search, Items.DIRT) == 0, "a hopper put dirt in");
            h.succeed();
        });
    }

    /** Before the search a hopper below takes nothing and a comparator reads 0; afterwards both see what was found. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void hoppersAndComparatorsWaitForTheSearch(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        BlockPos below = AT.below();
        h.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.NORTH));
        HopperBlockEntity hopper = h.getBlockEntity(below);
        container.prepare(region(1, 0, 0), null);
        // World loot needs no server player to search it: any player counts as a searcher.
        List<Player> searcher = List.of(h.makeMockPlayer(GameType.SURVIVAL));
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertTrue(hopper.isEmpty(), "the hopper took unsearched loot: " + hopper.getItem(0));
                    h.assertTrue(signal(h) == 0, "a comparator reads unsearched loot");
                    searchAll(container.search(), searcher, 0);
                    h.assertTrue(signal(h) > 0, "a comparator reads nothing after the search");
                })
                .thenWaitUntil(() -> {
                    boolean took = false;
                    for (int i = 0; i < hopper.getContainerSize(); i++) took |= hopper.getItem(i).is(Items.STONE);
                    h.assertTrue(took, "the hopper has not taken a searched stone");
                })
                .thenSucceed();
    }

    private static int signal(GameTestHelper h) {
        return h.getBlockState(AT).getAnalogOutputSignal(h.getLevel(), h.absolutePos(AT));
    }

    /** It rolls again only once the region's epoch has changed, and then everything is hidden again. */
    @GameTest(template = EMPTY)
    public static void rerollsInANewEpoch(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        h.assertTrue(container.prepare(region(1, 0, 0), null), "the first opening did not roll");
        int first = -1;
        for (int i = 0; i < search.size() && first < 0; i++) if (search.item(i).is(Items.STONE)) first = i;
        search.setItem(first, ItemStack.EMPTY);
        h.assertFalse(container.prepare(region(1, 0, 0), null), "rolled again in the same epoch");
        h.assertTrue(count(search, Items.STONE) == 2, "the taken stone came back in the same epoch");
        h.assertTrue(container.prepare(region(1, 0, 1), null), "did not roll again in a new epoch");
        h.assertTrue(count(search, Items.STONE) == 3, "the new epoch rolled " + count(search, Items.STONE) + " stone");
        for (int i = 0; i < search.size(); i++) h.assertFalse(search.revealed(i), "slot " + i + " revealed after the new roll");
        h.succeed();
    }

    /** {@code apoc_raid:region} conditions see the region's tier; depletion leaves items out. */
    @GameTest(template = EMPTY)
    public static void regionShapesTheRoll(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        container.prepare(region(3, 0, 0), null);
        h.assertTrue(count(container.search(), Items.DIAMOND) == 1, "tier 3 did not roll the tier-3 diamond");
        container.prepare(region(1, 0, 1), null);
        h.assertTrue(count(container.search(), Items.DIAMOND) == 0, "tier 1 rolled the tier-3 diamond");
        double loss = RaidConfig.DEPLETION_LOSS.get();
        try {
            RaidConfig.DEPLETION_LOSS.set(1.0);
            container.prepare(region(3, 100, 2), null);
            h.assertTrue(container.search().isEmpty(), "a fully depleted region with depletionLoss 1 still rolled something");
            RaidConfig.DEPLETION_LOSS.set(0.0);
            container.prepare(region(1, 100, 3), null);
            h.assertTrue(count(container.search(), Items.STONE) == 3, "depletionLoss 0 left stone out");
        } finally {
            RaidConfig.DEPLETION_LOSS.set(loss);
        }
        h.succeed();
    }

    /** A roll adds to its region's depletion by the value of what it gave. */
    @GameTest(template = EMPTY)
    public static void rollDepletesTheRegion(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        List<RegionImpactEvent> impacts;
        LootTestHooks.recordImpacts();
        try {
            container.prepare(region(1, 0, 0), null);
        } finally {
            impacts = LootTestHooks.stopRecording();
        }
        h.assertTrue(impacts.size() == 1, impacts.size() + " impacts for one roll");
        RegionImpactEvent impact = impacts.getFirst();
        double expected = 3 * Quality.of(new ItemStack(Items.STONE)).value() * RaidConfig.depletionPerValue();
        h.assertTrue(Math.abs(impact.depletion() - expected) < 1e-4, "the roll added " + impact.depletion() + " depletion, not " + expected);
        h.assertTrue(impact.miasma() == 0, "the roll added miasma");
        h.assertTrue(impact.region().equals(RegionPos.of(h.absolutePos(AT))), "the impact went to " + impact.region());
        h.assertTrue(impact.cause().equals(LootContainerBlockEntity.DEPLETION_CAUSE), "the impact's cause is " + impact.cause());
        h.succeed();
    }

    /** Breaking it drops what was searched; the rest is lost. */
    @GameTest(template = EMPTY)
    public static void breakingDropsOnlyTheSearched(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        container.prepare(region(1, 0, 0), null);
        SearchState search = container.search();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        List<ServerPlayer> searchers = List.of(player);
        int firstStone = -1;
        for (int i = 0; i < search.size() && firstStone < 0; i++) if (search.item(i).is(Items.STONE)) firstStone = i;
        long now = 0;
        while (!search.revealed(firstStone)) search.advance(now++, searchers);
        RaidTestPlayers.leave(player);
        h.getLevel().destroyBlock(h.absolutePos(AT), false);
        h.assertItemEntityCountIs(Items.STONE, AT, 2, 1);
        h.succeed();
    }

    /**
     * Decided item 21: what a player put in shows at once to them and their squad (here a scoreboard team, raid's own
     * squads not being there yet); anyone else searches it like world loot, and the search skips what everyone looking
     * already sees.
     */
    @GameTest(template = EMPTY)
    public static void ownAndSquadItemsShowAtOnce(GameTestHelper h) {
        ServerPlayer owner = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer mate = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer stranger = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        PlayerTeam team = RaidTestPlayers.team(owner, mate);
        try {
            SearchState search = new SearchState();
            search.fill(Collections.nCopies(9, ItemStack.EMPTY), 1);
            search.place(0, new ItemStack(Items.STONE), owner.getUUID());
            search.place(1, new ItemStack(Items.DIRT), owner.getUUID());
            search.setItem(2, new ItemStack(Items.DIAMOND));
            for (int slot : new int[] {0, 1}) {
                h.assertTrue(search.visibleTo(slot, owner), "the owner does not see what they put in slot " + slot);
                h.assertTrue(search.visibleTo(slot, mate), "a squadmate does not see what the owner put in slot " + slot);
                h.assertFalse(search.visibleTo(slot, stranger), "a stranger sees what the owner put in slot " + slot);
            }
            h.assertFalse(search.visibleTo(2, owner), "world loot shows without a search");
            h.assertFalse(search.visibleTo(0, null), "the world sees a player's item that nobody searched");

            List<ServerPlayer> squad = new ArrayList<>(List.of(owner, mate));
            search.advance(1, squad);
            h.assertTrue(search.cursor() == 2, "the squad's search starts at slot " + search.cursor() + ", not at the first world slot 2");
            search.advance(2, List.of(owner, stranger));
            h.assertTrue(search.cursor() == 0, "with a stranger looking, the search starts at slot " + search.cursor() + ", not 0");
            long now = 3;
            while (!search.revealed(0)) search.advance(now++, List.of(stranger));
            h.assertTrue(search.visibleTo(0, stranger), "a searched slot stays hidden from the stranger");
        } finally {
            RaidTestPlayers.removeTeam(team, owner.server);
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(mate);
            RaidTestPlayers.leave(stranger);
        }
        h.succeed();
    }

    /** The seven kinds load, each with a loot table that exists. */
    @GameTest(template = EMPTY)
    public static void builtInKindsLoad(GameTestHelper h) {
        h.assertTrue(ContainerTypes.BUILT_IN.size() == 7, ContainerTypes.BUILT_IN.size() + " built-in kinds, not 7");
        for (ResourceLocation id : ContainerTypes.BUILT_IN) {
            ContainerType type = ContainerTypes.get(id).orElse(null);
            h.assertTrue(type != null, id + " did not load: " + ContainerTypes.LOADER.entries().keySet());
            LootTable table = h.getLevel().getServer().reloadableRegistries().getLootTable(type.lootTable());
            h.assertTrue(table != LootTable.EMPTY, id + " names the loot table " + type.lootTable().location() + ", which does not exist");
        }
        h.succeed();
    }
}
