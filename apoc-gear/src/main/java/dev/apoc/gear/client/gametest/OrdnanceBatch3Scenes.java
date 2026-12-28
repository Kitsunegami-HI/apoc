package dev.apoc.gear.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.view.Views;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.client.ordnance.ReconClient;
import dev.apoc.gear.ordnance.BearTrapBlock;
import dev.apoc.gear.ordnance.BouncingBettyBlockEntity;
import dev.apoc.gear.ordnance.DeployableShieldBlock;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlock;
import dev.apoc.gear.ordnance.DoorBoobyTrapBlockEntity;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.IedChargeBlock;
import dev.apoc.gear.ordnance.LaserTripAlarmBlock;
import dev.apoc.gear.ordnance.LaserTripAlarmBlockEntity;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.OrdnancePackets;
import dev.apoc.gear.ordnance.SlamMineBlock;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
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
 * Development only (not in the jar): {@code ./gradlew :apoc-gear:runClient -PgearScenes=ordnance3}.
 * Photographs all 18 Batch 3 icons and hand poses, raised shields in both hands, deployable cover, traps,
 * M15 white phosphorus burning cloud, Thermal Monocular FLIR view, Military Binoculars stadia HUD, and Shot Detector.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class OrdnanceBatch3Scenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "ordnance3".equals(System.getProperty("apoc.gear.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING,
        ICONS, SHIELDS, SHIELD_POSES, HANDS, TRAPS, WP_CLOUD, THERMAL_HUD, BINOCULARS_HUD, DETECTOR_HUD,
        DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static int pose;
    private static int handItem;

    private OrdnanceBatch3Scenes() {}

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
                MC.options.tutorialStep = TutorialSteps.NONE;
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                MC.options.fov().set(70);
                MC.options.save();
                createWorld();
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.level == null || MC.player == null || MC.getSingleplayerServer() == null || ticks < 30) return;
                onServer(OrdnanceBatch3Scenes::setupWorld);
                MC.options.hideGui = false;
                MC.gui.getChat().clearMessages(true);
                openIcons();
                next(Stage.ICONS);
            }
            case ICONS -> {
                if (ticks == 8) {
                    MC.gui.getChat().clearMessages(true);
                    grab("icons");
                    MC.setScreen(null);
                    MC.options.hideGui = true;
                    onServer(p -> standAt(p, 0.5, GROUND + 1.45, 7.2, 180.0F, 9.0F));
                    next(Stage.SHIELDS);
                }
            }
            case SHIELDS -> {
                if (ticks == 18) {
                    grab("shields");
                    onServer(p -> {
                        p.setGameMode(GameType.CREATIVE);
                        p.teleportTo(p.serverLevel(), .5, GROUND, 3.5, 180, 4);
                    });
                    MC.options.hideGui = false;
                    next(Stage.SHIELD_POSES);
                }
            }
            case SHIELD_POSES -> {
                if (MC.player == null || MC.gameMode == null) return;
                var shield = List.of(Ordnance.RIOT_SHIELD, Ordnance.BALLISTIC_SHIELD, Ordnance.BRIEFCASE_SHIELD).get(pose / 2);
                InteractionHand hand = pose % 2 == 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                String id = shield.getId().getPath() + (hand == InteractionHand.OFF_HAND ? "_off" : "_main");
                if (ticks == 1) {
                    onServer(p -> {
                        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        p.setItemInHand(hand, shield.toStack());
                    });
                }
                if (ticks == 17) {
                    MC.gui.getChat().clearMessages(true);
                    grab(id);
                    MC.options.keyUse.setDown(true);
                    MC.gameMode.useItem(MC.player, hand);
                }
                if (ticks == 30) {
                    grab(id + "_raised");
                    MC.options.keyUse.setDown(false);
                    MC.gameMode.releaseUsingItem(MC.player);
                    if (++pose < 6) {
                        next(Stage.SHIELD_POSES);
                    } else {
                        // The shield poses above cover the first three items.
                        handItem = 3;
                        next(Stage.HANDS);
                    }
                }
            }
            case HANDS -> {
                var item = Ordnance.BATCH3_ITEMS.get(handItem);
                if (ticks == 1) {
                    onServer(p -> p.setItemInHand(InteractionHand.MAIN_HAND, item.toStack()));
                }
                if (ticks == 16) {
                    grab("held_" + item.getId().getPath());
                    if (++handItem < Ordnance.BATCH3_ITEMS.size()) {
                        next(Stage.HANDS);
                    } else {
                        MC.options.hideGui = true;
                        onServer(p -> {
                            p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                            p.setGameMode(GameType.SPECTATOR);
                            standAt(p, 22.0, GROUND + 1.9, 6.2, 180.0F, 18.0F);
                        });
                        next(Stage.TRAPS);
                    }
                }
            }
            case TRAPS -> {
                if (ticks == 14) {
                    onServer(p -> {
                        ServerLevel level = p.serverLevel();
                        level.setBlock(new BlockPos(17, GROUND, 0), Ordnance.PRESSURE_MINE_BLOCK.get().defaultBlockState(), 3);
                        BlockPos bbPos = new BlockPos(18, GROUND, 1);
                        level.setBlock(bbPos, Ordnance.BOUNCING_BETTY_BLOCK.get().defaultBlockState(), 3);
                        if (level.getBlockEntity(bbPos) instanceof BouncingBettyBlockEntity bb) bb.setLeapingForPreview(5);
                    });
                }
                if (ticks == 18) {
                    grab("traps");
                    onServer(p -> {
                        HazardZoneEntity wp = HazardZoneEntity.whitePhosphorus(p.serverLevel(), new Vec3(45.5, GROUND, 0.5), null, 4.2, 300);
                        p.serverLevel().addFreshEntity(wp);
                        standAt(p, 45.5, GROUND + 2.0, 9.5, 180.0F, 12.0F);
                    });
                    next(Stage.WP_CLOUD);
                }
            }
            case WP_CLOUD -> {
                if (ticks == 34) {
                    grab("wp_cloud");
                    MC.options.hideGui = false;
                    MC.gui.getChat().clearMessages(true);
                    onServer(p -> {
                        p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = false;
                        p.onUpdateAbilities();
                        p.teleportTo(p.serverLevel(), 70.5, GROUND, 6.5, 180.0F, 2.0F);
                        p.setYHeadRot(180.0F);
                        p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.THERMAL_MONOCULAR.toStack());
                    });
                    next(Stage.THERMAL_HUD);
                }
            }
            case THERMAL_HUD -> {
                if (ticks == 10 && MC.player != null && MC.gameMode != null) {
                    MC.gui.getChat().clearMessages(true);
                    MC.options.keyUse.setDown(true);
                    MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
                }
                if (ticks == 22) {
                    grab("thermal_hud");
                    MC.options.keyUse.setDown(false);
                    if (MC.player != null && MC.gameMode != null) MC.gameMode.releaseUsingItem(MC.player);
                    Views.hide();
                    onServer(p -> p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.TACTICAL_BINOCULARS.toStack()));
                    next(Stage.BINOCULARS_HUD);
                }
            }
            case BINOCULARS_HUD -> {
                if (ticks == 10 && MC.player != null && MC.gameMode != null) {
                    MC.gui.getChat().clearMessages(true);
                    MC.options.keyUse.setDown(true);
                    MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
                }
                if (ticks == 20) {
                    grab("binoculars_hud");
                    MC.options.keyUse.setDown(false);
                    if (MC.player != null && MC.gameMode != null) MC.gameMode.releaseUsingItem(MC.player);
                    onServer(p -> p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.SHOT_DETECTOR.toStack()));
                    ReconClient.seedPreviewPing(92.0F, GROUND, -12.0F, 72.0F, "apoc_gear:m67_grenade");
                    ReconClient.seedPreviewPing(58.0F, GROUND, -18.0F, 54.0F, "tacz:shot");
                    ReconClient.seedPreviewAlert(OrdnancePackets.SensorAlertPayload.KIND_SEISMIC_BEACON,
                            new BlockPos(74, GROUND, -8), 2, 74.5F, -8.5F);
                    next(Stage.DETECTOR_HUD);
                }
            }
            case DETECTOR_HUD -> {
                if (ticks == 12) {
                    grab("detector_hud");
                    ReconClient.clearTelemetry();
                    next(Stage.DONE);
                }
            }
            case DONE -> {
                if (ticks == 6) {
                    LOG.info("apoc-gear batch 3 ordnance scenes done");
                    MC.stop();
                }
            }
        }
    }

    private static void setupWorld(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(6000);
        viewer.setGameMode(GameType.SPECTATOR);

        Scoreboard sb = level.getScoreboard();
        PlayerTeam hidden = sb.getPlayerTeam("ord3_scene");
        if (hidden == null) hidden = sb.addPlayerTeam("ord3_scene");
        hidden.setNameTagVisibility(Team.Visibility.NEVER);

        // --- Shields showcase centered around x=0, z=0 ---
        for (int x = -6; x <= 7; x++) for (int z = -4; z <= 4; z++) level.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        // Put a two-tone reference behind the glazing to reveal lost opacity or a blocked crosshair.
        for (int x = -5; x < 7; x++) for (int y = 0; y < 4; y++) {
            level.setBlock(new BlockPos(x, GROUND + y, -3),
                    (x == 0 ? Blocks.RED_TERRACOTTA : Blocks.STONE_BRICKS).defaultBlockState(), 3);
        }
        ServerPlayer mRiot = mannequin(level, 1, -3.5, 0.5, 0.0F, false);
        equipAndSync(level, mRiot, EquipmentSlot.OFFHAND, Ordnance.RIOT_SHIELD.toStack(), true);
        sb.addPlayerToTeam(mRiot.getScoreboardName(), hidden);
        ServerPlayer mBal = mannequin(level, 2, -1.0, 0.5, 0.0F, false);
        equipAndSync(level, mBal, EquipmentSlot.OFFHAND, Ordnance.BALLISTIC_SHIELD.toStack(), true);
        sb.addPlayerToTeam(mBal.getScoreboardName(), hidden);
        ServerPlayer mBriefIdle = mannequin(level, 3, 1.5, 0.5, 0.0F, false);
        equipAndSync(level, mBriefIdle, EquipmentSlot.MAINHAND, Ordnance.BRIEFCASE_SHIELD.toStack(), false);
        sb.addPlayerToTeam(mBriefIdle.getScoreboardName(), hidden);
        ServerPlayer mBriefBlock = mannequin(level, 4, 3.8, 0.5, 0.0F, true);
        equipAndSync(level, mBriefBlock, EquipmentSlot.OFFHAND, Ordnance.BRIEFCASE_SHIELD.toStack(), true);
        sb.addPlayerToTeam(mBriefBlock.getScoreboardName(), hidden);
        level.setBlock(new BlockPos(5, GROUND, 0), Ordnance.DEPLOYABLE_SHIELD_BLOCK.get().defaultBlockState().setValue(DeployableShieldBlock.FACING, Direction.SOUTH), 3);
        level.setBlock(new BlockPos(6, GROUND, 0), Ordnance.DEPLOYABLE_SHIELD_BLOCK.get().defaultBlockState().setValue(DeployableShieldBlock.FACING, Direction.SOUTH), 3);

        // --- Traps diorama centered around x=22, z=0 ---
        for (int x = 15; x <= 29; x++) for (int z = -4; z <= 4; z++) level.setBlock(new BlockPos(x, GROUND - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        for (int x = 16; x <= 28; x++) for (int y = GROUND; y <= GROUND + 2; y++) level.setBlock(new BlockPos(x, y, -2), Blocks.STONE_BRICKS.defaultBlockState(), 3);

        level.setBlock(new BlockPos(17, GROUND, 0), Ordnance.PRESSURE_MINE_BLOCK.get().defaultBlockState(), 3);

        // Oak door with loaded Door Booby Trap
        BlockPos doorPos = new BlockPos(20, GROUND, -2);
        level.setBlock(doorPos, Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(doorPos.above(), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        BlockPos dbtPos = new BlockPos(20, GROUND, -1);
        level.setBlock(dbtPos, Ordnance.DOOR_BOOBY_TRAP_BLOCK.get().defaultBlockState().setValue(DoorBoobyTrapBlock.FACING, Direction.SOUTH).setValue(DoorBoobyTrapBlock.LOADED, true), 3);
        if (level.getBlockEntity(dbtPos) instanceof DoorBoobyTrapBlockEntity dbt) {
            dbt.setPayload(Ordnance.M67_GRENADE.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, false);
        }

        level.setBlock(new BlockPos(22, GROUND + 1, -1), Ordnance.SLAM_MINE_BLOCK.get().defaultBlockState().setValue(SlamMineBlock.FACING, Direction.SOUTH), 3);
        level.setBlock(new BlockPos(23, GROUND, 1), Ordnance.IED_CHARGE_BLOCK.get().defaultBlockState().setValue(IedChargeBlock.FACING, Direction.EAST), 3);
        level.setBlock(new BlockPos(25, GROUND, 0), Ordnance.CONCERTINA_WIRE_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(26, GROUND, 1), Ordnance.BEAR_TRAP_BLOCK.get().defaultBlockState().setValue(BearTrapBlock.ARMED, true), 3);
        level.setBlock(new BlockPos(27, GROUND, 1), Ordnance.BEAR_TRAP_BLOCK.get().defaultBlockState().setValue(BearTrapBlock.ARMED, false), 3);
        BlockPos ltaPos = new BlockPos(24, GROUND + 1, -1);
        level.setBlock(ltaPos, Ordnance.LASER_TRIP_ALARM_BLOCK.get().defaultBlockState().setValue(LaserTripAlarmBlock.FACING, Direction.SOUTH).setValue(LaserTripAlarmBlock.TRIGGERED, true), 3);
        if (level.getBlockEntity(ltaPos) instanceof LaserTripAlarmBlockEntity lta) lta.setBeamLengthForPreview(5.0F);
        level.setBlock(new BlockPos(28, GROUND, 0), Ordnance.MOTION_SENSOR_BEACON_BLOCK.get().defaultBlockState(), 3);

        // --- Thermal target range centered around x=70, z=-10 (use player mannequin so PEACEFUL never despawns it) ---
        for (int x = 66; x <= 74; x++) for (int y = GROUND; y <= GROUND + 2; y++) level.setBlock(new BlockPos(x, y, -14), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        ServerPlayer thermalTarget = mannequin(level, 9, 70.5, -11.5, 0.0F, true);
        sb.addPlayerToTeam(thermalTarget.getScoreboardName(), hidden);
        level.setBlock(new BlockPos(73, GROUND, -11), Blocks.CAMPFIRE.defaultBlockState(), 3);
    }

    private static void equipAndSync(ServerLevel level, ServerPlayer m, EquipmentSlot slot, ItemStack stack, boolean blocking) {
        m.setItemSlot(slot, stack);
        if (blocking) {
            InteractionHand hand = slot == EquipmentSlot.OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            m.startUsingItem(hand);
            for (int i = 0; i < 6; i++) m.doTick();
        }
        level.getChunkSource().broadcast(m,
                new ClientboundSetEquipmentPacket(m.getId(), List.of(Pair.of(slot, stack))));
        var data = m.getEntityData().getNonDefaultValues();
        if (data != null && !data.isEmpty()) {
            level.getChunkSource().broadcast(m, new ClientboundSetEntityDataPacket(m.getId(), data));
        }
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < Ordnance.BATCH3_ITEMS.size(); i++) {
            box.setItem(i, Ordnance.BATCH3_ITEMS.get(i).toStack());
        }
        ChestMenu menu = ChestMenu.threeRows(1031, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("战术道具（第三批）")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static ServerPlayer mannequin(ServerLevel level, int index, double x, double z, float yaw, boolean hideName) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        String name = hideName ? "o3_" + index : "防盾手_" + index;
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("ord3_scene_" + index).getBytes()), name);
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

    private static void standAt(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void next(Stage to) {
        stage = to;
        ticks = 0;
        LOG.info("apoc-gear batch 3 scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-gear-ordnance3_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(),
                m -> LOG.info("apoc-gear batch 3 scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-gear-ordnance3", "");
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
