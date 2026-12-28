package dev.apoc.companion.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.hub.HubScreen;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.hub.HubPayloads;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.Wallet;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the integrated screen photographed ({@code ./gradlew :apoc-companion:runClient
 * -PcompanionScenes=hub -PcompanionWith=apoc-medical,apoc-raid,apoc-trade}: medical, raid and trade for the
 * status tab's panels and raid's squads; not apoc-guns: TaCZ sends its gun packs to every player who joins, and the
 * scene's other players cannot take them, so 千两 has her crossbow). In a flat world the player is hurt a little (a bleed,
 * a fracture), has money, leads a squad with another player (Kitsune, off to one side) and has taken 千两 on; a third
 * player (Mika) is in no squad. Shots: each tab; the squad with an invitation held, and its list of whom to invite; her
 * equipment screen opened from the companions tab; 千两 off duty and away; then the three tabs at the smallest size
 * (320 × 240), the player in debt. Pictures go to
 * {@code screenshots/apoc-companion_hub_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class HubScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean BONDS = "bonds".equals(System.getProperty("apoc.companion.scenes"));
    /** {@code -PcompanionScenes=skills -PcompanionWith=apoc-medical,apoc-raid,apoc-trade,apoc-skills}: his skills on the status tab, and hers. */
    private static final boolean SKILLS = "skills".equals(System.getProperty("apoc.companion.scenes"));
    private static final boolean ENABLED = BONDS || SKILLS || "hub".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    /** A picture: what is done on the server first, the screen opened, and anything done on it a little later; small, at 320 × 240. */
    private record Shot(String name, Consumer<ServerPlayer> server, HubScreen.Tab tab, Consumer<HubScreen> staged, boolean small) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int stage = -3, ticks;
    private static @Nullable UUID senryou;
    private static @Nullable ServerPlayer kitsune, mika;

    private HubScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case -3 -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(-2);
                }
            }
            case -2 -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                size(false);
                createWorld();
                next(-1);
            }
            case -1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = false;
                onServer(HubScenes::setUp);
                next(0);
            }
            default -> {
                if (stage >= SHOTS.size()) {
                    if (ticks > 20) MC.stop();
                    return;
                }
                Shot shot = SHOTS.get(stage);
                if (ticks == 1) {
                    if (MC.player != null && MC.player.containerMenu != MC.player.inventoryMenu) MC.player.closeContainer();
                    MC.setScreen(null);
                    size(shot.small());
                    pointer(shot.tab());
                    onServer(shot.server());
                }
                // The first waits for the world, the player's body and the squad to settle in.
                int open = stage == 0 ? 80 : 10;
                if (ticks == open) {
                    MC.setScreen(new HubScreen(shot.tab()));
                    pointer(shot.tab());
                }
                if (ticks == open + 25 && MC.screen instanceof HubScreen hub) shot.staged().accept(hub);
                if (ticks < open + 50) return;
                Screenshot.grab(MC.gameDirectory, "apoc-companion_hub_" + shot.name() + ".png", MC.getMainRenderTarget(),
                        m -> LOG.info("hub scenes: {}", m.getString()));
                next(stage + 1);
            }
        }
    }

    /**
     * Where the pointer is for a shot: on the squad tab, the window's corner, off the list, so no row's tooltip covers what
     * the shot is of; elsewhere the middle, which her figure turns to face. The mouse handler's own idea of it (moving the
     * system's pointer does not reach it while the window is not under it). Development names.
     */
    private static void pointer(HubScreen.Tab tab) {
        boolean away = BONDS || tab == HubScreen.Tab.SQUAD;
        double x = away ? 2 : MC.getWindow().getWidth() / 2.0, y = away ? 2 : MC.getWindow().getHeight() / 2.0;
        try {
            for (String field : new String[] {"xpos", "ypos"}) {
                java.lang.reflect.Field f = net.minecraft.client.MouseHandler.class.getDeclaredField(field);
                f.setAccessible(true);
                f.setDouble(MC.mouseHandler, field.equals("xpos") ? x : y);
            }
        } catch (ReflectiveOperationException e) {
            LOG.warn("hub scenes: could not move the pointer: {}", e.toString());
        }
    }

    private static void next(int s) {
        stage = s;
        ticks = 0;
    }

    /** The window at 1280 × 800 and GUI scale 3, or at the smallest the GUI is laid out for, 320 × 240. */
    private static void size(boolean small) {
        MC.getWindow().setWindowed(1280, small ? 960 : 800);
        MC.options.guiScale().set(small ? 4 : 3);
        MC.resizeDisplay();
    }

    private static void onServer(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null) return;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(MC.player.getUUID());
            if (player != null) task.accept(player);
        });
    }

    /** Another player on the server, standing at x, z: never ticked, as the GameTests' are. */
    private static ServerPlayer join(ServerLevel level, String name, double x, double z) {
        MinecraftServer server = level.getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name), false);
        ServerPlayer player = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.teleportTo(level, x, GROUND, z, 135, 0);
        return player;
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        MinecraftServer server = level.getServer();
        server.setDifficulty(Difficulty.EASY, true);
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, 0.5, GROUND, 0.5, 160, 10);
        if (BONDS) {
            journal(player, level);
            return;
        }
        if (SKILLS) {
            skills(player, level);
            return;
        }
        // Hurt a little, as after a fight: a bleed, a fracture, some health off (apoc-medical's, if it is there).
        MedicalApi.get().injure(player, ResourceLocation.parse("apoc_medical:light_bleed"), 0.3f, null);
        MedicalApi.get().injure(player, ResourceLocation.parse("apoc_medical:fracture"), 0.6f, null);
        player.hurt(level.damageSources().generic(), 3);
        Wallet.get().deposit(player.getUUID(), 52300, ApocCompanion.id("scene"));
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(2.5, GROUND, -2.5, 200, 0);
        level.addFreshEntity(her);
        her.openShop(her.blockPosition());
        Recruiting.join(her, player.getUUID());
        senryou = her.getUUID();
        kitsune = join(level, "Kitsune", -21.5, -24.5);
        mika = join(level, "Mika", 40.5, 12.5);
        SquadControl.get().invite(player, kitsune);
        SquadControl.get().accept(kitsune);

        SHOTS.add(new Shot("status", p -> {}, HubScreen.Tab.STATUS, s -> {}, false));
        SHOTS.add(new Shot("squad", p -> {}, HubScreen.Tab.SQUAD, s -> s.stagePick(senryou), false));
        SHOTS.add(new Shot("squad_invited", p -> SquadControl.get().invite(mika, p), HubScreen.Tab.SQUAD, s -> {}, false));
        SHOTS.add(new Shot("squad_invite_list", p -> SquadControl.get().decline(p), HubScreen.Tab.SQUAD, HubScreen::stageInviting, false));
        SHOTS.add(new Shot("companions", p -> {}, HubScreen.Tab.COMPANIONS, s -> {}, false));
        // Her equipment button, near her: the server opens her equipment screen in the hub's place.
        SHOTS.add(new Shot("equipment_opened", p -> {}, HubScreen.Tab.COMPANIONS,
                s -> PacketDistributor.sendToServer(new HubPayloads.Act(HubActions.Kind.EQUIPMENT, Optional.of(senryou))), false));
        SHOTS.add(new Shot("companions_off_duty", p -> {
            Hires.of(p.server).setOnDuty(senryou, false);
            if (p.serverLevel().getEntity(senryou) instanceof CompanionEntity c) c.teleportTo(30.5, GROUND, -30.5);
        }, HubScreen.Tab.COMPANIONS, s -> {}, false));
        SHOTS.add(new Shot("squad_off_duty", p -> {}, HubScreen.Tab.SQUAD, s -> s.stagePick(senryou), false));
        SHOTS.add(new Shot("status_small", p -> {
            Hires.of(p.server).setOnDuty(senryou, true);
            if (p.serverLevel().getEntity(senryou) instanceof CompanionEntity c) c.teleportTo(2.5, GROUND, -2.5);
            p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack(), "apoc_trade debt set " + p.getGameProfile().getName() + " 1800");
        }, HubScreen.Tab.STATUS, s -> {}, true));
        SHOTS.add(new Shot("squad_small", p -> {}, HubScreen.Tab.SQUAD, s -> s.stagePick(senryou), true));
        SHOTS.add(new Shot("companions_small", p -> {}, HubScreen.Tab.COMPANIONS, s -> {}, true));
    }

    /** He and one of his companions with levels in some things; then without any. */
    private static void skills(ServerPlayer player, ServerLevel level) {
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(0, GROUND, -3, 0, 0);
        her.setCharacter(ApocCompanion.id("kotoba"));
        her.setCustomName(dev.apoc.companion.hub.Who.name("kotoba"));
        level.addFreshEntity(her);
        Recruiting.join(her, player.getUUID());
        java.util.function.BiConsumer<String, String> set = (who, levels) -> {
            for (String one : levels.split(",")) {
                player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(), "apoc_skills " + who + " apoc:" + one);
            }
        };
        for (boolean small : new boolean[] {false, true}) {
            String size = small ? "_small" : "";
            SHOTS.add(new Shot("skills_status_none" + size, p -> set.accept(p.getStringUUID(), "rifle 0,searching 0,dressing 0,running 0,surgery 0,melee 0"), HubScreen.Tab.STATUS, s -> down(s, small ? 6 : 0), small));
            SHOTS.add(new Shot("skills_status" + size, p -> set.accept(p.getStringUUID(), "rifle 3,searching 7,dressing 10,running 2,surgery 1,melee 4"), HubScreen.Tab.STATUS, s -> down(s, small ? 6 : 0), small));
            SHOTS.add(new Shot("skills_companion_none" + size, p -> set.accept(her.getStringUUID(), "rifle 0,smg 0"), HubScreen.Tab.COMPANIONS, s -> press(s, "apoc_companion.skills.open"), small));
            SHOTS.add(new Shot("skills_companion" + size, p -> set.accept(her.getStringUUID(), "rifle 6,dressing 12,smg 10"), HubScreen.Tab.COMPANIONS, s -> press(s, "apoc_companion.skills.open"), small));
        }
    }

    private static void down(HubScreen screen, int notches) {
        for (int i = 0; i < notches; i++) screen.mouseScrolled(screen.width / 2.0 - 60, screen.height / 2.0, 0, -1);
    }

    private static void press(HubScreen screen, String key) {
        for (var widget : List.copyOf(screen.children())) {
            if (widget instanceof dev.apoc.ui.client.UiButton b && b.getMessage().equals(net.minecraft.network.chat.Component.translatable(key))) b.onPress();
        }
    }

    /** A staged journal, using the real owner-only hub packets and the same button as the player. */
    private static void journal(ServerPlayer player, ServerLevel level) {
        int index = 0;
        for (String who : List.of("nekoyashiki", "senryou", "kotoba", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui")) {
            CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
            her.moveTo(index++ * 2.0 - 3, GROUND, -3, 0, 0);
            her.setCharacter(ApocCompanion.id(who));
            her.setCustomName(dev.apoc.companion.hub.Who.name(who));
            level.addFreshEntity(her);
            Recruiting.join(her, player.getUUID());
            for (var event : dev.apoc.companion.bond.Bond.Event.values()) {
                if (event != dev.apoc.companion.bond.Bond.Event.HIT) her.rapport().record(player, event);
            }
        }
        for (boolean small : new boolean[]{false, true}) {
            SHOTS.add(new Shot(small ? "journal_small" : "journal", p -> {}, HubScreen.Tab.COMPANIONS, screen -> {
                for (var widget : screen.children()) {
                    if (widget instanceof dev.apoc.ui.client.UiButton b && b.getMessage().equals(
                            net.minecraft.network.chat.Component.translatable("apoc_companion.bond.open"))) {
                        b.onPress();
                        return;
                    }
                }
                LOG.error("The journal button is missing");
            }, small));
        }
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-hub", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = WorldPresets.FLAT;
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }
}
