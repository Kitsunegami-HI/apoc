package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.SummaryScreen;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the summaries of a sortie that failed (#129), for the PR. Runs when the
 * client starts with {@code -Dapoc.raid.scenes=summary} ({@code ./gradlew :apoc-raid:runClient -PraidScenes=summary}).
 * In a superflat world, in Chinese, at GUI scale 3 in a 1600x900 window: the player sets out on a sortie with some kit
 * and field notes, kills a few zombies, stays out a while (the clock is moved on) and dies; it shoots the death screen
 * (nothing over it), presses respawn as the button does, and shoots the death summary as the client opens it by itself.
 * Then a sortie given up, shot the same way. Both again in English, reopened from what the server sent. The ark's
 * anchorage is put 300 blocks south-west of the death, as apoc-ark would have one. Pictures go to
 * {@code screenshots/apoc-raid-summary-<shot>.png} in the run directory; then the client quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SummaryScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "summary".equals(System.getProperty("apoc.raid.scenes"));
    private static final int GROUND = -60;
    /** Ticks a screen is left to settle before it is shot. */
    private static final int SETTLE = 30;
    /** Ticks to wait for something before giving up on the run. */
    private static final int PATIENCE = 600;

    private enum Stage {
        TITLE, CHINESE, LOADING, SET_OUT, DIE, DEATH_SCREEN, RESPAWN, DIED, GIVE_UP, ABANDONED, ENGLISH, DIED_EN, ABANDONED_EN, DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static boolean shoot;
    private static SortieSummary died, abandoned;

    private SummaryScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                    language(mc, "zh_cn");
                    to(Stage.CHINESE);
                }
            }
            case CHINESE -> {
                if (mc.getOverlay() == null && mc.screen instanceof TitleScreen) {
                    createWorld(mc);
                    to(Stage.LOADING);
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(TutorialSteps.NONE);
                    mc.options.pauseOnLostFocus = false;
                    mc.getWindow().setWindowed(1600, 900);
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> setOut(server, 3, 12 * 60 + 34, List.of(
                            new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 40),
                            new ItemStack(Items.BREAD, 12), new ItemStack(Items.TORCH, 20), new ItemStack(Items.COBBLESTONE, 64),
                            new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Intel.FIELD_NOTES.get(), 3))));
                    to(Stage.SET_OUT);
                }
            }
            case SET_OUT -> {
                if (ticks >= 60) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> player(server).kill());
                    to(Stage.DIE);
                }
            }
            case DIE -> {
                if (mc.screen instanceof DeathScreen) to(Stage.DEATH_SCREEN);
                else patience("the death screen");
            }
            case DEATH_SCREEN -> {
                if (ticks >= SETTLE) shootNow(mc);
            }
            case RESPAWN -> {
                if (mc.screen instanceof SummaryScreen screen) {
                    died = screen.summary();
                    LOG.info("apoc-raid summary scene: the death summary opened {} ticks after the respawn", ticks);
                    to(Stage.DIED);
                } else {
                    patience("the death summary");
                }
            }
            case DIED, ABANDONED, DIED_EN, ABANDONED_EN -> {
                if (ticks >= SETTLE) shootNow(mc);
            }
            case GIVE_UP -> {
                if (mc.screen instanceof SummaryScreen screen && screen.summary().outcome() == SortieSummary.Outcome.ABANDONED) {
                    abandoned = screen.summary();
                    to(Stage.ABANDONED);
                } else {
                    patience("the summary of the sortie given up");
                }
            }
            case ENGLISH -> {
                if (mc.getOverlay() == null) {
                    mc.setScreen(new SummaryScreen(died));
                    to(Stage.DIED_EN);
                }
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String name = switch (stage) {
            case DEATH_SCREEN -> "death-screen";
            case DIED -> "died";
            case ABANDONED -> "abandoned";
            case DIED_EN -> "died-en";
            case ABANDONED_EN -> "abandoned-en";
            default -> throw new IllegalStateException("no shot at " + stage);
        };
        String file = "apoc-raid-summary-" + name + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid summary scene {}: {}", file, m.getString()));
        shoot = false;
        MinecraftServer server = mc.getSingleplayerServer();
        switch (stage) {
            case DEATH_SCREEN -> {
                // As the death screen's button does.
                mc.player.respawn();
                to(Stage.RESPAWN);
            }
            case DIED -> {
                mc.setScreen(null);
                server.execute(() -> {
                    setOut(server, 2, 5 * 60 + 7, List.of(new ItemStack(Intel.FIELD_NOTES.get(), 4), new ItemStack(Items.BREAD, 5)));
                    Sorties.abandon(player(server));
                });
                to(Stage.GIVE_UP);
            }
            case ABANDONED -> {
                mc.setScreen(null);
                language(mc, "en_us");
                to(Stage.ENGLISH);
            }
            case DIED_EN -> {
                mc.setScreen(new SummaryScreen(abandoned));
                to(Stage.ABANDONED_EN);
            }
            case ABANDONED_EN -> finish(mc, "done: 5 pictures in " + mc.gameDirectory.toPath().resolve("screenshots"));
            default -> {}
        }
    }

    /** The advancement toasts out of the way, then a picture on the next frame. */
    private static void shootNow(Minecraft mc) {
        mc.getToasts().clear();
        shoot = true;
    }

    private static void to(Stage next) {
        stage = next;
        ticks = 0;
        LOG.info("apoc-raid summary scene: {}", next);
    }

    private static void patience(String what) {
        if (ticks > PATIENCE) finish(Minecraft.getInstance(), "gave up waiting for " + what + " at " + stage);
    }

    private static void finish(Minecraft mc, String how) {
        stage = Stage.DONE;
        LOG.info("apoc-raid summary scenes {}", how);
        mc.stop();
    }

    private static void language(Minecraft mc, String code) {
        mc.getLanguageManager().setSelected(code);
        mc.reloadResourcePacks();
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /**
     * On the server: the sortie layer on over the whole overworld, the player on a sortie at the origin with {@code kit}
     * (the field notes stamped with it), {@code kills} zombies killed, and the clock moved on {@code seconds}.
     */
    private static void setOut(MinecraftServer server, int kills, int seconds, List<ItemStack> kit) {
        RaidConfig.SORTIE_ENABLED.set(true);
        RaidConfig.RISK_DIMENSIONS.set(List.of(Level.OVERWORLD.location().toString()));
        RaidConfig.RISK_MIN_DISTANCE.set(0.0);
        RaidConfig.SORTIE_START.set(RaidConfig.SortieStart.ZONE);
        ServerLevel level = server.overworld();
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        Camps.setTestAnchorage(GlobalPos.of(Level.OVERWORLD, new BlockPos(-180, GROUND, 240)));
        ServerPlayer player = player(server);
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, 0.5, GROUND, 0.5, 180, 20);
        Sorties.start(player, player.blockPosition());
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        for (ItemStack stack : kit) inventory.add(stack.copy());
        inventory.setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
        Intel.stampInventory(player);
        for (int i = 0; i < kills; i++) {
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.moveTo(3.5 + i, GROUND, 3.5);
            level.addFreshEntity(zombie);
            zombie.hurt(player.damageSources().playerAttack(player), 1000);
        }
        server.getWorldData().overworldData().setGameTime(level.getGameTime() + seconds * 20L);
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-raid-summary-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.SURVIVAL, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
