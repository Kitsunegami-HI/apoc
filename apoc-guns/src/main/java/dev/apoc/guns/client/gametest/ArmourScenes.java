package dev.apoc.guns.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Pattern;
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
    private static final String SCENE = System.getProperty("apoc.guns.scenes", "");
    private static final boolean ENABLED = List.of("armour", "field", "field_fit").contains(SCENE);
    private static final Minecraft MC = Minecraft.getInstance();
    static final double GROUND = -60;

    private enum Stage {
        TITLE, LANGUAGE, LOADING, FIELD,
        TIER23_FRONT, TIER45_FRONT, STANDS_CLOSE, STANDS_HEAVY_CLOSE, HEADWEAR_FRONT, HEADWEAR_SIDE, GHILLIE_FRONT, GHILLIE_BACK, PANTS_FRONT, PANTS_CLOSE_LEFT, PANTS_CLOSE_RIGHT, PANTS_BACK, BOSS_FRONT, BOSS_CLOSE_LEFT, BOSS_CLOSE_RIGHT, BOSS_BACK, GOONS_FRONT, GOONS_CLOSE, GOONS_BACK, CLOSE_CARRIERS, CLOSE_HEAVY, TIER23_BACK, CLOSE_PLACARDS_BACK, TIER45_BACK, ICONS, PANTS_ICONS, BOSS_ICONS,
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
                if (SCENE.startsWith("field")) {
                    FieldKitScenes.start(SCENE.equals("field_fit"));
                    next(Stage.FIELD);
                    return;
                }
                onServer(ArmourScenes::dress);
                for (var item : ApocGuns.ARMOUR) {
                    List<Component> lines = new ItemStack(item.get()).getTooltipLines(Item.TooltipContext.EMPTY, MC.player, TooltipFlag.NORMAL);
                    LOG.info("apoc-guns armour scenes, tooltip: {}", lines.stream().map(Component::getString).toList());
                }
                onServer(p -> stand(p, 0, -1.8, 0, 6));
                next(Stage.TIER23_FRONT);
            }
            case FIELD -> FieldKitScenes.tick();
            case TIER23_FRONT -> {
                if (ticks < 80) return;
                grab("tier23_front");
                onServer(p -> stand(p, 0, 5.2, 0, 6));
                next(Stage.TIER45_FRONT);
            }
            case TIER45_FRONT -> {
                if (ticks < 40) return;
                grab("tier45_front");
                onServer(p -> standAt(p, -3.2, GROUND + 1.0, -5.2, -38, 16));
                next(Stage.STANDS_CLOSE);
            }
            case STANDS_CLOSE -> {
                if (ticks < 40) return;
                grab("stands_close");
                onServer(p -> standAt(p, 5.7, GROUND + 1.0, -5.0, 38, 14));
                next(Stage.STANDS_HEAVY_CLOSE);
            }
            case STANDS_HEAVY_CLOSE -> {
                if (ticks < 40) return;
                grab("stands_heavy_close");
                onServer(p -> standAt(p, -2.5, GROUND + 1.0, 12.2, 0, 8));
                next(Stage.HEADWEAR_FRONT);
            }
            case HEADWEAR_FRONT -> {
                if (ticks < 40) return;
                grab("headwear_front");
                onServer(p -> standAt(p, 2.2, GROUND + 1.1, 13.6, 52, 12));
                next(Stage.HEADWEAR_SIDE);
            }
            case HEADWEAR_SIDE -> {
                if (ticks < 40) return;
                grab("headwear_side");
                onServer(p -> standAt(p, 4.2, GROUND + 0.7, 11.4, 0, 7));
                next(Stage.GHILLIE_FRONT);
            }
            case GHILLIE_FRONT -> {
                if (ticks < 40) return;
                grab("ghillie_front");
                onServer(p -> standAt(p, 4.2, GROUND + 0.7, 19.6, 180, 7));
                next(Stage.GHILLIE_BACK);
            }
            case GHILLIE_BACK -> {
                if (ticks < 40) return;
                grab("ghillie_back");
                onServer(p -> standAt(p, 0.0, GROUND + 0.3, 15.8, 0, 8));
                next(Stage.PANTS_FRONT);
            }
            case PANTS_FRONT -> {
                if (ticks < 40) return;
                grab("pants_front");
                onServer(p -> standAt(p, -2.5, GROUND - 0.1, 17.6, -24, 9));
                next(Stage.PANTS_CLOSE_LEFT);
            }
            case PANTS_CLOSE_LEFT -> {
                if (ticks < 40) return;
                grab("pants_close_left");
                onServer(p -> standAt(p, 2.5, GROUND - 0.1, 17.6, 24, 9));
                next(Stage.PANTS_CLOSE_RIGHT);
            }
            case PANTS_CLOSE_RIGHT -> {
                if (ticks < 40) return;
                grab("pants_close_right");
                onServer(p -> standAt(p, 0.0, GROUND + 0.3, 25.5, 180, 9));
                next(Stage.PANTS_BACK);
            }
            case PANTS_BACK -> {
                if (ticks < 40) return;
                grab("pants_back");
                onServer(p -> standAt(p, 0.0, GROUND + 0.6, 22.0, 0, 7));
                next(Stage.BOSS_FRONT);
            }
            case BOSS_FRONT -> {
                if (ticks < 40) return;
                grab("boss_front");
                onServer(p -> standAt(p, -2.4, GROUND + 0.6, 24.1, -22, 8));
                next(Stage.BOSS_CLOSE_LEFT);
            }
            case BOSS_CLOSE_LEFT -> {
                if (ticks < 40) return;
                grab("boss_close_left");
                onServer(p -> standAt(p, 2.4, GROUND + 0.6, 24.1, 22, 8));
                next(Stage.BOSS_CLOSE_RIGHT);
            }
            case BOSS_CLOSE_RIGHT -> {
                if (ticks < 40) return;
                grab("boss_close_right");
                onServer(p -> standAt(p, 0.0, GROUND + 0.6, 32.5, 180, 9));
                next(Stage.BOSS_BACK);
            }
            case BOSS_BACK -> {
                if (ticks < 40) return;
                grab("boss_back");
                onServer(p -> standAt(p, 0.0, GROUND + 0.5, 32.8, 0, 8));
                next(Stage.GOONS_FRONT);
            }
            case GOONS_FRONT -> {
                if (ticks < 40) return;
                grab("goons_front");
                onServer(p -> standAt(p, -2.2, GROUND + 0.5, 33.8, -28, 9));
                next(Stage.GOONS_CLOSE);
            }
            case GOONS_CLOSE -> {
                if (ticks < 40) return;
                grab("goons_close");
                onServer(p -> standAt(p, 0.0, GROUND + 0.6, 40.4, 180, 9));
                next(Stage.GOONS_BACK);
            }
            case GOONS_BACK -> {
                if (ticks < 40) return;
                grab("goons_back");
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
                openPantsIcons();
                next(Stage.PANTS_ICONS);
            }
            case PANTS_ICONS -> {
                if (ticks < 20) return;
                grab("pants_icons");
                openBossIcons();
                next(Stage.BOSS_ICONS);
            }
            case BOSS_ICONS -> {
                if (ticks < 20) return;
                grab("boss_icons");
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

    static void onServer(Consumer<ServerPlayer> act) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.execute(() -> act.accept(server.getPlayerList().getPlayers().getFirst()));
    }

    /** Noon; 13 player mannequins in paired helmet + body armour sets (Row 1: 7; Row 2: 6), facing north. */
    private static void dress(ServerPlayer viewer) {
        ServerLevel level = viewer.serverLevel();
        level.setDayTime(6000);
        Scoreboard sb = level.getScoreboard();
        PlayerTeam team = sb.getPlayerTeam("armour_scenes");
        if (team == null) team = sb.addPlayerTeam("armour_scenes");
        team.setNameTagVisibility(Team.Visibility.NEVER);
        sb.addPlayerToTeam(viewer.getScoreboardName(), team);

        int[] chestByMannequin = {13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 24};
        for (int i = 0; i < 13; i++) {
            int row = i < 7 ? 0 : 1;
            int col = i < 7 ? i : i - 7;
            double x = (row == 0 ? -4.5 : -3.75) + col * 1.5;
            double z = row == 0 ? 4.5 : 10.0;
            ServerPlayer mannequin = spawnMannequin(level, i, x, z, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            mannequin.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ApocGuns.ARMOUR.get(i).get()));
            mannequin.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ApocGuns.ARMOUR.get(chestByMannequin[i]).get()));
            List<Pair<EquipmentSlot, ItemStack>> eq = List.of(
                    Pair.of(EquipmentSlot.HEAD, mannequin.getItemBySlot(EquipmentSlot.HEAD).copy()),
                    Pair.of(EquipmentSlot.CHEST, mannequin.getItemBySlot(EquipmentSlot.CHEST).copy()));
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row 3 (z = 15.5): 5 headwear mannequins on left (indices 25..29) and 3 full 4-piece ghillie sets on right.
        for (int i = 0; i < 5; i++) {
            double x = -5.5 + i * 1.5;
            ServerPlayer mannequin = spawnMannequin(level, 13 + i, x, 15.5, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            ItemStack headItem = new ItemStack(ApocGuns.ARMOUR.get(25 + i).get());
            mannequin.setItemSlot(EquipmentSlot.HEAD, headItem);
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(),
                    List.of(Pair.of(EquipmentSlot.HEAD, headItem.copy()))));
        }
        String[] biomePatterns = {null, "desert", "snow"};
        for (int b = 0; b < 3; b++) {
            double x = 2.4 + b * 1.8;
            ServerPlayer mannequin = spawnMannequin(level, 18 + b, x, 15.5, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            List<Pair<EquipmentSlot, ItemStack>> eq = new java.util.ArrayList<>();
            for (int s = 0; s < 4; s++) {
                ItemStack piece = new ItemStack(ApocGuns.ARMOUR.get(30 + s).get());
                if (biomePatterns[b] != null) Pattern.in(piece, biomePatterns[b]);
                mannequin.setItemSlot(slots[s], piece);
                eq.add(Pair.of(slots[s], piece.copy()));
            }
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row 4 (z = 21.0): 7 mannequins wearing full outfits showcasing all 7 pants (34..40) + all 5 boots (41..45).
        int[][] lowerOutfits = {
                {6, 22, 34, 41},   // combat_helmet + slick_carrier + combat_pants_black + combat_boots_black
                {7, 20, 35, 42},   // exfil_helmet + plate_carrier + combat_pants_tan + combat_boots_tan
                {5, 21, 36, 41},   // 6b47_helmet + 6b45_armor + combat_pants_emr + combat_boots_black
                {1, 16, 37, 41},   // riot_helmet + police_vest + police_pants_navy + combat_boots_black
                {2, 15, 38, 43},   // steel_helmet + 6b2_vest + gorka_pants + jungle_boots
                {26, 19, 39, 44},  // tactical_cap + jpc_carrier + tactical_jeans + work_boots
                {25, 14, 40, 45},  // ushanka_hat + module_3m + tracksuit_pants + tactical_sneakers
        };
        EquipmentSlot[] allSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < lowerOutfits.length; i++) {
            double x = -4.5 + i * 1.5;
            ServerPlayer mannequin = spawnMannequin(level, 21 + i, x, 21.0, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            List<Pair<EquipmentSlot, ItemStack>> eq = new java.util.ArrayList<>();
            for (int s = 0; s < 4; s++) {
                ItemStack piece = new ItemStack(ApocGuns.ARMOUR.get(lowerOutfits[i][s]).get());
                mannequin.setItemSlot(allSlots[s], piece);
                eq.add(Pair.of(allSlots[s], piece.copy()));
            }
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row 5 (z = 27.5): 7 Boss & Elite mannequins (4 base bosses + 3 Hunter Sniper biome variants).
        int[][] bossOutfits = {
                {46, 47, 34, 41},   // Black Fox / Bio-Lab Elite
                {48, 49, 40, 45},   // Kirara (6B13 M + Cat-Whisker Maska + track pants + sneakers)
                {-1, 50, 38, 41},   // Red Phosphorus Andrei (bare head + Red Phosphorus 6B23 + Gorka pants)
                {51, 52, 55, 56},   // Bunker Rail Juggernaut (full bolted plate set with sealed gauntlets)
                {53, 54, 57, 43},   // Hunter Sniper (Woodland plain)
                {53, 54, 57, 42},   // Hunter Sniper (Desert pattern)
                {53, 54, 57, 44},   // Hunter Sniper (Snow pattern)
        };
        String[] bossPatterns = {null, null, null, null, null, "desert", "snow"};
        for (int i = 0; i < bossOutfits.length; i++) {
            double x = -4.5 + i * 1.5;
            ServerPlayer mannequin = spawnMannequin(level, 28 + i, x, 27.5, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            List<Pair<EquipmentSlot, ItemStack>> eq = new java.util.ArrayList<>();
            for (int s = 0; s < 4; s++) {
                int idx = bossOutfits[i][s];
                ItemStack piece = idx >= 0 ? new ItemStack(ApocGuns.ARMOUR.get(idx).get()) : ItemStack.EMPTY;
                if (!piece.isEmpty() && bossPatterns[i] != null && s < 3) Pattern.in(piece, bossPatterns[i]);
                mannequin.setItemSlot(allSlots[s], piece);
                eq.add(Pair.of(allSlots[s], piece.copy()));
            }
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row 6 (z = 36.5): 3 "Goons" Boss Squad mannequins (Vyacheslav, Nikita, Anton).
        int[][] goonsOutfits = {
                {60, 61, 38, 44},   // Vyacheslav (Pipe Bandana + 40mm Grenadier Armor w/ Rear Rasp + Gorka pants + Work boots)
                {58, 59, 34, 41},   // Nikita (Skull Mask + Commander Assault Carrier + Black pants + Black boots)
                {62, 63, 35, 42},   // Anton (Recon Boonie + Ghost Recon Carrier w/ Twin Antennas + Tan pants + Tan boots)
        };
        for (int i = 0; i < goonsOutfits.length; i++) {
            double x = -1.8 + i * 1.8;
            ServerPlayer mannequin = spawnMannequin(level, 35 + i, x, 36.5, 180);
            sb.addPlayerToTeam(mannequin.getScoreboardName(), team);
            List<Pair<EquipmentSlot, ItemStack>> eq = new java.util.ArrayList<>();
            for (int s = 0; s < 4; s++) {
                ItemStack piece = new ItemStack(ApocGuns.ARMOUR.get(goonsOutfits[i][s]).get());
                mannequin.setItemSlot(allSlots[s], piece);
                eq.add(Pair.of(allSlots[s], piece.copy()));
            }
            viewer.connection.send(new ClientboundSetEquipmentPacket(mannequin.getId(), eq));
        }

        // Row of 7 armor stands in paired helmets + vests at 3/4 oblique angle to inspect visors, collars, and z-fighting.
        int[][] stands = {{1, 14}, {3, 16}, {4, 17}, {7, 19}, {10, 23}, {11, 24}, {12, 24}};
        for (int i = 0; i < stands.length; i++) {
            ArmorStand stand = new ArmorStand(level, -2.0 + i * 1.1, GROUND, -3.0);
            stand.setYRot(180);
            stand.yBodyRot = 180;
            stand.yHeadRot = 180;
            stand.setNoGravity(true);
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ApocGuns.ARMOUR.get(stands[i][0]).get()));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ApocGuns.ARMOUR.get(stands[i][1]).get()));
            level.addFreshEntity(stand);
        }
    }

    static ServerPlayer spawnMannequin(ServerLevel level, int index, double x, double z, float yaw) {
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

    static void standAt(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(player.serverLevel(), x, y, z, yaw, pitch);
    }

    private static void openIcons() {
        SimpleContainer box = new SimpleContainer(54);
        for (int i = 0; i < 13; i++) box.setItem(i, new ItemStack(ApocGuns.ARMOUR.get(i).get()));
        for (int i = 0; i < 12; i++) box.setItem(18 + i, new ItemStack(ApocGuns.ARMOUR.get(13 + i).get()));
        for (int i = 0; i < 5; i++) box.setItem(36 + i, new ItemStack(ApocGuns.ARMOUR.get(25 + i).get()));
        String[] ghilliePatterns = {null, "desert", "snow"};
        for (int b = 0; b < 3; b++) {
            for (int s = 0; s < 4; s++) {
                ItemStack stack = new ItemStack(ApocGuns.ARMOUR.get(30 + s).get());
                if (ghilliePatterns[b] != null) Pattern.in(stack, ghilliePatterns[b]);
                box.setItem(42 + b * 4 + s, stack);
            }
        }
        ChestMenu menu = ChestMenu.sixRows(1010, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("护甲、头饰与吉利服图标")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static void openPantsIcons() {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < 7; i++) box.setItem(1 + i, new ItemStack(ApocGuns.ARMOUR.get(34 + i).get()));
        for (int i = 0; i < 5; i++) box.setItem(11 + i, new ItemStack(ApocGuns.ARMOUR.get(41 + i).get()));
        ChestMenu menu = ChestMenu.threeRows(1011, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("战术裤与战靴图标")));
        GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), 4, 4);
    }

    private static void openBossIcons() {
        SimpleContainer box = new SimpleContainer(27);
        for (int i = 0; i < 7; i++) box.setItem(i, new ItemStack(ApocGuns.ARMOUR.get(46 + i).get()));
        box.setItem(7, new ItemStack(ApocGuns.ARMOUR.get(55).get()));
        box.setItem(8, new ItemStack(ApocGuns.ARMOUR.get(56).get()));
        int[] sniperIndices = {53, 54, 57};
        String[] patterns = {null, "desert", "snow"};
        for (int b = 0; b < 3; b++) {
            for (int s = 0; s < 3; s++) {
                ItemStack stack = new ItemStack(ApocGuns.ARMOUR.get(sniperIndices[s]).get());
                if (patterns[b] != null) Pattern.in(stack, patterns[b]);
                box.setItem(9 + b * 3 + s, stack);
            }
        }
        for (int i = 0; i < 6; i++) box.setItem(18 + i, new ItemStack(ApocGuns.ARMOUR.get(58 + i).get()));
        ChestMenu menu = ChestMenu.threeRows(1012, MC.player.getInventory(), box);
        MC.setScreen(new ContainerScreen(menu, MC.player.getInventory(), Component.literal("Boss 与精英专属护甲图标")));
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
