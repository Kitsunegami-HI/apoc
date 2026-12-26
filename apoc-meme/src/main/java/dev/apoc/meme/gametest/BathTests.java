package dev.apoc.meme.gametest;

import dev.apoc.meme.ApocMeme;
import dev.apoc.meme.BathSeat;
import dev.apoc.meme.SkinSample;
import dev.apoc.meme.Tub;
import dev.apoc.meme.TubBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMeme.MODID)
@PrefixGameTestTemplate(false)
public final class BathTests {
    private static final BlockPos HEAD = new BlockPos(1, 1, 1);
    private static final BlockPos FOOT = HEAD.south();
    private static final int PINK = 0xff9bce;

    @SuppressWarnings("removal")
    @GameTest(template = "gametest/empty")
    public static void only_silk_touch_recovers_either_half(GameTestHelper h) {
        var miner = h.makeMockServerPlayerInLevel();
        miner.setGameMode(GameType.SURVIVAL);
        var silkPick = new ItemStack(Items.DIAMOND_PICKAXE);
        silkPick.enchant(h.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        for (BlockPos part : new BlockPos[]{HEAD, FOOT}) {
            for (var tool : new ItemStack[]{ItemStack.EMPTY, new ItemStack(Items.DIAMOND_PICKAXE), silkPick}) {
                place(h, h.makeMockPlayer(GameType.SURVIVAL));
                miner.setItemInHand(InteractionHand.MAIN_HAND, tool.copy());
                h.assertTrue(miner.gameMode.destroyBlock(h.absolutePos(part)), "could not mine tub");
                h.assertTrue(h.getBlockState(HEAD).isAir() && h.getBlockState(FOOT).isAir(), "orphaned half");
                var drops = h.getEntities(EntityType.ITEM);
                h.assertTrue(drops.size() == (tool == silkPick ? 1 : 0), "wrong drops for tool " + tool + " at " + part);
                for (var drop : drops) {
                    h.assertTrue(ItemStack.matches(drop.getItem(), ApocMeme.TUB_ITEM.toStack()), "expected one empty tub");
                    drop.discard();
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void bullets_shatter_the_whole_tub(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        var level = h.getLevel();
        for (BlockPos part : new BlockPos[]{HEAD, FOOT}) {
            place(h, p);
            BathSeat seat = enter(h, p);
            seat.tick();
            var pos = h.absolutePos(part);
            var hit = new BlockHitResult(pos.getCenter().add(.5, 0, 0), Direction.EAST, pos, false);
            var state = level.getBlockState(pos);
            state.onProjectileHit(level, state, hit, EntityType.ARROW.create(level));
            state.onProjectileHit(level, state, hit, EntityType.SNOWBALL.create(level));
            h.assertTrue(level.getBlockState(pos).is(ApocMeme.TUB.get()) && p.isPassenger(), "non-bullet shattered tub");
            // Only the GameTest data pack tags llama spit as gunfire.
            state.onProjectileHit(level, state, hit, EntityType.LLAMA_SPIT.create(level));
            h.assertTrue(h.getBlockState(HEAD).isAir() && h.getBlockState(FOOT).isAir(), "shot left part of the tub");
            h.assertTrue(level.getBlockEntity(h.absolutePos(HEAD)) == null && h.getEntities(EntityType.ITEM).isEmpty(),
                    "shot left water or loot");
            h.assertTrue(!p.isPassenger() && seat.isRemoved() && !p.hasEffect(MobEffects.REGENERATION), "still bathing");
        }
        h.succeed();
    }

    @SuppressWarnings("removal")
    @GameTest(template = "gametest/empty")
    public static void cat_bath_and_challenge(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, p);
        var cat = h.spawnWithNoFreeWill(EntityType.CAT, FOOT.above());
        h.runAfterDelay(12, () -> {
            h.assertTrue(tub.ready() && tub.amount() == 5, "cat did not reach the water");
            var collector = h.makeMockServerPlayerInLevel();
            collector.getAbilities().instabuild = false;
            var challenge = h.getLevel().getServer().getAdvancements().get(ApocMeme.id("original_cat_soup"));
            h.assertTrue(challenge != null, "missing cat challenge");
            var progress = collector.getAdvancements().getOrStartProgress(challenge);
            collector.setItemInHand(InteractionHand.MAIN_HAND, ApocMeme.BOTTLE.toStack());
            collector.inventoryMenu.broadcastChanges();
            h.assertTrue(!progress.isDone(), "regular bottles must not unlock the challenge");
            collector.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
            h.useBlock(HEAD, collector);
            collector.inventoryMenu.broadcastChanges();
            ItemStack bottle = collector.getMainHandItem();
            h.assertTrue(bottle.is(ApocMeme.CAT_BOTTLE.get()) && progress.isDone(), "unlock on collection");
            h.assertTrue(bottle.get(DataComponents.POTION_CONTENTS).getColor() == tub.color(), "cat bottle tint");
            h.assertTrue(!collector.hasEffect(MobEffects.SATURATION), "unopened bottle");
            ItemStack empty = bottle.finishUsingItem(h.getLevel(), collector);
            var food = collector.getEffect(MobEffects.SATURATION);
            var heal = collector.getEffect(MobEffects.REGENERATION);
            h.assertTrue(empty.is(Items.GLASS_BOTTLE), "return empty bottle");
            h.assertTrue(food != null && food.getDuration() == 600 && food.getAmplifier() == 0, "saturation I");
            h.assertTrue(heal != null && heal.getDuration() == 600 && heal.getAmplifier() == 1, "regeneration II");
            // The mock connection does not drive ServerPlayer.doTick. Advance both effects explicitly.
            for (int tick = 1; tick <= 600; tick++) {
                if (tick == 591) collector.getFoodData().setFoodLevel(4);
                h.assertTrue(food.tick(collector, () -> {}) == (tick < 600), "saturation duration");
                h.assertTrue(heal.tick(collector, () -> {}) == (tick < 600), "regeneration duration");
            }
            h.assertTrue(collector.getFoodData().getFoodLevel() == 14, "saturation feeds through tick 600");
            h.runAfterDelay(10, () -> {
                h.assertTrue(tub.amount() == 4, "cat must not refill water");
                cat.discard();
                var lookup = h.getLevel().registryAccess();
                tub.loadCustomOnly(tub.saveCustomOnly(lookup), lookup);
                for (int i = 0; i < 4; i++) {
                    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
                    h.useBlock(FOOT, p);
                    h.assertTrue(p.getMainHandItem().is(ApocMeme.CAT_BOTTLE.get()), "cat batch survives reload");
                }
                h.assertTrue(tub.amount() == 0 && !tub.ready(), "five bottles only");
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
                h.useBlock(HEAD, p);
                h.assertTrue(!tub.ready() && tub.color() == Tub.CLEAR, "fresh water after cat");
                h.succeed();
            });
        });
    }

    @GameTest(template = "gametest/empty")
    public static void cat_on_rim_and_in_player_batch(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, p);
        var cat = h.spawnWithNoFreeWill(EntityType.CAT, 1.1f, 2, 1.5f);
        h.runAfterDelay(12, () -> {
            h.assertTrue(!tub.ready(), "dry paws on the rim");
            BathSeat seat = enter(h, p);
            new SkinSample(seat.getId(), PINK).receive(p);
            for (int tick = 0; tick < 61; tick++) seat.tick();
            p.stopRiding();
            cat.moveTo(tub.getBlockPos().getCenter());
        });
        h.runAfterDelay(24, () -> {
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
            h.useBlock(HEAD, p);
            h.assertTrue(p.getMainHandItem().is(ApocMeme.BOTTLE.get()) && tub.color() == PINK, "keep player batch");
            h.succeed();
        });
    }

    @GameTest(template = "gametest/empty")
    public static void bottle_tastes_and_effects(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, p);
        int[] colors = {PINK, 0xea2233, 0xffba20, 0x40b879, 0x308bed, 0x9944dd, 0xbbbbbb};
        var effects = java.util.List.of(MobEffects.LEVITATION, MobEffects.DAMAGE_BOOST, MobEffects.DIG_SPEED,
                MobEffects.JUMP, MobEffects.WATER_BREATHING, MobEffects.NIGHT_VISION, MobEffects.MOVEMENT_SPEED);
        var tastes = new java.util.HashSet<String>();
        for (int i = 0; i < colors.length; i++) {
            if (i > 0) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
                h.useBlock(HEAD, p);
                p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
            BathSeat seat = enter(h, p);
            new SkinSample(seat.getId(), colors[i]).receive(p);
            for (int tick = 0; tick < 61; tick++) seat.tick();
            h.assertTrue(tub.ready(), "batch did not infuse");
            for (int j = 0; j < 5; j++) {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
                h.useBlock(HEAD, p);
            }
            var stack = p.getMainHandItem();
            var lines = stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(h.getLevel()),
                    p, net.minecraft.world.item.TooltipFlag.NORMAL);
            h.assertTrue(lines.size() >= 5 && !lines.get(1).getString().contains("apoc_meme")
                    && !lines.get(2).getString().contains("apoc_meme"), "missing localized taste or note");
            h.assertTrue(tastes.add(lines.get(1).getString()), "repeated taste");
            var dose = stack.get(DataComponents.POTION_CONTENTS).customEffects().getFirst();
            h.assertTrue(dose.is(effects.get(i)) && dose.getDuration() == (i == 0 ? 100 : 600), "unexpected dose");
        }
        h.succeed();
    }

    @GameTest(template = "gametest/empty", timeoutTicks = 180)
    public static void companion_from_shoulder_to_bottle(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Player other = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, p);
        var guest = h.spawnWithNoFreeWill(EntityType.WOLF, FOOT.above());
        guest.setOwnerUUID(p.getUUID());
        Component name = Component.translatable("apoc_companion.senryou");
        guest.setCustomName(name);
        guest.startRiding(other, true);
        h.useBlock(HEAD, other);
        h.assertTrue(guest.getVehicle() == other, "foreign companion moved");
        guest.startRiding(p, true);
        h.useBlock(FOOT, p);
        h.assertTrue(guest.isSleeping() && guest.getSleepingPos().orElseThrow().equals(h.absolutePos(HEAD))
                && guest.getBedOrientation() == Direction.NORTH && !guest.isPassenger(), "not on the pillow");
        h.useBlock(HEAD, other);
        h.assertTrue(!other.isPassenger(), "tub occupied by companion");
        h.runAfterDelay(55, () -> {
            h.assertTrue(!tub.ready() && guest.hasEffect(MobEffects.REGENERATION), "soak before infusion");
            guest.stopSleeping();
            h.assertTrue(!guest.hasEffect(MobEffects.REGENERATION), "healing survived exit");
            guest.startRiding(p, true);
            h.useBlock(HEAD, p);
            h.runAfterDelay(10, () -> h.assertTrue(!tub.ready(), "timer carried over"));
            h.runAfterDelay(65, () -> {
                h.assertTrue(tub.ready() && tub.amount() == 5, "no companion batch");
                var lookup = h.getLevel().registryAccess();
                tub.loadCustomOnly(tub.saveCustomOnly(lookup), lookup);
                for (int i = 0; i < 5; i++) {
                    other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
                    h.useBlock(i % 2 == 0 ? HEAD : FOOT, other);
                    ItemStack bottle = other.getMainHandItem();
                    h.assertTrue(bottle.is(ApocMeme.COMPANION_BOTTLE.get()) && tub.amount() == 4 - i, "shared batch");
                    h.assertTrue(Component.translatable("item.apoc_meme.bathwater.named", name)
                            .equals(bottle.get(DataComponents.ITEM_NAME)), "localized name lost on reload");
                    if (i == 0) {
                        h.assertTrue(bottle.get(DataComponents.POTION_CONTENTS).getColor() == tub.color(), "companion tint");
                        bottle.finishUsingItem(h.getLevel(), other);
                        var food = other.getEffect(MobEffects.SATURATION);
                        var heal = other.getEffect(MobEffects.REGENERATION);
                        h.assertTrue(food != null && food.getDuration() == 600 && food.getAmplifier() == 0
                                && heal != null && heal.getDuration() == 600 && heal.getAmplifier() == 1, "wrong drink");
                    }
                }
                h.assertTrue(!guest.isSleeping() && !guest.hasEffect(MobEffects.REGENERATION), "drained tub still occupied");
                h.succeed();
            });
        });
    }

