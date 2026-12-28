package dev.apoc.gear.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.fx.client.view.Views;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.client.ordnance.ReconClient;
import dev.apoc.gear.ordnance.GlowStickBlock;
import dev.apoc.gear.ordnance.HazardZoneEntity;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.OrdnanceBlast;
import dev.apoc.gear.ordnance.TripwireTrapBlock;
import dev.apoc.gear.ordnance.TripwireTrapBlockEntity;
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
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.AABB;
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
 * Development only (not in the jar): {@code ./gradlew :apoc-gear:runClient -PgearScenes=ordnance2}.
 * Photographs all 17 Batch 2 tactical ordnance icons, held 3D models on mannequins, volumetric M18 smoke + CS gas,
 * night-time chemlights vs night-vision IR beacon, zoomed Rangefinder HUD, and live Optiwand under-door feed.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class OrdnanceBatch2Scenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "ordnance2".equals(System.getProperty("apoc.gear.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING,
        ICONS, HELD_ROW1, HELD_ROW2, SMOKE_TRIO, LIGHTS_DARK, LIGHTS_NVG, RANGEFINDER_HUD, OPTIWAND_PEEK,
        DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;

    private OrdnanceBatch2Scenes() {}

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
                MC.options.hideGui = true;
                MC.options.fov().set(70);
                MC.options.save();
                createWorld();
                next(Stage.LOADING);
            }
            case LOADING -> {
                if (MC.level == null || MC.player == null || MC.getSingleplayerServer() == null || ticks < 30) return;
                onServer(OrdnanceBatch2Scenes::setupWorld);
                MC.options.hideGui = false;
                MC.gui.getChat().clearMessages(true);
                openIcons();
                next(Stage.ICONS);
            }
            case ICONS -> {
                if (ticks == 6) {
                    MC.gui.getChat().clearMessages(true);
                    grab("icons");
                    MC.setScreen(null);
                    MC.options.hideGui = true;
                    onServer(p -> standAt(p, -0.5, GROUND + 0.35, 7.4, 180.0F, 12.0F));
                    next(Stage.HELD_ROW1);
                }
            }
            case HELD_ROW1 -> {
                if (ticks == 14) {
                    grab("held_row1");
                    onServer(p -> standAt(p, -0.5, GROUND + 0.35, 14.4, 180.0F, 12.0F));
                    next(Stage.HELD_ROW2);
                }
            }
            case HELD_ROW2 -> {
                if (ticks == 14) {
                    grab("held_row2");
                    onServer(p -> {
                        spawnSmokeShowcase(p.serverLevel());
                        standAt(p, 0.5, GROUND + 1.4, -7.8, 180.0F, 9.5F);
                    });
                    next(Stage.SMOKE_TRIO);
                }
            }
            case SMOKE_TRIO -> {
                if (ticks == 38) {
                    grab("smoke_trio");
                    onServer(p -> {
                        clearSmokeShowcase(p.serverLevel());
                        p.serverLevel().setDayTime(18000);
                        standAt(p, 50.5, GROUND + 1.35, 3.6, 180.0F, 26.0F);
                    });
                    Views.darkness(true);
                    Views.hide();
                    next(Stage.LIGHTS_DARK);
                }
            }
            case LIGHTS_DARK -> {
                if (ticks == 50) {
                    grab("lights_dark");
                    Views.show(ResourceLocation.fromNamespaceAndPath("apoc_fx", "new_binocular"));
                    next(Stage.LIGHTS_NVG);
                }
            }
            case LIGHTS_NVG -> {
                if (ticks == 16) {
                    grab("lights_nvg");
                    Views.reset();
                    MC.options.hideGui = false;
                    MC.gui.getChat().clearMessages(true);
                    onServer(p -> {
                        p.serverLevel().setDayTime(6000);
                        p.setGameMode(GameType.CREATIVE);
                        p.getAbilities().flying = false;
                        p.onUpdateAbilities();
                        p.teleportTo(p.serverLevel(), 45.5, GROUND, -5.5, 180.0F, 0.4F);
                        p.setYHeadRot(180.0F);
                        p.setXRot(0.4F);
                        p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.RANGEFINDER.toStack());
                    });
                    next(Stage.RANGEFINDER_HUD);
                }
            }
            case RANGEFINDER_HUD -> {
                if (ticks == 18) grab("rangefinder_held");
                if (ticks == 20 && MC.player != null && MC.gameMode != null) {
                    MC.gui.getChat().clearMessages(true);
                    MC.options.keyUse.setDown(true);
                    MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
                }
                if (ticks == 32) {
                    grab("rangefinder_hud");
                    MC.options.keyUse.setDown(false);
                    if (MC.player != null && MC.gameMode != null) {
                        MC.gameMode.releaseUsingItem(MC.player);
                    }
                    onServer(p -> {
                        p.teleportTo(p.serverLevel(), 24.5, GROUND, -16.6, 180.0F, 8.0F);
                        p.setYHeadRot(180.0F);
                        p.setItemInHand(InteractionHand.MAIN_HAND, Ordnance.OPTIWAND.toStack());
                    });
                    next(Stage.OPTIWAND_PEEK);
                }
            }
            case OPTIWAND_PEEK -> {
                if (ticks == 18) grab("optiwand_held");
                if (ticks == 20 && MC.player != null && MC.gameMode != null) {
                    MC.gui.getChat().clearMessages(true);
                    MC.options.keyUse.setDown(true);
                    MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND);
                }
                if (ticks == 38) {
                    grab("optiwand_peek");
                    MC.options.keyUse.setDown(false);
                    if (MC.player != null && MC.gameMode != null) {
                        MC.gameMode.releaseUsingItem(MC.player);
                    }
                    ReconClient.stopPeek();
                    next(Stage.DONE);
                }
            }
            case DONE -> {
                if (ticks == 6) {
                    LOG.info("apoc-gear batch 2 ordnance scenes done");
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
        PlayerTeam hidden = sb.getPlayerTeam("ord2_scene");
        if (hidden == null) hidden = sb.addPlayerTeam("ord2_scene");
        hidden.setNameTagVisibility(Team.Visibility.NEVER);

        // Row 1 (z=3): 9 mannequins holding flashbangs, stinger, CS gas & 4 smokes
        List<Item> row1Items = List.of(
                Ordnance.M84_FLASHBANG.get(), Ordnance.ZARYA3_FLASHBANG.get(), Ordnance.NINE_BANG.get(),
                Ordnance.STINGER_GRENADE.get(), Ordnance.CS_GAS_GRENADE.get(),
                Ordnance.M18_SMOKE.get(), Ordnance.M18_SMOKE_GREEN.get(), Ordnance.M18_SMOKE_RED.get(),
                Ordnance.RDG2B_SMOKE.get());
        spawnMannequinRow(level, sb, hidden, row1Items, 0, -4.5, 3.0, 1.0);

        // Row 2 (z=10, behind the first camera): 8 mannequins holding chemlights, road flare, decoy, rangefinder, optiwand
        List<Item> row2Items = List.of(
                Ordnance.CHEMLIGHT_GREEN.get(), Ordnance.CHEMLIGHT_RED.get(),
                Ordnance.CHEMLIGHT_BLUE.get(), Ordnance.CHEMLIGHT_IR.get(),
                Ordnance.ROAD_FLARE.get(), Ordnance.DECOY_GRENADE.get(),
                Ordnance.RANGEFINDER.get(), Ordnance.OPTIWAND.get());
        spawnMannequinRow(level, sb, hidden, row2Items, 20, -4.0, 10.0, 1.0);

        // Smoke backdrop (z=-19..-14) with stone pillars so volumetric depth & occlusion are unmistakable
        for (int x = -8; x <= 8; x += 4) {
            for (int y = 0; y < 3; y++) {
                level.setBlock(new BlockPos(x, GROUND + y, -16), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        for (int x = -9; x <= 9; x++) {
            for (int y = 0; y < 4; y++) {
                level.setBlock(new BlockPos(x, GROUND + y, -20), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }

        // Lights dark/NVG showcase far east at x=46..54, z=-1 (away from daylight mannequins at x=-5..5)
        for (int x = 43; x <= 57; x++) {
            for (int y = 0; y < 3; y++) {
                level.setBlock(new BlockPos(x, GROUND + y, -3), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
            }
        }
        level.setBlock(new BlockPos(46, GROUND, -1), Ordnance.CHEMLIGHT_GREEN_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(48, GROUND, -1), Ordnance.CHEMLIGHT_RED_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(50, GROUND, -1), Ordnance.CHEMLIGHT_IR_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(52, GROUND, -1), Ordnance.CHEMLIGHT_BLUE_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(54, GROUND, -1), Ordnance.ROAD_FLARE_BLOCK.get().defaultBlockState()
                .setValue(GlowStickBlock.LIT, true), 3);

        // Open yard target for Rangefinder at (45.5, GROUND, -37.5) — 32m clear of deepslate wall at z=-3
        for (int x = 43; x <= 47; x++) {
            for (int y = 0; y < 3; y++) {
                level.setBlock(new BlockPos(x, GROUND + y, -40), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        ServerPlayer target = mannequin(level, 40, 45.5, -37.5, 0.0F, false);
        target.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.CROSSBOW));

        // Optiwand breachable room at x=22..26, z=-18..-25 (separate from Rangefinder target)

        for (int x = 22; x <= 26; x++) {
            for (int y = 0; y <= 3; y++) {
                if (x != 24 || y >= 2) {
                    level.setBlock(new BlockPos(x, GROUND + y, -18), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                }
                level.setBlock(new BlockPos(x, GROUND + y, -25), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        for (int z = -24; z <= -19; z++) {
            for (int y = 0; y <= 3; y++) {
                level.setBlock(new BlockPos(22, GROUND + y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
                level.setBlock(new BlockPos(26, GROUND + y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        for (int x = 22; x <= 26; x++) {
            for (int z = -25; z <= -18; z++) {
                level.setBlock(new BlockPos(x, GROUND + 3, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            }
        }
        // Closed oak door at (24, GROUND, -18) facing south toward viewer at z=-16.6
        level.setBlock(new BlockPos(24, GROUND, -18), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(new BlockPos(24, GROUND + 1, -18), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);

        // Interior ambush scene behind door: green chemlight lighting room + armed tripwire + sentry mannequin
        level.setBlock(new BlockPos(23, GROUND, -21), Ordnance.CHEMLIGHT_GREEN_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(25, GROUND, -21), Ordnance.CHEMLIGHT_RED_BLOCK.get().defaultBlockState(), 3);
        level.setBlock(new BlockPos(23, GROUND, -20), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, false).setValue(TripwireTrapBlock.POS, true)
                .setValue(TripwireTrapBlock.LOADED, true), 3);
        if (level.getBlockEntity(new BlockPos(23, GROUND, -20)) instanceof TripwireTrapBlockEntity be) {
            be.setPayload(Ordnance.M67_GRENADE.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, 0);
        }
        level.setBlock(new BlockPos(24, GROUND, -20), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, true).setValue(TripwireTrapBlock.POS, true), 3);
        level.setBlock(new BlockPos(25, GROUND, -20), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, true).setValue(TripwireTrapBlock.POS, false), 3);
        ServerPlayer sentry = mannequin(level, 41, 24.5, -22.5, 0.0F, false);
        sb.addPlayerToTeam(sentry.getScoreboardName(), hidden);
        sentry.setItemSlot(EquipmentSlot.MAINHAND, Ordnance.M84_FLASHBANG.toStack());
    }

    private static void spawnMannequinRow(
            ServerLevel level, Scoreboard sb, PlayerTeam hidden,
            List<Item> items, int idOffset, double startX, double z, double spacing) {
        for (int i = 0; i < items.size(); i++) {
            double x = startX + i * spacing;
            ServerPlayer m = mannequin(level, idOffset + i, x, z, 0.0F, true);
            sb.addPlayerToTeam(m.getScoreboardName(), hidden);
            ItemStack stack = new ItemStack(items.get(i));
            m.setItemSlot(EquipmentSlot.MAINHAND, stack);
            level.getChunkSource().broadcast(m,
                    new ClientboundSetEquipmentPacket(m.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, stack))));
        }
    }

    private static void spawnSmokeShowcase(ServerLevel level) {
        HazardZoneEntity white = HazardZoneEntity.cloud(level, new Vec3(-5.0, GROUND, -14.5), null,
                HazardZoneEntity.Kind.SMOKE_WHITE, 2.6, 200);
        HazardZoneEntity green = HazardZoneEntity.cloud(level, new Vec3(-1.5, GROUND, -14.5), null,
                HazardZoneEntity.Kind.SMOKE_GREEN, 2.6, 200);
        HazardZoneEntity red = HazardZoneEntity.cloud(level, new Vec3(2.0, GROUND, -14.5), null,
                HazardZoneEntity.Kind.SMOKE_RED, 2.6, 200);
        HazardZoneEntity cs = HazardZoneEntity.cloud(level, new Vec3(5.5, GROUND, -14.5), null,
                HazardZoneEntity.Kind.CS_GAS, 2.6, 200);
        level.addFreshEntity(white);
        level.addFreshEntity(green);
        level.addFreshEntity(red);
        level.addFreshEntity(cs);
    }

    private static void clearSmokeShowcase(ServerLevel level) {
        for (HazardZoneEntity z : level.getEntitiesOfClass(HazardZoneEntity.class,
                new AABB(-12, GROUND - 2, -22, 12, GROUND + 8, -8))) {
            z.discard();
        }
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < Ordnance.BATCH2_ITEMS.size(); i++) {
            box.setItem(i, Ordnance.BATCH2_ITEMS.get(i).toStack());
        }
        ChestMenu menu = ChestMenu.threeRows(1021, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("战术道具（第二批）")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static ServerPlayer mannequin(ServerLevel level, int index, double x, double z, float yaw, boolean hideName) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        String name = hideName ? "o2_" + index : "哨兵目标_" + index;
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("ord2_scene_" + index).getBytes()), name);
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
        LOG.info("apoc-gear batch 2 scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-gear-ordnance2_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(),
                m -> LOG.info("apoc-gear batch 2 scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-gear-ordnance2", "");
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
