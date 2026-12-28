package dev.apoc.medical.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalClientConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.injury.Injuries;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.FileUtil;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Screenshots of the body HUD for PRs (#90), dev only: {@code ./gradlew :apoc-medical:runClient -PmedicalScenes} starts
 * the client with {@code -Dapoc.medical.scenes}; this creates a superflat world, gives the player a sample of wounds, and
 * saves {@code run/screenshots/apoc-medical-hud-<shot>.png} at each of the shots below (HUD scale 1.0; 2.0 with the chat
 * open, in a 1600x900 window and in a 1280x720 one, where it shrinks to clear the chat; downed and being got up by a
 * second player; up again with the lethal wound's clock under the wound list; then, seen from behind, crawling on two
 * disabled legs and standing on them on a painkiller, #112; then each drug use motion part way through a real use, in
 * first person and from the front, #132, and a few again crouching, downed and swimming), at GUI scale 3, then quits.
 * The {@code marks} shots fill every spot for a wound mark, on parts hurt more and less, at HUD scales and GUI scales
 * across their range and in the colour-blind colours (#131). The state is the server's own, sent to the
 * client as in play; each shot logs the pose the client holds. {@code -PmedicalScenes=hud} or {@code =drugs} takes only
 * those shots.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class HudScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String WHICH = System.getProperty("apoc.medical.scenes");
    /** {@code screen} is the medical screen's ({@link ScreenScenes}). */
    private static final boolean ENABLED = WHICH != null && !WHICH.equals("screen") && !WHICH.equals("lamp") && !WHICH.equals("geiger") && !WHICH.equals("limbs") && !WHICH.equals("desperate") && !WHICH.equals("advice");
    /** Feet on the superflat ground. */
    private static final int GROUND = -60;

    /**
     * A shot: its name, the HUD scale, the window's size, whether the chat is open, what to set up on the server first,
     * how long to wait before it, where the camera is, whether the use key is held from a few ticks in (a drug use),
     * whether the sneak key is held, whether the player swims ahead, the GUI scale, and whether the HUD's figure is in its
     * colour-blind colours.
     */
    private record Shot(String name, double scale, int width, int height, boolean chat, Consumer<ServerPlayer> setup, int ticks,
            CameraType camera, boolean use, boolean crouch, boolean swim, int gui, boolean colorBlind) {
        Shot(String name, double scale, int width, int height, boolean chat, Consumer<ServerPlayer> setup, int ticks, CameraType camera,
                boolean use, boolean crouch) {
            this(name, scale, width, height, chat, setup, ticks, camera, use, crouch, false, 3, false);
        }

        Shot(String name, double scale, int width, int height, boolean chat, Consumer<ServerPlayer> setup, int ticks) {
            this(name, scale, width, height, chat, setup, ticks, CameraType.FIRST_PERSON, false, false);
        }

        Shot(String name, double scale, int width, int height, boolean chat, Consumer<ServerPlayer> setup, int ticks, CameraType camera,
                boolean use) {
            this(name, scale, width, height, chat, setup, ticks, camera, use, false);
        }

        /** The marks, at a HUD scale and a GUI scale. */
        static Shot marks(String name, double scale, int gui, boolean colorBlind) {
            return new Shot("marks-" + name, scale, 1600, 900, false, HudScenes::marks, 20, CameraType.FIRST_PERSON, false, false, false,
                    gui, colorBlind);
        }

        boolean hud() {
            return !use;
        }

        /** When it presses the use key, in ticks: a swimmer gets under way first. */
        int useAt() {
            return swim ? USE_AT + 30 : USE_AT;
        }
    }

    /** When a drug shot presses the use key, in ticks after its setup: the server has put the drug in hand by then. */
    private static final int USE_AT = 4;

    private static final Consumer<ServerPlayer> NOTHING = p -> {};
    private static final List<Shot> ALL_SHOTS = java.util.stream.Stream.of(List.of(
            new Shot("wounded-1.0", 1.0, 1600, 900, false, HudScenes::wound, 60),
            new Shot("wounded-2.0-chat", 2.0, 1600, 900, true, NOTHING, 20),
            new Shot("wounded-2.0-chat-720p", 2.0, 1280, 720, true, NOTHING, 30),
            new Shot("rescue-1.0", 1.0, 1600, 900, false, HudScenes::downAndRescue, 50),
            // Getting up takes rescueSeconds (5 s by default) from the first interaction.
            new Shot("lethal-1.0", 1.0, 1600, 900, false, NOTHING, 80),
            new Shot("legs-crawl", 1.0, 1600, 900, false, HudScenes::legsOut, 60, CameraType.THIRD_PERSON_BACK, false),
            new Shot("legs-painkiller", 1.0, 1600, 900, false, HudScenes::painkiller, 40, CameraType.THIRD_PERSON_BACK, false),
            Shot.marks("1.0-gui3", 1.0, 3, false),
            Shot.marks("1.0-gui3-color-blind", 1.0, 3, true),
            Shot.marks("2.0-gui3", 2.0, 3, false),
            Shot.marks("0.5-gui2", 0.5, 2, false),
            Shot.marks("1.0-gui2", 1.0, 2, false),
            Shot.marks("1.0-gui4", 1.0, 4, false),
            // Body temperature (M3b): chilled and shivering, then near freezing to death; the thermometer in hand.
            new Shot("chilled-1.0", 1.0, 1600, 900, false, cold(34.5f), 40),
            new Shot("freezing-1.0", 1.0, 1600, 900, false, cold(30.5f), 40)),
            // Each motion part way into its use (ticks after the key goes down): mid loop, a pull, a press, at the mouth,
            // drinking, a reach into the kit.
            use("wrap", MedicalItems.BANDAGE, b -> b.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1), 25),
            use("tighten", MedicalItems.TOURNIQUET, b -> b.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1), 10),
            use("splint", MedicalItems.SPLINT, b -> b.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1), 27),
            use("pill", MedicalItems.PAINKILLER, b -> b.addWound(Part.CHEST, Injuries.PAIN, 1), 20),
            use("drink", MedicalItems.HERBAL_TEA, b -> hp(b, Part.CHEST, 0.6f), 30),
            use("kit", MedicalItems.FIELD_KIT, b -> hp(b, Part.LEFT_ARM, 0.5f), 13),
            // The arms lean with the body crouching, and lying on the front the motion moves ahead of the head, off the
            // ground: a two-handed motion low and high in its loop, and the hand to the mouth.
            List.of(new Shot("use-wrap-crouch-front", 1.0, 1600, 900, false,
                    p -> holding(p, MedicalItems.BANDAGE.get(), b -> b.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1)), USE_AT + 25,
                    CameraType.THIRD_PERSON_FRONT, true, true)),
            downed("wrap", MedicalItems.BANDAGE, b -> b.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1), 25),
            downed("splint", MedicalItems.SPLINT, b -> b.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1), 27),
            downed("pill", MedicalItems.PAINKILLER, b -> b.addWound(Part.CHEST, Injuries.PAIN, 1), 20),
            // Last, for the pool it leaves behind.
            List.of(swimming("front", CameraType.THIRD_PERSON_FRONT), swimming("back", CameraType.THIRD_PERSON_BACK))).flatMap(List::stream).toList();
    private static final List<Shot> SHOTS = ALL_SHOTS.stream()
            .filter(s -> !"hud".equals(WHICH) || s.hud())
            .filter(s -> !"drugs".equals(WHICH) || !s.hud())
            .toList();
    /** What the open chat shows. */
    private static final List<String> CHAT = List.of(
            "<Medic> Hold still, tourniquet first.", "<Scout> Two infected by the north wall.", "<Medic> Your leg is gone, no sprinting.",
            "<Scout> Copy. Pulling back to the crates.", "<Medic> Bandage on the arm next.", "<Scout> Extraction opens in four minutes.");

    private enum Stage { TITLE, LOADING, WARMING, WAITING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static ServerPlayer rescuer, downed;

    private HudScenes() {}

    @SubscribeEvent
    static void clientTick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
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
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= 60) next(mc);
            }
            case WAITING -> {
                Shot shot = SHOTS.get(index);
                if (shot.use() && ticks == shot.useAt()) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    mc.options.keyUse.setDown(true);
                }
                if (++ticks >= shot.ticks()) {
                    mc.getToasts().clear();
                    stage = Stage.SHOOT;
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-medical-hud-" + SHOTS.get(index).name() + ".png";
        Body seen = Bodies.peek(mc.player);
        LOG.info("apoc-medical HUD shot {}: the client holds pose {} (forced {}), {} high; it knows downed {}, cannot stand {}", name,
                mc.player.getPose(), mc.player.getForcedPose(), mc.player.getBbHeight(), seen != null && seen.downed(), seen != null && seen.cannotStand());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-medical HUD shot {}: {}", name, m.getString()));
        next(mc);
    }

    /** Holds the use key on the downed player, as a client would: an interaction every four ticks. */
    @SubscribeEvent
    static void serverTick(ServerTickEvent.Post event) {
        if (!ENABLED || rescuer == null || downed == null) return;
        if (event.getServer().getTickCount() % 4 == 0) rescuer.interactOn(downed, InteractionHand.MAIN_HAND);
    }

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        if (index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-medical HUD shots done: {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        MedicalClientConfig.BODY_HUD_SCALE.set(shot.scale());
        MedicalClientConfig.BODY_HUD_COLOR_BLIND.set(shot.colorBlind());
        if (mc.options.guiScale().get() != shot.gui()) {
            mc.options.guiScale().set(shot.gui());
            mc.resizeDisplay();
        }
        if (mc.getWindow().getScreenWidth() != shot.width() || mc.getWindow().getScreenHeight() != shot.height()) {
            mc.getWindow().setWindowed(shot.width(), shot.height());
            mc.resizeDisplay();
        }
        mc.options.keyUse.setDown(false);
        mc.options.keyShift.setDown(shot.crouch());
        mc.options.keyUp.setDown(shot.swim());
        mc.options.keySprint.setDown(shot.swim());
        mc.options.setCameraType(shot.camera());
        mc.gui.getChat().clearMessages(false);
        if (shot.chat()) {
            for (String line : CHAT) mc.gui.getChat().addMessage(Component.literal(line));
            mc.setScreen(new ChatScreen(""));
        } else if (mc.screen != null) {
            mc.setScreen(null);
        }
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            // A copy: the rescue shot adds a player.
            for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) if (p != rescuer) shot.setup().accept(p);
        });
        stage = Stage.WAITING;
    }

    /**
     * The sample: a sore chest, a bleeding abdomen, a broken left arm, a treated burn on the right arm, a left leg
     * gone (a heavy bleed and a burn on it), the head and right leg sound or nearly.
     */
    static void wound(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 0, 10);
        // Below 18 food and without saturation nothing heals while the shot waits.
        player.getFoodData().setFoodLevel(17);
        player.getFoodData().setSaturation(0);
        Body body = Bodies.of(player);
        hp(body, Part.HEAD, 1);
        hp(body, Part.CHEST, 0.62f);
        hp(body, Part.ABDOMEN, 0.35f);
        hp(body, Part.LEFT_ARM, 0.45f);
        hp(body, Part.RIGHT_ARM, 0.9f);
        hp(body, Part.LEFT_LEG, 0);
        hp(body, Part.RIGHT_LEG, 0.75f);
        body.addWound(Part.CHEST, Injuries.PAIN, 1);
        body.addWound(Part.ABDOMEN, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.LEFT_ARM, Injuries.FRACTURE, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.BURN, 1);
        body.wound(Part.RIGHT_ARM, Injuries.BURN).setTreated(true);
        body.addWound(Part.LEFT_LEG, Injuries.HEAVY_BLEED, 1);
        body.addWound(Part.LEFT_LEG, Injuries.BURN, 1);
        Bodies.apply(player, body);
    }

    /**
     * Both legs disabled (the left one broken too), everything else whole and the lethal wound operated on: the player
     * crawls without being downed. The rescuer leaves, out of the camera's way.
     */
    private static void legsOut(ServerPlayer player) {
        if (rescuer != null) player.server.getPlayerList().remove(rescuer);
        rescuer = null;
        downed = null;
        Downed.operate(player);
        Body body = Bodies.of(player);
        body.removeWoundsIf((id, w) -> true);
        for (Part p : Part.ALL) hp(body, p, 1);
        hp(body, Part.LEFT_LEG, 0);
        hp(body, Part.RIGHT_LEG, 0);
        body.addWound(Part.LEFT_LEG, Injuries.FRACTURE, 1);
        Bodies.apply(player, body);
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 200, 10);
    }

    /**
     * Two shots of one drug use (#132): in first person and from the front, each {@code at} ticks after the use key goes
     * down, on a body given something to use it on.
     */
    private static List<Shot> use(String motion, Supplier<? extends Item> drug, Consumer<Body> wound, int at) {
        Consumer<ServerPlayer> setup = player -> holding(player, drug.get(), wound);
        return List.of(new Shot("use-" + motion + "-first", 1.0, 1600, 900, false, setup, USE_AT + at, CameraType.FIRST_PERSON, true),
                new Shot("use-" + motion + "-front", 1.0, 1600, 900, false, setup, USE_AT + at, CameraType.THIRD_PERSON_FRONT, true));
    }

    /**
     * The same use downed (#132 follow-up), lying on the front, in first person and from the front; {@code at} as for a
     * standing use, stretched as the use is (half as long again by default) to catch the motion at the same point.
     */
    private static List<Shot> downed(String motion, Supplier<? extends Item> drug, Consumer<Body> wound, int at) {
        Consumer<ServerPlayer> setup = player -> {
            holding(player, drug.get(), wound);
            Downed.enter(player, Bodies.of(player), player.damageSources().generic());
            Bodies.apply(player, Bodies.of(player));
        };
        // The shots are listed before the server config loads: the default downedUseFactor, 1.5.
        int ticks = USE_AT + at * 3 / 2;
        return List.of(new Shot("use-" + motion + "-downed-first", 1.0, 1600, 900, false, setup, ticks, CameraType.FIRST_PERSON, true),
                new Shot("use-" + motion + "-downed-front", 1.0, 1600, 900, false, setup, ticks, CameraType.THIRD_PERSON_FRONT, true));
    }

    /** A whole, standing body with one thing wrong, the drug in the main hand and nothing in the other. */
    private static void holding(ServerPlayer player, Item drug, Consumer<Body> wound) {
        if (rescuer != null) player.server.getPlayerList().remove(rescuer);
        rescuer = null;
        downed = null;
        player.stopUsingItem();
        Downed.operate(player);
        Body body = Bodies.of(player);
        body.removeWoundsIf((id, w) -> true);
        body.drugs().clear();
        body.setDrugLoad(0);
        for (Part p : Part.ALL) hp(body, p, 1);
        wound.accept(body);
        Bodies.apply(player, body);
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 200, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(drug));
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
    }

    /**
     * Every spot for a mark filled, with the kinds of wound there are, on parts from whole to disabled so that every
     * colour of the figure shows behind them.
     */
    /** On their feet, unhurt but for what is left, nothing taken, at core temperature {@code core}, a thermometer in hand. */
    private static Consumer<ServerPlayer> cold(float core) {
        return player -> {
            Downed.operate(player);
            player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 200, 10);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.THERMOMETER.get()));
            Body body = Bodies.of(player);
            body.removeWoundsIf((id, w) -> true);
            body.drugs().clear();
            body.setCore(core);
        };
    }

    private static void marks(ServerPlayer player) {
        Downed.operate(player);
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 0.5, 200, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Body body = Bodies.of(player);
        body.removeWoundsIf((id, w) -> true);
        body.drugs().clear();
        List<ResourceLocation> kinds = List.of(Injuries.LIGHT_BLEED, Injuries.BURN, Injuries.FRACTURE, Injuries.HEAVY_BLEED, Injuries.PAIN);
        float[] left = {1, 0.75f, 0.55f, 0.45f, 0.25f, 0.08f, 0};
        int next = 0;
        for (Part p : Part.ALL) {
            hp(body, p, left[p.ordinal()]);
            for (int i = 0; i < 3; i++) body.addWound(p, kinds.get(next++ % kinds.size()), 1);
        }
        // One treated, in grey.
        body.wound(Part.RIGHT_ARM, Injuries.FRACTURE).setTreated(true);
        Bodies.apply(player, body);
    }

    /** Bandaging while swimming ahead under water: the body lies along the way it looks, not on the ground (#132). */
    private static Shot swimming(String side, CameraType camera) {
        Consumer<ServerPlayer> setup = player -> {
            holding(player, MedicalItems.BANDAGE.get(), b -> b.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1));
            for (BlockPos at : BlockPos.betweenClosed(-10, GROUND + 1, -10, 10, GROUND + 14, 45)) {
                player.serverLevel().setBlock(at, Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            player.teleportTo(player.serverLevel(), 0.5, GROUND + 7, 0.5, 0, 0);
        };
        return new Shot("use-wrap-swim-" + side, 1.0, 1600, 900, false, setup, USE_AT + 30 + 25, camera, true, false, true, 3, false);
    }

    /** A painkiller at full strength: the player stands on the two disabled legs. */
    private static void painkiller(ServerPlayer player) {
        Dose dose = new Dose(ApocMedical.id("painkiller"), null);
        dose.setAge(200);
        Bodies.of(player).drugs().add(dose);
    }

    /** Down the player (a hit that empties the chest) and send a second player to get them up. */
    private static void downAndRescue(ServerPlayer player) {
        player.invulnerableTime = 0;
        player.hurt(player.damageSources().magic(), 40);
        downed = player;
        rescuer = mockPlayer(player.getServer(), "Medic");
        rescuer.teleportTo(player.serverLevel(), 0.5, GROUND, 3.4, 180, 30);
    }

    private static void hp(Body body, Part part, float fraction) {
        body.set(part, body.max(part) * fraction);
    }

    /** A second player on the server, as GameTests make one. */
    static ServerPlayer mockPlayer(MinecraftServer server, String name) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
        ServerPlayer player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    static void createWorld(Minecraft mc) {
        String name;
        try {
            name = FileUtil.findAvailableName(mc.getLevelSource().getBaseDir(), "apoc-medical-hud", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the HUD shot world", e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_SENDCOMMANDFEEDBACK).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
