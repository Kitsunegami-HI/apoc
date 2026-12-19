package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.collectible.CollectibleBlock;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.food.RaidFoods;
import dev.apoc.raid.food.UnstoppableDrink;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootMaterials;
import dev.apoc.raid.loot.LootPool;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests for the 6th Mythic quality, expanded materials, military rations, hand-lock water, moonshine and 3D collectibles. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class ExpansionLootGameTests {
    private static final String EMPTY = "gametest/empty";

    private ExpansionLootGameTests() {}

    /** Every expanded item is translated, tagged to the right quality, and appears in at least one loot pool. */
    @GameTest(template = EMPTY)
    public static void expandedLootIsRegisteredAndPooled(GameTestHelper h) {
        Set<Item> pooled = LootPool.LOADER.entries().values().stream()
                .flatMap(pool -> pool.items().stream().map(e -> e.item().getItem()))
                .collect(Collectors.toSet());

        for (var item : LootMaterials.ALL) {
            String key = item.get().getDescriptionId();
            h.assertTrue(Language.getInstance().has(key) && Language.getInstance().has(key + ".desc"), "missing lang for " + key);
            h.assertTrue(pooled.contains(item.get()), "material not in any loot pool: " + key);
        }
        for (var item : RaidFoods.ALL) {
            String key = item.get().getDescriptionId();
            h.assertTrue(Language.getInstance().has(key) && Language.getInstance().has(key + ".desc"), "missing lang for " + key);
            h.assertTrue(pooled.contains(item.get()), "food not in any loot pool: " + key);
        }
        for (var entry : Collectibles.ALL) {
            String key = entry.item().get().getDescriptionId();
            h.assertTrue(Language.getInstance().has(key) && Language.getInstance().has(key + ".desc"), "missing lang for " + key);
            h.assertTrue(pooled.contains(entry.item().get()), "collectible not in any loot pool: " + key);
        }

        // Check Mythic Red tier on all 6 mythic treasures including BTX PRO 9000 BLACKOUT.
        for (var mythic : List.of(Collectibles.BTX_PRO_9000, Collectibles.GOLDEN_PHONOGRAPH, Collectibles.GOLDEN_LION_STATUE,
                Collectibles.ARCANE_ORRERY, Collectibles.JEWELED_MUSIC_EGG, Collectibles.AMBER_RELIQUARY)) {
            ItemStack stack = new ItemStack(mythic.item().get());
            h.assertTrue(Quality.of(stack) == Quality.MYTHIC, mythic.spec().id() + " quality is " + Quality.of(stack));
        }
        h.assertTrue(Quality.of(new ItemStack(RaidFoods.MOONSHINE.get())) == Quality.LEGENDARY, "moonshine should be legendary");
        h.assertTrue(Quality.of(new ItemStack(RaidFoods.UNSTOPPABLE_WATER.get())) == Quality.EPIC, "unstoppable water should be epic");

        // Unlocked mythic jackpot prize rolls even behind no lock.
        RandomSource random = RandomSource.create(42);
        int jackpots = 0;
        for (int i = 0; i < 2000; i++) {
            for (ItemStack s : LootByValue.prizes(List.of("valuables"), Set.of(), random)) {
                h.assertTrue(Quality.of(s) == Quality.MYTHIC, "unlocked jackpot gave non-mythic: " + s);
                jackpots++;
            }
        }
        h.assertTrue(jackpots > 0, "expected at least one unlocked mythic jackpot in 2000 rolls");
        h.succeed();
    }

    /** Ration can is now edible, along with the new military rations; moonshine applies effects without confirmation. */
    @GameTest(template = EMPTY)
    public static void rationsAndMoonshineWork(GameTestHelper h) {
        Item rationCan = BuiltInRegistries.ITEM.get(ApocRaid.id("ration_can"));
        h.assertTrue(new ItemStack(rationCan).has(DataComponents.FOOD), "ration_can should be edible");
        h.assertTrue(new ItemStack(RaidFoods.MRE_RATION.get()).has(DataComponents.FOOD), "mre_ration should be edible");
        h.assertTrue(new ItemStack(RaidFoods.ISKRA_RATION.get()).has(DataComponents.FOOD), "iskra_ration should be edible");
        h.assertTrue(new ItemStack(RaidFoods.CONDENSED_MILK.get()).has(DataComponents.FOOD), "condensed_milk should be edible");

        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            ItemStack jar = new ItemStack(RaidFoods.MOONSHINE.get());
            jar.finishUsingItem(h.getLevel(), player);
            h.assertTrue(jar.isEmpty(), "moonshine jar should be consumed");
            h.assertTrue(player.hasEffect(MobEffects.DAMAGE_RESISTANCE), "moonshine should grant resistance");
            h.assertTrue(player.hasEffect(MobEffects.CONFUSION), "moonshine should cause dizziness");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Unstoppable water locks the player's hands for 18 seconds, blocks other actions, and refills hunger + nausea at the end. */
    @GameTest(template = EMPTY)
    public static void unstoppableWaterLocksHandsUntilDrained(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.getFoodData().setFoodLevel(2);
            player.getInventory().setItem(0, new ItemStack(RaidFoods.UNSTOPPABLE_WATER.get()));
            player.getInventory().selected = 0;

            h.assertTrue(UnstoppableDrink.start(player, InteractionHand.MAIN_HAND), "unstoppable drink did not start");
            h.assertTrue(UnstoppableDrink.isDrinking(player), "player not marked drinking");
            h.assertFalse(PlayerActionEvent.allowed(player, ApocRaid.id("test_action")), "actions should be blocked while chugging");

            // Attempt to swap away from slot 0: stepping snaps selected back to 0.
            player.getInventory().selected = 3;
            UnstoppableDrink.step(player);
            h.assertTrue(player.getInventory().selected == 0, "hotbar slot was not snapped back");
            h.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "player should be slowed while chugging");

            for (int t = 1; t < UnstoppableDrink.DURATION_TICKS; t++) {
                UnstoppableDrink.step(player);
            }
            h.assertFalse(UnstoppableDrink.isDrinking(player), "player still drinking after full duration");
            h.assertTrue(player.getInventory().getItem(0).isEmpty(), "jug was not consumed after finishing");
            h.assertTrue(player.getFoodData().getFoodLevel() == 20, "hunger was not refilled to 20");
            h.assertTrue(player.hasEffect(MobEffects.CONFUSION), "nausea not applied after chugging whole jug");
            h.assertTrue(PlayerActionEvent.allowed(player, ApocRaid.id("test_action")), "actions still blocked after finishing");
        } finally {
            UnstoppableDrink.clear(player);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Tossing the jug mid-chug (Q) puts it back in the slot it is drunk from even with a free slot before it, so the chug
     * goes on; something else tossed with no room left falls to the ground rather than vanishing.
     */
    @GameTest(template = EMPTY)
    public static void tossingTheJugDoesNotEndTheChug(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            Inventory inventory = player.getInventory();
            inventory.setItem(4, new ItemStack(RaidFoods.UNSTOPPABLE_WATER.get()));
            inventory.selected = 4;
            h.assertTrue(UnstoppableDrink.start(player, InteractionHand.MAIN_HAND), "unstoppable drink did not start");

            player.drop(false);
            UnstoppableDrink.step(player);
            h.assertTrue(inventory.getItem(4).is(RaidFoods.UNSTOPPABLE_WATER.get()),
                    "the tossed jug is not back in slot 4 but in " + inventory.findSlotMatchingItem(new ItemStack(RaidFoods.UNSTOPPABLE_WATER.get())));
            h.assertTrue(UnstoppableDrink.isDrinking(player), "tossing the jug ended the chug");

            for (int i = 0; i < inventory.items.size(); i++) {
                if (i != 4) inventory.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            }
            ItemEntity thrown = player.drop(new ItemStack(Items.DIAMOND), false);
            h.assertTrue(thrown != null && h.getLevel().getEntity(thrown.getId()) == thrown && thrown.getItem().is(Items.DIAMOND),
                    "a diamond tossed with a full inventory was lost");
            thrown.discard();
        } finally {
            UnstoppableDrink.clear(player);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Collectibles fidget in hand without accidental placement, place cleanly on sneak+use, emit NoiseEvent, and drop themselves. */
    @GameTest(template = EMPTY)
    public static void collectiblesPlacePlayMakeNoiseAndDrop(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos above = floor.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());

        ServerPlayer player = RaidTestPlayers.at(h, 2.5, 2, 1.5);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        try {
            ItemStack gpu = new ItemStack(Collectibles.BTX_PRO_9000.item().get());
            player.setItemInHand(InteractionHand.MAIN_HAND, gpu);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);

            // Normal right-click on block while NOT sneaking: fidgets in hand, does NOT place on ground.
            player.setShiftKeyDown(false);
            InteractionResult fidgetRes = gpu.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            h.assertTrue(fidgetRes.consumesAction(), "in-hand fidget did not consume action");
            h.assertTrue(level.getBlockState(above).isAir(), "collectible should not place without sneaking");
            h.assertTrue(noises.stream().anyMatch(n -> n.loudness() >= 8f), "BTX GPU fidget did not post NoiseEvent");

            // Sneak + right-click places the 3D display block cleanly.
            noises.clear();
            player.setShiftKeyDown(true);
            InteractionResult placeRes = gpu.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            h.assertTrue(placeRes.consumesAction(), "sneak+right-click did not place collectible");
            BlockState placed = level.getBlockState(above);
            h.assertTrue(placed.is(Collectibles.BTX_PRO_9000.block().get()), "placed block is " + placed);
            h.assertFalse(PlacedBlocks.isStructural(placed, level, above), "collectible should not be structural");

            // Right-clicking the placed block activates it and emits NoiseEvent.
            player.setShiftKeyDown(false);
            BlockHitResult blockHit = new BlockHitResult(Vec3.atCenterOf(above), Direction.NORTH, above, false);
            placed.useWithoutItem(level, player, blockHit);
            h.assertTrue(level.getBlockState(above).getValue(CollectibleBlock.ACTIVE), "placed BTX GPU did not toggle active");
            h.assertTrue(noises.stream().anyMatch(n -> n.loudness() >= 8f), "placed collectible did not post NoiseEvent");

            // Breaking drops itself cleanly.
            LootParams.Builder drops = new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(above))
                    .withParameter(LootContextParams.TOOL, ItemStack.EMPTY);
            List<ItemStack> dropped = level.getBlockState(above).getDrops(drops);
            h.assertTrue(dropped.size() == 1 && dropped.getFirst().is(Collectibles.BTX_PRO_9000.item().get()),
                    "collectible drop was " + dropped);
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
