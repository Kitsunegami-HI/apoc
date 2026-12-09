package dev.apoc.trade.client.gametest;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.wallet.Accounts;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.inventory.Slot;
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
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the trade point screens, so a change to the icons or layout can be
 * checked by eye. Runs when the client starts with {@code -Dapoc.trade.scenes} set
 * ({@code ./gradlew :apoc-trade:runClient -PtradeScenes}): it creates a superflat world, and for each scene places a
 * trade point on the integrated server, opens it for the player as a player using the block would, rests the cursor on
 * one slot (so its tooltip shows), saves {@code screenshots/apoc-trade-<scene>.png} in the run directory, and quits.
 * The recycler and the rations shelf are the GameTests' data ({@code gametest/scrap}, {@code gametest/rations}).
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class TradeScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.trade.scenes") != null;
    private static final int WARM_UP_TICKS = 60;
    /** Ticks for the screen to open on the client and settle before the picture. */
    private static final int SCENE_TICKS = 15;
    /** The block the points are placed on, in front of the player; the superflat ground is at y = -61. */
    private static final BlockPos BLOCK = new BlockPos(0, -60, 2);
    private static final ResourceLocation SCRAP = ApocTrade.id("gametest/scrap");
    private static final ResourceLocation RATIONS = ApocTrade.id("gametest/rations");
    private static final ResourceLocation MANY = ApocTrade.id("gametest/scenes_many");

    /**
     * @param name  the picture's name
     * @param kind  what the point opens
     * @param id    its shelf or recycler profile
     * @param hover the menu slot the cursor rests on, or -1
     * @param fill  what else to do on the server once the screen is open (put scrap in, turn a page)
     */
    record Scene(String name, TradePoints.Kind kind, ResourceLocation id, int hover, Consumer<ServerPlayer> fill) {}

    private enum Stage { TITLE, LOADING, WARMING, RUNNING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        SCENES.add(new Scene("recycler", TradePoints.Kind.RECYCLER, SCRAP, RecyclerMenu.SELL, player -> {
            RecyclerMenu menu = (RecyclerMenu) player.containerMenu;
            menu.input().setItem(0, new ItemStack(Items.IRON_INGOT, 3));
            menu.input().setItem(1, new ItemStack(Items.IRON_SWORD));
            menu.input().setItem(2, new ItemStack(Items.DIRT, 12));
            menu.input().setItem(9, new ItemStack(Items.COBBLESTONE, 30));
        }));
        SCENES.add(new Scene("recycler_empty", TradePoints.Kind.RECYCLER, SCRAP, RecyclerMenu.INFO, player -> {}));
        SCENES.add(new Scene("recycler_nothing", TradePoints.Kind.RECYCLER, SCRAP, RecyclerMenu.SELL, player ->
                ((RecyclerMenu) player.containerMenu).input().setItem(0, new ItemStack(Items.DIRT, 16))));
        SCENES.add(new Scene("shelf", TradePoints.Kind.SHELF, RATIONS, 0, player -> {}));
        SCENES.add(new Scene("shelf_restock", TradePoints.Kind.SHELF, RATIONS, 13, player -> {}));
        SCENES.add(new Scene("shelf_pages", TradePoints.Kind.SHELF, MANY, 50, player -> {}));
        SCENES.add(new Scene("shelf_pages_2", TradePoints.Kind.SHELF, MANY, 48, player ->
                player.containerMenu.clicked(50, 0, net.minecraft.world.inventory.ClickType.PICKUP, player)));
        SCENES.add(new Scene("shelf_missing", TradePoints.Kind.SHELF, ApocTrade.id("gametest/no_such_shelf"), 0, player -> {}));
    }

    private TradeScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.options.hideGui = true;
                    // The window is usually not in front while the scenes run; a paused server would freeze them.
                    mc.options.pauseOnLostFocus = false;
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) next(mc);
            }
            case RUNNING -> {
                ticks++;
                if (ticks == SCENE_TICKS - 3) hover(mc, SCENES.get(index).hover());
                if (ticks >= SCENE_TICKS) stage = Stage.SHOOT;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-trade-" + SCENES.get(index).name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-trade scene {}: {}", name, m.getString()));
        next(mc);
    }

    /** Rests the cursor on the middle of a slot of the open container screen. */
    private static void hover(Minecraft mc, int slotIndex) {
        if (slotIndex < 0 || !(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        Slot slot = screen.getMenu().getSlot(slotIndex);
        Window window = mc.getWindow();
        double scale = (double) window.getScreenWidth() / window.getGuiScaledWidth();
        double x = (screen.getGuiLeft() + slot.x + 8) * scale;
        double y = (screen.getGuiTop() + slot.y + 8) * scale;
        GLFW.glfwSetCursorPos(window.getWindow(), x, y);
        // The cursor callback does not always follow a programmatic move; set what the screen reads directly.
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, x, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, y, "ypos");
    }

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        MinecraftServer server = mc.getSingleplayerServer();
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-trade scenes done: {} pictures in {}", SCENES.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-trade scene {}", scene.name());
        server.execute(() -> {
            ServerLevel level = server.overworld();
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            player.closeContainer();
            // What the last recycler gave back would clutter the inventory rows of the next picture.
            player.getInventory().clearContent();
            level.setDayTime(6000);
            level.setBlockAndUpdate(BLOCK, Blocks.CHISELED_TUFF_BRICKS.defaultBlockState());
            GlobalPos at = GlobalPos.of(level.dimension(), BLOCK);
            TradePoints.Point point = new TradePoints.Point(scene.kind(), scene.id());
            TradePoints.get(server).set(at, point);
            player.teleportTo(level, BLOCK.getX() + 0.5, BLOCK.getY(), BLOCK.getZ() - 1.5, 0, 30);
            Accounts accounts = Accounts.get(server);
            accounts.adjust(player.getUUID(), 1234 - accounts.total(player.getUUID()));
            if (scene.kind() == TradePoints.Kind.RECYCLER) RecyclerMenu.open(player, at, point);
            else ShelfMenu.open(player, at, point);
            scene.fill().accept(player);
        });
        stage = Stage.RUNNING;
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-trade-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        // A shelf of 50 offers, for the page buttons; the scene world's own, gone with the client.
        List<Shelf.Offer> many = new ArrayList<>();
        ItemStack[] goods = {new ItemStack(Items.BREAD, 3), new ItemStack(Items.TORCH, 16), new ItemStack(Items.COOKED_BEEF, 2),
                new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.ARROW, 16)};
        for (int i = 0; i < 50; i++) {
            many.add(new Shelf.Offer(Optional.of("good" + i), Optional.empty(), List.of(new dev.apoc.lib.data.Costs.Money(10 + i)),
                    new Rewards.Give(goods[i % goods.length].copy()), Optional.of(3), Optional.empty()));
        }
        Shelf.LOADER.replace(MANY, new Shelf(Optional.of(net.minecraft.network.chat.Component.literal("Market")), 60, many));
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
