package dev.apoc.gear.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.ordnance.C2ChargeBlock;
import dev.apoc.gear.ordnance.C4ChargeBlock;
import dev.apoc.gear.ordnance.ClaymoreBlock;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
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
 * Development only (not in the jar): {@code ./gradlew :apoc-gear:runClient -PgearScenes=ordnance}.
 * Photographs all 12 Batch 1 tactical ordnance icons, held 3D models on mannequins, placed charges / claymore /
 * connected tripwire showcase, and first-person held views.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class OrdnanceScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "ordnance".equals(System.getProperty("apoc.gear.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING,
        HELD_FRONT, HELD_ANGLE, PLACED_BREACH_C4, PLACED_TRAPS, ICONS, FIRST_PERSON,
        DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;

    private OrdnanceScenes() {}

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
                onServer(OrdnanceScenes::setupStage);
                for (var item : Ordnance.ORDNANCE_ITEMS) {
                    List<Component> lines = item.toStack().getTooltipLines(Item.TooltipContext.EMPTY, MC.player, TooltipFlag.NORMAL);
                    LOG.info("apoc-gear ordnance tooltip: {}", lines.stream().map(Component::getString).toList());
                }
                onServer(p -> {
                    p.setGameMode(GameType.SPECTATOR);
                    standAt(p, 0.0, GROUND + 1.0, -0.5, 0.0F, 12.0F);
                });
                next(Stage.HELD_FRONT);
            }
            case HELD_FRONT -> {
                if (ticks < 60) return;
                grab("held_front");
                onServer(p -> standAt(p, -5.5, GROUND + 1.4, 2.5, -55.0F, 16.0F));
                next(Stage.HELD_ANGLE);
            }
            case HELD_ANGLE -> {
                if (ticks < 40) return;
                grab("held_angle");
                onServer(p -> standAt(p, -2.5, GROUND + 0.5, 15.8, 0.0F, 8.0F));
                next(Stage.PLACED_BREACH_C4);
            }
            case PLACED_BREACH_C4 -> {
                if (ticks < 40) return;
                grab("placed_breach_c4");
                onServer(p -> standAt(p, 3.1, GROUND + 0.35, 14.7, 0.0F, 13.0F));
                next(Stage.PLACED_TRAPS);
            }
            case PLACED_TRAPS -> {
                if (ticks < 40) return;
                grab("placed_traps");
                MC.options.hideGui = false;
                MC.gui.getChat().clearMessages(true);
                openIcons();
                next(Stage.ICONS);
            }
            case ICONS -> {
                if (ticks < 25) return;
                grab("icons");
                MC.setScreen(null);
                onServer(p -> {
                    p.setGameMode(GameType.CREATIVE);
                    p.setItemSlot(EquipmentSlot.MAINHAND, Ordnance.F1_GRENADE.toStack());
                    p.setItemSlot(EquipmentSlot.OFFHAND, Ordnance.M57_DETONATOR.toStack());
                    standAt(p, 0.5, GROUND + 1.0, 12.5, 0.0F, 14.0F);
                });
                next(Stage.FIRST_PERSON);
            }
            case FIRST_PERSON -> {
                if (ticks < 30) return;
                grab("first_person");
                next(Stage.DONE);
                onServer(p -> MC.execute(() -> {
                    LOG.info("apoc-gear ordnance scenes done");
                    MC.stop();
                }));
            }
            default -> {}
        }
    }

    private static void setupStage(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(6000);
        Scoreboard board = level.getScoreboard();
        PlayerTeam team = board.getPlayerTeam("ordnance_scenes");
        if (team == null) team = board.addPlayerTeam("ordnance_scenes");
        team.setNameTagVisibility(Team.Visibility.NEVER);
        board.addPlayerToTeam(viewer.getScoreboardName(), team);

        // Only the twelve originals fit the two rows. Later batches have their own scenes.
        var firstBatch = Ordnance.ORDNANCE_ITEMS.stream()
                .filter(item -> !Ordnance.BATCH2_ITEMS.contains(item) && !Ordnance.BATCH3_ITEMS.contains(item)).toList();
        for (int i = 0; i < firstBatch.size(); i++) {
            int row = i < 6 ? 0 : 1;
            int col = i % 6;
            double x = -3.75 + col * 1.5;
            double z = row == 0 ? 4.0 : 8.5;
            ServerPlayer m = mannequin(level, i, x, z, 180.0F);
            board.addPlayerToTeam(m.getScoreboardName(), team);
            ItemStack item = firstBatch.get(i).toStack();
            m.setItemSlot(EquipmentSlot.MAINHAND, item);
            viewer.connection.send(new ClientboundSetEquipmentPacket(
                    m.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, item.copy()))));
        }

        // Showcase diorama at z = 18..20 facing north toward camera at z = 15.8:
        // Left (x = -4): wooden door frame with C2 mounted flush against closed south-facing door leaf.
        buildDoorFrame(level, -4, GROUND, 19);
        level.setBlock(new BlockPos(-4, GROUND, 19), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 3);
        level.setBlock(new BlockPos(-4, GROUND + 1, 19), Blocks.OAK_DOOR.defaultBlockState()
                .setValue(DoorBlock.FACING, Direction.SOUTH).setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 3);
        level.setBlock(new BlockPos(-4, GROUND, 18), Ordnance.C2_CHARGE_BLOCK.get().defaultBlockState()
                .setValue(C2ChargeBlock.FACING, Direction.NORTH).setValue(C2ChargeBlock.ARMED, true), 3);

        // Next to it (x = -1): stone wall with C4 on vertical wall face & C4 flat on a crate block.
        level.setBlock(new BlockPos(-1, GROUND, 19), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(-1, GROUND + 1, 19), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(-1, GROUND + 1, 18), Ordnance.C4_CHARGE_BLOCK.get().defaultBlockState()
                .setValue(C4ChargeBlock.FACING, Direction.NORTH).setValue(C4ChargeBlock.ARMED, true), 3);
        level.setBlock(new BlockPos(-2, GROUND, 18), Blocks.OAK_PLANKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(-2, GROUND + 1, 18), Ordnance.C4_CHARGE_BLOCK.get().defaultBlockState()
                .setValue(C4ChargeBlock.FACING, Direction.UP).setValue(C4ChargeBlock.ARMED, false), 3);

        // Center (x = 1): Claymore facing north ("FRONT TOWARD ENEMY") toward viewer.
        level.setBlock(new BlockPos(1, GROUND, 18), Ordnance.CLAYMORE_BLOCK.get().defaultBlockState()
                .setValue(ClaymoreBlock.FACING, Direction.NORTH), 3);

        // Right (x = 3..5): 3-block connected tripwire line across a doorway with F-1 and Molotov mounted.
        level.setBlock(new BlockPos(2, GROUND, 18), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(2, GROUND + 1, 18), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(6, GROUND, 18), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        level.setBlock(new BlockPos(6, GROUND + 1, 18), Blocks.STONE_BRICKS.defaultBlockState(), 3);

        level.setBlock(new BlockPos(3, GROUND, 18), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, false).setValue(TripwireTrapBlock.POS, true)
                .setValue(TripwireTrapBlock.LOADED, true), 3);
        if (level.getBlockEntity(new BlockPos(3, GROUND, 18)) instanceof TripwireTrapBlockEntity be1) {
            be1.setPayload(Ordnance.F1_GRENADE.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, 0);
        }
        level.setBlock(new BlockPos(4, GROUND, 18), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, true).setValue(TripwireTrapBlock.POS, true)
                .setValue(TripwireTrapBlock.LOADED, false), 3);
        level.setBlock(new BlockPos(5, GROUND, 18), Ordnance.TRIPWIRE_TRAP_BLOCK.get().defaultBlockState()
                .setValue(TripwireTrapBlock.AXIS, Direction.Axis.X)
                .setValue(TripwireTrapBlock.NEG, true).setValue(TripwireTrapBlock.POS, false)
                .setValue(TripwireTrapBlock.LOADED, true), 3);
        if (level.getBlockEntity(new BlockPos(5, GROUND, 18)) instanceof TripwireTrapBlockEntity be2) {
            be2.setPayload(Ordnance.MOLOTOV.toStack(), OrdnanceBlast.OrdnanceOwner.NONE, 0);
        }
    }

    private static void buildDoorFrame(ServerLevel level, int x, int y, int z) {
        for (int dy = 0; dy <= 2; dy++) {
            level.setBlock(new BlockPos(x - 1, y + dy, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            level.setBlock(new BlockPos(x + 1, y + dy, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        level.setBlock(new BlockPos(x, y + 2, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(54);
        for (int i = 0; i < Math.min(54, Ordnance.ORDNANCE_ITEMS.size()); i++) {
            box.setItem(i, Ordnance.ORDNANCE_ITEMS.get(i).toStack());
        }
        ChestMenu menu = ChestMenu.sixRows(1020, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("战术道具图标")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static ServerPlayer mannequin(ServerLevel level, int index, double x, double z, float yaw) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, HumanoidArm.RIGHT, false, false);
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("ord_scene_" + index).getBytes()), "ord_" + index);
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
        LOG.info("apoc-gear ordnance scenes: {}", to);
    }

    private static void grab(String shot) {
        String name = "apoc-gear-ordnance_" + shot + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-gear ordnance scene {}: {}", name, m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-gear-ordnance", "");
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
