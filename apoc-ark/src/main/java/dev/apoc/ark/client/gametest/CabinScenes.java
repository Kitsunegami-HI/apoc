package dev.apoc.ark.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.cabin.BathDeck;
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
import dev.apoc.ark.cabin.WorkshopMenu;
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
    static final String MODE = "cabins", SUITE = "suite";
    private static final boolean FILM = "factory_clip".equals(System.getProperty("apoc.ark.scenes"));
    static final boolean FACTORY = FILM || "factory".equals(System.getProperty("apoc.ark.scenes"));
    static final boolean BATHS = "baths".equals(System.getProperty("apoc.ark.scenes"));
    static final boolean HOMES = "homes".equals(System.getProperty("apoc.ark.scenes"));
    private static final boolean TOUR = HOMES || BATHS || FACTORY || SUITE.equals(System.getProperty("apoc.ark.scenes"));
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = TOUR || MODE.equals(System.getProperty("apoc.ark.scenes"));
    /** Ticks to let the world, then each scene, settle before its picture. */
    private static final int WARM_UP_TICKS = TOUR ? 90 : 160, SETTLE_TICKS = TOUR ? 42 : 60;

    /** A picture: what the server does for it, and whether the interface shows. */
    private record Scene(String name, Consumer<ServerPlayer> set, boolean gui) {}

    private static final List<Scene> SCENES = HOMES ? List.of(
            new Scene("home_start", p -> {
                t1(p);
                angle(p, .1, .22, 2.82, -.1, 1.36, -2.6);
            }, false),
            new Scene("home_corner", p -> angle(p, 2.3, .04, .9, -2.43, 1.24, -2.38), false),
            new Scene("home_close", p -> {
                var head = plot(p).centre().offset(-3, 1, -2);
                p.level().getBlockState(head).useWithoutItem(p.level(), p, new net.minecraft.world.phys.BlockHitResult(
                        head.getCenter(), Direction.SOUTH, head, false));
                angle(p, .1, .22, 2.82, -.1, 1.36, -2.6);
            }, false),
            new Scene("home_fox", p -> angle(p, -.72, .06, 2.55, -3, 1.36, .4), false),
            new Scene("home_menu", p -> {
                var lift = plot(p).lift(CabinTier.T1);
                standAt(p, lift);
                CabinLifts.open(p, lift);
            }, true),
            new Scene("home_plans", p -> CabinLifts.act(p, CabinPayloads.CabinAction.of(
                    plot(p).lift(CabinTier.T1), CabinPayloads.Act.PREVIEW)), true),
            new Scene("home_hearth", p -> {
                arrange(p, CabinTier.T2, CabinLayout.HEARTH, CabinDesign.SEALED, CabinDesign.MAPLE);
                angle(p, -.17, .23, 3.95, -.51, 1.21, -1.86);
            }, false),
            new Scene("home_winter", p -> angle(p, 2.34, .11, 3.5, -2.7, 1.2, -1.93), false),
            new Scene("home_garden", p -> {
                arrange(p, CabinTier.T3, CabinLayout.GARDEN, CabinDesign.SKY, CabinDesign.SAGE);
                angle(p, .36, 1.14, 5.52, 0, 1.51, -2.42);
            }, false),
            new Scene("home_citrus", p -> angle(p, -.92, 1.03, 2.16, 5.7, 1.63, -2.4), false),
            new Scene("home_library", p -> {
                arrange(p, CabinTier.T4, CabinLayout.LIBRARY, CabinDesign.SEALED, CabinDesign.STARS, CabinDesign.TWILIGHT);
                angle(p, -.48, .75, 6.67, .3, 2.28, -2.55);
            }, false),
            new Scene("home_night", p -> angle(p, 4.37, 4.35, -4.86, -.8, 5.28, -7.5), false),
            new Scene("home_books", p -> angle(p, -2.02, .14, -4.73, -4.88, 1.44, -7.92), false),
            new Scene("home_palace", p -> {
                arrange(p, CabinTier.T5, CabinLayout.PALACE, CabinDesign.SKY, CabinDesign.LINEN, CabinDesign.IVORY);
                angle(p, 2.78, 1.48, 9.34, -.2, 3.13, -4.18);
            }, false),
            new Scene("home_tree", p -> angle(p, -6.3, .22, 3.31, 1.65, 1.6, -1.1), false),
            new Scene("home_gallery", p -> angle(p, -5.28, 5.24, -6.97, 1.17, 1.6, 1.2), false),
            new Scene("home_kitchen", p -> angle(p, -6.09, .22, -7.34, -10.12, 1.32, -11), false)
    ) : BATHS ? List.of(
            new Scene("bath_home", CabinScenes::t1, false),
            new Scene("bath_controls", p -> {
                var lift = plot(p).lift(CabinTier.T1);
                standAt(p, lift);
                for (var d : CabinDesign.values()) if (d.bath() && d.pattern)
                    p.getInventory().add(new ItemStack(ArkItems.PATTERNS.get(d).get()));
                CabinLifts.open(p, lift);
            }, true),
            new Scene("bath_decor", p -> {}, true),
            new Scene("bath_parlour", p -> {
                bathRide(p, false);
                bathView(p, CabinDesign.PARLOUR);
            }, false),
            new Scene("bath_fish", p -> bathAngle(p, -1.12, .75, -1.6, .06, 2.64, -6), false),
            new Scene("bath_shower", p -> {
                var pos = BathDeck.centre(plot(p)).offset(7, 1, -2);
                p.level().getBlockState(pos).useWithoutItem(p.level(), p, new net.minecraft.world.phys.BlockHitResult(
                        Vec3.atCenterOf(pos), Direction.WEST, pos, false));
                bathAngle(p, 4.7, .22, 1.82, 6.25, 1.5, -2.25);
            }, false),
            new Scene("bath_vanity", p -> bathAngle(p, -3.45, .14, 4.35, -7, 1.14, 2.68), false),
            new Scene("bath_wc", p -> bathAngle(p, -5.5, .12, 7.6, -7, .82, 8.25), false),
            new Scene("bath_sento", p -> bathView(p, CabinDesign.SENTO), false),
            new Scene("bath_sauna", p -> bathAngle(p, 5, .02, .54, 5.78, 1.1, -2.1), false),
            new Scene("bath_cedar", p -> bathAngle(p, 5, .05, -2.94, 6.13, 1.18, -1), false),
            new Scene("bath_onsen", p -> bathView(p, CabinDesign.ONSEN), false),
            new Scene("bath_spring", p -> bathAngle(p, 3.25, .64, 3.5, -1.95, 1.78, -3.72), false),
            new Scene("bath_garden", p -> bathAngle(p, -1.4, .03, -.53, 1.05, 1.64, -5.8), false),
            new Scene("bath_thermae", p -> bathView(p, CabinDesign.THERMAE), false),
            new Scene("bath_columns", p -> bathAngle(p, -3.2, .76, 4.1, 1.92, 1.75, -3.7), false),
            new Scene("bath_return", p -> bathRide(p, true), false)
    ) : FACTORY ? List.of(
            new Scene("suite_factory_home", CabinScenes::t1, false),
            new Scene("suite_factory", p -> angle(p, 9.5, .6, 20.2, 10, 1.44, 24.35), false),
            new Scene("suite_index", p -> angle(p, 8.4, .05, 21.8, 8, 1.15, 24), false),
            new Scene("suite_seal", p -> angle(p, 11.34, .1, 21.9, 12, 1.15, 24), false),
            new Scene("suite_bill", p -> factoryMenu(p, 8, 2, false), true),
            new Scene("suite_catalog", p -> factoryMenu(p, 8, 5, false), true),
            new Scene("suite_bays", p -> factoryMenu(p, 8, 5, true), true),
            new Scene("suite_meals", p -> factoryMenu(p, 12, 5, true), true),
            new Scene("suite_freeze", CabinScenes::stopLines, false),
            new Scene("suite_frozen", p -> {}, false)
    ) : TOUR ? List.of(
            new Scene("suite_hall", p -> look(p, Vec3.atBottomCenterOf(CabinScenes.hullLift).add(-3.4, .56, -5.6),
                    Vec3.atBottomCenterOf(CabinScenes.hullLift).add(-.69, 1.85, -.7), true), false),
            new Scene("suite_panel", p -> look(p, Vec3.atBottomCenterOf(CabinScenes.hullLift).add(.1, .07, -1.86),
                    Vec3.atBottomCenterOf(CabinScenes.hullLift).add(0, 1.68, .18), false), false),
            new Scene("suite_home", CabinScenes::t1, false),
            new Scene("suite_entry", p -> angle(p, -2.42, .44, 15.6, .44, 1.84, 23.6), false),
            new Scene("suite_foyer", p -> angle(p, 0, .4, 23, 0, 1.6, 16), false),
            new Scene("suite_ward", p -> angle(p, -4.8, .94, 20, -10.3, 1.2, 20), false),
            new Scene("suite_plan", p -> angle(p, -10, 2.98, 20, -10.06, 0, 20), false),
            new Scene("suite_beds", p -> angle(p, -6.4, .16, 19.9, -10.45, 1.35, 15.6), false),
            new Scene("suite_pod", p -> angle(p, -8.52, .04, 19.05, -10.0, 1.13, 16.22), false),
            new Scene("suite_workshop", p -> angle(p, 5.14, .6, 20, 11, 1.5, 20), false),
            new Scene("suite_manual", p -> angle(p, 10.6, .4, 19.5, 10, 1.05, 15), false),
            new Scene("suite_service", p -> angle(p, 9.7, .37, 18.04, 14, 1, 20), false),
            new Scene("suite_lines", p -> angle(p, 9.15, .9, 19.6, 10, 1.08, 24.1), false),
            new Scene("suite_press", p -> angle(p, 9.28, .23, 17.56, 8, 1.05, 15), false),
            new Scene("suite_auto", p -> angle(p, 6.45, .44, 21.8, 8, 1.07, 24.2), false),
            new Scene("suite_stock", p -> station(p, 8, 24), true),
            new Scene("suite_packs", p -> station(p, 12, 24), true),
            new Scene("suite_ready", p -> {
                var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
                while (room.ammunition.job(0).advance(p)) {
                    // Fill the tray in the dev tour so both lamp states can be inspected together.
                }
                angle(p, 10.7, .36, 20.55, 10, 1.44, 24.3);
            }, false),
            new Scene("suite_bench", p -> station(p, 8, 15), true),
            new Scene("suite_build", p -> station(p, 12, 15), true),
            new Scene("suite_check", p -> station(p, 14, 20), true),
            new Scene("suite_aisle", p -> angle(p, .1, .14, 16.5, 0, 1.39, 2.5), false),
            new Scene("suite_lift", p -> angle(p, .25, .2, 19.98, 0, 1.83, 24.88), false),
            new Scene("suite_expanded", p -> {
                p.stopRiding();
                Cabins.grow(p, CabinTier.T5);
                angle(p, 0, .45, 21.6, -.12, 1.52, 12.5);
            }, false),
            new Scene("suite_test", CabinScenes::tryPod, false)
    ) : List.of(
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
                    mc.getWindow().setWindowed(TOUR ? 1600 : 1280, 960);
                    mc.options.guiScale().set(TOUR ? 2 : 4);
                    mc.options.fov().set(TOUR ? 71 : 80);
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
                    if (TOUR) mc.options.fov().set(scene.name().equals("suite_plan") ? 96 : 71);
                    if (BATHS && !scene.gui()) mc.options.fov().set(70);
                    mc.options.hideGui = !scene.gui();
                    if (!scene.gui() && mc.screen != null) mc.setScreen(null);
                    server.execute(() -> scene.set().accept(server.getPlayerList().getPlayers().getFirst()));
                } else if (HOMES && ticks == 20 && SCENES.get(index).name().equals("home_plans")
                        && mc.screen instanceof CabinScreen screen) {
                    screen.showDecor(true);
                    screen.showFurniture();
                } else if (FACTORY && ticks == 20 && mc.screen instanceof dev.apoc.ark.client.WorkshopScreen screen) {
                    String key = SCENES.get(index).name();
                    int x = (screen.width - 312) / 2, y = (screen.height - 226) / 2;
                    if (key.equals("suite_bill")) screen.mouseClicked(x + 255, y + 30, 0);
                    if (key.equals("suite_catalog")) screen.mouseClicked(x + 30, y + 98, 0);
                    if (key.equals("suite_bays") || key.equals("suite_meals")) screen.mouseClicked(x + 184, y + 32, 0);
                } else if (FACTORY && (ticks == 25 || ticks == 30) && SCENES.get(index).name().equals("suite_catalog")
                        && mc.screen instanceof dev.apoc.ark.client.WorkshopScreen screen) {
                    screen.mouseClicked((screen.width - 312) / 2 + 116, (screen.height - 226) / 2 + 118, 0);
                } else if (FILM && ticks >= 30 && ticks < 90 && SCENES.get(index).name().equals("suite_factory")) {
                    Screenshot.grab(mc.gameDirectory, "apoc-ark-suite_frame_" + (ticks - 30) + ".png", mc.getMainRenderTarget(), msg -> {});
                } else if (ticks == SETTLE_TICKS / 2 && SCENES.get(index).name().equals("cabin_t3_guests") && mc.screen instanceof CabinScreen screen) {
                    screen.showTab(1);
                } else if (ticks == SETTLE_TICKS / 2 && (SCENES.get(index).name().equals("cabin_decor") || SCENES.get(index).name().equals("bath_decor")) && mc.screen instanceof CabinScreen screen) {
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

    private static void angle(ServerPlayer player, double x, double y, double z, double ax, double ay, double az) {
        Vec3 room = Vec3.atBottomCenterOf(plot(player).centre());
        look(player, room.add(x, y, z), room.add(ax, ay, az), true);
    }

    /** Clear the disposable tour room only, then use a real preview and permit, with no scripted extra props. */
    private static void arrange(ServerPlayer p, CabinTier level, CabinLayout set, CabinDesign... decor) {
        p.closeContainer();
        var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        var box = room.plot().inside(room.tier());
        var at = room.plot().lift(room.tier());
        standAt(p, at);
        for (var pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!p.level().isEmptyBlock(pos)) p.level().removeBlock(pos, false);
        Cabins.grow(p, level);
        showroom(p, decor);
        standAt(p, at);
        p.getInventory().add(ArkItems.CABIN_PERMIT.get().getDefaultInstance());
        var q = set.preview(p, room);
        LOG.info("Room {} {}: {} / {} groups", level, set, q.available(), q.total());
        CabinLifts.act(p, CabinPayloads.CabinAction.order(at, CabinPayloads.Act.PERMIT, set, q))
                .ifPresent(reason -> { throw new IllegalStateException(reason.getString()); });
        p.server.overworld().setDayTime(set == CabinLayout.HEARTH || set == CabinLayout.LIBRARY ? 17000 : 2000);
    }

    private static void bathRide(ServerPlayer p, boolean up) {
        var lift = up ? BathDeck.lift(plot(p)) : plot(p).lift(CabinTier.T1);
        standAt(p, lift);
        CabinLifts.act(p, CabinPayloads.CabinAction.of(lift, CabinPayloads.Act.BATH))
                .ifPresent(reason -> { throw new IllegalStateException(reason.getString()); });
    }

    private static void bathAngle(ServerPlayer p, double x, double y, double z, double ax, double ay, double az) {
        var c = Vec3.atBottomCenterOf(BathDeck.centre(plot(p)));
        look(p, c.add(x, y, z), c.add(ax, ay, az), true);
    }

    private static void bathView(ServerPlayer p, CabinDesign design) {
        standAt(p, BathDeck.lift(plot(p)));
        CabinDesign.apply(p, design.id()).ifPresent(reason -> { throw new IllegalStateException(reason.getString()); });
        bathAngle(p, .03, .85, 6.48, 0, 1.45, -3.15);
    }

    private static void useStation(ServerPlayer p, int x, int z) {
        p.closeContainer();
        var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        var at = room.plot().centre().offset(x, 1, z);
        Direction front = z == 24 ? Direction.NORTH : x == 14 ? Direction.WEST : Direction.SOUTH;
        angle(p, x + 2 * front.getStepX(), 0, z + 2 * front.getStepZ(), x, 1, z);
        var level = p.serverLevel();
        level.getBlockState(at).useWithoutItem(level, p,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(at), front, at, false));
        LOG.info("Workshop {},{} opened {}", x, z, p.containerMenu.getClass().getName());
    }

    private static void station(ServerPlayer p, int x, int z) {
        useStation(p, x, z);
        var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        if (x == 14 && net.neoforged.fml.ModList.get().isLoaded("apoc_guns")
                && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("apoc_raid:gun_oil"))) checkRepair(p);
        if (z != 24) return;
        var menu = (WorkshopMenu)p.containerMenu;
        var machine = x == 8 ? room.ammunition : room.supplies;
        var line = machine.job(0);
        if (x == 12 && BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse("apoc_medical:bandage"))) {
            menu.clickMenuButton(p, WorkshopMenu.SELECT + menu.sheet.index(ResourceLocation.parse("apoc_medical:bandage")));
        }
        for (int i = 0; i < line.product().seconds(machine.tier()) * 2; i++) line.advance(p);
        if (line.stock() == 0 || !menu.clickMenuButton(p, WorkshopMenu.TAKE)) throw new IllegalStateException("No delivery");
        p.getInventory().add(new ItemStack(machine.fuel(), 4));
        for (int i = 0; i < 3; i++) menu.clickMenuButton(p, WorkshopMenu.FEED);
        for (int i = 0; i < line.product().seconds(machine.tier()) * 5 / 6; i++) line.advance(p);
        LOG.info("Workshop {} in tray {}, charged {}", line.id(), line.stock(), line.charges());
    }

    private static void factoryMenu(ServerPlayer p, int x, int level, boolean fill) {
        useStation(p, x, 24);
        var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        var machine = x == 8 ? room.ammunition : room.supplies;
        var menu = (WorkshopMenu)p.containerMenu;
        while (machine.tier() < level) {
            for (var e : menu.sheet.bill().entrySet())
                p.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(e.getKey()), e.getValue()));
            if (!menu.clickMenuButton(p, WorkshopMenu.UPGRADE)) throw new IllegalStateException("Upgrade refused");
            menu = (WorkshopMenu)p.containerMenu;
        }
        if (!fill) {
            if (level == 2) for (var e : menu.sheet.bill().entrySet())
                p.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(e.getKey()), e.getValue()));
            return;
        }
        var ids = x == 8 ? List.of("tacz:45acp", "tacz:556x45", "tacz:308")
                : List.of("minecraft:baked_potato", "minecraft:cooked_beef", "apoc_raid:mre_ration");
        for (int i = 0; i < ids.size(); i++) {
            var id = ResourceLocation.parse(ids.get(i));
            var recipe = machine.plan().find(id);
            int index = menu.sheet.index(id);
            if (index < 0) continue;
            int command = WorkshopMenu.STRIDE * i + WorkshopMenu.SELECT + index;
            if (recipe.blueprint().isPresent() && !recipe.learned(p)) {
                if (menu.clickMenuButton(p, command)) throw new IllegalStateException("Missing blueprint accepted");
                if (!net.neoforged.fml.ModList.get().isLoaded("apoc_trade")) continue;
                var reward = new com.google.gson.JsonObject();
                reward.addProperty("type", "apoc_trade:unlock");
                reward.addProperty("unlock", recipe.blueprint().get().toString());
                dev.apoc.lib.data.Reward.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, reward).getOrThrow().grant(p);
                if (!recipe.learned(p)) throw new IllegalStateException("Research not applied");
                useStation(p, x, 24);
                menu = (WorkshopMenu)p.containerMenu;
            }
            if (machine.job(i).stock() != 0) menu.clickMenuButton(p, WorkshopMenu.STRIDE * i + WorkshopMenu.TAKE);
            if (!menu.clickMenuButton(p, command)) throw new IllegalStateException("Product refused " + id);
            for (int sec = 0; sec < recipe.seconds(level) * 3 / 2; sec++) machine.job(i).advance(p);
            LOG.info("Factory {} Lv.{} bay {} stock {}", id, level, i, machine.job(i).stock());
        }
    }

    private static void stopLines(ServerPlayer p) {
        var room = CabinState.get(p.server).of(p.getUUID()).orElseThrow();
        for (int x : new int[]{8, 12}) {
            useStation(p, x, 24);
            var menu = (WorkshopMenu)p.containerMenu;
            for (int i = 0; i < 3; i++) {
                if (x == 8) while (room.ammunition.job(i).advance(p)) { /* fill one tray */ }
                else menu.clickMenuButton(p, WorkshopMenu.STRIDE * i + WorkshopMenu.PAUSE);
            }
        }
        p.closeContainer();
        angle(p, 9.5, .6, 20.2, 10, 1.44, 24.35);
    }

    private static void checkRepair(ServerPlayer player) {
        var wear = dev.apoc.lib.service.GunWear.get();
        var gun = dev.apoc.ark.compat.tacz.gametest.ShopSample.rifle(player);
        wear.wearTo(gun, .5);
        player.getInventory().selected = 6;
        player.getInventory().setItem(6, gun);
        var oil = BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_raid:gun_oil"));
        var menu = player.containerMenu;
        menu.setCarried(new ItemStack(oil, 2));
        menu.clicked(33, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
        if (wear.left(gun) <= .5 || wear.most(gun) >= 1 || menu.getCarried().getCount() != (player.hasInfiniteMaterials() ? 2 : 1))
            throw new IllegalStateException("Workshop repair failed");
        menu.clicked(34, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
        LOG.info("Workshop service {} / {}", wear.left(gun), wear.most(gun));
    }

    /** Exercise a real use from the foot, including a cross-module speed comparison if medical is present. */
    private static void tryPod(ServerPlayer p) {
        if (!net.neoforged.fml.ModList.get().isLoaded("apoc_medical")) {
            angle(p, -8, .3, 19, -12, 1, 22);
            return;
        }
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
        BlockPos pos = plot(p).centre().offset(-10, 0, 17);
        p.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + 1.5);
        var drug = BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_medical:bandage")).getDefaultInstance();
        int plain = drug.getUseDuration(p);
        for (int x = -13; x <= -7; x += 3) for (int z : new int[]{17, 23}) {
            var foot = plot(p).centre().offset(x, 0, z);
            var info = dev.apoc.lib.service.MedicalApi.get().surgeryBed(p.level(), foot);
            if (info == null || info.taken() || !info.head().equals(foot.relative(z == 17 ? Direction.NORTH : Direction.SOUTH)))
                throw new IllegalStateException("invalid recovery station " + foot);
        }
        p.gameMode.useItemOn(p, p.serverLevel(), ItemStack.EMPTY, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        int assisted = drug.getUseDuration(p);
        var api = dev.apoc.lib.service.MedicalApi.get();
        LOG.info("Suite drug timing {} -> {}; on bed = {}; head = {}", plain, assisted, api.onSurgeryBed(p), api.surgeryBed(p.level(), pos));
        if (!api.onSurgeryBed(p) || plain == 0 || assisted != Math.max(1, Math.round(plain * .5 / 1.7)))
            throw new IllegalStateException("Recovery pod integration failed");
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