    @GameTest(template = "gametest/empty")
    public static void carried_companion_needs_a_free_filled_tub(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Player other = h.makeMockPlayer(GameType.SURVIVAL);
        var guest = h.spawnWithNoFreeWill(EntityType.WOLF, FOOT.above());
        guest.setOwnerUUID(p.getUUID());
        place(h, p);
        enter(h, other);
        guest.startRiding(p, true);
        h.useBlock(FOOT, p);
        h.assertTrue(guest.getVehicle() == p, "took a player's place");
        other.stopRiding();
        h.useBlock(HEAD, p);
        h.assertTrue(guest.isSleeping(), "could not use the vacated tub");
        h.destroyBlock(FOOT);
        h.assertTrue(!guest.isSleeping(), "still bathing after break");
        var foot = ApocMeme.TUB.get().defaultBlockState().setValue(TubBlock.FACING, Direction.NORTH);
        h.setBlock(FOOT, foot);
        h.setBlock(HEAD, foot.setValue(TubBlock.PART, BedPart.HEAD));
        guest.startRiding(p, true);
        h.useBlock(FOOT, p);
        h.assertTrue(guest.getVehicle() == p, "empty tub took the companion");
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void sleeping_fox_without_bed_does_not_crash(GameTestHelper h) {
        var fox = h.spawnWithNoFreeWill(EntityType.FOX, FOOT.above());
        var tag = new CompoundTag();
        fox.saveWithoutId(tag);
        tag.putBoolean("Sleeping", true);
        fox.load(tag);
        h.assertTrue(fox.isSleeping() && fox.getSleepingPos().isEmpty(), "fox should sleep without a bed position");
        h.runAfterDelay(5, () -> {
            h.assertTrue(fox.isAlive() && fox.isSleeping() && fox.getSleepingPos().isEmpty(), "sleeping fox should survive ticking");
            h.succeed();
        });
    }

    private static Tub place(GameTestHelper h, Player p) {
        var foot = ApocMeme.TUB.get().defaultBlockState().setValue(TubBlock.FACING, Direction.NORTH);
        h.setBlock(FOOT, foot);
        h.setBlock(HEAD, foot.setValue(TubBlock.PART, BedPart.HEAD));
        Tub tub = (Tub) h.getLevel().getBlockEntity(h.absolutePos(HEAD));
        h.useBlock(FOOT, p);
        h.assertTrue(!p.isPassenger(), "cannot bathe in an empty tub");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
        h.useBlock(FOOT, p);
        h.assertTrue(p.getMainHandItem().is(Items.BUCKET) && tub.amount() == 5, "fill from foot");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return tub;
    }

    private static BathSeat enter(GameTestHelper h, Player p) {
        h.useBlock(HEAD, p);
        h.assertTrue(p.getVehicle() instanceof BathSeat && p.getPose() == Pose.SLEEPING && !p.isSleeping(), "lie awake");
        return (BathSeat) p.getVehicle();
    }

    /** The tub hides a bather from the side, no more: one standing over it hits them, and so does a blast above it. */
    @GameTest(template = "gametest/empty")
    public static void a_bather_can_be_hit(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        place(h, p);
        enter(h, p);
        Vec3 body = p.getBoundingBox().getCenter();
        Vec3 over = body.add(1.5, 1, 0);
        var shot = EntityType.ARROW.create(h.getLevel());
        var hit = h.getLevel().clip(new ClipContext(over, body, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot));
        h.assertTrue(hit.getType() == HitResult.Type.MISS, "the tub stops a shot from over it at " + hit.getLocation().subtract(body));
        h.assertTrue(Explosion.getSeenPercent(body.add(0, 1.5, 0), p) > 0, "the tub keeps a blast off its bather");
        var low = h.getLevel().clip(new ClipContext(body.add(4, 0, 0), body, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shot));
        h.assertTrue(low.getType() == HitResult.Type.BLOCK, "its side stops nothing");
        p.stopRiding();
        h.succeed();
    }

    @GameTest(template = "gametest/empty")
    public static void continuous_soak_and_shared_batch(GameTestHelper h) {
        Player bather = h.makeMockPlayer(GameType.SURVIVAL);
        Player guest = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, bather);
        BathSeat seat = enter(h, bather);
        h.useBlock(FOOT, guest);
        h.assertTrue(!guest.isPassenger(), "second rider");
        new SkinSample(seat.getId(), 0xff0000).receive(guest);
        new SkinSample(seat.getId(), PINK).receive(bather);
        new SkinSample(seat.getId(), 0x0000ff).receive(bather);
        for (int i = 0; i < 60; i++) seat.tick();
        h.assertTrue(!tub.ready() && bather.getEffect(MobEffects.REGENERATION).getAmplifier() == 0, "three seconds");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        h.useBlock(FOOT, guest);
        h.assertTrue(guest.getMainHandItem().is(Items.GLASS_BOTTLE), "too early");
        seat.tick();
        h.assertTrue(tub.ready() && tub.color() == PINK, "infused at tick 61");
        for (int i = 0; i < 5; i++) {
            Player drawer = i % 2 == 0 ? guest : bather;
            float before = tub.surface();
            drawer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
            h.useBlock(i % 2 == 0 ? FOOT : HEAD, drawer);
            var stack = drawer.getMainHandItem();
            h.assertTrue(stack.is(ApocMeme.BOTTLE.get()) && stack.getHoverName().getString().contains(bather.getGameProfile().getName()), "bather name");
            h.assertTrue(stack.get(DataComponents.POTION_CONTENTS).getColor() == PINK, "matching tint");
            h.assertTrue(tub.amount() == 4 - i && tub.surface() < before, "one dose per bottle");
            if (i == 0) {
                var empty = stack.finishUsingItem(h.getLevel(), drawer);
                h.assertTrue(empty.is(Items.GLASS_BOTTLE) && drawer.hasEffect(MobEffects.LEVITATION), "pink drink");
                drawer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.WATER_BUCKET));
                h.useBlock(HEAD, drawer);
                h.assertTrue(tub.amount() == 4 && drawer.getMainHandItem().is(Items.WATER_BUCKET), "no top-up");
            }
        }
        h.assertTrue(!bather.isPassenger() && bather.getForcedPose() == null && !tub.ready(), "empty releases rider");
        h.assertTrue(!bather.hasEffect(MobEffects.REGENERATION), "bath healing ends on exit");
        guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        h.useBlock(FOOT, guest);
        h.assertTrue(guest.getMainHandItem().is(Items.GLASS_BOTTLE), "sixth bottle");
        h.succeed();
    }

    @SuppressWarnings("removal")
    @GameTest(template = "gametest/empty", timeoutTicks = 120)
    public static void live_player_and_different_collector(GameTestHelper h) {
        Player collector = new Player(h.getLevel(), BlockPos.ZERO, 0,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Collector")) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return false; }
        };
        Tub tub = place(h, collector);
        var bather = h.makeMockServerPlayerInLevel();
        bather.teleportTo(tub.getBlockPos().getX() + .5, tub.getBlockPos().getY() + 1, tub.getBlockPos().getZ() + .5);
        BathSeat seat = enter(h, bather);
        new SkinSample(seat.getId(), 0x339abb).receive(bather);
        h.runAfterDelay(65, () -> {
            h.assertTrue(tub.ready() && bather.isPassenger() && bather.hasEffect(MobEffects.REGENERATION), "live tick");
            h.assertTrue(bather.getBedOrientation() == Direction.NORTH && bather.getPose() == Pose.SLEEPING, "orientation");
            collector.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
            h.useBlock(FOOT, collector);
            var name = collector.getMainHandItem().getHoverName().getString();
            h.assertTrue(name.contains(bather.getGameProfile().getName()) && !name.contains(collector.getGameProfile().getName()), "not the collector's water");
            h.destroyBlock(FOOT);
        });
        h.runAfterDelay(68, () -> {
            h.assertTrue(!bather.isPassenger() && bather.getForcedPose() == null, "breaking the tub releases its rider");
            h.succeed();
        });
    }

    @GameTest(template = "gametest/empty")
    public static void interruption_reload_and_break(GameTestHelper h) {
        Player p = h.makeMockPlayer(GameType.SURVIVAL);
        Tub tub = place(h, p);
        BathSeat old = enter(h, p);
        new SkinSample(old.getId(), PINK).receive(p);
        for (int i = 0; i < 55; i++) old.tick();
        p.stopRiding();
        old.tick();
        BathSeat seat = enter(h, p);
        new SkinSample(old.getId(), PINK).receive(p);
        new SkinSample(seat.getId(), 0x3582dd).receive(p);
        for (int i = 0; i < 60; i++) seat.tick();
        h.assertTrue(!tub.ready(), "reset on exit");
        seat.tick();
        p.stopRiding();
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GLASS_BOTTLE));
        h.useBlock(HEAD, p);
        h.assertTrue(p.getMainHandItem().get(DataComponents.POTION_CONTENTS).customEffects().getFirst().is(MobEffects.WATER_BREATHING), "blue drink");
        var lookup = h.getLevel().registryAccess();
        Tub copy = new Tub(tub.getBlockPos(), tub.getBlockState());
        copy.loadCustomOnly(tub.saveCustomOnly(lookup), lookup);
        h.assertTrue(copy.ready() && copy.color() == 0x3582dd && copy.amount() == 4, "batch survives save/load");
        h.destroyBlock(FOOT);
        h.assertTrue(h.getBlockState(HEAD).isAir(), "head removed with foot");
        h.succeed();
    }
}
