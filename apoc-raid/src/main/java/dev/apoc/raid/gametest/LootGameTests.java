package dev.apoc.raid.gametest;

import dev.apoc.lib.event.RegionImpactEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.Skills;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.loot.world.WorldContainers;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.Quality;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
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

    /** Batches are global: after the default batch, take off any test player a failed test left on the server. */
    @AfterBatch(batch = "defaultBatch")
    public static void leaveLeftovers(ServerLevel level) {
        RaidTestPlayers.leaveAll();
    }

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

    /** Searches until everything in it is revealed; returns the game time it got to. */
    private static long searchAll(SearchState search, List<? extends Player> searchers, long from) {
        long now = from;
        for (int guard = 0; guard < 10_000 && !allSearched(search); guard++) search.advance(now++, searchers);
        return now;
    }

    private static boolean allSearched(SearchState search) {
        for (int i = 0; i < search.size(); i++) if (!search.visibleTo(i, null)) return false;
        return true;
    }

    private static int firstStone(SearchState search) {
        for (int i = 0; i < search.size(); i++) if (search.item(i).is(Items.STONE)) return i;
        return -1;
    }

    private static int firstEmpty(SearchState search) {
        for (int i = 0; i < search.size(); i++) if (search.item(i).isEmpty()) return i;
        return -1;
    }

    /** Nothing is rolled until a player opens it; then the loot is there but hidden, from the player and from the world; empty slots are not. */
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
            // The region state is live here: its tier decides the diamond, its depletion may leave a stone out.
            int tier = RegionQuery.get().at(h.getLevel(), h.absolutePos(AT)).tier();
            h.assertTrue(count(search, Items.STONE) >= 1 && count(search, Items.STONE) <= 3, "rolled " + count(search, Items.STONE) + " stone, not up to 3");
            h.assertTrue(count(search, Items.DIAMOND) <= (tier >= 3 ? 1 : 0), "a tier-" + tier + " region rolled " + count(search, Items.DIAMOND) + " diamonds");
            h.assertTrue(player.containerMenu instanceof SearchMenu, "the search screen did not open: " + player.containerMenu);
            SearchMenu menu = (SearchMenu) player.containerMenu;
            menu.broadcastChanges();
            for (int i = 0; i < 9; i++) {
                h.assertTrue(menu.getSlot(i).getItem().isEmpty(), "slot " + i + " shows " + menu.getSlot(i).getItem() + " before it was searched");
                boolean holds = !search.item(i).isEmpty();
                h.assertTrue(menu.getSlot(i).mayPickup(player) != holds, "slot " + i + " can be taken before it was searched");
                h.assertTrue(menu.isHidden(i) == holds, "slot " + i + " holds " + search.item(i) + ", and is marked hidden: " + menu.isHidden(i));
            }
            h.assertTrue(container.isEmpty(), "the world sees items before the search");
            h.assertTrue(h.getBlockState(AT).getAnalogOutputSignal(h.getLevel(), h.absolutePos(AT)) == 0, "a comparator reads the unsearched loot");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The search goes in order through the slots that hold something, each taking its quality's time, and past the empty ones at once. */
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
                if (search.item(i).isEmpty()) continue;
                int ticks = search.ticksToReveal(i);
                int expected = Quality.of(search.item(i)).ticks();
                h.assertTrue(ticks == expected, "slot " + i + " takes " + ticks + " ticks, not " + expected);
                for (int t = 1; t < ticks; t++) {
                    h.assertFalse(search.advance(now++, searchers), "slot " + i + " revealed after " + t + " of " + ticks + " ticks");
                    h.assertTrue(search.cursor() == i, "searching slot " + search.cursor() + " while slot " + i + " is next");
                    h.assertFalse(search.advance(now - 1, searchers), "a second step in the same tick moved the search");
                }
                h.assertTrue(search.advance(now++, searchers), "slot " + i + " not revealed after " + ticks + " ticks");
                for (int j = 0; j < search.size(); j++) {
                    h.assertTrue(search.visibleTo(j, player) == (j <= i || search.item(j).isEmpty()), "after slot " + i + ", slot " + j + " shows: "
                            + search.visibleTo(j, player));
                }
            }
            h.assertFalse(search.advance(now, searchers), "something was revealed after the last");
            h.assertTrue(search.cursor() == -1, "with everything searched, slot " + search.cursor() + " is being searched");
            SearchMenu menu = (SearchMenu) player.containerMenu;
            menu.broadcastChanges();
            for (int i = 0; i < 9; i++) {
                h.assertTrue(ItemStack.matches(menu.getSlot(i).getItem(), search.item(i)), "slot " + i + " shows " + menu.getSlot(i).getItem() + " once searched");
                h.assertFalse(menu.isHidden(i), "slot " + i + " still marked hidden");
            }
            h.assertFalse(container.isEmpty(), "the searched stone is not there for the world");
            h.assertTrue(Quality.COMMON.ticks() == 10 && Quality.LEGENDARY.ticks() == 85 && Quality.MYTHIC.ticks() == 110,
                    "qualities take " + Quality.COMMON.ticks() + "-" + Quality.MYTHIC.ticks() + " ticks, not 0.5-5.5 s");
            for (int q = 1; q < Quality.values().length; q++) {
                h.assertTrue(Quality.values()[q].ticks() > Quality.values()[q - 1].ticks(), Quality.values()[q] + " is not slower than " + Quality.values()[q - 1]);
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Empty slots show as empty at once, to anyone, with nothing to search: in what was rolled, in a save from when they
     * had to be searched, and those past the end of what a container holds.
     */
    @GameTest(template = EMPTY)
    public static void emptySlotsShowAtOnce(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            SearchState search = new SearchState();
            List<ItemStack> loot = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
            loot.set(7, new ItemStack(Items.STONE));
            search.fill(loot, 1);
            CompoundTag saved = new CompoundTag();
            search.save(saved, h.getLevel().registryAccess());
            h.assertTrue(saved.getLongArray("revealed").length == 0, "slots not searched were saved as searched");
            SearchState loaded = new SearchState();
            loaded.load(saved, h.getLevel().registryAccess());
            for (SearchState s : List.of(search, loaded)) {
                for (int i = 0; i < 9; i++) h.assertTrue(s.visibleTo(i, player) == (i != 7), "slot " + i + " shows: " + s.visibleTo(i, player));
                h.assertFalse(s.advance(1, List.of(player)), "the stone took no time");
                h.assertTrue(s.cursor() == 7, "the first slot searched is " + s.cursor() + ", not the stone's");
            }

            TestSearchable nothing = new TestSearchable();
            for (int size : new int[] {0, 9}) {
                nothing.search().fill(Collections.nCopies(size, ItemStack.EMPTY), 1);
                SearchMenu.open(player, nothing, net.minecraft.network.chat.Component.literal("nothing"));
                SearchMenu menu = (SearchMenu) player.containerMenu;
                menu.broadcastChanges();
                h.assertTrue(menu.searchCursor() == -1, size + " empty slots: searching slot " + menu.searchCursor());
                for (int i = 0; i < 9; i++) h.assertFalse(menu.isHidden(i), size + " empty slots: slot " + i + " is marked hidden");
                player.closeContainer();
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
            int stone = firstStone(search);
            int empty = firstEmpty(search);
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

    /**
     * The real path: a player with the screen open, the server sending its changes each tick. Until the search reaches
     * a stone a comparator beside it reads 0 and a hopper below takes nothing; then both see it (the search tells the
     * block its contents changed). The hopper is put down only once the comparator has spoken, as it would empty the
     * slot the comparator reads.
     */
    @GameTest(template = EMPTY, timeoutTicks = 300)
    public static void hoppersAndComparatorsWaitForTheSearch(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        BlockPos comparator = AT.east();
        h.setBlock(comparator.below(), Blocks.STONE);
        // A comparator reads the block it faces.
        h.setBlock(comparator, Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.WEST));
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        container.open(player);
        SearchMenu menu = (SearchMenu) player.containerMenu;
        SearchState search = container.search();
        BlockPos below = AT.below();
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> h.assertTrue(comparatorOutput(h, comparator) == 0, "the comparator reads unsearched loot"))
                .thenWaitUntil(() -> {
                    menu.broadcastChanges();
                    h.assertTrue(allSearched(search), "the search is not done");
                })
                .thenExecute(() -> RaidTestPlayers.leave(player))
                .thenWaitUntil(() -> h.assertTrue(comparatorOutput(h, comparator) > 0, "the comparator does not see the searched stone"))
                .thenExecute(() -> h.setBlock(below, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.NORTH)))
                .thenWaitUntil(() -> {
                    HopperBlockEntity hopper = h.getBlockEntity(below);
                    boolean took = false;
                    for (int i = 0; i < hopper.getContainerSize(); i++) took |= hopper.getItem(i).is(Items.STONE);
                    h.assertTrue(took, "the hopper has not taken a searched stone");
                })
                .thenSucceed();
    }

    private static int comparatorOutput(GameTestHelper h, BlockPos comparator) {
        return h.getLevel().getBlockEntity(h.absolutePos(comparator)) instanceof ComparatorBlockEntity c ? c.getOutputSignal() : -1;
    }

    /** A slot half searched starts over when the last searcher closes the screen, or when a tick passes with nobody searching. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void halfSearchedSlotStartsOver(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        container.open(player);
        int stone = firstStone(search);
        h.startSequence()
                .thenWaitUntil(() -> {
                    ((SearchMenu) player.containerMenu).broadcastChanges();
                    h.assertTrue(search.cursor() == stone && search.progress() >= 0.5f, "not halfway into the first stone yet");
                })
                .thenExecute(() -> {
                    player.closeContainer();
                    h.assertTrue(search.cursor() == -1 && search.progress() == 0, "closing kept the half-done slot: cursor "
                            + search.cursor() + ", progress " + search.progress());
                    h.assertFalse(search.revealed(stone), "the half-searched stone was revealed");
                    container.open(player);
                })
                .thenWaitUntil(() -> {
                    ((SearchMenu) player.containerMenu).broadcastChanges();
                    h.assertTrue(search.cursor() == stone, "the search has not come back to the stone");
                })
                .thenExecute(() -> {
                    h.assertTrue(search.progress() < 0.5f, "reopening went on from " + search.progress() + " of the stone");
                    // A gap of a tick with nobody searching also starts the slot over.
                    TestSearchable bare = new TestSearchable();
                    bare.search().fill(List.of(new ItemStack(Items.STONE)), 1);
                    List<ServerPlayer> searchers = List.of(player);
                    bare.search().advance(10, searchers);
                    bare.search().advance(11, searchers);
                    bare.search().advance(13, searchers);
                    h.assertTrue(Math.round(bare.search().progress() * bare.search().ticksToReveal(0)) == 1,
                            "after a gap the slot is " + bare.search().progress() + " done, not one step");
                    RaidTestPlayers.leave(player);
                })
                .thenSucceed();
    }

    /** Two players with it open share one search: one step a tick however often the server sends their screens, and both see what it reveals. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void twoSearchersShareOneSearch(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        ServerPlayer a = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        ServerPlayer b = RaidTestPlayers.at(h, 0.5, 1, 1.5);
        container.open(a);
        container.open(b);
        SearchMenu menuA = (SearchMenu) a.containerMenu;
        SearchMenu menuB = (SearchMenu) b.containerMenu;
        int stone = firstStone(search);
        Runnable both = () -> {
            menuA.broadcastChanges();
            menuB.broadcastChanges();
            menuA.broadcastChanges();
        };
        int[] before = {0};
        h.startSequence()
                .thenWaitUntil(() -> {
                    both.run();
                    h.assertTrue(search.cursor() == stone, "the search has not reached the stone");
                })
                .thenExecute(() -> before[0] = steps(search))
                // The next tick (two thenExecute in a row may run in one).
                .thenExecuteAfter(1, () -> {
                    both.run();
                    h.assertTrue(steps(search) == before[0] + 1, "two searchers moved the search " + (steps(search) - before[0]) + " steps in one tick");
                })
                .thenWaitUntil(() -> {
                    both.run();
                    h.assertTrue(search.revealed(stone), "the stone is not revealed yet");
                })
                .thenExecute(() -> {
                    h.assertTrue(menuA.getSlot(stone).getItem().is(Items.STONE) && menuB.getSlot(stone).getItem().is(Items.STONE),
                            "one of the two does not see the revealed stone");
                    RaidTestPlayers.leave(a);
                    RaidTestPlayers.leave(b);
                })
                .thenSucceed();
    }

    /** Ticks spent on the slot being searched. */
    private static int steps(SearchState search) {
        return search.cursor() < 0 ? 0 : Math.round(search.progress() * search.ticksToReveal(search.cursor()));
    }

    /** Neither a number-key swap nor a drag puts anything in, into an empty slot or an unsearched one. */
    @GameTest(template = EMPTY)
    public static void swapAndDragPutNothingIn(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            container.open(player);
            SearchMenu menu = (SearchMenu) player.containerMenu;
            searchAll(search, List.of(player), 0);
            int empty = firstEmpty(search);
            player.getInventory().setItem(0, new ItemStack(Items.DIRT, 3));
            menu.clicked(empty, 0, ClickType.SWAP, player);
            h.assertTrue(count(search, Items.DIRT) == 0, "a number-key swap put dirt in");
            h.assertTrue(player.getInventory().getItem(0).getCount() == 3, "the swap took dirt from the hotbar");
            menu.setCarried(new ItemStack(Items.DIRT, 2));
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, 0), ClickType.QUICK_CRAFT, player);
            menu.clicked(empty, AbstractContainerMenu.getQuickcraftMask(1, 0), ClickType.QUICK_CRAFT, player);
            menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, 0), ClickType.QUICK_CRAFT, player);
            h.assertTrue(count(search, Items.DIRT) == 0, "a drag put dirt in");
            h.assertTrue(menu.getCarried().is(Items.DIRT) && menu.getCarried().getCount() == 2, "the drag used up carried dirt: " + menu.getCarried());
            menu.setCarried(ItemStack.EMPTY);
            // A second container, not searched at all, for the unsearched case.
            h.setBlock(AT.east(), Loot.BLOCK.get());
            LootContainerBlockEntity other = h.getBlockEntity(AT.east());
            other.setType(FIXED);
            other.open(player);
            SearchMenu hiddenMenu = (SearchMenu) player.containerMenu;
            for (int slot : new int[] {firstStone(other.search()), firstEmpty(other.search())}) {
                hiddenMenu.clicked(slot, 0, ClickType.SWAP, player);
                h.assertTrue(count(other.search(), Items.DIRT) == 0, "a swap into slot " + slot + " of an unsearched container put dirt in");
                h.assertTrue(player.getInventory().getItem(0).getCount() == 3, "a swap with slot " + slot + " of an unsearched container moved the dirt");
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** It rolls again only once the region's epoch has changed, and then everything is hidden again. */
    @GameTest(template = EMPTY)
    public static void rerollsInANewEpoch(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        SearchState search = container.search();
        h.assertTrue(container.prepare(region(1, 0, 0), null), "the first opening did not roll");
        search.setItem(firstStone(search), ItemStack.EMPTY);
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

    /**
     * What stands in a building that says its tier goes by that, whatever region it is in: a container, a block of the
     * world's that is searched, and any loot table that asks for a tier. The rest of the region stays as it is.
     */
    @GameTest(template = EMPTY)
    public static void aBuildingsOwnTierCounts(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(AT), barrel = h.absolutePos(AT.east());
        RegionQuery.Info here = RegionQuery.get().at(level, at);
        // The diamond is there from tier 3 on: the building is on the other side of that from its region, whichever that is.
        int own = here.tier() < 3 ? 3 : 1, theirs = own == 3 ? 1 : 0;
        BoundingBox box = BoundingBox.fromCorners(at, barrel);
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        try {
            h.assertTrue(diamonds(level, at) == 1 - theirs, "with no building there, it does not go by its region");
            StandInBuildings.standOfTier(box, own);
            RegionQuery.Info found = Regions.forLoot(level, at);
            h.assertTrue(found.equals(new RegionQuery.Info(here.miasma(), here.depletion(), own, here.regionType(), here.surge(), here.safeZone(), here.epoch())), "in the building it is " + found);
            h.assertTrue(Regions.forLoot(level, at.above()).tier() == here.tier(), "over the building it is of its tier too");
            LootContainerBlockEntity container = container(h, FIXED);
            container.open(player);
            h.assertTrue(count(container.search(), Items.DIAMOND) == theirs, "a container in it goes by its region");
            h.setBlock(AT.east(), Blocks.BARREL);
            player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(barrel), Direction.UP, barrel, false));
            WorldContainers.Pile pile = level.getChunkAt(barrel).getData(SearchableBlocks.DATA).pile(barrel, level.getBlockState(barrel));
            h.assertTrue(pile != null && count(pile.search(), Items.DIAMOND) == theirs, "a barrel in it goes by its region");
            h.assertTrue(diamonds(level, at) == theirs, "a loot table rolled in it goes by its region");
        } finally {
            StandInBuildings.clear(level, box);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** How many diamonds {@link #FIXED}'s loot table gives at {@code pos}, rolled by itself. */
    private static int diamonds(ServerLevel level, BlockPos pos) {
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos)).create(LootContextParamSets.CHEST);
        return level.getServer().reloadableRegistries().getLootTable(ContainerTypes.get(FIXED).orElseThrow().lootTable()).getRandomItems(params).stream()
                .filter(stack -> stack.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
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
        int stone = firstStone(search);
        long now = 0;
        while (!search.revealed(stone)) search.advance(now++, searchers);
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

    /**
     * Decided item 21 through the screen itself (the view, the hidden mask, what may be taken): what a player put in is
     * shown and can be taken at once by them and their squad (here a scoreboard team); a stranger sees an unsearched slot.
     */
    @GameTest(template = EMPTY)
    public static void ownItemsThroughTheScreen(GameTestHelper h) {
        ServerPlayer owner = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer mate = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer stranger = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        PlayerTeam team = RaidTestPlayers.team(owner, mate);
        try {
            TestSearchable bag = new TestSearchable();
            bag.search().fill(Collections.nCopies(9, ItemStack.EMPTY), 1);
            bag.search().place(0, new ItemStack(Items.STONE), owner.getUUID());
            bag.search().setItem(1, new ItemStack(Items.DIAMOND));
            for (ServerPlayer viewer : List.of(owner, mate, stranger)) {
                SearchMenu.open(viewer, bag, net.minecraft.network.chat.Component.literal("bag"));
                SearchMenu menu = (SearchMenu) viewer.containerMenu;
                menu.broadcastChanges();
                boolean knows = viewer != stranger;
                h.assertTrue(menu.getSlot(0).getItem().is(Items.STONE) == knows, viewer.getScoreboardName() + " sees slot 0 as " + menu.getSlot(0).getItem());
                h.assertTrue(menu.isHidden(0) != knows, viewer.getScoreboardName() + ": slot 0 hidden is " + menu.isHidden(0));
                h.assertTrue(menu.getSlot(0).mayPickup(viewer) == knows, viewer.getScoreboardName() + ": may take slot 0 is " + menu.getSlot(0).mayPickup(viewer));
                h.assertTrue(menu.getSlot(1).getItem().isEmpty() && menu.isHidden(1), viewer.getScoreboardName() + " sees unsearched world loot");
                viewer.closeContainer();
            }
            SearchMenu.open(mate, bag, net.minecraft.network.chat.Component.literal("bag"));
            SearchMenu menu = (SearchMenu) mate.containerMenu;
            menu.clicked(0, 0, ClickType.PICKUP, mate);
            h.assertTrue(menu.getCarried().is(Items.STONE), "the squadmate could not take the owner's stone");
            h.assertTrue(bag.search().item(0).isEmpty(), "the stone is still in the bag");
        } finally {
            RaidTestPlayers.removeTeam(team, owner.server);
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(mate);
            RaidTestPlayers.leave(stranger);
        }
        h.succeed();
    }

    /** A kind no data pack defines leaves it empty but not rolled: once the kind exists, the next opening rolls. */
    @GameTest(template = EMPTY)
    public static void unknownKindRollsLater(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, ApocRaid.id("gametest/no_such_kind"));
        h.assertFalse(container.prepare(region(1, 0, 0), null), "an unknown kind rolled");
        h.assertFalse(container.rolled(), "an unknown kind counts as rolled");
        h.assertTrue(container.search().isEmpty(), "an unknown kind holds something");
        container.setType(FIXED);
        h.assertTrue(container.prepare(region(1, 0, 0), null), "the same epoch did not roll once the kind was right");
        h.assertTrue(count(container.search(), Items.STONE) == 3, "the late roll gave " + count(container.search(), Items.STONE) + " stone");
        h.succeed();
    }

    /** The client is sent the kind (for the name and creative pick-block) and the marks, never what is inside. */
    @GameTest(template = EMPTY)
    public static void clientGetsTheKindOnly(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, ApocRaid.id("safe"));
        container.prepare(region(1, 0, 0), null);
        CompoundTag tag = container.getUpdateTag(h.getLevel().registryAccess());
        h.assertTrue(tag.getString("type").equals("apoc_raid:safe"), "the update tag's kind is " + tag.getString("type"));
        // And what it keeps of its item (its loot marks), never the contents.
        h.assertTrue(java.util.Set.of("type", "components").containsAll(tag.getAllKeys()), "the update tag carries more than the kind: " + tag.getAllKeys());
        h.succeed();
    }

    /** Decided item 29: no mining it in survival, but an explosion breaks it and lets out its contents by explosionDropChance. */
    @GameTest(template = EMPTY)
    public static void minedNeverBlownUpSometimes(GameTestHelper h) {
        LootContainerBlockEntity container = container(h, FIXED);
        BlockState state = h.getBlockState(AT);
        h.assertTrue(state.getDestroySpeed(h.getLevel(), h.absolutePos(AT)) < 0, "it can be mined: hardness " + state.getDestroySpeed(h.getLevel(), h.absolutePos(AT)));
        h.assertTrue(state.getBlock().getExplosionResistance() < 10, "it resists explosions: " + state.getBlock().getExplosionResistance());
        container.prepare(region(1, 0, 0), null);
        double chance = RaidConfig.EXPLOSION_DROP_CHANCE.get();
        try {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(1.0);
            Vec3 at = h.absoluteVec(Vec3.atCenterOf(AT));
            h.getLevel().explode(null, at.x, at.y, at.z, 2f, Level.ExplosionInteraction.TNT);
        } finally {
            RaidConfig.EXPLOSION_DROP_CHANCE.set(chance);
        }
        h.assertBlockNotPresent(Loot.BLOCK.get(), AT);
        h.assertItemEntityCountIs(Items.STONE, AT, 3, 3);
        h.succeed();
    }

    /** The shipped kinds load, each with a loot table that exists. */
    @GameTest(template = EMPTY)
    public static void builtInKindsLoad(GameTestHelper h) {
        h.assertTrue(ContainerTypes.BUILT_IN.size() == 13, ContainerTypes.BUILT_IN.size() + " built-in kinds, not 13");
        for (ResourceLocation id : ContainerTypes.BUILT_IN) {
            ContainerType type = ContainerTypes.get(id).orElse(null);
            h.assertTrue(type != null, id + " did not load: " + ContainerTypes.LOADER.entries().keySet());
            LootTable table = h.getLevel().getServer().reloadableRegistries().getLootTable(type.lootTable());
            h.assertTrue(table != LootTable.EMPTY, id + " names the loot table " + type.lootTable().location() + ", which does not exist");
        }
        h.succeed();
    }

    /** A follower searches for her player at her own skill, one at a time and one step a tick, and a refill ends it. */
    @GameTest(template = EMPTY)
    public static void searchClaimsAndSkillUseTheSameCursor(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 2.5);
        Mob worker = h.spawnWithNoFreeWill(EntityType.PIG, AT);
        try {
            SearchState state = new SearchState();
            var items = List.of(new ItemStack(Items.STONE));
            state.fill(items, 1);
            Object first = new Object(), second = new Object();
            h.assertTrue(state.claim(first) && !state.claim(second), "A second worker claimed the same container");
            int plain = state.ticksToReveal(0), duration = Math.round(plain * 0.6F);
            StandInSkills.give(worker, Skills.SEARCHING, Skills.SEARCH_TIME, 0.6);
            h.assertTrue(duration < plain, "Too short a search to tell");
            for (int tick = 1; tick <= duration; tick++) {
                h.assertTrue(state.advance(tick, List.of(player), List.of(worker)) == (tick == duration), "Unexpected reveal tick");
                h.assertFalse(state.advance(tick, List.of(player)), "A second update advanced the same tick");
            }
            h.assertTrue(state.revealed(0), "Slot not revealed");
            h.assertTrue(StandInSkills.done(worker, Skills.SEARCHING) == 1 && StandInSkills.done(player, Skills.SEARCHING) == 0, "It is not her who practised it");
            state.fill(items, 1);
            h.assertTrue(!state.owns(first) && state.claim(second), "A refill kept the old session");
            state.release(first);
            h.assertTrue(state.owns(second), "Stale release stole the new session");
            state.release(second);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
