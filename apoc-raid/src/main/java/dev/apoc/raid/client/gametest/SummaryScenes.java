package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.client.SummaryScreen;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Settlement;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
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
import net.minecraft.world.item.Item;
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
 * Development only (not in the jar): photographs the sortie summaries, for the PRs (#129, #139's follow-ups). Runs when
 * the client starts with {@code -Dapoc.raid.scenes=summary} ({@code ./gradlew :apoc-raid:runClient -PraidScenes=summary}).
 * In a superflat world, in Chinese, at GUI scale 3 in a 1440x810 window (480x270 GUI pixels, what a 1920x1080 window
 * has at the automatic scale) and a 1280x720 one (426x240, the shortest Minecraft allows): the player sets out on a
 * sortie with a full inventory and field notes, kills a few zombies, stays out a while (the clock is moved on) and dies
 * twelve blocks up in the air; it shoots the death screen (nothing over it), presses respawn as the button does, and
 * shoots the death summary as the client opens it by itself (the corpse has fallen by then), at both sizes and with its
 * list scrolled. Then the same summary as if the corpse's time were up, and as if it had not been found where it was last
 * seen; a sortie given up, an extraction, and an extraction whose list was cut short (the three made-up ones from the
 * real ones); the three real ones again in English. The ark's anchorage is put 300 blocks south-west of the death, as
 * apoc-ark would have one. Pictures go to {@code screenshots/apoc-raid-summary-<shot>.png} in the run directory; then the
 * client quits.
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
    private static final int[] BIG = {1440, 810};
    private static final int[] SMALL = {1280, 720};

    private enum Stage {
        TITLE, CHINESE, LOADING, SET_OUT, DIE, DEATH_SCREEN, RESPAWN, DIED, DIED_SMALL, SCROLLED, GONE, MOVED, GIVE_UP, ABANDONED,
        EXTRACT, EXTRACTED, HOVER, MORE, ENGLISH, DIED_EN, ABANDONED_EN, EXTRACTED_EN, DONE
    }

    private static Stage stage = Stage.TITLE;
    private static int ticks;
    private static boolean shoot;
    private static int shots;
    private static SortieSummary died, abandoned, extracted;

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
                    window(mc, BIG);
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> setOut(server, 3, 12 * 60 + 34, fullKit()));
                    to(Stage.SET_OUT);
                }
            }
            case SET_OUT -> {
                if (ticks >= 60) {
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        // Up in the air, to die there: the corpse falls to the ground before the summary is put together.
                        ServerPlayer player = player(server);
                        player.teleportTo(player.serverLevel(), 0.5, GROUND + 12, 0.5, 180, 20);
                        LOG.info("apoc-raid summary scene: dying at y {}", player.getY());
                        player.kill();
                    });
                    to(Stage.DIE);
                }
            }
            case DIE -> {
                if (mc.screen instanceof DeathScreen) to(Stage.DEATH_SCREEN);
                else patience("the death screen");
            }
            case RESPAWN -> {
                if (mc.screen instanceof SummaryScreen screen) {
                    died = screen.summary();
                    LOG.info("apoc-raid summary scene: the death summary opened {} ticks after the respawn; corpse {}", ticks, died.corpse());
                    to(Stage.DIED);
                } else {
                    patience("the death summary");
                }
            }
            case GIVE_UP -> waitFor(mc, SortieSummary.Outcome.ABANDONED, Stage.ABANDONED);
            case EXTRACT -> waitFor(mc, SortieSummary.Outcome.EXTRACTED, Stage.EXTRACTED);
            case ENGLISH -> {
                if (mc.getOverlay() == null) {
                    window(mc, SMALL);
                    mc.setScreen(new SummaryScreen(died));
                    to(Stage.DIED_EN);
                }
            }
            case DONE -> {}
            default -> {
                if (ticks < SETTLE) return;
                // The mouse out of the way, so no slot shows its tooltip, except in the shot of one that does.
                if (stage != Stage.HOVER) mouseTo(mc, 0, 0);
                shootNow(mc);
            }
        }
    }

    /** Waits for the summary {@code outcome} to open by itself, then goes on to {@code next}. */
    private static void waitFor(Minecraft mc, SortieSummary.Outcome outcome, Stage next) {
        if (mc.screen instanceof SummaryScreen screen && screen.summary().outcome() == outcome) {
            if (outcome == SortieSummary.Outcome.ABANDONED) abandoned = screen.summary();
            else extracted = screen.summary();
            to(next);
        } else {
            patience("the summary " + outcome);
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String name = stage.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        String file = "apoc-raid-summary-" + name + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid summary scene {}: {}", file, m.getString()));
        LOG.info("apoc-raid summary scene {} at {}x{} GUI pixels", file, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        shots++;
        shoot = false;
        MinecraftServer server = mc.getSingleplayerServer();
        switch (stage) {
            case DEATH_SCREEN -> {
                // As the death screen's button does.
                mc.player.respawn();
                to(Stage.RESPAWN);
            }
            case DIED -> {
                // The client said it showed the summary: the server has let go of what it kept to send it again.
                server.execute(() -> LOG.info("apoc-raid summary scene: after the death summary showed, the server still keeps it: {}",
                        player(server).hasData(Sorties.FALLEN)));
                window(mc, SMALL);
                to(Stage.DIED_SMALL);
            }
            case DIED_SMALL -> {
                scrollLists(mc, 2);
                to(Stage.SCROLLED);
            }
            case SCROLLED -> {
                mc.setScreen(new SummaryScreen(gone(died)));
                to(Stage.GONE);
            }
            case GONE -> {
                mc.setScreen(new SummaryScreen(moved(died)));
                to(Stage.MOVED);
            }
            case MOVED -> {
                mc.setScreen(null);
                window(mc, BIG);
                server.execute(() -> {
                    setOut(server, 2, 5 * 60 + 7, List.of(new ItemStack(Intel.FIELD_NOTES.get(), 4), new ItemStack(Items.BREAD, 5)));
                    Sorties.abandon(player(server));
                });
                to(Stage.GIVE_UP);
            }
            case ABANDONED -> {
                mc.setScreen(null);
                server.execute(() -> {
                    setOut(server, 5, 21 * 60 + 48, List.of(new ItemStack(Intel.FIELD_NOTES.get(), 3), new ItemStack(Items.IRON_SWORD),
                            new ItemStack(Items.IRON_INGOT, 12), new ItemStack(Items.DIRT, 64), new ItemStack(Items.BREAD, 4)));
                    Sorties.extract(player(server), Sorties.BY_COMMAND);
                });
                to(Stage.EXTRACT);
            }
            case EXTRACTED -> {
                hoverLastList(mc);
                to(Stage.HOVER);
            }
            case HOVER -> {
                mc.setScreen(new SummaryScreen(more(extracted)));
                to(Stage.MORE);
            }
            case MORE -> {
                mc.setScreen(null);
                language(mc, "en_us");
                to(Stage.ENGLISH);
            }
            case DIED_EN -> {
                window(mc, BIG);
                mc.setScreen(new SummaryScreen(abandoned));
                to(Stage.ABANDONED_EN);
            }
            case ABANDONED_EN -> {
                mc.setScreen(new SummaryScreen(extracted));
                to(Stage.EXTRACTED_EN);
            }
            case EXTRACTED_EN -> finish(mc, "done: " + shots + " pictures in " + mc.gameDirectory.toPath().resolve("screenshots"));
            default -> {}
        }
    }

    /** The window at {@code size} and GUI scale 3. */
    private static void window(Minecraft mc, int[] size) {
        mc.getWindow().setWindowed(size[0], size[1]);
        mc.options.guiScale().set(3);
        mc.resizeDisplay();
    }

    /** Scrolls each item list on the screen down {@code rows} rows, as the mouse wheel over it does. */
    private static void scrollLists(Minecraft mc, int rows) {
        if (!(mc.screen instanceof SummaryScreen screen)) return;
        for (GuiEventListener child : List.copyOf(screen.children())) {
            if (!(child instanceof AbstractWidget widget) || child instanceof AbstractButton) continue;
            double x = widget.getX() + widget.getWidth() / 2.0, y = widget.getY() + widget.getHeight() / 2.0;
            for (int i = 0; i < rows; i++) screen.mouseScrolled(x, y, 0, -1);
        }
    }

    /** The mouse over the third slot of the last item list on the screen, for its tooltip. */
    private static void hoverLastList(Minecraft mc) {
        if (!(mc.screen instanceof SummaryScreen screen)) return;
        AbstractWidget last = null;
        for (GuiEventListener child : screen.children()) {
            if (child instanceof AbstractWidget widget && !(child instanceof AbstractButton)) last = widget;
        }
        if (last != null) mouseTo(mc, last.getX() + 2 * 18 + 9, last.getY() + 9);
    }

    /** Puts the mouse at {@code x, y} in GUI pixels, as if it had moved there (the window's cursor stays where it is). */
    private static void mouseTo(Minecraft mc, double x, double y) {
        double scale = mc.getWindow().getGuiScale();
        try {
            Field xpos = MouseHandler.class.getDeclaredField("xpos");
            Field ypos = MouseHandler.class.getDeclaredField("ypos");
            xpos.setAccessible(true);
            ypos.setAccessible(true);
            xpos.setDouble(mc.mouseHandler, x * scale);
            ypos.setDouble(mc.mouseHandler, y * scale);
        } catch (ReflectiveOperationException e) {
            LOG.warn("apoc-raid summary scene: cannot move the mouse", e);
        }
    }

    /** {@code summary} as if the corpse's time had been up by the time it was put together. */
    private static SortieSummary gone(SortieSummary summary) {
        return new SortieSummary(summary.outcome(), summary.sortie(), summary.method(), summary.durationTicks(), summary.kills(), summary.carried(),
                summary.intel(), summary.corpse().map(c -> new SortieSummary.CorpseReport(c.pos(), false, c.region(), c.regionType(), c.bearing(), 0, 0)));
    }

    /** {@code summary} as if the corpse had not been where it was last seen, though that was loaded. */
    private static SortieSummary moved(SortieSummary summary) {
        return new SortieSummary(summary.outcome(), summary.sortie(), summary.method(), summary.durationTicks(), summary.kills(), summary.carried(),
                summary.intel(), summary.corpse().map(c -> new SortieSummary.CorpseReport(c.pos(), true, c.region(), c.regionType(), c.bearing(),
                        c.privateTicks(), c.lifeTicks())));
    }

    /** {@code summary} as if far more had been carried home than a list holds. */
    private static SortieSummary more(SortieSummary summary) {
        List<ItemStack> lots = new ArrayList<>(summary.carried().stacks());
        for (int i = 0; i < 50; i++) lots.add(new ItemStack(i % 2 == 0 ? Items.IRON_SWORD : Items.BOW));
        lots.add(new ItemStack(Items.COBBLESTONE, 64));
        lots.add(new ItemStack(Items.COBBLESTONE, 64));
        return new SortieSummary(summary.outcome(), summary.sortie(), summary.method(), summary.durationTicks(), summary.kills(),
                Settlement.listed(lots), summary.intel(), summary.corpse());
    }

    /** A whole inventory's worth, with armour and a shield: 41 stacks, two of them field notes. */
    private static List<ItemStack> fullKit() {
        List<ItemStack> kit = new ArrayList<>(List.of(
                new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BOW), new ItemStack(Items.ARROW, 40), new ItemStack(Items.BREAD, 12),
                new ItemStack(Items.TORCH, 20), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 64),
                new ItemStack(Intel.FIELD_NOTES.get(), 2), new ItemStack(Items.WATER_BUCKET)));
        Item[] more = {Items.OAK_PLANKS, Items.IRON_INGOT, Items.GOLD_INGOT, Items.REDSTONE, Items.COAL, Items.STRING, Items.BONE,
                Items.ROTTEN_FLESH, Items.GUNPOWDER, Items.SPIDER_EYE, Items.ENDER_PEARL, Items.APPLE, Items.CARROT, Items.POTATO,
                Items.LEATHER, Items.FEATHER, Items.FLINT, Items.CLAY_BALL, Items.GLASS, Items.LADDER, Items.OAK_LOG, Items.DIRT,
                Items.GRAVEL, Items.SAND, Items.SUGAR_CANE, Items.PAPER, Items.BOOK};
        for (int i = 0; i < more.length; i++) kit.add(new ItemStack(more[i], Math.min(more[i].getDefaultMaxStackSize(), 3 + i * 5 % 61)));
        return kit;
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
        inventory.setItem(36, new ItemStack(Items.IRON_BOOTS));
        inventory.setItem(37, new ItemStack(Items.LEATHER_LEGGINGS));
        inventory.setItem(38, new ItemStack(Items.IRON_CHESTPLATE));
        inventory.setItem(39, new ItemStack(Items.IRON_HELMET));
        inventory.setItem(40, new ItemStack(Items.SHIELD));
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
