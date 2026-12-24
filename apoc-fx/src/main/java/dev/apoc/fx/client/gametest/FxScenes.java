package dev.apoc.fx.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.CameraPoint;
import dev.apoc.fx.CameraShot;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.Dissolving;
import dev.apoc.fx.ScreenBlur;
import dev.apoc.fx.ScreenCover;
import dev.apoc.fx.ScreenFocus;
import dev.apoc.fx.client.FxClient;
import dev.apoc.fx.client.FxClock;
import dev.apoc.fx.client.Malaise;
import dev.apoc.fx.client.atmosphere.AtmosphereClient;
import dev.apoc.fx.client.atmosphere.AtmosphereRenderer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs each effect on a fixed frame, so a change to a pass can be checked by
 * eye, with and without a shader pack. Runs when the client starts with {@code -Dapoc.fx.scenes} set
 * ({@code ./gradlew :apoc-fx:runClient -PfxScenes}): it creates a superflat world, builds a row of coloured pillars at
 * 4, 12 and 30 blocks with things to dissolve to their left (an armour stand in armour, a sheep, dropped items), plays
 * each scene with the effect clock held (or, for a scene that goes through the server, after waiting its ticks), saves
 * {@code screenshots/apoc-fx-<scene>.png} in the run directory, and quits.
 */
