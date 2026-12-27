package dev.apoc.gear.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Weapons;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.CameraType;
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
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): {@code ./gradlew :apoc-gear:runClient -PgearScenes=weapons}. Photographs the weapons for
 * the hand: in the bag, in each hand of others from both sides, on the ground, in frames, and each in one's own hand, still and
 * as it is swung; and quits. An iron sword and an iron axe beside them, to measure by.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class WeaponScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "weapons".equals(System.getProperty("apoc.gear.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int GROUND = -60;

    /** One picture: set up, so many ticks later taken. */
    private record Shot(String name, boolean hand, int after, Consumer<ServerPlayer> there, Runnable here) {}

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int at = -4, ticks;

    private WeaponScenes() {}

    private static List<Item> weapons() {
        List<Item> all = new ArrayList<>();
        Weapons.ALL.forEach(weapon -> all.add(weapon.get()));
        all.add(Items.IRON_SWORD);
        all.add(Items.IRON_AXE);
        return all;
    }

    private static void plan() {
        Runnable nothing = () -> {};
        SHOTS.add(new Shot("icons", true, 10, p -> {}, WeaponScenes::openIcons));
        SHOTS.add(new Shot("held", false, 30, p -> stand(p, -1.2, 0.1, 4.1, 180, 12), () -> MC.setScreen(null)));
        SHOTS.add(new Shot("held_2", false, 10, p -> stand(p, 2.6, 0.1, 4.1, 180, 12), nothing));
        SHOTS.add(new Shot("held_left", false, 10, p -> stand(p, -1.2, 0.1, 13.1, 180, 12), nothing));
        SHOTS.add(new Shot("ground", false, 30, p -> stand(p, -1.2, 0.2, 21.4, 180, 30), nothing));
        SHOTS.add(new Shot("frames", false, 10, p -> stand(p, 0.0, -0.1, 28.2, 180, 0), nothing));
        for (Item weapon : weapons()) {
            String name = weapon.toString().replaceAll(".*:", "");
            SHOTS.add(new Shot("first_" + name, true, 25, p -> takes(p, weapon), nothing));
            SHOTS.add(new Shot("swung_" + name, true, 3, p -> {}, () -> MC.player.swing(InteractionHand.MAIN_HAND)));
            SHOTS.add(new Shot("third_" + name, true, 20, p -> {}, () -> MC.options.setCameraType(CameraType.THIRD_PERSON_FRONT)));
        }
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (at) {
            case -4 -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen) {
                    MC.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
                    MC.getLanguageManager().setSelected("zh_cn");
                    MC.reloadResourcePacks();
                    next();
                }
            }
            case -3 -> {
                if (ticks < 5 || MC.getOverlay() != null || !(MC.screen instanceof TitleScreen)) return;
                MC.getWindow().setWindowed(1280, 800);
                MC.options.tutorialStep = TutorialSteps.NONE;
                MC.options.fov().set(70);
                MC.options.save();
                createWorld();
                next();
            }
            case -2 -> {
                if (MC.level == null || MC.player == null || MC.getSingleplayerServer() == null || ticks < 30) return;
                onServer(WeaponScenes::setUp);
                plan();
                next();
            }
            case -1 -> {
                if (ticks >= 20) next();
            }
            default -> shoot();
        }
    }

    private static void shoot() {
        if (at >= SHOTS.size()) {
            LOG.info("apoc-gear weapon scenes done");
            MC.stop();
            return;
        }
        Shot shot = SHOTS.get(at);
        if (ticks == 1) {
            if (shot.name.startsWith("first")) MC.options.setCameraType(CameraType.FIRST_PERSON);
            MC.options.hideGui = !shot.hand;
            onServer(shot.there);
            shot.here.run();
        }
        MC.gui.getChat().clearMessages(true);
        if (ticks <= shot.after) return;
        String name = "apoc-gear-weapons_" + shot.name + ".png";
        Screenshot.grab(MC.gameDirectory, name, MC.getMainRenderTarget(), m -> LOG.info("apoc-gear weapon scene {}: {}", name, m.getString()));
        next();
    }

    private static void next() {
        at++;
        ticks = 0;
    }

    private static void setUp(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(5000);
        List<Item> all = weapons();
        for (int x = -6; x <= 7; x++) for (int y = 0; y < 4; y++) {
            for (int z : new int[] {-1, 8, 25}) level.setBlock(new BlockPos(x, GROUND + y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
        }
        for (int i = 0; i < all.size(); i++) {
            double x = -2.5 + i * 1.25;
            holds(level, i, HumanoidArm.RIGHT, x, 1.5, all.get(i));
            holds(level, 10 + i, HumanoidArm.LEFT, x, 10.5, all.get(i));
            ItemEntity lying = new ItemEntity(level, x, GROUND + 0.1, 19.5, new ItemStack(all.get(i)), 0, 0, 0);
            lying.setNoGravity(true);
            lying.setNeverPickUp();
            lying.setUnlimitedLifetime();
            level.addFreshEntity(lying);
            ItemFrame frame = new ItemFrame(level, new BlockPos(-2 + i, GROUND + 1, 26), Direction.SOUTH);
            frame.setItem(new ItemStack(all.get(i)));
            level.addFreshEntity(frame);
        }
    }

    /** Somebody at {@code x, z}, half turned from the south, with {@code weapon} in the hand he uses. */
    private static void holds(ServerLevel level, int index, HumanoidArm arm, double x, double z, Item weapon) {
        ClientInformation skin = new ClientInformation("en_us", 2, ChatVisiblity.FULL, true, 127, arm, false, false);
        GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(("weapon_scene_" + index).getBytes()), "w_" + index);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, skin);
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, new CommonListenerCookie(profile, 0, skin, false));
        player.setGameMode(GameType.CREATIVE);
        float yaw = arm == HumanoidArm.RIGHT ? 65 : -65; // the hand that holds it to the camera
        player.teleportTo(level, x, GROUND, z, yaw, 0);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        ItemStack stack = new ItemStack(weapon);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack);
        level.getChunkSource().broadcast(player, new ClientboundSetEquipmentPacket(player.getId(), List.of(Pair.of(EquipmentSlot.MAINHAND, stack))));
    }

    private static void stand(ServerPlayer player, double x, double up, double z, float yaw, float pitch) {
        player.setGameMode(GameType.SPECTATOR);
        player.teleportTo(player.serverLevel(), x, GROUND + up, z, yaw, pitch);
    }

    private static void takes(ServerPlayer player, Item weapon) {
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = false;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), 0.5, GROUND, 40.5, 0, 6);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(weapon));
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(27);
        List<Item> all = weapons();
        for (int i = 0; i < all.size(); i++) box.setItem(i, new ItemStack(all.get(i)));
        MC.setScreen(new ContainerScreen(ChestMenu.threeRows(1022, MC.player.getInventory(), box), MC.player.getInventory(), Component.translatable("itemGroup.apoc_gear.weapons")));
        // Over the fire axe, for what is written of it.
        double scale = MC.getWindow().getGuiScale();
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), ((MC.getWindow().getGuiScaledWidth() - 176) / 2 + 8 + 2 * 18 + 8) * scale, ((MC.getWindow().getGuiScaledHeight() - 168) / 2 + 18 + 8) * scale);
    }

    private static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    private static void createWorld() {
        String name;
        try {
            name = FileUtil.findAvailableName(MC.getLevelSource().getBaseDir(), "apoc-gear-weapons", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world", e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }
}
