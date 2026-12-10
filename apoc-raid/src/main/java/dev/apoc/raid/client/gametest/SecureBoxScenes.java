package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.client.SecureBoxButton;
import dev.apoc.raid.client.SecureBoxScreen;
import dev.apoc.raid.secure.SecureBox;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the secure box (#157), for its PR. Runs when the client starts with
 * {@code -Dapoc.raid.scenes=secure_box} ({@code ./gradlew :apoc-raid:runClient -PraidScenes=secure_box}). In a superflat
 * world, in Chinese: the inventory with the box's button, the recipe book shut and open; the box, opened by pressing it;
 * a key moved into it by shift-click, the mouse over it; and the box opened again after a death, the inventory empty.
 * Pictures go to {@code screenshots/apoc-raid-secure-box-<shot>.png} in the run directory; then the client quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SecureBoxScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "secure_box".equals(System.getProperty("apoc.raid.scenes"));
    /** Ticks a screen is left to settle before it is shot, and to wait for anything before giving up on the run. */
    private static final int SETTLE = 30, PATIENCE = 600;

    /** What to do, what to wait for then, and the picture to take once it has settled (null for none). */
    private record Step(Consumer<Minecraft> act, Predicate<Minecraft> ready, @Nullable String shot) {}

    private static final List<Step> STEPS = List.of(
            new Step(mc -> {}, mc -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                }
                return mc.screen instanceof TitleScreen && mc.getOverlay() == null;
            }, null),
            new Step(mc -> SummaryScenes.language(mc, "zh_cn"), mc -> mc.getOverlay() == null, null),
            new Step(SummaryScenes::createWorld, mc -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null, null),
            new Step(mc -> {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                mc.getSingleplayerServer().execute(() -> fill(SummaryScenes.player(mc.getSingleplayerServer())));
            }, mc -> mc.screen == null, null),
            new Step(mc -> mc.setScreen(new InventoryScreen(mc.player)), mc -> widget(mc, SecureBoxButton.class) != null, "inventory"),
            new Step(mc -> press(mc, ImageButton.class), mc -> true, "inventory-recipes"),
            new Step(mc -> press(mc, ImageButton.class), mc -> true, null),
            new Step(mc -> press(mc, SecureBoxButton.class), mc -> mc.screen instanceof SecureBoxScreen, "box"),
            // The first of the hotbar's slots: the key.
            new Step(mc -> shiftClick(mc, SecureBox.MAX_SLOTS + 27), mc -> slot(mc, 1).hasItem(), "key-in"),
            new Step(mc -> {
                mc.player.closeContainer();
                mc.getSingleplayerServer().execute(() -> SummaryScenes.player(mc.getSingleplayerServer()).kill());
            }, mc -> mc.screen instanceof DeathScreen, null),
            new Step(mc -> mc.player.respawn(), mc -> mc.screen == null && mc.player.isAlive(), null),
            new Step(mc -> mc.setScreen(new InventoryScreen(mc.player)), mc -> widget(mc, SecureBoxButton.class) != null, null),
            new Step(mc -> press(mc, SecureBoxButton.class), mc -> mc.screen instanceof SecureBoxScreen, "after-death"));

    private static int step = -1;
    private static int ticks;
    private static boolean shoot;

    private SecureBoxScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= STEPS.size()) return;
        Minecraft mc = Minecraft.getInstance();
        if (step < 0) {
            next(mc);
            return;
        }
        ticks++;
        if (ticks > PATIENCE) {
            LOG.error("apoc-raid secure box scenes gave up at step {}", step);
            step = STEPS.size();
            mc.stop();
        } else if (ticks >= SETTLE && STEPS.get(step).ready().test(mc)) {
            if (STEPS.get(step).shot() == null) next(mc);
            else if (ticks >= 2 * SETTLE) {
                mc.getToasts().clear();
                mc.gui.getChat().clearMessages(false);
                if (!"key-in".equals(STEPS.get(step).shot())) SummaryScenes.mouseTo(mc, 0, 0);
                shoot = true;
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-secure-box-" + STEPS.get(step).shot() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid secure box scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        if (step < STEPS.size()) STEPS.get(step).act().accept(mc);
        else {
            LOG.info("apoc-raid secure box scenes done");
            mc.stop();
        }
    }

    /** On the server: some kit, and a key and a few stars in the box. */
    private static void fill(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        inventory.clearContent();
        inventory.setItem(0, new ItemStack(Items.TRIPWIRE_HOOK));
        inventory.setItem(1, new ItemStack(Items.IRON_SWORD));
        inventory.setItem(2, new ItemStack(Items.BREAD, 12));
        inventory.setItem(9, new ItemStack(Items.COBBLESTONE, 64));
        inventory.setItem(10, new ItemStack(Items.TORCH, 20));
        SecureBox.of(player).setStackInSlot(0, new ItemStack(Items.NETHER_STAR, 3));
    }

    private static @Nullable AbstractWidget widget(Minecraft mc, Class<? extends AbstractWidget> type) {
        if (mc.screen == null) return null;
        for (GuiEventListener child : mc.screen.children()) if (type.isInstance(child)) return type.cast(child);
        return null;
    }

    private static void press(Minecraft mc, Class<? extends AbstractWidget> type) {
        AbstractWidget widget = widget(mc, type);
        mc.screen.mouseClicked(widget.getX() + 5, widget.getY() + 5, 0);
        mc.screen.mouseReleased(widget.getX() + 5, widget.getY() + 5, 0);
    }

    private static Slot slot(Minecraft mc, int slot) {
        return mc.player.containerMenu.slots.get(slot);
    }

    /** Shift-clicks a slot of the open box, and leaves the mouse over the box's second. */
    private static void shiftClick(Minecraft mc, int slot) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot, 0, ClickType.QUICK_MOVE, mc.player);
        SecureBoxScreen screen = (SecureBoxScreen) mc.screen;
        SummaryScenes.mouseTo(mc, screen.getGuiLeft() + slot(mc, 1).x + 8, screen.getGuiTop() + slot(mc, 1).y + 8);
    }
}
