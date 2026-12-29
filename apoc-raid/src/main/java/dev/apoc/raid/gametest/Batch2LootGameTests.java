package dev.apoc.raid.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.Wallet;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.arcade.ArcadeLoot;
import dev.apoc.raid.arcade.ArcadeSession;
import dev.apoc.raid.arcade.PachinkoBlockEntity;
import dev.apoc.raid.arcade.PocketMcGame;
import dev.apoc.raid.arcade.PocketWorldData;
import dev.apoc.raid.arcade.TheWorldConsoleBlockEntity;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.collectible.CursedClock;
import dev.apoc.raid.collectible.MangoBoxStealth;
import dev.apoc.raid.collectible.RipeMangoBoxBlock;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.food.RaidFoods;
import dev.apoc.raid.noise.Gunshots;
import dev.apoc.raid.search.Quality;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** GameTests for Batch 2 meme foods, Class-6 bowl helmet, 2-tall stealth mango box, cursed clock, PSP, and Pachinko. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class Batch2LootGameTests {
    private static final String EMPTY = "gametest/empty";

    private Batch2LootGameTests() {}

    @GameTest(template = EMPTY)
    public static void explosiveDishDetonatesWithoutBreakingBlocks(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());

        ServerPlayer player = RaidTestPlayers.at(h, 2.5, 2, 2.5);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        try {
            player.setGameMode(GameType.SURVIVAL);
            ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
            player.setHealth(20f);
            player.getFoodData().setFoodLevel(4);
            ItemStack dish = new ItemStack(RaidFoods.EXPLOSIVE_DISH.get());
            dish.finishUsingItem(level, player);

            h.assertTrue(dish.isEmpty(), "explosive dish should be consumed");
            h.assertTrue(player.getFoodData().getFoodLevel() == 20, "explosive dish should refill hunger");
            h.assertTrue(player.getHealth() < 20f, "explosive dish should damage eater with explosion");
            h.assertTrue(level.getBlockState(floor).is(Blocks.STONE), "explosive dish must NOT break blocks");
            h.assertTrue(noises.stream().anyMatch(n -> n.loudness() >= 30f), "explosive dish should post loud NoiseEvent");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void doctorKettleScaldsRefillsHungerAndSpeeds(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
            player.setHealth(20f);
            player.getFoodData().setFoodLevel(2);
            ItemStack kettle = new ItemStack(RaidFoods.DOCTOR_KETTLE.get());
            kettle.finishUsingItem(h.getLevel(), player);

            h.assertTrue(kettle.isEmpty(), "doctor kettle should be consumed");
            h.assertTrue(player.getHealth() < 20f, "boiling water should scald player for 1 damage");
            h.assertTrue(player.getFoodData().getFoodLevel() == 20, "kettle should refill hunger to 20");
            h.assertTrue(player.hasEffect(MobEffects.MOVEMENT_SPEED), "kettle should grant speed boost");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void blueWhiteBowlEquipsOnHeadAndPlacesOnSneak(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos above = floor.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());

        ServerPlayer player = RaidTestPlayers.at(h, 2.5, 2, 1.5);
        try {
            player.setGameMode(GameType.SURVIVAL);
            ItemStack bowl = new ItemStack(Collectibles.BLUE_WHITE_BOWL.item().get());
            h.assertTrue(bowl.getMaxDamage() == 1, "blue_white_bowl must have 1 durability");
            h.assertTrue(Quality.of(bowl) == Quality.LEGENDARY, "blue_white_bowl should be legendary");

            // Normal right-click equips onto HEAD slot.
            player.setItemInHand(InteractionHand.MAIN_HAND, bowl);
            player.setShiftKeyDown(false);
            bowl.use(level, player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(Collectibles.BLUE_WHITE_BOWL.item().get()),
                    "bowl should equip onto HEAD on normal right-click");

            // Sneak + right-click places the 3D bowl block.
            ItemStack bowl2 = new ItemStack(Collectibles.BLUE_WHITE_BOWL.item().get());
            player.setItemInHand(InteractionHand.MAIN_HAND, bowl2);
            player.setShiftKeyDown(true);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
            bowl2.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            h.assertTrue(level.getBlockState(above).is(Collectibles.BLUE_WHITE_BOWL.block().get()),
                    "sneak+right-click should place blue_white_bowl");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void ripeMangoBoxIsTwoTallStealthyAndBreaksOnAttack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos floor = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos lower = floor.above();
        BlockPos upper = lower.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(lower, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(upper, Blocks.AIR.defaultBlockState());

        ServerPlayer player = RaidTestPlayers.at(h, 2.5, 2, 1.5);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        try {
            player.setGameMode(GameType.SURVIVAL);
            // Sneak+right-click places 2-block-tall box (LOWER + UPPER), non-structural.
            ItemStack box = new ItemStack(Collectibles.RIPE_MANGO_BOX_ITEM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, box);
            player.setShiftKeyDown(true);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false);
            box.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));

            BlockState lo = level.getBlockState(lower);
            BlockState hi = level.getBlockState(upper);
            h.assertTrue(lo.is(Collectibles.RIPE_MANGO_BOX_BLOCK.get()) && lo.getValue(RipeMangoBoxBlock.HALF) == DoubleBlockHalf.LOWER,
                    "lower half missing");
            h.assertTrue(hi.is(Collectibles.RIPE_MANGO_BOX_BLOCK.get()) && hi.getValue(RipeMangoBoxBlock.HALF) == DoubleBlockHalf.UPPER,
                    "upper half missing");
            h.assertFalse(PlacedBlocks.isStructural(lo, level, lower), "mango box should not be structural");

            // Wearing on HEAD grants Invisibility-Potion-grade visibility (<= 0.08) and blocks distant mob targeting.
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Collectibles.RIPE_MANGO_BOX_ITEM.get()));
            h.assertTrue(MangoBoxStealth.wearing(player), "player should be wearing mango box");
            double vis = player.getVisibilityPercent(zombie);
            h.assertTrue(vis <= 0.08, "expected invisibility-grade visibility <= 0.08, got " + vis);

            zombie.moveTo(player.getX() + 10, player.getY(), player.getZ(), 0, 0);
            level.addFreshEntity(zombie);
            zombie.setTarget(player);
            h.assertTrue(zombie.getTarget() == null, "distant zombie should not target mango-box player");

            // Firing a gunshot immediately exposes and pops the box off HEAD back to inventory!
            Gunshots.shot(player, false);
            h.assertFalse(MangoBoxStealth.wearing(player), "gunshot should remove mango box from HEAD");
            h.assertTrue(player.getInventory().contains(s -> s.is(Collectibles.RIPE_MANGO_BOX_ITEM.get())),
                    "exposed mango box should return to player inventory");
        } finally {
            if (zombie != null && !zombie.isRemoved()) zombie.discard();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void cursedClockChimesLoudlyFromInventory(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        List<NoiseEvent> noises = new ArrayList<>();
        Consumer<NoiseEvent> listener = noises::add;
        NeoForge.EVENT_BUS.addListener(NoiseEvent.class, listener);
        try {
            player.getInventory().setItem(0, new ItemStack(Collectibles.GILDED_MANTEL_CLOCK.item().get()));
            h.assertTrue(CursedClock.chimeNow(player), "cursed clock should chime from inventory");
            h.assertTrue(noises.stream().anyMatch(n -> n.loudness() >= CursedClock.CHIME_LOUDNESS),
                    "cursed clock did not post loud NoiseEvent");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void theWorldConsolePersistsPocketWorldAndIsMythic(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(2, 2, 2));
        PocketMcGame modified = new PocketMcGame();
        modified.set(6, 5, 6, PocketMcGame.COBBLE);
        PocketWorldData saved = new PocketWorldData(modified.pack());

        ItemStack console = new ItemStack(ArcadeLoot.CONSOLE_ITEM.get());
        h.assertTrue(Quality.of(console) == Quality.MYTHIC, "The World console should be MYTHIC red");
        console.set(ArcadeLoot.POCKET_WORLD.get(), saved);

        level.setBlockAndUpdate(pos, ArcadeLoot.CONSOLE_BLOCK.get().defaultBlockState());
        ArcadeLoot.CONSOLE_BLOCK.get().setPlacedBy(level, pos, level.getBlockState(pos), null, console);
        TheWorldConsoleBlockEntity be = (TheWorldConsoleBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(be != null && be.world().equals(saved), "placed console did not keep pocket world");

        LootParams.Builder drops = new LootParams.Builder(level)
                .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                .withParameter(LootContextParams.BLOCK_ENTITY, be);
        List<ItemStack> dropped = level.getBlockState(pos).getDrops(drops);
        h.assertTrue(dropped.size() == 1 && saved.equals(dropped.getFirst().get(ArcadeLoot.POCKET_WORLD.get())),
                "dropped console lost saved pocket world: " + dropped);
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void consoleSaveIsBoundToOwnerDeviceAndOneOpening(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(2, 2, 2));
        ServerPlayer owner = RaidTestPlayers.at(h, 2.5, 2, 3.5);
        ServerPlayer visitor = RaidTestPlayers.at(h, 3.5, 2, 3.5);
        try {
            level.setBlockAndUpdate(pos, ArcadeLoot.CONSOLE_BLOCK.get().defaultBlockState());
            var be = (TheWorldConsoleBlockEntity) level.getBlockEntity(pos);
            ItemStack console = new ItemStack(ArcadeLoot.CONSOLE_ITEM.get());
            ArcadeLoot.CONSOLE_BLOCK.get().setPlacedBy(level, pos, level.getBlockState(pos), owner, console);
            var original = be.world();
            byte[] blank = new byte[PocketMcGame.PACKED_BYTES];
            long id = ArcadeSession.open(owner, be);
            ArcadeSession.save(visitor, id, blank);
            ArcadeSession.save(visitor, ArcadeSession.open(visitor, be), blank);
            h.assertTrue(be.world().equals(original), "visitor changed the owner's save");
            ArcadeSession.save(owner, id, blank);
            ArcadeSession.save(owner, id, original.bytes());
            h.assertTrue(be.world().equals(new PocketWorldData(blank)), "missing save or accepted a replay");

            long stale = ArcadeSession.open(owner, be);
            level.removeBlock(pos, false);
            level.setBlockAndUpdate(pos, ArcadeLoot.CONSOLE_BLOCK.get().defaultBlockState());
            ArcadeLoot.CONSOLE_BLOCK.get().setPlacedBy(level, pos, level.getBlockState(pos), owner, console);
            var replacement = (TheWorldConsoleBlockEntity) level.getBlockEntity(pos);
            ArcadeSession.save(owner, stale, blank);
            h.assertTrue(replacement.world().equals(original), "overwrote a new console at the same position");
            long distant = ArcadeSession.open(owner, replacement);
            owner.setPos(owner.position().add(16, 0, 0));
            ArcadeSession.save(owner, distant, blank);
            owner.setPos(owner.position().add(-16, 0, 0));
            ArcadeSession.save(owner, distant, blank);
            h.assertTrue(replacement.world().equals(original), "out-of-range session remained usable");

            owner.setItemInHand(InteractionHand.MAIN_HAND, console);
            long previous = ArcadeSession.open(owner, console);
            ItemStack other = console.copy();
            owner.setItemInHand(InteractionHand.MAIN_HAND, other);
            ArcadeSession.save(owner, previous, blank);
            h.assertTrue(!other.has(ArcadeLoot.POCKET_WORLD.get()), "save followed a swapped item");
            owner.setItemInHand(InteractionHand.OFF_HAND, console);
            long held = ArcadeSession.open(owner, console);
            ArcadeSession.save(owner, held, blank);
            h.assertTrue(console.has(ArcadeLoot.POCKET_WORLD.get()) && !other.has(ArcadeLoot.POCKET_WORLD.get()),
                    "the wrong hand received the save");
        } finally {
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(visitor);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void arcadeRechecksPermissionBeforeSavingOrPlaying(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer player = RaidTestPlayers.at(h, 3.5, 2, 2.5);
        Consumer<PlayerActionEvent> deny = event -> {
            if (event.player() == player) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(PlayerActionEvent.class, deny);
        try {
            ItemStack console = new ItemStack(ArcadeLoot.CONSOLE_ITEM.get());
            player.setItemInHand(InteractionHand.MAIN_HAND, console);
            ArcadeSession.save(player, ArcadeSession.open(player, console), new byte[PocketMcGame.PACKED_BYTES]);
            h.assertTrue(!console.has(ArcadeLoot.POCKET_WORLD.get()), "vetoed save");
            level.setBlockAndUpdate(pos, ArcadeLoot.PACHINKO_BLOCK.get().defaultBlockState());
            var machine = (PachinkoBlockEntity) level.getBlockEntity(pos);
            long id = ArcadeSession.open(player, machine);
            ArcadeSession.play(player, id, 0, 0.5f, false);
            h.assertTrue(ArcadeSession.buy(player, id) == null, "vetoed session stayed open");
        } finally {
            NeoForge.EVENT_BUS.unregister(deny);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY)
    public static void pachinkoOwnerPlaysFreeAndVisitorPaysOwnerWallet(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(3, 2, 3));
        ServerPlayer owner = RaidTestPlayers.at(h, 3.5, 2, 2.5);
        ServerPlayer visitor = RaidTestPlayers.at(h, 4.5, 2, 2.5);

        Map<UUID, Long> balances = new HashMap<>();
        balances.put(owner.getUUID(), 100L);
        balances.put(visitor.getUUID(), 50L);
        Wallet testWallet = new Wallet() {
            @Override
            public long balance(UUID player) {
                return balances.getOrDefault(player, 0L);
            }

            @Override
            public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
                long cur = balance(player);
                if (cur < amount) return false;
                balances.put(player, cur - amount);
                return true;
            }

            @Override
            public boolean deposit(UUID player, long amount, ResourceLocation reason) {
                balances.put(player, balance(player) + amount);
                return true;
            }
        };
        PachinkoBlockEntity.setTestWallet(testWallet);
        try {
            level.setBlockAndUpdate(pos, ArcadeLoot.PACHINKO_BLOCK.get().defaultBlockState());
            ArcadeLoot.PACHINKO_BLOCK.get().setPlacedBy(level, pos, level.getBlockState(pos), owner, new ItemStack(ArcadeLoot.PACHINKO_ITEM.get()));
            PachinkoBlockEntity be = (PachinkoBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(be != null && be.isOwner(owner) && !be.isOwner(visitor), "pachinko owner mismatch");

            // Owner plays for free: balance untouched.
            long ownerId = ArcadeSession.open(owner, be);
            PachinkoBlockEntity.BuyOutcome ownerBuy = ArcadeSession.buy(owner, ownerId);
            h.assertTrue(ownerBuy.balls() == PachinkoBlockEntity.BALLS_PER_BUY, "owner did not receive free balls");
            h.assertTrue(balances.get(owner.getUUID()) == 100L, "owner should not be charged");

            // Visitor pays PLAY_COST (20) -> deducted from visitor and credited straight to owner!
            h.assertTrue(ArcadeSession.buy(visitor, ownerId) == null, "visitor reused the owner's session");
            long visitorId = ArcadeSession.open(visitor, be);
            PachinkoBlockEntity.BuyOutcome visitorBuy = ArcadeSession.buy(visitor, visitorId);
            h.assertTrue(visitorBuy.balls() == PachinkoBlockEntity.BALLS_PER_BUY, "visitor did not receive balls");
            h.assertTrue(balances.get(visitor.getUUID()) == 30L, "visitor balance should be 30, got " + balances.get(visitor.getUUID()));
            h.assertTrue(balances.get(owner.getUUID()) == 120L, "owner should receive visitor's 20 coins, got " + balances.get(owner.getUUID()));
            h.assertTrue(be.totalRevenue() == 20L, "machine revenue should track 20 coins");
            ArcadeSession.play(visitor, visitorId, 0, 0, true);
            h.assertTrue(ArcadeSession.buy(visitor, visitorId) == null, "closed session bought balls");
            long busy = ArcadeSession.open(visitor, be);
            for (int i = 0; i < 50; i++) ArcadeSession.play(visitor, busy, 0, 0, false);
            h.assertTrue(ArcadeSession.buy(visitor, busy) == null && be.totalRevenue() == 20L, "unbounded requests in one tick");
            level.removeBlock(pos, false);
            level.setBlockAndUpdate(pos, ArcadeLoot.PACHINKO_BLOCK.get().defaultBlockState());
            h.assertTrue(ArcadeSession.buy(owner, ownerId) == null, "session followed a replacement cabinet");
        } finally {
            PachinkoBlockEntity.setTestWallet(null);
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(visitor);
        }
        h.succeed();
    }
}
