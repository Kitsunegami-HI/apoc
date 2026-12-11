package dev.apoc.optics.client.gametest;

import static dev.apoc.optics.client.gametest.OpticsSets.*;

import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.view.Views;
import dev.apoc.optics.ApocOptics;
import dev.apoc.optics.device.Carried;
import dev.apoc.optics.device.Devices;
import dev.apoc.optics.device.Kind;
import dev.apoc.optics.device.Switches;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the devices worn, held, seen by and in the inventory, each turned on as
 * its key does, and checks that the player sees by them what they should, also after going to the nether and back, dying,
 * and coming back to the world ({@code ./gradlew :apoc-optics:runClient -PopticsScenes}, or {@code -PopticsScenes=} the
 * first letters of those wanted, a comma between). With the other mods and TaCZ in {@code run/mods}, TaCZ's guns and
 * apoc-mobs' mobs are in them. Pictures go to {@code screenshots/optics_<scene>.png}; the log says what went wrong. The
 * window goes out of sight at once: nothing is drawn any differently for that.
 */
@EventBusSubscriber(modid = ApocOptics.MODID, value = Dist.CLIENT)
public final class OpticsScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final @Nullable String WHICH = System.getProperty("apoc.optics.scenes");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int NOON = 6000, NIGHT = 14200;
    /** Ticks: for the world to load; for what moves, and a view, to settle. */
    private static final int WARM_UP = 120, SETTLE = 15, VIEW = 70;

    private static final boolean TACZ = ModList.get().isLoaded("tacz");
    private static final String GUN_IS = TACZ ? "tacz:modern_kinetic_gun[minecraft:custom_data={GunId:\"tacz:m4a1\",GunFireMode:\"AUTO\",GunCurrentAmmoCount:30}" : "minecraft:crossbow[";
    private static final String GUN = GUN_IS + "]", LIT_GUN = lit(true), UNLIT_GUN = lit(false);
    private static final String TORCH = "apoc_optics:flashlight", LIT_TORCH = device("flashlight", true);
    private static final List<String> WORN = List.of("headlamp", "old_monocular", "old_binocular", "new_binocular", "quad", "white_phosphor", "thermal");

    private static String lit(boolean on) {
        return GUN_IS + (TACZ ? "," : "") + "apoc_optics:mounted={id:\"apoc_optics:weapon_light\",components:{\"apoc_optics:on\":" + on + "}}]";
    }

    private static String device(String name, boolean on) {
        return "apoc_optics:" + name + "[apoc_optics:on=" + on + "]";
    }

    private static String helmet(String helmet, String name, boolean on) {
        return helmet.isEmpty() ? device(name, on) : helmet + "[apoc_optics:mounted={id:\"apoc_optics:" + name + "\",components:{\"apoc_optics:on\":" + on + "}}]";
    }

    /** @param fov of vanilla's setting, in degrees */
    private record Look(CameraType from, int fov, boolean gui) {
        static final Look EYES = new Look(CameraType.FIRST_PERSON, 70, true), PICTURE = new Look(CameraType.FIRST_PERSON, 40, false);
        static final Look BEHIND = new Look(CameraType.THIRD_PERSON_BACK, 70, false), BEFORE = new Look(CameraType.THIRD_PERSON_FRONT, 70, false);
    }

    /**
     * @param ticks how long it runs before the picture
     * @param set   on the server, with the player
     * @param then  each tick it runs, on the client
     * @param sees  the view the player has by then, with {@code +lamp} if they have a lamp on too; null: whatever it is
     */
    private record Scene(String name, int ticks, Look look, Consumer<ServerPlayer> set, IntConsumer then, @Nullable String sees) {
        Scene then(IntConsumer newThen) {
            return new Scene(name, ticks, look, set, newThen, sees);
        }

        Scene sees(String view) {
            return new Scene(name, ticks, look, set, then, view);
        }
    }

    private static final List<Scene> SCENES = new ArrayList<>();

    private static Scene scene(String name, int ticks, Look look, Consumer<ServerPlayer> set) {
        return new Scene(name, ticks, look, set, t -> {}, null);
    }

    /** Once everything there is to be in them is registered. */
    private static void plan() {
        worn();
        held();
        seen();
        guns();
        carried();
        away();
        if (!WHICH.isEmpty()) SCENES.removeIf(s -> Arrays.stream(WHICH.split(",")).noneMatch(s.name::startsWith));
    }

    // --- The scenes.

    private static void worn() {
        for (String helmet : List.of("", "minecraft:iron_helmet", "apoc_medical:hazmat_helmet")) {
            if (!exists(helmet)) continue;
            for (boolean on : new boolean[] {false, true}) {
                for (String from : List.of("front", "half", "side")) {
                    String name = "worn_" + (helmet.isEmpty() ? "bare" : helmet.replaceAll(".*:", "")) + (on ? "_on_" : "_off_") + from;
                    SCENES.add(scene(name, SETTLE, Look.PICTURE, player -> {
                        at(player, ROOM, NOON);
                        List<ServerPlayer> row = row(player.server.overworld(), WORN.size(), 5, 0.88, switch (from) {
                            case "front" -> 180;
                            case "half" -> 135;
                            default -> 90;
                        });
                        for (int i = 0; i < row.size(); i++) give(row.get(i), "", "", helmet(helmet, WORN.get(i), on));
                    }));
                }
            }
        }
        for (Look look : List.of(Look.BEFORE, Look.BEHIND)) {
            SCENES.add(scene("worn_self_" + (look == Look.BEFORE ? "front" : "back"), 30, look, player -> {
                at(player, ROOM, NOON);
                row(player.server.overworld(), 0, 0, 0, 0);
                give(player, "", "", helmet("minecraft:iron_helmet", "quad", false));
            }));
        }
        SCENES.add(scene("worn_stands", SETTLE, Look.PICTURE, player -> {
            at(player, ROOM, NOON);
            give(player, "", "", "");
            stands(player.server.overworld(), helmet("minecraft:iron_helmet", "new_binocular", true));
        }));
    }

    private static void held() {
        held("hand_off", NOON, Look.EYES, TORCH, "");
        held("hand_on", NOON, Look.EYES, LIT_TORCH, "");
        held("hand_left", NOON, Look.EYES, GUN, LIT_TORCH);
        for (String from : List.of("front", "side", "night")) {
            SCENES.add(scene("hand_row_" + from, 40, new Look(CameraType.FIRST_PERSON, 50, false), player -> {
                at(player, ROOM, from.equals("night") ? NIGHT : NOON);
                give(player, "", "", "");
                List<ServerPlayer> row = row(player.server.overworld(), 4, 4, 1.4, from.equals("side") ? 90 : 160);
                for (int i = 0; i < 4; i++) beam(row.get(i), i);
            }));
        }
        for (String by : List.of("main", "left", "gun", "head", "main_goggles")) {
            SCENES.add(scene("hand_beam_" + by, 60, new Look(CameraType.FIRST_PERSON, 70, false), player -> {
                at(player, YARD, NIGHT);
                give(player, "", "", by.endsWith("goggles") ? device("quad", true) : "");
                beam(inYard(player.server.overworld()), List.of("main", "left", "gun", "head").indexOf(by.replace("_goggles", "")));
            }));
        }
        held("hand_self_back", NIGHT, Look.BEHIND, LIT_TORCH, "");
        held("hand_self_front", NIGHT, Look.BEFORE, LIT_TORCH, "");
        held("hand_self_left", NIGHT, Look.BEHIND, GUN, LIT_TORCH);
        held("hand_self_gun", NIGHT, Look.BEHIND, LIT_GUN, "");
    }

    private static void held(String name, int time, Look look, String main, String off) {
        SCENES.add(scene(name, 50, look, player -> {
            at(player, time == NOON ? ROOM : WOODS, time);
            row(player.server.overworld(), 0, 0, 0, 0);
            clear(player.server.overworld());
            give(player, main, off, "");
        }));
    }

    /** Each way to have a lamp on. */
    private static void beam(ServerPlayer player, int which) {
        give(player, which == 0 ? LIT_TORCH : which == 1 ? GUN : which == 2 ? LIT_GUN : "", which == 1 ? LIT_TORCH : "", which == 3 ? helmet("minecraft:iron_helmet", "headlamp", true) : "");
    }

    private static void seen() {
        view("view_off", TORCH, "", "", "");
        view("view_flashlight", TORCH, "", "", "apoc_fx:torch+lamp", Kind.LAMP);
        view("view_left", GUN, TORCH, "", "apoc_fx:torch+lamp", Kind.LAMP);
        view("view_headlamp", "", "", helmet("minecraft:iron_helmet", "headlamp", false), "apoc_fx:headlamp+lamp", Kind.LAMP);
        view("view_weapon_light", UNLIT_GUN, "", "", "apoc_fx:weapon_light+lamp", Kind.LAMP);
        for (String name : WORN.subList(1, WORN.size())) view("view_" + name, GUN, "", helmet(name.equals("quad") ? "" : "minecraft:iron_helmet", name, false), "apoc_fx:" + name, Kind.GOGGLES);
        view("view_goggles_and_lamp", UNLIT_GUN, "", helmet("minecraft:iron_helmet", "new_binocular", false), "apoc_fx:new_binocular+lamp", Kind.GOGGLES, Kind.LAMP);
        view("view_off_again", UNLIT_GUN, "", helmet("minecraft:iron_helmet", "new_binocular", false), "", Kind.GOGGLES, Kind.LAMP, Kind.GOGGLES, Kind.LAMP);
    }

    /** In the woods at night, with those things, and those kinds of them turned on (or off) by their keys. */
    private static void view(String name, String main, String off, String head, String sees, Kind... keys) {
        SCENES.add(scene(name, VIEW, Look.EYES, player -> {
            at(player, WOODS, NIGHT);
            crowd(player.server.overworld(), GUN);
            give(player, main, off, head);
            for (Kind key : keys) Switches.pressed(player, key);
        }).sees(sees));
    }

    /** With TaCZ: aiming by its light; and what its light does to the hand that holds the gun, as it is turned on and off and runs down. */
    private static void guns() {
        if (!TACZ) return;
        SCENES.add(scene("gun_aimed", VIEW, Look.EYES, player -> {
            at(player, WOODS, NIGHT);
            crowd(player.server.overworld(), GUN);
            give(player, LIT_GUN, "", "");
        }).then(OpticsScenes::aim).sees("apoc_fx:weapon_light+lamp"));
        int[] since = {-1};
        float[] charge = {1};
        long[] drawn = {0};
        // A minute of it would be twelve writes; this has three, and two presses of the key.
        SCENES.add(scene("gun_drawn_not", 340, Look.EYES, player -> {
            at(player, WOODS, NIGHT);
            player.setGameMode(GameType.SURVIVAL);
            player.setInvulnerable(true);
            give(player, LIT_GUN, "", "");
        }).then(t -> {
            if (t == 100 || t == 130) {
                onServer(player -> Switches.pressed(player, Kind.LAMP));
                since[0] = t;
            }
            float now = Devices.charge(Carried.at(MC.player, EquipmentSlot.MAINHAND));
            if (now != charge[0]) since[0] = t;
            if (since[0] == t) LOG.info("apoc-optics scene gun_drawn_not: at {} the charge is {}, was {}; lamp on: {}", t, now, charge[0], Carried.lit(MC.player));
            charge[0] = now;
            if (t > 60 && drawn[0] != drawn()) LOG.error("apoc-optics scene gun_drawn_not: at {} TaCZ had the gun drawn anew", t);
            drawn[0] = drawn();
            int after = t - since[0];
            if (t > 60 && since[0] >= 0 && after <= 12 && after % 4 == 2) grab(String.format("gun_drawn_not_%03d", t));
        }));
    }

    private static void carried() {
        List<String> gear = new ArrayList<>(ApocOptics.DEVICES.stream().map(d -> d.getId().toString()).toList());
        gear.add("minecraft:iron_helmet[apoc_optics:mounted={id:\"apoc_optics:quad\",components:{\"apoc_optics:charge\":0.5f}}]");
        gear.add(LIT_GUN);
        gear.add("apoc_optics:flashlight[apoc_optics:charge=0.1,apoc_optics:on=true]");
        gear.add("apoc_optics:old_monocular[apoc_optics:charge=0]");
        if (exists("apoc_raid:dry_batteries")) gear.add("apoc_raid:dry_batteries");
        for (String of : List.of("helmet", "gun", "flashlight", "quad")) {
            int slot = 9 + switch (of) {
                case "helmet" -> 9;
                case "gun" -> 10;
                case "flashlight" -> 11;
                default -> 6;
            };
            SCENES.add(scene("inventory_" + of, 30, Look.EYES, player -> {
                at(player, ROOM, NOON);
                clear(player.server.overworld());
                player.setGameMode(GameType.SURVIVAL);
                give(player, "", "", "");
                for (int i = 0; i < gear.size(); i++) player.getInventory().setItem(9 + i, stack(player.registryAccess(), gear.get(i)));
            }).then(t -> {
                if (t == 5) MC.setScreen(new InventoryScreen(MC.player));
                if (MC.screen instanceof InventoryScreen screen) pointAt(screen, slot);
            }));
        }
    }

    /** Goggles that are on stay on: in another dimension, back from it, after dying (with what one had), and coming back to the world. */
    private static void away() {
        String helmet = helmet("minecraft:iron_helmet", "quad", false);
        SCENES.add(scene("away_nether", VIEW, Look.EYES, player -> {
            player.setGameMode(GameType.CREATIVE);
            at(player, WOODS, NIGHT);
            give(player, LIT_TORCH, "", helmet);
            Switches.pressed(player, Kind.GOGGLES);
            inNether(player);
        }).sees("apoc_fx:quad+lamp"));
        SCENES.add(scene("away_back", VIEW, Look.EYES, player -> {
            Switches.pressed(player, Kind.LAMP);
            at(player, WOODS, NIGHT);
        }).sees("apoc_fx:quad"));
        SCENES.add(scene("away_died", VIEW, Look.EYES, ServerPlayer::kill).then(t -> {
            if (MC.screen instanceof DeathScreen && t > 10) {
                MC.player.respawn();
                MC.setScreen(null);
            }
        }).sees("apoc_fx:quad"));
        // With the other mods' worlds there are questions to answer before one can come back.
        if (!ModList.get().isLoaded("apoc_ark")) SCENES.add(scene("away_rejoined", VIEW, Look.EYES, player -> {}).then(t -> {
            if (t == 1) rejoin();
        }).sees("apoc_fx:quad"));
    }

    // --- What they do.

    private static void onServer(Consumer<ServerPlayer> what) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> what.accept(server.getPlayerList().getPlayer(MC.player.getUUID())));
    }

    /** As if the button were held, in a window that is looked at: else TaCZ lets the gun down again. */
    private static void aim(int t) {
        boolean now = t > 20;
        MC.setWindowActive(now);
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, MC.mouseHandler, now, "mouseGrabbed");
        for (KeyMapping key : MC.options.keyMappings) if (key.getName().equals("key.tacz.aim.desc")) key.setDown(now);
    }

    /** When TaCZ last had this player draw their gun. */
    private static long drawn() {
        try {
            Class<?> operator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
            Object data = operator.getMethod("getDataHolder").invoke(operator.getMethod("fromLocalPlayer", LocalPlayer.class).invoke(null, MC.player));
            return data.getClass().getField("clientDrawTimestamp").getLong(data);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("TaCZ is not what it was", e);
        }
    }

    private static void pointAt(InventoryScreen screen, int slot) {
        Slot at = screen.getMenu().getSlot(slot);
        double scale = MC.getWindow().getGuiScale();
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, MC.mouseHandler, (screen.getGuiLeft() + at.x + 8) * scale, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, MC.mouseHandler, (screen.getGuiTop() + at.y + 8) * scale, "ypos");
    }

    private static void rejoin() {
        dismiss();
        MC.level.disconnect();
        MC.disconnect(new GenericMessageScreen(Component.literal("...")));
        MC.createWorldOpenFlows().openWorld(world, () -> LOG.error("apoc-optics scenes: cannot come back to the world"));
    }

    private static <T> T views(String field) {
        return ObfuscationReflectionHelper.getPrivateValue(Views.class, null, field);
    }

    private static void check(Scene scene) {
        if (scene.sees == null) return;
        Object view = views("id");
        boolean lamp = views("lampToo"), dark = views("dark");
        String sees = (view == null ? "" : view) + (lamp ? "+lamp" : "");
        if (dark && Objects.equals(sees, scene.sees)) LOG.info("apoc-optics scene {}: right, it sees '{}'", scene.name, sees);
        else LOG.error("apoc-optics scene {}: wrong, it sees '{}' (dark nights: {}), not '{}'", scene.name, sees, dark, scene.sees);
    }

    // --- The run.

    private enum Stage { TITLE, WARMING, RUNNING, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static String world;
    private static @Nullable String due;
    private static boolean out;

    private OpticsScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (WHICH == null) return;
        if (stage == Stage.TITLE) {
            if (MC.screen instanceof AccessibilityOnboardingScreen) {
                MC.options.onboardAccessibility = false;
                MC.options.save();
                MC.setScreen(new TitleScreen());
            } else if (MC.screen instanceof TitleScreen) {
                MC.options.guiScale().set(3);
                MC.options.renderDistance().set(10);
                MC.getWindow().setWindowed(1920, 1080);
                MC.resizeDisplay();
                plan();
                createWorld();
                stage = Stage.WARMING;
            }
            return;
        }
        if (MC.player == null || MC.level == null || MC.getSingleplayerServer() == null || MC.getOverlay() != null || MC.screen instanceof ReceivingLevelScreen) return;
        ticks++;
        MC.getToasts().clear();
        // They look straight ahead of them, whatever way they were turned.
        for (AbstractClientPlayer player : MC.level.players()) if (player != MC.player) player.yBodyRot = player.yBodyRotO = player.yHeadRot = player.yHeadRotO = player.getYRot();
        if (stage == Stage.WARMING) {
            if (ticks == 1) {
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                onServer(player -> {
                    build(player.server.overworld());
                    at(player, ROOM, NOON);
                    row(player.server.overworld(), WORN.size(), 4.4, 0.75, 180);
                });
            }
            // Sodium may miss what changes as a world loads (any block): have it all drawn again.
            if (ticks == WARM_UP / 2) MC.levelRenderer.allChanged();
            if (ticks < WARM_UP) return;
            stage = Stage.RUNNING;
            next();
        } else if (stage == Stage.RUNNING) {
            Scene scene = SCENES.get(index);
            scene.then.accept(ticks);
            if (ticks < scene.ticks) return;
            if (ticks == scene.ticks) {
                check(scene);
                grab(scene.name);
            } else if (due == null) {
                next();
            }
        }
    }

    private static void grab(String name) {
        due = "optics_" + name + ".png";
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (WHICH == null) return;
        if (!out) {
            out = true;
            GLFW.glfwHideWindow(MC.getWindow().getWindow());
        }
        if (due == null) return;
        Screenshot.grab(MC.gameDirectory, due, MC.getMainRenderTarget(), m -> {});
        due = null;
    }

    private static void next() {
        if (index >= 0) aim(0);
        if (MC.screen != null) MC.setScreen(null);
        ticks = 0;
        if (++index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-optics scenes done: {} in {}", SCENES.size(), MC.gameDirectory.toPath().resolve("screenshots"));
            MC.stop();
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-optics scene {}", scene.name);
        MC.options.setCameraType(scene.look.from);
        MC.options.fov().set(scene.look.fov);
        MC.options.hideGui = !scene.look.gui;
        onServer(scene.set);
    }

    private static void createWorld() {
        try {
            world = FileUtil.findAvailableName(MC.getLevelSource().getBaseDir(), "apoc-optics-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world", e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, null);
        LevelSettings settings = new LevelSettings(world, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
