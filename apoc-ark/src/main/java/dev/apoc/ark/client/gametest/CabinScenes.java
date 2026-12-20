package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.cabin.CabinBill;
import dev.apoc.lib.service.Wallet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import dev.apoc.ark.cabin.CabinDesign;
import dev.apoc.ark.cabin.CabinLayout;
import dev.apoc.ark.cabin.CabinPayloads;
import dev.apoc.ark.cabin.CabinLifts;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.cabin.CabinPlot;
import dev.apoc.ark.cabin.CabinState;
import dev.apoc.ark.cabin.CabinTier;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.client.CabinScreen;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * The cabin scenes ({@code ./gradlew :apoc-ark:runClient -ParkScenes=cabins}): the cabin lift in the arrivals hall and
 * its screen before one has a cabin; a furnished T1 from its door, its skylight and its lift; a T3 with things in it; the
 * lift's screen in there, and its guest list.
 * Pictures at 1280 by 960, the screens at the smallest interface there is (320 by 240), at noon and under the stars.
 */
@EventBusSubscriber(modid = ApocArk.MODID, value = Dist.CLIENT)
public final class CabinScenes {
    static final String MODE = "cabins";
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = MODE.equals(System.getProperty("apoc.ark.scenes"));
    /** Ticks to let the world, then each scene, settle before its picture. */
    private static final int WARM_UP_TICKS = 160, SETTLE_TICKS = 60;

    /** A picture: what the server does for it, and whether the interface shows. */
    private record Scene(String name, Consumer<ServerPlayer> set, boolean gui) {}

    private static final List<Scene> SCENES = List.of(
            new Scene("cabin_lift", CabinScenes::lift, false),
            new Scene("cabin_panel", p -> standAt(p, CabinScenes.hullLift), false),
            new Scene("cabin_lift_screen", CabinScenes::liftScreen, true),
            new Scene("cabin_t1", CabinScenes::t1, false),
            new Scene("cabin_welcome", p -> {
                BlockPos c = plot(p).centre();
                look(p, new Vec3(c.getX() + 0.5, c.getY(), c.getZ() + 3.7), Vec3.atCenterOf(c.offset(0, 0, -2)), false);
            }, false),
            new Scene("cabin_t1_up", CabinScenes::t1Up, false),
            new Scene("cabin_t1_overhead", p -> {
                BlockPos c = plot(p).centre();
                look(p, Vec3.atBottomCenterOf(c), Vec3.atCenterOf(c.above(5)), false);
            }, false),
            new Scene("cabin_t1_night", p -> {
                p.server.overworld().setDayTime(18000);
                t1Up(p);
            }, false),
            new Scene("cabin_t1_lift", CabinScenes::t1Lift, false),
            new Scene("cabin_windows", p -> showroom(p, CabinDesign.WINDOWS, CabinDesign.SAGE, CabinDesign.MAPLE), false),
            new Scene("cabin_closed", p -> showroom(p, CabinDesign.SEALED, CabinDesign.TWILIGHT, CabinDesign.STARS), false),
            new Scene("cabin_ivory", p -> showroom(p, CabinDesign.WINDOWS, CabinDesign.LINEN, CabinDesign.IVORY), false),
            new Scene("cabin_t3", CabinScenes::t3, false),
            new Scene("cabin_t3_floor", CabinScenes::t3Floor, false),
            new Scene("cabin_t3_sky", p -> {
                BlockPos c = plot(p).centre();
                look(p, Vec3.atBottomCenterOf(c.offset(5, 0, 5)), Vec3.atCenterOf(c.offset(-2, 8, -2)), false);
            }, false),
            new Scene("cabin_t3_screen", CabinScenes::t3Screen, true),
            new Scene("cabin_t3_guests", p -> {}, true),
            new Scene("cabin_decor", p -> {}, true),
            new Scene("cabin_quotes", p -> CabinLifts.act(p, CabinPayloads.CabinAction.of(
                    plot(p).lift(CabinTier.T3), CabinPayloads.Act.PREVIEW)), true),
            new Scene("cabin_palace", CabinScenes::palace, false),
            new Scene("cabin_t4_screen", CabinScenes::topBill, true),
            new Scene("cabin_purple", p -> {}, true),
            new Scene("cabin_t5_screen", CabinScenes::topUpgrade, true),
            new Scene("cabin_library", CabinScenes::library, false));

