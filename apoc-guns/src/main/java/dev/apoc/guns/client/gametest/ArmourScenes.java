package dev.apoc.guns.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.guns.ApocGuns;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the armour, worn on 12 player mannequins ({@code ./gradlew :apoc-guns:runClient -PgunsScenes=armour}),
 * in a flat world, in Chinese. Row 1: Classes 2 &amp; 3; Row 2: Classes 4 &amp; 5; plus GUI icon comparison.
 * Pictures go to {@code screenshots/apoc-guns-armour_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocGuns.MODID, value = Dist.CLIENT)
public final class ArmourScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "armour".equals(System.getProperty("apoc.guns.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING,
        TIER23_FRONT, TIER45_FRONT, STANDS_CLOSE, CLOSE_CARRIERS, CLOSE_HEAVY, TIER23_BACK, CLOSE_PLACARDS_BACK, TIER45_BACK, ICONS,
        DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;

    private ArmourScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next(Stage.LANGUAGE);
                }
            }
            case LANGUAGE -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                MC.getWindow().setWindowed(1280, 800);
                MC.options.guiScale().set(3);
                MC.resizeDisplay();
                createWorld();
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                onServer(ArmourScenes::dress);
                for (var item : ApocGuns.ARMOUR) {
                    List<Component> lines = new ItemStack(item.get()).getTooltipLines(Item.TooltipContext.EMPTY, MC.player, TooltipFlag.NORMAL);
                    LOG.info("apoc-guns armour scenes, tooltip: {}", lines.stream().map(Component::getString).toList());
                }
                onServer(p -> stand(p, 0, -1.0, 0, 6));
                next(Stage.TIER23_FRONT);
            }
            case TIER23_FRONT -> {
                if (ticks < 80) return;
                grab("tier23_front");
                onServer(p -> stand(p, 0, 5.2, 0, 6));
                next(Stage.TIER45_FRONT);
            }
            case TIER45_FRONT -> {
                if (ticks < 40) return;
                grab("tier45_front");
                onServer(p -> standAt(p, -2.7, GROUND + 1.0, -5.2, -38, 18));
                next(Stage.STANDS_CLOSE);
            }
            case STANDS_CLOSE -> {
                if (ticks < 40) return;
                grab("stands_close");
                onServer(p -> stand(p, -2.1, 6.7, -22, 10));
                next(Stage.CLOSE_CARRIERS);
            }
            case CLOSE_CARRIERS -> {
                if (ticks < 40) return;
                grab("close_carriers");
                onServer(p -> stand(p, 1.9, 6.8, -24, 10));
                next(Stage.CLOSE_HEAVY);
            }
            case CLOSE_HEAVY -> {
                if (ticks < 40) return;
                grab("close_heavy");
                onServer(p -> stand(p, 0, 8.2, 180, 7));
                next(Stage.TIER23_BACK);
            }
            case TIER23_BACK -> {
                if (ticks < 40) return;
                grab("tier23_back");
                onServer(p -> stand(p, 1.5, 6.8, 180, 7));
                next(Stage.CLOSE_PLACARDS_BACK);
            }
            case CLOSE_PLACARDS_BACK -> {
                if (ticks < 40) return;
                grab("close_placards_back");
                onServer(p -> stand(p, 0, 14.5, 180, 6));
                next(Stage.TIER45_BACK);
            }
            case TIER45_BACK -> {
                if (ticks < 40) return;
                grab("tier45_back");
                MC.options.hideGui = false;
                openIcons();
                next(Stage.ICONS);
            }
            case ICONS -> {
                if (ticks < 20) return;
                grab("icons");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-guns armour scenes done: pictures in {}", MC.gameDirectory.toPath().resolve("screenshots"));
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-guns armour scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-guns-armour_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-guns armour scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Noon; 12 player mannequins in two rows of six (Row 1: Classes 2-3; Row 2: Classes 4-5), facing north. */
    private static void dress(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(6000);
        Scoreboard sb = level.getScoreboard();
        PlayerTeam team = sb.getPlayerTeam("armour_scenes");
        if (team == null) team = sb.addPlayerTeam("armour_scenes");
        team.setNameTagVisibility(Team.Visibility.NEVER);
        sb.addPlayerToTeam(viewer.getScoreboardName(), team);

        for (int i = 0; i < 12; i++) {
            int row = i / 6;
            int col = i % 6;
            double x = -3.75 + col * 1.5;
            double z = row == 0 ? 4.5 : 10.0;
            ServerPlayer mannequin = spawnMannequin(level, i, x, z, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            ItemStack chest = new ItemStack(ApocGuns.ARMOUR.get(3 + i).get());
            mannequin.setItemSlot(EquipmentSlot.CHEST, chest);
            if (i == 7) {
                // Show one combat helmet paired with plate_carrier to confirm helmet + collar compatibility.
                mannequin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ApocGuns.ARMOUR.get(2).get()));
            }
            List<Pair<EquipmentSlot, ItemStack>> eq = List.of(
                    Pair.of(EquipmentSlot.HEAD, mannequin.getItemBySlot(EquipmentSlot.HEAD).copy()),
                    Pair.of(EquipmentSlot.CHEST, mannequin.getItemBySlot(EquipmentSlot.CHEST).copy()));
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row of 6 armor stands (module_3m through jpc_carrier) at 3/4 oblique angle to check z-fighting & chest placards.
        for (int i = 0; i < 6; i++) {
            ArmorStand stand = new ArmorStand(level, -1.5 + i * 1.1, GROUND, -3.0);
            stand.setYRot(180);
            stand.yBodyRot = 180;
            stand.yHeadRot = 180;
            stand.setNoGravity(true);
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ApocGuns.ARMOUR.get(4 + i).get()));
            level.addFreshEntity(stand);
        }
    }

    private static ServerPlayer spawnMannequin(ServerLevel level, int index, double x, double z, float yaw) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("armour_scene_" + index).getBytes()), "armour_" + index);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, skin);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, skin, false));
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, x, GROUND, z, yaw, 0);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        return player;
    }

    private static void stand(ServerPlayer player, double x, double z, float yaw, float pitch) {
        standAt(player, x, GROUND + 0.5, z, yaw, pitch);
    }

    private static void standAt(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < 3; i++) box.setItem(i, new ItemStack(ApocGuns.ARMOUR.get(i).get()));
        for (int i = 0; i < 12; i++) box.setItem(4 + i, new ItemStack(ApocGuns.ARMOUR.get(3 + i).get()));
        Item[] vanilla = {Items.LEATHER_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE};
        for (int i = 0; i < vanilla.length; i++) box.setItem(18 + i, new ItemStack(vanilla[i]));
        ChestMenu menu = ChestMenu.threeRows(1010, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("防弹护甲图标对比")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-guns-armour", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        ResourceKey<WorldPreset> preset = WorldPresets.FLAT;
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(preset).value().createWorldDimensions(),
                new TitleScreen());
    }
}
