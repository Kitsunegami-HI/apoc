package dev.apoc.guns.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.guns.ApocGuns;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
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
import org.slf4j.Logger;

/**
 * Development only (not in the jar): the armour, worn ({@code ./gradlew :apoc-guns:runClient -PgunsScenes=armour}), in a
 * flat world, in Chinese. Four armour stands in a row: steel helmet and soft vest; kevlar helmet and police vest; combat
 * helmet and plate carrier; combat helmet and heavy armour. From the front, close up and from behind; the tooltips go to
 * the log. Pictures go to {@code screenshots/apoc-guns-armour_<shot>.png}.
 */
@EventBusSubscriber(modid = ApocGuns.MODID, value = Dist.CLIENT)
public final class ArmourScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "armour".equals(System.getProperty("apoc.guns.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    /** On a flat world, where one stands. */
    private static final double GROUND = -60;

    private enum Stage { TITLE, LANGUAGE, LOADING, FRONT, CLOSE, BACK, DONE }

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
                MC.options.guiScale().set(2);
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
                onServer(p -> stand(p, 0, -1.2, 0, 8));
                next(Stage.FRONT);
            }
            case FRONT -> {
                if (ticks < 80) return;
                grab("front");
                onServer(p -> stand(p, 1.0, 2.2, 0, 14));
                next(Stage.CLOSE);
            }
            case CLOSE -> {
                if (ticks < 40) return;
                grab("close");
                onServer(p -> stand(p, 0, 7.6, 180, 8));
                next(Stage.BACK);
            }
            case BACK -> {
                if (ticks < 40) return;
                grab("back");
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

    /** Noon; four stands in a row four blocks south of the middle, facing north. */
    private static void dress(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.setDayTime(6000);
        int[][] worn = {{0, 3}, {1, 4}, {2, 5}, {2, 6}};
        for (int i = 0; i < worn.length; i++) {
            ArmorStand stand = new ArmorStand(level, -2.25 + i * 1.5, GROUND, 4.5);
            stand.setYRot(180);
            stand.setYBodyRot(180);
            stand.setYHeadRot(180);
            stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(ApocGuns.ARMOUR.get(worn[i][0]).get()));
            stand.setItemSlot(EquipmentSlot.CHEST, new ItemStack(ApocGuns.ARMOUR.get(worn[i][1]).get()));
            level.addFreshEntity(stand);
        }
    }

    /** At {@code x}, {@code z} (blocks from the middle), facing {@code yaw}, looking down {@code pitch}. */
    private static void stand(ServerPlayer player, double x, double z, float yaw, float pitch) {
        player.teleportTo(player.serverLevel(), x, GROUND, z, yaw, pitch);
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
