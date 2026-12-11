package dev.apoc.trade.client;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.net.TradePayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** A lock on the result's slot of a crafting grid whose recipe the player has not unlocked, with the reason on hover. */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class LockedRecipe {
    /** Vanilla's, of a locked map: 10 × 14. */
    private static final ResourceLocation LOCK = ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static int containerId;
    /** Why; empty: nothing is locked. */
    private static List<Component> why = List.of();

    /** The bench that shows recipes of which some are locked, and why each is. */
    private static int benchId;
    private static Map<ResourceLocation, List<Component>> locked = Map.of();

    private LockedRecipe() {}

    public static void receive(TradePayloads.LockedRecipes p) {
        benchId = p.containerId();
        locked = p.why();
    }

    /** Why {@code recipe} cannot be made at the bench {@code menu}; no lines if it can. */
    public static List<Component> why(AbstractContainerMenu menu, ResourceLocation recipe) {
        return menu.containerId == benchId ? locked.getOrDefault(recipe, List.of()) : List.of();
    }

    /** Draws the lock in the middle of a box, and the reason if the cursor is in it. */
    public static void drawLock(GuiGraphics g, int x, int y, int width, int height, List<Component> why, int mouseX, int mouseY) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.blitSprite(LOCK, x + (width - 10) / 2, y + (height - 14) / 2, 10, 14);
        g.pose().popPose();
        if (mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height) tooltip(g, why, mouseX, mouseY);
    }

    private static void tooltip(GuiGraphics g, List<Component> why, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>(why);
        for (int i = 1; i < lines.size(); i++) lines.set(i, lines.get(i).copy().withStyle(ChatFormatting.GRAY));
        g.renderComponentTooltip(Minecraft.getInstance().font, lines, mouseX, mouseY);
    }

    public static void receive(TradePayloads.Locked p) {
        containerId = p.containerId();
        why = p.why();
    }

    @SubscribeEvent
    static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        why = List.of();
        locked = Map.of();
    }

    /** The result's slot of {@code screen}, if its recipe is locked. */
    @Nullable
    private static Slot locked(AbstractContainerScreen<?> screen) {
        if (why.isEmpty() || screen.getMenu().containerId != containerId) return null;
        for (Slot slot : screen.getMenu().slots) if (slot instanceof ResultSlot && !slot.hasItem()) return slot;
        return null;
    }

    @SubscribeEvent
    static void draw(ContainerScreenEvent.Render.Foreground event) {
        Slot slot = locked(event.getContainerScreen());
        if (slot != null) event.getGuiGraphics().blitSprite(LOCK, slot.x + 3, slot.y + 1, 10, 14);
    }

    @SubscribeEvent
    static void explain(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        Slot slot = locked(screen);
        if (slot == null) return;
        int x = event.getMouseX() - screen.getGuiLeft() - slot.x, y = event.getMouseY() - screen.getGuiTop() - slot.y;
        if (x < 0 || y < 0 || x >= 16 || y >= 16) return;
        tooltip(event.getGuiGraphics(), why, event.getMouseX(), event.getMouseY());
    }
}
