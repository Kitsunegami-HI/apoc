package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.corpse.MobCorpse;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.search.SearchState;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * What a player is told of what is under the crosshair ({@link SearchHints}): exactly what the server would let them
 * search, by its name, and whether they have searched it all; nothing for anything else. Creative players also see a
 * container's loot marks, and containers data makes searchable that are not here.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SearchHintGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation FIXED = ApocRaid.id("gametest/fixed");

    private SearchHintGameTests() {}

    /** A player who is not creative (GameTest players are), standing at x, y, z. */
    private static ServerPlayer survivor(GameTestHelper h, double x, double y, double z) {
        ServerPlayer player = RaidTestPlayers.at(h, x, y, z);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static SearchHints.Hint at(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        return SearchHints.at(player, h.absolutePos(pos));
    }

    /** Opens {@code pos} as a click would and searches it to the end; closes it. */
    private static void searchAll(GameTestHelper h, ServerPlayer player, BlockPos pos) {
        SearchMenu menu = ContainerPartsGameTests.click(player, h.getLevel(), h.absolutePos(pos));
        h.assertTrue(menu != null && menu.target() != null, "it did not open");
        searchAll(menu.target().search(), player);
        player.closeContainer();
    }

    private static void searchAll(SearchState search, ServerPlayer player) {
        for (long now = 1; now < 10_000 && !search.searchedFor(player); now++) search.advance(now, List.of(player));
    }

    private static void expect(GameTestHelper h, SearchHints.Hint hint, SearchHints.State state, Optional<ResourceLocation> kind, String what) {
        h.assertTrue(hint.state() == state, what + ": " + hint.state() + ", not " + state);
        kind.ifPresent(k -> h.assertTrue(hint.name().filter(ContainerType.name(k)::equals).isPresent(), what + ": called " + hint.name()));
    }

    /** A loot container: to search, then searched once all of it is; its marks only to creative players. */
    @GameTest(template = EMPTY)
    public static void lootContainers(GameTestHelper h) {
        BlockPos at = new BlockPos(1, 1, 1);
        h.setBlock(at, Loot.BLOCK.get());
        h.<LootContainerBlockEntity>getBlockEntity(at).setType(FIXED);
        ServerPlayer player = survivor(h, 1.5, 1, 2.5);
        try {
            SearchHints.Hint hint = at(h, player, at);
            expect(h, hint, SearchHints.State.SEARCH, Optional.of(FIXED), "unopened");
            h.assertTrue(hint.marks().isEmpty(), "a player who is not creative sees marks");
            searchAll(h, player, at);
            expect(h, at(h, player, at), SearchHints.State.SEARCHED, Optional.of(FIXED), "searched to the end");

            player.setGameMode(GameType.CREATIVE);
            hint = at(h, player, at);
            h.assertTrue(hint.marks().map(m -> m.getString().contains(LootMarks.number(RaidConfig.lootBudget()))).orElse(false), "creative, the marks are " + hint.marks());
            LootMarks.set(h.getBlockEntity(at), new LootMarks(Optional.of(35), Optional.of(LootMarks.Lock.NONE)));
            hint = at(h, player, at);
            h.assertTrue(hint.marks().map(m -> m.getString().contains("35")).orElse(false), "creative, marked 35, the marks are " + hint.marks());

            player.setGameMode(GameType.SPECTATOR);
            expect(h, at(h, player, at), SearchHints.State.NONE, Optional.empty(), "a spectator");
            player.setGameMode(GameType.SURVIVAL);
            player.moveTo(h.absoluteVec(new Vec3(1.5, 1, 14.5)));
            expect(h, at(h, player, at), SearchHints.State.NONE, Optional.empty(), "from far away");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Nothing for what is not searchable: stone, a chest anywhere (no data maps plain chests here). */
    @GameTest(template = EMPTY)
    public static void nothingForTheRest(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        h.setBlock(new BlockPos(2, 1, 1), Blocks.CHEST);
        ServerPlayer player = survivor(h, 1.5, 1, 2.5);
        try {
            expect(h, at(h, player, new BlockPos(1, 1, 1)), SearchHints.State.NONE, Optional.empty(), "stone");
            expect(h, at(h, player, new BlockPos(2, 1, 1)), SearchHints.State.NONE, Optional.empty(), "a chest");
            player.setGameMode(GameType.CREATIVE);
            expect(h, at(h, player, new BlockPos(2, 1, 1)), SearchHints.State.NONE, Optional.empty(), "a chest, creative");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * A world container (a barrel, which data makes searchable in the risk zone) is to search there, and searched once it
     * is; one a player placed is not, nor one at the world spawn, inside the risk distance. Creative players see those as
     * not searchable here, with their marks.
     */
    @GameTest(template = EMPTY)
    public static void worldContainers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        h.setBlock(new BlockPos(1, 1, 1), Blocks.BARREL);
        ResourceLocation kind = FIXED;
        ServerPlayer player = survivor(h, 1.5, 1, 2.5);
        try {
            expect(h, at(h, player, new BlockPos(1, 1, 1)), SearchHints.State.SEARCH, Optional.of(kind), "a world barrel");
            searchAll(h, player, new BlockPos(1, 1, 1));
            expect(h, at(h, player, new BlockPos(1, 1, 1)), SearchHints.State.SEARCHED, Optional.of(kind), "a world barrel searched");

            // A player's barrel.
            h.setBlock(new BlockPos(2, 0, 2), Blocks.STONE);
            ItemStack barrel = new ItemStack(Items.BARREL);
            player.setItemInHand(InteractionHand.MAIN_HAND, barrel);
            BlockPos below = h.absolutePos(new BlockPos(2, 0, 2));
            barrel.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false)));
            h.assertBlockPresent(Blocks.BARREL, new BlockPos(2, 1, 2));
            expect(h, at(h, player, new BlockPos(2, 1, 2)), SearchHints.State.NONE, Optional.empty(), "a player's barrel");
            player.setGameMode(GameType.CREATIVE);
            SearchHints.Hint hint = at(h, player, new BlockPos(2, 1, 2));
            expect(h, hint, SearchHints.State.ELSEWHERE, Optional.of(kind), "a player's barrel, creative");
            h.assertTrue(hint.marks().isPresent(), "a player's barrel shows a creative player no marks");
            player.setGameMode(GameType.SURVIVAL);

            if (RaidConfig.riskMinDistance() > 0) {
                BlockPos spawn = level.getSharedSpawnPos().above(80);
                BlockState was = level.getBlockState(spawn);
                level.setBlock(spawn, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
                try {
                    player.moveTo(Vec3.atCenterOf(spawn).add(0, 1, 0));
                    h.assertTrue(SearchHints.at(player, spawn).state() == SearchHints.State.NONE, "a barrel at spawn, inside the risk distance, is to search");
                    player.setGameMode(GameType.CREATIVE);
                    h.assertTrue(SearchHints.at(player, spawn).state() == SearchHints.State.ELSEWHERE, "a barrel at spawn is not shown to a creative player");
                } finally {
                    level.setBlock(spawn, was, Block.UPDATE_ALL);
                }
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A part of a bigger container is told of as its main block is: a blast furnace on a smoker. */
    @GameTest(template = EMPTY)
    public static void partsAreTheirContainer(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Blocks.SMOKER);
        h.setBlock(new BlockPos(1, 2, 1), Blocks.BLAST_FURNACE);
        ServerPlayer player = survivor(h, 1.5, 1, 2.5);
        try {
            expect(h, at(h, player, new BlockPos(1, 2, 1)), SearchHints.State.SEARCH, Optional.of(FIXED), "the top of a pair");
            searchAll(h, player, new BlockPos(1, 1, 1));
            expect(h, at(h, player, new BlockPos(1, 2, 1)), SearchHints.State.SEARCHED, Optional.of(FIXED), "the top of a pair searched from below");
            h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
            expect(h, at(h, player, new BlockPos(1, 2, 1)), SearchHints.State.NONE, Optional.empty(), "the top of a pair alone");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A player is answered a few times a tick at most; the rest go unanswered, and the next tick they may ask again. */
    @GameTest(template = EMPTY)
    public static void asksAreRationed(GameTestHelper h) {
        ServerPlayer player = survivor(h, 1.5, 1, 1.5);
        for (int i = 0; i < SearchHints.ASKS_PER_TICK; i++) h.assertTrue(SearchHints.mayAsk(player), "ask " + i + " was dropped");
        h.assertFalse(SearchHints.mayAsk(player), "one ask too many was answered");
        h.runAfterDelay(1, () -> {
            try {
                h.assertTrue(SearchHints.mayAsk(player), "the next tick the player may not ask");
            } finally {
                RaidTestPlayers.leave(player);
            }
            h.succeed();
        });
    }

    /** Asked of a block in a chunk not loaded, the answer is nothing, and the chunk stays unloaded. */
    @GameTest(template = EMPTY)
    public static void nothingUnloadedIsLoaded(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ServerPlayer player = survivor(h, 1.5, 1, 1.5);
        try {
            BlockPos far = h.absolutePos(new BlockPos(1, 1, 1)).offset(20_000, 0, 0);
            h.assertFalse(level.isLoaded(far), "the far block is loaded already");
            h.assertTrue(SearchHints.at(player, far).state() == SearchHints.State.NONE, "a block not loaded is told of");
            h.assertFalse(level.isLoaded(far), "asking loaded the far block's chunk");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A monster's corpse is to search, then searched; nothing once it is gone. */
    @GameTest(template = EMPTY)
    public static void mobCorpses(GameTestHelper h) {
        MobCorpse corpse = new MobCorpse(Corpses.MOB.get(), h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        corpse.moveTo(at.x, at.y, at.z);
        corpse.search().fill(List.of(new ItemStack(Items.STONE), ItemStack.EMPTY), 1);
        h.getLevel().addFreshEntity(corpse);
        ServerPlayer player = survivor(h, 1.5, 1, 3.5);
        try {
            SearchHints.Hint hint = SearchHints.of(player, corpse);
            h.assertTrue(hint.state() == SearchHints.State.SEARCH && hint.name().isPresent(), "a monster's corpse is " + hint);
            searchAll(corpse.search(), player);
            h.assertTrue(SearchHints.of(player, corpse).state() == SearchHints.State.SEARCHED, "searched, it is " + SearchHints.of(player, corpse));
            corpse.discard();
            h.assertTrue(SearchHints.of(player, corpse).state() == SearchHints.State.NONE, "gone, it is " + SearchHints.of(player, corpse));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A player's corpse is to search for its owner, and nothing for a stranger while it is theirs alone. */
    @GameTest(template = EMPTY)
    public static void playersCorpses(GameTestHelper h) {
        ServerPlayer owner = survivor(h, 1.5, 1, 1.5);
        ServerPlayer stranger = survivor(h, 2.5, 1, 2.5);
        try {
            owner.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseTestHooks.record();
            owner.kill();
            Entity corpse = null;
            for (CorpseEvent e : CorpseTestHooks.stop()) {
                if (e instanceof CorpseEvent.Created created) corpse = created.level().getEntity(created.corpseId());
            }
            h.assertTrue(corpse instanceof CorpseEntity, "no corpse");
            ServerPlayer back = RaidTestPlayers.relog(owner);
            back.moveTo(h.absoluteVec(new Vec3(1.5, 1, 2.5)));
            h.assertTrue(SearchHints.of(back, corpse).state() != SearchHints.State.NONE, "its owner is told nothing of it");
            if (RaidConfig.corpsePrivateMinutes() > 0) {
                h.assertTrue(SearchHints.of(stranger, corpse).state() == SearchHints.State.NONE, "a stranger is told to search it while it is private");
            }
            RaidTestPlayers.leave(back);
        } finally {
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(stranger);
        }
        h.succeed();
    }
}
