package dev.apoc.ui.client.gametest;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import dev.apoc.ui.ApocUi;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.UiDrag;
import dev.apoc.ui.client.UiSkin;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the {@link UiGallery} in English and Chinese, at several window sizes
 * and every GUI scale each allows, so layout, cut text and the skin can be checked by eye. Runs when the client starts
 * with {@code -Dapoc.ui.scenes} set ({@code ./gradlew :apoc-ui:runClient -PuiScenes}), from the title screen (no world
 * needed), saves {@code screenshots/apoc-ui-<scene>-<language>-<width>x<height>-s<scale>.png} in the run directory and
 * quits. The sizes are the window's real framebuffer, which the system may make smaller than asked.
 */
@EventBusSubscriber(modid = ApocUi.MODID, value = Dist.CLIENT)
public final class UiScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.ui.scenes") != null;
    private static final String[] LANGUAGES = {"en_us", "zh_cn"};
    /** Window sizes: the smallest default, 4:3 (320 × 240 at scale 3, the narrowest GUI), 720p and 1080p. */
    private static final int[][] SIZES = {{854, 480}, {960, 720}, {1280, 720}, {1920, 1080}};
    /** Ticks for a window resize to land. */
    private static final int RESIZE_TICKS = 40;
    /** Ticks from opening a scene to the picture; the script runs at {@link #SCRIPT_TICK}, a change at {@link #CHANGE_TICK}. */
    private static final int SHOOT_TICK = 12, SCRIPT_TICK = 3, CHANGE_TICK = 9;

    /**
     * A picture: the gallery screen, what to set up once it is open (run at {@link #SCRIPT_TICK}), where the cursor
     * rests (GUI pixels, from the open screen), and what to change just before the picture (to catch a transition).
     */
    record Scene(String name, UiGallery.Mode mode, Consumer<UiGallery> script, Function<UiGallery, double[]> cursor, Consumer<UiGallery> change) {}

    record Shot(Scene scene, String language, int width, int height, int scale) {}

    private enum Stage { TITLE, RESIZING, OPEN, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static int index = -1, ticks;
    @Nullable
    private static UiGallery gallery;

    private static final Scene SHOP = new Scene("shop", UiGallery.Mode.SHOP, g -> {}, g -> listRow(g, 2), g -> g.pay(120));
    private static final Scene DRAG = new Scene("drag", UiGallery.Mode.DRAG, g -> {
        g.addToBin(13);
        drag(g, 1, g.partRect("head"));
    }, g -> centre(g.partRect("head")), g -> {});
    /** At one size only: a disabled button's reason, an accepted drop, a carried item, the tab row cut short. */
    private static final List<Scene> EXTRAS = List.of(
            new Scene("shop_short", UiGallery.Mode.SHOP, g -> selectRow(g, 3), g -> centre(rect(g.buyButton())), g -> {}),
            new Scene("drag_ok", UiGallery.Mode.DRAG, g -> drag(g, 1, g.partRect("left_arm")), g -> centre(g.partRect("left_arm")), g -> {}),
            new Scene("drag_bin", UiGallery.Mode.DRAG, g -> {
                g.addToBin(13);
                g.addToBin(10);
                drag(g, 11, rect(g.binGrid()));
            }, g -> centre(rect(g.binGrid())), g -> {}),
            new Scene("carry", UiGallery.Mode.DRAG, g -> {
                Rect from = g.inventoryGrid().cellRect(28);
                g.ui().press(new UiDrag(g.inventoryGrid().stackAt(28).copy(), 1, g.inventoryGrid()), from.centreX(), from.centreY(), null);
                g.ui().mouseReleased(from.centreX(), from.centreY(), 0);
            }, g -> {
                Rect r = g.partRect("chest");
                return new double[] {r.right() + 40, r.bottom() + 6};
            }, g -> {}),
            new Scene("skins", UiGallery.Mode.SKINS, g -> {}, g -> secondRow(g.plainList(), UiSkin.byDefault()), g -> {}),
            // The click and the hover land in the second panel's own row height.
            new Scene("skins_loud", UiGallery.Mode.SKINS, g -> {
                double[] at = secondRow(g.list(), UiSkin.of(UiGallery.LOUD));
                g.mouseClicked(at[0], at[1], 0);
            }, g -> secondRow(g.list(), UiSkin.of(UiGallery.LOUD)), g -> {}),
            // Its hint is muted: unreadable on the tooltip but for the skin's "tooltip" section.
            new Scene("skins_tooltip", UiGallery.Mode.SKINS, g -> {}, g -> centre(rect(g.amount())), g -> {}),
            new Scene("item_tooltip", UiGallery.Mode.DRAG, g -> {}, g -> centre(g.inventoryGrid().cellRect(9)), g -> {}));

    static {
        for (String language : LANGUAGES) {
            for (int[] size : SIZES) {
                for (int scale = 1; scale <= 4; scale++) {
                    SHOTS.add(new Shot(SHOP, language, size[0], size[1], scale));
                    SHOTS.add(new Shot(DRAG, language, size[0], size[1], scale));
                }
            }
            for (Scene extra : EXTRAS) SHOTS.add(new Shot(extra, language, 1280, 720, 3));
        }
    }

    private UiScenes() {}

    private static double[] centre(Rect r) {
        return new double[] {r.centreX(), r.centreY()};
    }

    private static Rect rect(net.minecraft.client.gui.components.AbstractWidget w) {
        return new Rect(w.getX(), w.getY(), w.getWidth(), w.getHeight());
    }

    private static double[] listRow(UiGallery g, int row) {
        ScrollList<?> list = g.list();
        UiSkin skin = UiSkin.get();
        return new double[] {list.getX() + list.getWidth() / 3.0, list.getY() + skin.metric(UiSkin.HEADER_HEIGHT) + skin.rowHeight() * (row + 0.5)};
    }

    private static double[] secondRow(ScrollList<?> list, UiSkin skin) {
        return new double[] {list.getX() + list.getWidth() / 3.0, list.getY() + skin.metric(UiSkin.HEADER_HEIGHT) + skin.rowHeight() * 1.9};
    }

    private static void selectRow(UiGallery g, int row) {
        double[] at = listRow(g, row);
        g.list().mouseClicked(at[0], at[1], 0);
    }

    /** Starts dragging the item in inventory slot {@code slot} towards {@code to}, as a press and a move would. */
    private static void drag(UiGallery g, int slot, Rect to) {
        ItemGrid inv = g.inventoryGrid();
        int cell = slot < 9 ? slot + 27 : slot - 9;
        Rect from = inv.cellRect(cell);
        g.ui().press(new UiDrag(inv.stackAt(cell).copy(), slot, inv), from.centreX(), from.centreY(), null);
        g.ui().mouseDragged(to.centreX(), to.centreY(), 0);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    next(mc);
                }
            }
            case RESIZING -> {
                Shot shot = SHOTS.get(index);
                Window window = mc.getWindow();
                boolean landed = window.getWidth() == shot.width() && window.getHeight() == shot.height();
                if (landed || ++ticks >= RESIZE_TICKS) open(mc, shot);
            }
            case OPEN -> {
                ticks++;
                Scene scene = SHOTS.get(index).scene();
                if (ticks == SCRIPT_TICK && gallery != null) {
                    scene.script().accept(gallery);
                    cursor(mc, scene.cursor().apply(gallery));
                }
                if (ticks == CHANGE_TICK && gallery != null) scene.change().accept(gallery);
                if (ticks >= SHOOT_TICK) stage = Stage.SHOOT;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        Shot shot = SHOTS.get(index);
        Window window = mc.getWindow();
        String name = String.format("apoc-ui-%s-%s-%dx%d-s%d.png", shot.scene().name(), shot.language(), window.getWidth(), window.getHeight(),
                (int) window.getGuiScale());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> {});
        LOG.info("apoc-ui scene {} (GUI {} x {})", name, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        next(mc);
    }

    private static void next(Minecraft mc) {
        gallery = null;
        index++;
        ticks = 0;
        if (index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-ui scenes done in {}", mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        if (!mc.getLanguageManager().getSelected().equals(shot.language())) {
            mc.options.languageCode = shot.language();
            mc.getLanguageManager().setSelected(shot.language());
            mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        }
        mc.setScreen(new TitleScreen());
        Window window = mc.getWindow();
        if (window.getWidth() != shot.width() || window.getHeight() != shot.height()) {
            GLFW.glfwSetWindowSize(window.getWindow(), shot.width(), shot.height());
        }
        stage = Stage.RESIZING;
    }

    private static void open(Minecraft mc, Shot shot) {
        Window window = mc.getWindow();
        int max = window.calculateScale(0, mc.isEnforceUnicode());
        if (shot.scale() > max) {
            // This window does not allow that scale; vanilla would use a smaller one, which another shot covers.
            next(mc);
            return;
        }
        mc.options.guiScale().set(shot.scale());
        mc.resizeDisplay();
        gallery = new UiGallery(shot.scene().mode());
        mc.setScreen(gallery);
        ticks = 0;
        stage = Stage.OPEN;
    }

    /** Rests the cursor at x,y in GUI pixels. */
    private static void cursor(Minecraft mc, double[] at) {
        Window window = mc.getWindow();
        double scale = window.getGuiScale();
        double x = at[0] * scale, y = at[1] * scale;
        GLFW.glfwSetCursorPos(window.getWindow(), x, y);
        // The cursor callback does not always follow a programmatic move; set what the screen reads directly.
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, x, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, y, "ypos");
    }
}
