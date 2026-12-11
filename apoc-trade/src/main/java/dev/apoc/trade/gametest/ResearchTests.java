package dev.apoc.trade.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.service.Wallet;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.research.CraftingGate;
import dev.apoc.trade.research.ResearchView;
import dev.apoc.trade.research.Unlock;
import dev.apoc.trade.research.UnlockTypes;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.shelf.ShelfView;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Unlocks: research, pieces, and the recipes they gate. The ones used are {@code
 * data/apoc_trade/apoc_trade/unlock/gametest/}: the spear (three pieces, or an hour's research for two notes, a stick and
 * 50, of {@code gametest/guild}; two dead bushes make a trident), the secret (the guild's, at trust 2) and the hidden
 * (the guild's, for who has an advancement nobody has here). And the pistol, in two pieces: two copper ingots make it,
 * as two of iron make the carbine, which is no unlock's; debug sticks are guns here.
 */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class ResearchTests {
    private static final String EMPTY = "gametest/empty";
    private static final ResourceLocation GUILD = ApocTrade.id("gametest/guild");
    private static final ResourceLocation SPEAR = ApocTrade.id("gametest/spear");
    private static final ResourceLocation SECRET = ApocTrade.id("gametest/secret");
    private static final ResourceLocation HIDDEN = ApocTrade.id("gametest/hidden");
    private static final long HOUR = 3_600_000;

    private static void with(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            test.accept(player);
        } finally {
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The price of the spear's research, in the player's hands. */
    private static void afford(ServerPlayer player) {
        Unlocks.setNotes(player, 2);
        player.getInventory().add(new ItemStack(Items.STICK));
        Wallet.get().deposit(player.getUUID(), 50, ApocTrade.id("gametest"));
    }

    private static ShelfMenu open(ServerPlayer player) {
        ShelfMenu.open(player, ApocTrade.id("gametest/rations"), Optional.of(GUILD), Optional.empty(), List.of(), p -> true);
        return (ShelfMenu) player.containerMenu;
    }

    private static Optional<ResearchView> shown(GameTestHelper h, ShelfMenu menu, ResourceLocation id) {
        menu.refresh();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        ShelfView.STREAM_CODEC.encode(buf, menu.view());
        return ShelfView.STREAM_CODEC.decode(buf).research().stream().filter(r -> r.id().equals(id)).findFirst();
    }

    /** Begun at the merchant's for its price, it is done an hour later, and the player need not be there. */
    @GameTest(template = EMPTY)
    public static void researchTakesItsTime(GameTestHelper h) {
        long now = System.currentTimeMillis();
        ServerPlayer player = TestPlayers.join(h);
        try {
            TradeClock.override(() -> now);
            ShelfMenu menu = open(player);
            h.assertTrue(shown(h, menu, SPEAR).orElseThrow().wanting().isPresent(), "it can be begun for nothing");
            afford(player);
            ResearchView view = shown(h, menu, SPEAR).orElseThrow();
            h.assertTrue(view.wanting().isEmpty() && view.costs().size() == 3 && view.gives().get(0).icon().is(Items.TRIDENT), "shown as " + view);
            TradePayloads.receive(player, new TradePayloads.Research(menu.containerId, SPEAR));
            view = shown(h, menu, SPEAR).orElseThrow();
            h.assertTrue(view.doneAt().equals(Optional.of(now + HOUR)), "not begun: " + view);
            h.assertTrue(Unlocks.notes(player) == 0 && player.getInventory().isEmpty() && Accounts.get(player.server).total(player.getUUID()) == 0, "it was not paid for");
            h.assertTrue(Trust.get(player.server).traded(player.getUUID(), GUILD) == 50, "no trust for the money");
            TradeClock.override(() -> now + HOUR - 1);
            Unlocks.finish(player);
            h.assertFalse(Unlocks.has(player, SPEAR), "done early");
            TestPlayers.leave(player);
            TradeClock.override(() -> now + HOUR);
            player = TestPlayers.join(h, player.getUUID());
            h.assertFalse(Unlocks.has(player, SPEAR), "had already");
            Unlocks.finish(player);
            h.assertTrue(Unlocks.has(player, SPEAR) && Unlocks.doneAt(player, SPEAR).isEmpty(), "not done");
            h.assertTrue(shown(h, open(player), SPEAR).orElseThrow().done(), "not shown as done");
        } finally {
            TradeClock.override(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Not for too little, nor at another faction's, untrusted, two at a time, twice, or refused by another mod; and then nothing is paid. */
    @GameTest(template = EMPTY)
    public static void researchIsRefused(GameTestHelper h) {
        with(h, player -> {
            afford(player);
            Unlocks.setNotes(player, 1);
            h.assertTrue(Unlocks.research(player, GUILD, SPEAR).isPresent(), "begun with a note too few");
            h.assertTrue(player.getInventory().countItem(Items.STICK) == 1 && Accounts.get(player.server).total(player.getUUID()) == 50, "paid for nothing");
            Unlocks.setNotes(player, 2);
            h.assertTrue(Unlocks.research(player, ApocTrade.id("gametest/farm"), SPEAR).isPresent(), "begun at another faction's");
            ShelfMenu menu = open(player);
            h.assertTrue(shown(h, menu, HIDDEN).isEmpty() && Unlocks.research(player, GUILD, HIDDEN).isPresent(), "the hidden one is open");
            Component trust = Component.translatable("apoc_trade.trust.wanting", Trust.name(GUILD), 2);
            h.assertTrue(Unlocks.research(player, GUILD, SECRET).equals(Optional.of(trust)), "a stranger may begin the secret one");
            h.assertTrue(shown(h, menu, SECRET).orElseThrow().wanting().isPresent(), "nor is it said");

            Trust.get(player.server).add(player.getUUID(), GUILD, 500);
            h.assertTrue(Unlocks.research(player, GUILD, SPEAR).isEmpty(), "could not begin");
            h.assertTrue(Unlocks.research(player, GUILD, SECRET).isPresent() && shown(h, menu, SECRET).orElseThrow().wanting().isPresent(), "two at a time");
            Unlocks.give(player, SPEAR);
            afford(player);
            h.assertTrue(Unlocks.research(player, GUILD, SPEAR).isPresent() && Unlocks.notes(player) == 2, "researched again");
            TestRules.refuse(player.getUUID());
            h.assertTrue(Unlocks.research(player, GUILD, SECRET).isPresent(), "refused, yet begun");
        });
    }

    /** A price that cannot be paid in full after all is put back, the notes too: the stick is counted twice here. */
    @GameTest(template = EMPTY)
    public static void notesArePutBack(GameTestHelper h) {
        with(h, player -> {
            Unlocks.setNotes(player, 1);
            player.getInventory().add(new ItemStack(Items.STICK));
            var price = TestPlayers.parse(h, Cost.CODEC.listOf(), """
                    [{"type": "apoc_trade:notes"},
                     {"type": "apoc:items", "ingredient": {"item": "minecraft:stick"}},
                     {"type": "apoc:items", "ingredient": {"item": "minecraft:stick"}}]""");
            h.assertTrue(ShelfTrade.pay(player, price, "gametest").isPresent(), "paid");
            h.assertTrue(Unlocks.notes(player) == 1 && player.getInventory().countItem(Items.STICK) == 1, "not put back");
        });
    }

    /** Pieces add up to the whole; of several unlocks, one the player has not got. */
    @GameTest(template = EMPTY)
    public static void piecesAddUp(GameTestHelper h) {
        with(h, player -> {
            Reward piece = reward(h, "\"" + SPEAR + "\", \"pieces\": 1");
            piece.grant(player);
            piece.grant(player);
            h.assertTrue(Unlocks.pieces(player, SPEAR) == 2 && !Unlocks.has(player, SPEAR), "two of three pieces: " + Unlocks.pieces(player, SPEAR));
            piece.grant(player);
            h.assertTrue(Unlocks.pieces(player, SPEAR) == 0 && Unlocks.has(player, SPEAR), "three pieces do not make it");
            Reward either = reward(h, "[\"" + SPEAR + "\", \"" + SECRET + "\"]");
            either.grant(player);
            h.assertTrue(Unlocks.has(player, SECRET), "it gave what the player had");
            either.grant(player);
            h.assertTrue(Unlocks.unlocked(player).size() == 2, "has " + Unlocks.unlocked(player));
        });
    }

    private static Reward reward(GameTestHelper h, String unlock) {
        return TestPlayers.parse(h, Reward.CODEC, "{\"type\": \"apoc_trade:unlock\", \"unlock\": " + unlock + "}");
    }

    /** Pieces of whatever comes in pieces; and a reward that comes by chance. */
    @GameTest(template = EMPTY)
    public static void piecesMayBeOfAnything(GameTestHelper h) {
        with(h, player -> {
            Reward any = TestPlayers.parse(h, Reward.CODEC, "{\"type\": \"apoc_trade:chance\", \"chance\": 1, \"reward\": {\"type\": \"apoc_trade:unlock\", \"pieces\": 100}}");
            Reward none = TestPlayers.parse(h, Reward.CODEC, "{\"type\": \"apoc_trade:chance\", \"chance\": 0, \"reward\": {\"type\": \"apoc_trade:unlock\", \"pieces\": 100}}");
            none.grant(player);
            h.assertTrue(Unlocks.unlocked(player).isEmpty(), "it came without a chance");
            Set<ResourceLocation> inPieces = Unlock.LOADER.entries().entrySet().stream().filter(e -> e.getValue().pieces() > 1).map(Map.Entry::getKey).collect(Collectors.toSet());
            for (int i = 0; i < inPieces.size(); i++) any.grant(player);
            h.assertTrue(inPieces.contains(SPEAR) && Unlocks.unlocked(player).equals(inPieces), "got " + Unlocks.unlocked(player) + ", not " + inPieces);
            any.grant(player);
            h.assertTrue(Unlocks.unlocked(player).equals(inPieces), "more than there is");
            reward(h, "[\"apoc_trade:gametest/no_such\", \"" + SECRET + "\"]").grant(player);
            h.assertTrue(Unlocks.has(player, SECRET), "of a list, it gave what there is not");
        });
    }

    /** Where guns are had by blueprint, those that are no unlock's cannot be made, by anyone; the others as any locked recipe. */
    @GameTest(template = EMPTY)
    public static void gunsAreHadByBlueprint(GameTestHelper h) {
        ResourceLocation carbine = ApocTrade.id("gametest/rifle"), pistol = ApocTrade.id("gametest/pistol");
        MinecraftServer server = h.getLevel().getServer();
        with(h, player -> {
            AbstractContainerMenu menu = player.inventoryMenu;
            h.assertTrue(CraftingGate.banned(server).isEmpty() && makes(menu, Items.IRON_INGOT).is(Items.DEBUG_STICK), "guns cannot be made anywhere");
            try {
                TradeConfig.override(TradeConfig.Rules.DEFAULT.withGunsByBlueprint());
                h.assertTrue(CraftingGate.banned(server).equals(List.of(carbine)), "nobody can make " + CraftingGate.banned(server));
                h.assertTrue(makes(menu, Items.IRON_INGOT).isEmpty() && CraftingGate.why(player, carbine).size() == 1, "a carbine was made");
                h.assertFalse(crafter(h, Items.IRON_INGOT) || crafter(h, Items.COPPER_INGOT), "a crafter makes guns");
                h.assertTrue(makes(menu, Items.COPPER_INGOT).isEmpty() && CraftingGate.why(player, pistol).size() == 2, "a pistol without its blueprint");
                h.assertTrue(CraftingGate.locked(player).containsKey(pistol) && !CraftingGate.locked(player).containsKey(carbine), "locked: " + CraftingGate.locked(player).keySet());
                Unlocks.give(player, pistol);
                h.assertTrue(makes(menu, Items.COPPER_INGOT).is(Items.DEBUG_STICK) && !CraftingGate.locked(player).containsKey(pistol), "no pistol, for all the blueprint");
                h.assertTrue(makes(menu, Items.OAK_PLANKS).is(Items.OAK_PRESSURE_PLATE), "other things cannot be made either");
            } finally {
                TradeConfig.override(null);
            }
        });
    }

    /** In the table's grid and the player's own, a locked recipe gives nothing until it is unlocked; a crafter never makes it. */
    @GameTest(template = EMPTY)
    public static void lockedRecipesAreNotCrafted(GameTestHelper h) {
        with(h, player -> {
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> new CraftingMenu(id, inv, ContainerLevelAccess.create(h.getLevel(), player.blockPosition())),
                    Component.empty()));
            for (AbstractContainerMenu menu : List.of(player.containerMenu, player.inventoryMenu)) {
                h.assertTrue(makes(menu, Items.DEAD_BUSH).isEmpty(), "crafted without it: " + menu.getSlot(0).getItem());
                h.assertTrue(makes(menu, Items.OAK_PLANKS).is(Items.OAK_PRESSURE_PLATE), "others are locked too: " + menu.getSlot(0).getItem());
            }
            h.assertTrue(CraftingGate.why(player, SPEAR).size() == 3, "the player is told " + CraftingGate.why(player, SPEAR));
            Unlocks.give(player, SPEAR);
            for (AbstractContainerMenu menu : List.of(player.containerMenu, player.inventoryMenu)) {
                h.assertTrue(makes(menu, Items.DEAD_BUSH).is(Items.TRIDENT), "unlocked, it gives " + menu.getSlot(0).getItem());
            }
            h.assertTrue(CraftingGate.why(player, SPEAR).isEmpty(), "still told " + CraftingGate.why(player, SPEAR));
            h.assertTrue(crafter(h, Items.OAK_PLANKS) && !crafter(h, Items.DEAD_BUSH), "a crafter makes it");
        });
    }

    /** What two of {@code item}, side by side, make. */
    private static ItemStack makes(AbstractContainerMenu menu, Item item) {
        menu.getSlot(1).set(new ItemStack(item));
        menu.getSlot(2).set(new ItemStack(item));
        return menu.getSlot(0).getItem();
    }

    private static boolean crafter(GameTestHelper h, Item item) {
        return CrafterBlock.getPotentialResults(h.getLevel(), CraftingInput.of(2, 1, List.of(new ItemStack(item), new ItemStack(item)))).isPresent();
    }

    /** An operator gives and takes unlocks and notes; the condition follows. */
    @GameTest(template = EMPTY)
    public static void operatorsGiveAndTake(GameTestHelper h) {
        with(h, player -> {
            Condition has = TestPlayers.parse(h, Condition.CODEC, "{\"type\": \"apoc_trade:unlocked\", \"unlock\": \"" + SPEAR + "\"}");
            String who = TestPlayers.select(player);
            h.assertFalse(has.test(player), "has it from the start");
            TestPlayers.run(h, "apoc_trade unlock give " + who + " " + SPEAR);
            h.assertTrue(has.test(player), "not given");
            TestPlayers.run(h, "apoc_trade unlock take " + who + " " + SPEAR);
            h.assertFalse(has.test(player), "not taken");
            TestPlayers.run(h, "apoc_trade unlock give " + who + " all");
            h.assertTrue(Unlocks.unlocked(player).containsAll(Unlock.LOADER.entries().keySet()), "not all given");
            TestPlayers.run(h, "apoc_trade unlock take " + who + " all");
            TestPlayers.run(h, "apoc_trade notes set " + who + " 7");
            h.assertTrue(Unlocks.unlocked(player).isEmpty() && Unlocks.notes(player) == 7, "left with " + Unlocks.unlocked(player));
        });
    }

    /** It is all kept with the world. */
    @GameTest(template = EMPTY)
    public static void unlocksAreKept(GameTestHelper h) {
        with(h, player -> {
            Unlocks.give(player, SECRET);
            Unlocks.givePieces(player, SPEAR, 1);
            afford(player);
            h.assertTrue(Unlocks.research(player, GUILD, SPEAR).isEmpty(), "could not begin");
            new UnlockTypes.Notes(3).grant(player);
            CompoundTag saved = Unlocks.get(player.server).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag again = Unlocks.load(saved, h.getLevel().registryAccess()).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag mine = again.getCompound(player.getStringUUID());
            h.assertTrue(mine.equals(saved.getCompound(player.getStringUUID())) && mine.getInt("notes") == 3 && mine.getCompound("unlocked").contains(SECRET.toString())
                    && mine.getCompound("pieces").getInt(SPEAR.toString()) == 1 && mine.getCompound("running").contains(SPEAR.toString()), "kept: " + mine);
        });
    }

    /** What ships hangs together: the recipes are there, the factions are, and what intel is worth reads. */
    @GameTest(template = EMPTY)
    public static void whatShipsHangsTogether(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        Unlock.LOADER.entries().forEach((id, unlock) -> {
            for (ResourceLocation recipe : unlock.recipes()) h.assertTrue(server.getRecipeManager().byKey(recipe).isPresent(), id + " gates no recipe " + recipe);
            unlock.research().ifPresent(r -> h.assertTrue(Faction.LOADER.get(r.faction()).isPresent(), id + " is of no faction " + r.faction()));
        });
        Map<ResourceLocation, Resource> intel = server.getResourceManager().listResources("apoc_raid/intel", id -> id.getNamespace().equals(ApocTrade.MODID));
        h.assertTrue(intel.size() == 2, "intel: " + intel.keySet());
        intel.forEach((id, file) -> {
            try (Reader reader = file.openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                TestPlayers.parse(h, Reward.CODEC, json.getAsJsonObject().get("reward").toString());
            } catch (IOException e) {
                throw new IllegalStateException(id.toString(), e);
            }
        });
        h.assertTrue(server.reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, ApocTrade.id("intel"))) != LootTable.EMPTY, "no intel in the loot");
        h.succeed();
    }
}