    private enum Stage { TITLE, LOADING, SCENES, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index;
    private static volatile BlockPos hullLift;

    private CabinScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    mc.getWindow().setWindowed(1280, 960);
                    mc.options.guiScale().set(4);
                    mc.options.fov().set(80);
                    mc.resizeDisplay();
                    PodScenes.createWorld(mc, "apoc-ark-cabins", false);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player == null || mc.getSingleplayerServer() == null) return;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> aboard(server));
                stage = Stage.SCENES;
                ticks = -WARM_UP_TICKS;
            }
            case SCENES -> {
                MinecraftServer server = mc.getSingleplayerServer();
                if (++ticks == 0) {
                    Scene scene = SCENES.get(index);
                    mc.options.hideGui = !scene.gui();
                    if (!scene.gui() && mc.screen != null) mc.setScreen(null);
                    server.execute(() -> scene.set().accept(server.getPlayerList().getPlayers().getFirst()));
                } else if (ticks == SETTLE_TICKS / 2 && SCENES.get(index).name().equals("cabin_t3_guests") && mc.screen instanceof CabinScreen screen) {
                    screen.showTab(1);
                } else if (ticks == SETTLE_TICKS / 2 && SCENES.get(index).name().equals("cabin_decor") && mc.screen instanceof CabinScreen screen) {
                    screen.showDecor(true);
                } else if (ticks == SETTLE_TICKS / 2 && SCENES.get(index).name().equals("cabin_quotes") && mc.screen instanceof CabinScreen screen) {
                    screen.showFurniture();
                } else if (ticks == SETTLE_TICKS / 2 && SCENES.get(index).name().equals("cabin_purple") && mc.screen instanceof CabinScreen screen) {
                    screen.showPurple();
                } else if (ticks >= SETTLE_TICKS) {
                    String name = "apoc-ark-" + SCENES.get(index).name() + ".png";
                    Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-ark scene {}: {}", name, m.getString()));
                    ticks = -1;
                    if (++index >= SCENES.size() || (SCENES.get(index).name().equals("cabin_t4_screen") && !withSupplies())) {
                        stage = Stage.DONE;
                        LOG.info("apoc-ark cabin scenes done: pictures in {}", mc.gameDirectory.toPath().resolve("screenshots"));
                        mc.stop();
                    }
                }
            }
            default -> {}
        }
    }

    /** Noon, clear sky; aboard in the arrivals hall, its cabin lift noted. */
    private static void aboard(MinecraftServer server) {
        server.overworld().setDayTime(6000);
        server.overworld().setWeatherParameters(6000, 0, false, false);
        ArkState.Spot arrivals = ArkState.get(server).spot(ArkPoint.ARRIVALS).orElseThrow(() -> new IllegalStateException("no arrivals hall"));
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        ArkTravel.bringAboard(player, arrivals, ApocArk.id("scenes"));
        ServerLevel ark = ArkDimension.level(server);
        for (BlockPos p : BlockPos.betweenClosed(arrivals.pos().offset(-4, 0, -4), arrivals.pos().offset(4, 3, 4))) {
            if (hullLift == null && ark.getBlockState(p).is(ArkBlocks.CABIN_LIFT.get())) hullLift = p.immutable();
        }
        if (hullLift == null) throw new IllegalStateException("no cabin lift in the arrivals hall");
    }

    private static void look(ServerPlayer player, Vec3 feet, Vec3 at, boolean fly) {
        player.getAbilities().flying = fly;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), feet.x, feet.y, feet.z, Set.of(), 0, 0);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
    }

    private static void lift(ServerPlayer player) {
        look(player, new Vec3(hullLift.getX() - 0.15, hullLift.getY(), hullLift.getZ() - 2.4), Vec3.atCenterOf(hullLift).add(-0.55, 0.5, 0), false);
    }

    private static void liftScreen(ServerPlayer player) {
        CabinLifts.panel(player, hullLift, true);
    }

    private static CabinPlot plot(ServerPlayer player) {
        return CabinState.get(player.server).of(player.getUUID()).orElseThrow().plot();
    }

    /** Up by the lift for the first time: a new, furnished T1, from beside its door. */
    private static void t1(ServerPlayer player) {
        player.closeContainer();
        standAt(player, hullLift);
        Cabins.home(player, GlobalPos.of(ArkDimension.key(), hullLift));
        BlockPos c = plot(player).centre();
        look(player, new Vec3(c.getX() + 2.7, c.getY(), c.getZ() + 3.6), new Vec3(c.getX() - 1.5, c.getY() + 1.2, c.getZ() - 3), false);
    }

    /** The same T1, looking up at its skylight. */
    private static void t1Up(ServerPlayer player) {
        BlockPos c = plot(player).centre();
        look(player, new Vec3(c.getX() + 0.5, c.getY(), c.getZ() + 3.5), new Vec3(c.getX() + 0.5, c.getY() + 5, c.getZ() - 1), false);
    }

    /** The lift in the T1's south wall, from the middle of the room. */
    private static void t1Lift(ServerPlayer player) {
        player.server.overworld().setDayTime(6000);
        CabinPlot plot = plot(player);
        BlockPos c = plot.centre(), lift = plot.lift(CabinTier.T1);
        look(player, new Vec3(c.getX() + 0.5, c.getY(), c.getZ() - 1.5), Vec3.atCenterOf(lift).add(0, 0.5, 0), false);
    }

    private static void standAt(ServerPlayer player, BlockPos lift) {
        Direction facing = player.level().getBlockState(lift).getValue(HorizontalDirectionalBlock.FACING);
        Vec3 feet = Vec3.atBottomCenterOf(lift).relative(facing, 0.16).add(0, 1.0 / 16, 0);
        look(player, feet, Vec3.atBottomCenterOf(lift).relative(facing, -5.0 / 16).add(0, 1.45, 0), false);
    }

    private static void showroom(ServerPlayer player, CabinDesign... options) {
        standAt(player, plot(player).lift(CabinTier.T1));
        for (CabinDesign design : options) {
            if (design.pattern) player.getInventory().add(new ItemStack(ArkItems.PATTERNS.get(design).get()));
            CabinDesign.apply(player, design.id()).ifPresent(why -> { throw new IllegalStateException(why.getString()); });
        }
        BlockPos c = plot(player).centre();
        look(player, new Vec3(c.getX() + 0.5, c.getY(), c.getZ() + 3.6), Vec3.atCenterOf(c.offset(0, 2, -2)), false);
    }

    private static boolean withSupplies() {
        return net.neoforged.fml.ModList.get().isLoaded("apoc_trade") && net.neoforged.fml.ModList.get().isLoaded("apoc_raid");
    }

    private static void supplies(ServerPlayer player, CabinTier tier) {
        for (var need : CabinBill.materials(tier)) {
            if (!need.item().equals("purple")) {
                player.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(need.item())), need.count()));
            }
        }
    }

    private static void payUpgrade(ServerPlayer p, CabinTier tier, String choices) {
        CabinTier old = CabinTier.of(tier.number() - 1).orElseThrow();
        long balance = Wallet.get().balance(p.getUUID());
        var action = new CabinPayloads.CabinAction(plot(p).lift(old), CabinPayloads.Act.UPGRADE, p.getUUID(), choices, tier.number());
        CabinLifts.act(p, action).ifPresent(why -> { throw new IllegalStateException(why.getString()); });
        if (balance - Wallet.get().balance(p.getUUID()) != Cabins.price(tier)
                || CabinBill.quote(p, tier).held().stream().anyMatch(n -> n != 0)) throw new IllegalStateException("Wrong cabin debit");
        LOG.info("Paid for {} with raid loot and {} coins", tier, Cabins.price(tier));
    }

    private static void topBill(ServerPlayer p) {
        BlockPos lift = plot(p).lift(CabinTier.T4);
        standAt(p, lift);
        supplies(p, CabinTier.T5);
        p.getInventory().setItem(30, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_raid:gyroscope")), 2));
        p.getInventory().setItem(31, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_raid:computing_card")), 2));
        CabinLifts.panel(p, lift, true);
    }

    private static void topUpgrade(ServerPlayer p) {
        String a = CabinBill.choice(30, p.getInventory().getItem(30)), b = CabinBill.choice(31, p.getInventory().getItem(31));
        payUpgrade(p, CabinTier.T5, String.join(",", a, a, b, b));
    }

    private static void library(ServerPlayer p) {
        var cabin = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        BlockPos lift = cabin.plot().lift(cabin.tier());
        standAt(p, lift);
        CabinDesign.apply(p, "maple");
        CabinDesign.apply(p, "sage");
        var layout = CabinLayout.LIBRARY;
        p.getInventory().add(new ItemStack(ArkItems.BLUEPRINTS.get(layout).get()));
        for (var act : List.of(CabinPayloads.Act.LEARN, CabinPayloads.Act.FURNISH)) {
            var quote = layout.preview(p, cabin);
            long before = Wallet.get().balance(p.getUUID());
            var action = CabinPayloads.CabinAction.order(lift, act, layout, quote);
            CabinLifts.act(p, action).ifPresent(why -> { throw new IllegalStateException(why.getString()); });
            long paid = before - Wallet.get().balance(p.getUUID());
            if (paid != (act == CabinPayloads.Act.LEARN ? 0 : quote.price())) throw new IllegalStateException("Wrong layout charge");
            LOG.info("Cabin library {}: {} groups, {} coins", act, quote.available(), paid);
        }
        BlockPos c = cabin.plot().centre();
        look(p, Vec3.atCenterOf(c.offset(2, 4, 2)), Vec3.atCenterOf(c.offset(-3, 1, -9)), true);
    }

    private static void palace(ServerPlayer player) {
        player.closeContainer();
        var cabin = CabinState.get(player.server).of(player.getUUID()).orElseThrow();
        if (withSupplies()) {
            standAt(player, plot(player).lift(CabinTier.T3));
            payUpgrade(player, CabinTier.T4, "");
        } else Cabins.grow(player, CabinTier.T4);
        BlockPos lift = cabin.plot().lift(cabin.tier());
        standAt(player, lift);
        CabinDesign.apply(player, "windows");
        CabinDesign.apply(player, "twilight");
        CabinDesign.apply(player, "stars");
        player.getInventory().add(new ItemStack(ArkItems.CABIN_PERMIT.get()));
        var layout = CabinLayout.PALACE;
        var action = CabinPayloads.CabinAction.order(lift, CabinPayloads.Act.PERMIT, layout, layout.preview(player, cabin));
        CabinLifts.act(player, action).ifPresent(why -> { throw new IllegalStateException(why.getString()); });
        BlockPos c = cabin.plot().centre();
        look(player, Vec3.atCenterOf(c.offset(-5, 3, 5)), Vec3.atCenterOf(c.offset(3, 1, -5)), true);
    }

    /** Grown to T3 and lived in: storage along the north wall, a farm to the west, a bed and workbenches to the east, animals. */
    private static void t3(ServerPlayer player) {
        showroom(player, CabinDesign.SKY);
        if (withSupplies()) {
            Wallet.get().deposit(player.getUUID(), 96000, ApocArk.id("scenes"));
            standAt(player, plot(player).lift(CabinTier.T1));
            payUpgrade(player, CabinTier.T2, "");
            supplies(player, CabinTier.T3);
            standAt(player, plot(player).lift(CabinTier.T2));
            payUpgrade(player, CabinTier.T3, "");
        } else Cabins.grow(player, CabinTier.T3);
        ServerLevel level = player.serverLevel();
        BlockPos c = plot(player).centre();
        // A rug in the middle.
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(2, 0, 2))) level.setBlockAndUpdate(p, Blocks.RED_CARPET.defaultBlockState());
        // Storage along the north wall: double chests, barrels, a shelf of books.
        for (int x = -6; x <= -1; x += 2) {
            level.setBlockAndUpdate(c.offset(x, 0, -6), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH).setValue(ChestBlock.TYPE, ChestType.RIGHT));
            level.setBlockAndUpdate(c.offset(x + 1, 0, -6), Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH).setValue(ChestBlock.TYPE, ChestType.LEFT));
        }
        for (int x = -6; x <= -1; x++) level.setBlockAndUpdate(c.offset(x, 1, -6), Blocks.BARREL.defaultBlockState());
        for (int x = 0; x <= 2; x++) {
            level.setBlockAndUpdate(c.offset(x, 0, -6), Blocks.BOOKSHELF.defaultBlockState());
            level.setBlockAndUpdate(c.offset(x, 1, -6), Blocks.BOOKSHELF.defaultBlockState());
        }
        level.setBlockAndUpdate(c.offset(1, 2, -6), Blocks.LANTERN.defaultBlockState());
        // A farm in the west: wheat and carrots round water. Put down without their neighbours' shapes being updated: the room
        // has just grown, and crops checking their light before it has spread would pop off.
        int quietly = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (int dx = -6; dx <= -3; dx++) {
            for (int dz = -2; dz <= 4; dz++) {
                BlockPos p = c.offset(dx, 0, dz);
                if (dx == -5 && dz == 1) {
                    level.setBlock(p, Blocks.WATER.defaultBlockState(), quietly);
                    continue;
                }
                level.setBlock(p, Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7), quietly);
                BlockState crop = (dz < 1 ? Blocks.WHEAT : Blocks.CARROTS).defaultBlockState();
                level.setBlock(p.above(), crop.setValue(CropBlock.AGE, Math.floorMod(dx * 3 + dz * 5, 8)), quietly);
            }
        }
        // East: a bed, a crafting table, a furnace and a smoker, a lantern.
        level.setBlockAndUpdate(c.offset(6, 0, 3), Blocks.BLUE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, BedPart.HEAD));
        level.setBlockAndUpdate(c.offset(5, 0, 3), Blocks.BLUE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.PART, BedPart.FOOT));
        level.setBlockAndUpdate(c.offset(6, 0, -2), Blocks.CRAFTING_TABLE.defaultBlockState());
        level.setBlockAndUpdate(c.offset(6, 0, -1), Blocks.FURNACE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(c.offset(6, 0, 0), Blocks.SMOKER.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(c.offset(6, 1, 0), Blocks.LANTERN.defaultBlockState());
        level.setBlockAndUpdate(c.offset(4, 0, -5), Blocks.POTTED_FERN.defaultBlockState());
        level.setBlockAndUpdate(c.offset(-1, 4, 2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));
        // Things on the walls: frames with what was brought home.
        frame(level, c.offset(3, 2, -7), Direction.SOUTH, new ItemStack(Items.IRON_SWORD));
        frame(level, c.offset(4, 2, -7), Direction.SOUTH, new ItemStack(Items.COMPASS));
        frame(level, c.offset(7, 2, 1), Direction.WEST, new ItemStack(Items.CLOCK));
        // Livestock brought aboard, and their young.
        animal(level, EntityType.COW.create(level), c.offset(2, 0, 4), false);
        animal(level, EntityType.COW.create(level), c.offset(3, 0, 5), true);
        Sheep sheep = EntityType.SHEEP.create(level);
        sheep.setColor(DyeColor.WHITE);
        animal(level, sheep, c.offset(0, 0, 5), false);
        Chicken chicken = EntityType.CHICKEN.create(level);
        animal(level, chicken, c.offset(-2, 0, 5), false);
        look(player, new Vec3(c.getX() + 5.5, c.getY() + 4.2, c.getZ() + 5.8), new Vec3(c.getX() - 2.5, c.getY(), c.getZ() - 2.5), true);
    }

    /** The same T3 at eye height, from the farm towards the bed. */
    private static void t3Floor(ServerPlayer player) {
        BlockPos c = plot(player).centre();
        look(player, new Vec3(c.getX() - 1.5, c.getY(), c.getZ() - 4.5), new Vec3(c.getX() + 5, c.getY() + 0.5, c.getZ() + 3), false);
    }

    /** The lift's screen in the T3: it goes back down; it offers T4. */
    private static void t3Screen(ServerPlayer player) {
        CabinPlot plot = plot(player);
        BlockPos lift = plot.lift(CabinTier.T3);
        standAt(player, lift);
        if (withSupplies()) {
            supplies(player, CabinTier.T4);
        }
        // Guests on the list, as names noted when added (they need not be online).
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElseThrow();
        state.addGuest(cabin, UUID.nameUUIDFromBytes("Mira".getBytes()), "Mira");
        state.addGuest(cabin, UUID.nameUUIDFromBytes("Holt".getBytes()), "Holt");
        CabinLifts.panel(player, lift, true);
    }

    /** An item frame on the wall block {@code on}, facing out of it. */
    private static void frame(ServerLevel level, BlockPos on, Direction facing, ItemStack item) {
        ItemFrame frame = new ItemFrame(level, on.relative(facing), facing);
        frame.setItem(item);
        level.addFreshEntity(frame);
    }

    private static void animal(ServerLevel level, net.minecraft.world.entity.animal.Animal animal, BlockPos at, boolean young) {
        animal.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.random.nextFloat() * 360, 0);
        if (young) animal.setAge(-24000);
        animal.setNoAi(true);
        level.addFreshEntity(animal);
    }
}