@EventBusSubscriber(modid = ApocFx.MODID, value = Dist.CLIENT)
public final class FxScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.fx.scenes") != null;
    /** Frames to let a scene settle (and a shader pack catch up) before the picture is taken. */
    private static final int SETTLE_FRAMES = 30;
    /** Ticks for the world's chunks to load and draw before the first scene. */
    private static final int WARM_UP_TICKS = 100;
    /**
     * Ticks after joining before the scene is redrawn. Iris rebuilds its pipeline when the world opens, and Sodium
     * restarts its chunk builder with it; a block that changes during that second can be missing from the drawn
     * chunks, so the runner waits for the pillars to reach the client and then has every chunk rebuilt.
     */
    private static final int REDRAW_AFTER_TICKS = 40;

    static final BlockPos EYE_BLOCK = new BlockPos(0, -60, 0);
    private static final Vec3 NEAR = new Vec3(-2.5, -58, 4.5), MIDDLE = new Vec3(0.5, -58, 12.5), FAR = new Vec3(3.5, -58, 30.5);
    /** Things to dissolve, left of the pillars, and how long their dissolve takes. */
    private static final Vec3 STAND = new Vec3(4.5, -60, 7.5), SHEEP = new Vec3(2.5, -60, 9.5), ITEMS = new Vec3(3.5, -60, 5);
    private static final int DISSOLVE_TICKS = 40;
    private static final Vec3 FALLEN = new Vec3(1.5, -60, 6.5);
    private static final int FALLEN_TICKS = 60;

    /**
     * A scene: what starts it, how many game ticks to let pass (as well as the settle frames) before the picture, and
     * what to do on each of those ticks.
     */
    record Scene(String name, Runnable start, int waitTicks, IntConsumer onTick) {
        Scene(String name, Runnable start) {
            this(name, start, 0, t -> {});
        }

        Scene(String name, Runnable start, int waitTicks) {
            this(name, start, waitTicks, t -> {});
        }
    }

    private enum Stage { TITLE, LOADING, BUILDING, WARMING, SCENES, QUITTING, DONE }

    /**
     * Ticks between the last picture and quitting, back in the overworld. Quitting while the Nether's chunks are still
     * being made leaves the integrated server spinning in its shutdown forever: it keeps putting off unloading a chunk
     * whose generation has not finished.
     */
    private static final int QUIT_AFTER_TICKS = 200;

    private static Stage stage = Stage.TITLE;
    private static int ticks, frames, sceneTicks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        SCENES.add(new Scene("baseline", () -> {}));
        SCENES.add(new Scene("blur", () -> hold(10, () -> FxClient.blur(ScreenBlur.of(0.6f, 4, 100, 4)))));
        SCENES.add(new Scene("focus_near", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(NEAR), 1.5f, 1, 4, 100, 4)))));
        SCENES.add(new Scene("focus_far", () -> hold(10, () -> FxClient.focus(ScreenFocus.on(CameraPoint.world(FAR), 3, 1, 4, 100, 4)))));
        SCENES.add(new Scene("malaise_vertigo", () -> hold(50, () -> Malaise.jump(new Malaise(1, 1, 0, 0, 0)))));
        SCENES.add(new Scene("malaise_fever", () -> hold(12, () -> Malaise.jump(new Malaise(0, 0, 1, 0, 0)))));
        SCENES.add(new Scene("malaise_lights", () -> hold(3, () -> Malaise.jump(new Malaise(0, 0, 0, 1, 0)))));
        SCENES.add(new Scene("malaise_lights_later", () -> hold(13, () -> Malaise.jump(new Malaise(0, 0, 0, 1, 0)))));
        SCENES.add(new Scene("malaise_gray", () -> hold(10, () -> Malaise.jump(new Malaise(0, 0, 0, 0, 1)))));
        SCENES.add(new Scene("shot_cinema", () -> hold(30, () -> FxClient.play(CameraShot.of(
                CameraPoint.world(new Vec3(-6, -55, 6)), CameraPoint.world(MIDDLE)).timing(20, 200, 20).letterbox().cinema()))));
        SCENES.add(new Scene("cover_half", () -> hold(10, () -> FxClient.cover(ScreenCover.white(20, 10, 20)))));
        // The armour stand (armour, sword, shield), the sheep (wool over its body) and the dropped items, half gone. The
        // sweep is started on this client alone; the noise goes through the server, which freezes the stand and the
        // sheep, takes the items away at once (the client draws what is left of them) and the rest at the end, so it
        // comes after the sweep. The clock is held; the noise waits for the server's message to arrive.
        SCENES.add(new Scene("dissolve_sweep", () -> hold(DISSOLVE_TICKS * 0.5f, () -> dissolveSubjects(DissolveShape.sweep(0, -1, 0)))));
        SCENES.add(new Scene("dissolve_noise", () -> hold(DISSOLVE_TICKS * 0.45f + 1, FxScenes::dissolveSubjectsOnServer), 4));
        // Through the server, in real time: a pig starts dissolving and is killed. It falls on the clients and stays
        // frozen on the server (vanilla does not remove it after 20 ticks); the picture is taken halfway.
        SCENES.add(new Scene("dissolve_fallen", FxScenes::dissolveFallenPig, FALLEN_TICKS / 2 + 5));
        // Twenty villagers at once through the server, frame times measured (logged).
        SCENES.add(new Scene("dissolve_mobs_timed", () -> {}, MobScenes.END + 4, MobScenes::tick));
        // Blocks, north of the player, through the server: the blocks go at once and their ghosts dissolve. The clock is
        // held halfway; the ticks waited let the ghosts arrive and the chunk be redrawn without the blocks.
        SCENES.add(new Scene("dissolve_blocks", () -> hold(BlockScenes.TICKS / 2f + 1, BlockScenes::dissolveCube), 6));
        SCENES.add(new Scene("dissolve_replace", () -> hold(BlockScenes.TICKS / 2f + 1, BlockScenes::replaceWall), 6));
        // In real time: 1024 blocks dissolve while the frame times are measured (logged), a picture halfway and at the end.
        SCENES.add(new Scene("dissolve_blocks_timed", () -> {}, BlockScenes.END + 4, BlockScenes::manyTick));
        // The atmosphere (the sample profiles, not in the jar), in real time: the ash storm through the server by day, at
        // night and from indoors; the storm's warning with its own wind and the horizon darkening towards its eye; two
        // atmospheres mixed; snow with frost on the lens; rain with water on the lens and a flash. Then the frame times.
        SCENES.add(new Scene("atmosphere_ash", AtmosphereScenes::ash, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_night", AtmosphereScenes::night, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_indoor", AtmosphereScenes::indoor, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_warning", AtmosphereScenes::warning, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_blend", AtmosphereScenes::blend, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_cold", AtmosphereScenes::cold, AtmosphereScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("atmosphere_rain", AtmosphereScenes::rain, AtmosphereScenes.WAIT, AtmosphereScenes::rainTick));
        // The storm moving as raid moves it: its eye and wind changed every 15 ticks; pictures along the way, and how far
        // the picture's inputs moved from one frame to the next (logged).
        SCENES.add(new Scene("atmosphere_moving", AtmosphereScenes::movingStart, AtmosphereScenes.MOVING_END + 2, AtmosphereScenes::movingTick));
        SCENES.add(new Scene("atmosphere_timed", AtmosphereScenes::timedStart, AtmosphereScenes.TIMED_END + 4, AtmosphereScenes::timedTick));
        // Clouds and mist: by day, at dusk, under half a storm; what mist may hide, measured; what it takes of a frame.
        AirScenes.addTo(SCENES);
        // Beams of light in the air: at night, by day, in an ash storm, from inside; then the frame times with eight.
        SCENES.add(new Scene("beam_night", BeamScenes::night, BeamScenes.WAIT));
        SCENES.add(new Scene("beam_day", BeamScenes::day, BeamScenes.WAIT));
        SCENES.add(new Scene("beam_storm", BeamScenes::storm, BeamScenes.WAIT, AtmosphereScenes::tick));
        SCENES.add(new Scene("beam_inside", BeamScenes::inside, BeamScenes.WAIT));
        SCENES.add(new Scene("beam_timed", BeamScenes::timedStart, BeamScenes.TIMED_END + 4, BeamScenes::timedTick));
        // A long blur, then the player dies and comes back at once: the blur must not follow them into the next life.
        SCENES.add(new Scene("blur_after_death", RespawnScene::start, RespawnScene.WAIT, RespawnScene::tick));
        // A white cover over a move to the Nether (#55): it leaves the player in the Nether.
        SCENES.add(new Scene("cover_dimension", CrossingScene::start, CrossingScene.MIN_WAIT, CrossingScene::tick));
        // Blocks changed just after a change of dimension (#150), with the redraw and without; ends in the overworld. The
        // first trip of a session misses the most without it, so "with" goes first and has nothing made easy for it.
        SCENES.add(new Scene("redraw_on", () -> RedrawScene.start(true), RedrawScene.MIN_WAIT, RedrawScene::tick));
        SCENES.add(new Scene("redraw_off", () -> RedrawScene.start(false), RedrawScene.MIN_WAIT, RedrawScene::tick));
        // A corridor underground, lit white, red, both, white with red on the other side of the wall, and by a broken lamp;
        // then what it takes of a frame.
        SCENES.add(new Scene("light_white", LightScenes::white, LightScenes.WAIT));
        SCENES.add(new Scene("light_red", LightScenes::red, LightScenes.WAIT));
        SCENES.add(new Scene("light_mixed", LightScenes::mixed, LightScenes.WAIT));
        SCENES.add(new Scene("light_beside", LightScenes::beside, LightScenes.WAIT));
        SCENES.add(new Scene("light_broken_on", LightScenes::brokenOn, LightScenes.WAIT));
        SCENES.add(new Scene("light_broken_out", LightScenes::brokenOut, LightScenes.WAIT));
        SCENES.add(new Scene("light_timed", LightScenes::timedStart, LightScenes.TIMED_END + 4, LightScenes::timedTick));
        // Woods at night: as vanilla has them, in the dark, by lamps, through the five goggles; then what it takes of a frame.
        SCENES.add(new Scene("view_plain", ViewScenes::plain, ViewScenes.FIRST_WAIT, ViewScenes::tick));
        SCENES.add(new Scene("view_dark", ViewScenes::dark, ViewScenes.WAIT, ViewScenes::tick));
        SCENES.add(new Scene("view_dark_unlit", ViewScenes::darkByPicture, ViewScenes.WAIT, ViewScenes::tick));
        SCENES.add(new Scene("view_dark_day", ViewScenes::darkByDay, ViewScenes.WAIT, ViewScenes::tick));
        for (String view : List.of("torch", "headlamp", "weapon_light", "old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor")) {
            SCENES.add(new Scene("view_" + view, () -> ViewScenes.through(view), ViewScenes.WAIT, ViewScenes::tick));
        }
        SCENES.add(new Scene("view_timed", ViewScenes::timedStart, ViewScenes.TIMED_END + 4, ViewScenes::timedTick));
        // The same through a thermal imager, with people and animals there; and through the goggles by day, and with a lamp on.
        SCENES.add(new Scene("view_thermal", ViewScenes::thermal, ViewScenes.FIRST_WAIT, ViewScenes::tick));
        SCENES.add(new Scene("view_thermal_day", ViewScenes::thermalByDay, ViewScenes.WAIT, ViewScenes::tick));
        SCENES.add(new Scene("view_thermal_timed", ViewScenes::thermalTimedStart, ViewScenes.THERMAL_TIMED_END + 4, ViewScenes::thermalTimedTick));
        for (String view : List.of("old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor")) {
            SCENES.add(new Scene("view_dazzle_" + view, () -> ViewScenes.dazzled(view), ViewScenes.WAIT, ViewScenes::tick));
        }
        SCENES.add(new Scene("view_dazzle_lamp", () -> ViewScenes.dazzledByLamp("new_binocular"), ViewScenes.WAIT, ViewScenes::tick));
        TacticalFxScenes.addTo(SCENES);
        ColumnScenes.addTo(SCENES);
        WarpScenes.addTo(SCENES);
        // -PfxScenes=<prefix>: only the scenes whose names start with it.
        String only = System.getProperty("apoc.fx.scenes", "all");
        if (!only.isEmpty() && !only.equals("all") && !only.equals("true")) SCENES.removeIf(s -> !s.name().startsWith(only));
    }

    /** A scene of another mod's, after all of these; from its {@code gametest} package, while mods load. */
    public static void add(String name, Runnable start, int waitTicks) {
        SCENES.add(new Scene(name, start, waitTicks));
    }

    private static void dissolveFallenPig() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            ServerLevel level = server.overworld();
            Pig pig = EntityType.PIG.create(level);
            if (pig == null) return;
            pig.moveTo(FALLEN.x, FALLEN.y, FALLEN.z, 200, 0);
            level.addFreshEntity(pig);
            Dissolving.entity(pig, DissolveShape.sweep(0, -1, 0), FALLEN_TICKS, Dissolving.EMBER);
            pig.kill();
        });
    }

    private static boolean subject(Entity e) {
        return e instanceof ArmorStand || e instanceof Sheep || e instanceof ItemEntity;
    }

    private static void dissolveSubjects(DissolveShape shape) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (subject(e)) FxClient.dissolveEntity(e, shape, DISSOLVE_TICKS, Dissolving.EMBER);
        }
    }

    private static void dissolveSubjectsOnServer() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            List<Entity> subjects = new ArrayList<>();
            for (Entity e : server.overworld().getAllEntities()) if (subject(e)) subjects.add(e);
            for (Entity e : subjects) Dissolving.entity(e, DissolveShape.noise(), DISSOLVE_TICKS, Dissolving.EMBER);
        });
    }

    private FxScenes() {}

    /** Starts an effect now and holds the clock {@code age} ticks into it. */
    static void hold(float age, Runnable start) {
        long t = FxClock.tick();
        FxClock.hold((double) t);
        start.run();
        FxClock.hold((double) t + age);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                    // First start in a fresh run directory: skip the accessibility onboarding.
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    // No tutorial hints: they are toasts, which no GUI layer or cover reaches.
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    // Another window taking the focus would open the pause menu and stop the effect clock mid-scene.
                    mc.options.pauseOnLostFocus = false;
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> buildScene(server));
                    stage = Stage.BUILDING;
                    ticks = 0;
                }
            }
            case BUILDING -> {
                if (++ticks >= REDRAW_AFTER_TICKS && sceneArrived(mc)) {
                    mc.levelRenderer.allChanged();
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) {
                    stage = Stage.SCENES;
                    next();
                }
            }
            case SCENES -> SCENES.get(index).onTick().accept(++sceneTicks);
            case QUITTING -> {
                if (++ticks == 1 && mc.getSingleplayerServer() != null) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> CrossingScene.backHome(server, EYE_BLOCK));
                }
                if (ticks >= QUIT_AFTER_TICKS) {
                    stage = Stage.DONE;
                    mc.stop();
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SCENES) return;
        if ("dissolve_mobs_timed".equals(SCENES.get(index).name())) MobScenes.frame(sceneTicks);
        if ("dissolve_blocks_timed".equals(SCENES.get(index).name())) BlockScenes.manyFrame(sceneTicks);
        if ("atmosphere_timed".equals(SCENES.get(index).name())) AtmosphereScenes.timedFrame(sceneTicks);
        if ("atmosphere_moving".equals(SCENES.get(index).name())) AtmosphereScenes.movingFrame(sceneTicks);
        if ("beam_timed".equals(SCENES.get(index).name())) BeamScenes.timedFrame(sceneTicks);
        if ("view_thermal_timed".equals(SCENES.get(index).name())) ViewScenes.thermalTimedFrame(sceneTicks);
        boolean crossing = "cover_dimension".equals(SCENES.get(index).name());
        if (crossing) CrossingScene.frame();
        if (++frames < SETTLE_FRAMES || sceneTicks < SCENES.get(index).waitTicks()) return;
        if ("blur_after_death".equals(SCENES.get(index).name())) RespawnScene.report();
        if (crossing) {
            if (!CrossingScene.ready()) return;
            CrossingScene.report();
        }
        if (SCENES.get(index).name().startsWith("redraw_") && !RedrawScene.ready()) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-fx-" + SCENES.get(index).name() + ".png";
        if (SCENES.get(index).name().startsWith("atmosphere")) {
            LOG.info("apoc-fx scene {}: {} atmosphere particles in the last frame", SCENES.get(index).name(), AtmosphereRenderer.particlesLastFrame());
        }
        Consumer<net.minecraft.network.chat.Component> done = message -> LOG.info("apoc-fx scene {}: {}", name, message.getString());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), done);
        next();
    }

    private static void next() {
        FxClient.reset();
        FxClient.clearDissolves();
        AtmosphereClient.reset();
        BeamScenes.clear();
        TacticalFxScenes.clear();
        ColumnScenes.clear();
        WarpScenes.clear();
        LightScenes.clear();
        ViewScenes.clear();
        FxClock.hold(null);
        frames = 0;
        sceneTicks = 0;
        index++;
        if (index >= SCENES.size()) {
            stage = Stage.QUITTING;
            ticks = 0;
            LOG.info("apoc-fx scenes done: {} pictures in {}", SCENES.size(), Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots"));
            return;
        }
        LOG.info("apoc-fx scene {}", SCENES.get(index).name());
        SCENES.get(index).start().run();
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-fx-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
        rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** Noon, clear sky; the player at the origin facing south down a row of pillars. */
    private static void buildScene(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        CrossingScene.netherRoom(server);
        pillar(level, NEAR, Blocks.RED_CONCRETE);
        pillar(level, MIDDLE, Blocks.LIME_CONCRETE);
        pillar(level, FAR, Blocks.BLUE_CONCRETE);
        for (int x = -12; x <= 12; x++) {
            for (int y = -60; y < -50; y++) level.setBlockAndUpdate(new BlockPos(x, y, 48), Blocks.WHITE_CONCRETE.defaultBlockState());
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.teleportTo(level, EYE_BLOCK.getX() + 0.5, EYE_BLOCK.getY(), EYE_BLOCK.getZ() + 0.5, 0, 0);
        }
        addSubjects(level);
        BlockScenes.build(level);
        AtmosphereScenes.build(level);
        AirScenes.build(level);
        LightScenes.build(level);
        if (SCENES.stream().anyMatch(s -> s.name().startsWith("view_"))) ViewScenes.build(level);
    }

    /** Things to dissolve, to the left of the pillars: no AI, so they stay put and face the camera. */
    private static void addSubjects(ServerLevel level) {
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        if (stand != null) {
            stand.moveTo(STAND.x, STAND.y, STAND.z, 160, 0);
            stand.setShowArms(true);
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            stand.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
            stand.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.GOLDEN_BOOTS));
            stand.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            stand.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            level.addFreshEntity(stand);
        }
        Sheep sheep = EntityType.SHEEP.create(level);
        if (sheep != null) {
            sheep.moveTo(SHEEP.x, SHEEP.y, SHEEP.z, 200, 0);
            sheep.setNoAi(true);
            sheep.setPersistenceRequired();
            level.addFreshEntity(sheep);
        }
        dropped(level, ITEMS, new ItemStack(Items.GRASS_BLOCK));
        dropped(level, ITEMS.add(0.8, 0, -0.4), new ItemStack(Items.GOLDEN_APPLE));
    }

    private static void dropped(ServerLevel level, Vec3 at, ItemStack stack) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, stack, 0, 0, 0);
        item.setNeverPickUp();
        item.setUnlimitedLifetime();
        level.addFreshEntity(item);
    }

    private static void pillar(ServerLevel level, Vec3 at, Block block) {
        BlockPos base = BlockPos.containing(at.x, -60, at.z);
        for (int y = 0; y < 5; y++) level.setBlockAndUpdate(base.above(y), block.defaultBlockState());
    }

    /** Whether the client's copy of the world has the top of every pillar and the wall's far corner. */
    private static boolean sceneArrived(Minecraft mc) {
        return mc.level != null
                && top(mc, NEAR).is(Blocks.RED_CONCRETE)
                && top(mc, MIDDLE).is(Blocks.LIME_CONCRETE)
                && top(mc, FAR).is(Blocks.BLUE_CONCRETE)
                && mc.level.getBlockState(new BlockPos(12, -51, 48)).is(Blocks.WHITE_CONCRETE);
    }

    private static net.minecraft.world.level.block.state.BlockState top(Minecraft mc, Vec3 at) {
        return mc.level.getBlockState(BlockPos.containing(at.x, -56, at.z));
    }
}
