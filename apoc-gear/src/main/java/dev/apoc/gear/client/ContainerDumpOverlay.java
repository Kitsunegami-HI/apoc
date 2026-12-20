package dev.apoc.gear.client;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.loadout.CarrierDump;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiHost;
import dev.apoc.ui.client.UiSkin;
import dev.apoc.ui.client.UiSprites;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Docks a compact two-slot apoc-ui side panel to the left of any open external storage container screen (personal
 * warehouse, chests, barrels, delivery machines, ground backpacks) displaying the player's currently worn chest rig and
 * backpack for one-click unload & dump into the container.
 */
@EventBusSubscriber(modid = ApocGear.MODID, value = Dist.CLIENT)
public final class ContainerDumpOverlay {
    private static final int PAD = 3, SLOT = 18, GAP = 2;
    private static final int DOCK_W = PAD * 2 + SLOT;
    private static final int DOCK_H = PAD * 2 + SLOT * 2 + GAP;
    private static final int COLOUR_FULL = 0xFFD9534F;

    private ContainerDumpOverlay() {}

    /** Not on the creative inventory: its item picker's slots take anything, but the server has the inventory menu open. */
    @SubscribeEvent
    static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || screen instanceof CreativeModeInventoryScreen) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null || !mc.getConnection().hasChannel(LoadoutPackets.DumpCarrier.TYPE)) return;
        if (!CarrierDump.isExternalStorageMenu(screen.getMenu(), mc.player)) return;
        event.addListener(new DumpDockWidget(screen));
    }

    @SubscribeEvent
    static void onScreenRender(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        if (!screen.getMenu().getCarried().isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        for (var child : screen.children()) {
            if (child instanceof DumpDockWidget dock) {
                dock.renderHoverTooltip(event.getGuiGraphics(), event.getMouseX(), event.getMouseY(), mc);
                return;
            }
        }
    }

    private static final class DumpDockWidget extends AbstractWidget {
        private final AbstractContainerScreen<?> screen;

        DumpDockWidget(AbstractContainerScreen<?> screen) {
            super(0, 0, DOCK_W, DOCK_H, Component.empty());
            this.screen = screen;
            reposition();
        }

        private void reposition() {
            int outerLeft = screen.getGuiLeft() - (screen instanceof UiHost ? UiSkin.get().padding() : 0);
            setX(Math.max(2, outerLeft - DOCK_W - 2));
            setY(screen.getGuiTop() + 4);
        }

        private @Nullable Carrier.Kind kindAt(double mouseX, double mouseY) {
            int sx = getX() + PAD;
            int rigY = getY() + PAD;
            int packY = rigY + SLOT + GAP;
            if (mouseX >= sx && mouseX < sx + SLOT) {
                if (mouseY >= rigY && mouseY < rigY + SLOT) return Carrier.Kind.RIG;
                if (mouseY >= packY && mouseY < packY + SLOT) return Carrier.Kind.BACKPACK;
            }
            return null;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            reposition();
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null) return;
            List<Slot> targets = CarrierDump.storageSlots(screen.getMenu(), player);
            if (targets.isEmpty()) return;
            boolean allowed = PlayerActionEvent.allowed(player, CarrierDump.ACTION);

            UiDraw.panel(g, new Rect(getX(), getY(), width, height));
            Carrier.Kind hovered = kindAt(mouseX, mouseY);
            renderCell(g, mc, player, targets, allowed, Carrier.Kind.RIG, getX() + PAD, getY() + PAD, hovered == Carrier.Kind.RIG);
            renderCell(g, mc, player, targets, allowed, Carrier.Kind.BACKPACK, getX() + PAD, getY() + PAD + SLOT + GAP, hovered == Carrier.Kind.BACKPACK);
        }

        private void renderCell(GuiGraphics g, Minecraft mc, Player player, List<Slot> targets, boolean allowed,
                                Carrier.Kind kind, int sx, int sy, boolean hovered) {
            GearSlot gearSlot = GearSlot.of(kind);
            ItemStack worn = Gear.of(player).get(gearSlot);
            boolean canDump = !worn.isEmpty() && allowed && CarrierDump.canDump(targets, worn);
            UiDraw.sprite(g, hovered && canDump ? UiSprites.SLOT_HOVER : UiSprites.SLOT, sx, sy, SLOT, SLOT);
            if (worn.isEmpty()) {
                TextureAtlasSprite sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(gearSlot.emptyIcon());
                g.blit(sx + 1, sy + 1, 0, 16, 16, sprite);
            } else {
                g.renderItem(worn, sx + 1, sy + 1);
                // Subtle corner indicator: gold/header when ready to dump, red when container lacks space.
                int dotColour = canDump ? UiSkin.get().colour(UiSkin.HEADER) : COLOUR_FULL;
                g.pose().pushPose();
                g.pose().translate(0.0F, 0.0F, 200.0F);
                g.fill(sx + SLOT - 4, sy + SLOT - 4, sx + SLOT - 1, sy + SLOT - 1, dotColour);
                g.pose().popPose();
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0 || !active || !visible) return false;
            Carrier.Kind kind = kindAt(mouseX, mouseY);
            if (kind == null) return false;
            Minecraft mc = Minecraft.getInstance();
            Player player = mc.player;
            if (player == null) return false;
            ItemStack worn = Gear.of(player).get(GearSlot.of(kind));
            if (worn.isEmpty()) return true;
            List<Slot> targets = CarrierDump.storageSlots(screen.getMenu(), player);
            if (PlayerActionEvent.allowed(player, CarrierDump.ACTION) && CarrierDump.canDump(targets, worn)) {
                playDownSound(mc.getSoundManager());
                PacketDistributor.sendToServer(new LoadoutPackets.DumpCarrier(kind));
            }
            return true;
        }

        void renderHoverTooltip(GuiGraphics g, int mouseX, int mouseY, Minecraft mc) {
            Carrier.Kind kind = kindAt(mouseX, mouseY);
            if (kind == null || mc.player == null) return;
            List<Slot> targets = CarrierDump.storageSlots(screen.getMenu(), mc.player);
            if (targets.isEmpty()) return;
            ItemStack worn = Gear.of(mc.player).get(GearSlot.of(kind));
            List<Component> lines = new ArrayList<>();
            if (worn.isEmpty()) {
                String key = kind == Carrier.Kind.RIG ? "apoc_gear.dump.rig" : "apoc_gear.dump.backpack";
                lines.add(Component.translatable(key).withStyle(ChatFormatting.WHITE));
                lines.add(Component.translatable("apoc_gear.dump.empty_slot").withStyle(ChatFormatting.DARK_GRAY));
            } else {
                lines.add(worn.getHoverName());
                int held = 0;
                for (ItemStack ignored : CarrierInventory.contents(worn).nonEmptyItems()) held++;
                if (held > 0) {
                    lines.add(Component.translatable("apoc_gear.carrier.holds", held).withStyle(ChatFormatting.GRAY));
                }
                PlayerActionEvent check = PlayerActionEvent.check(mc.player, CarrierDump.ACTION);
                if (check.isCanceled()) {
                    lines.add((check.reason() != null ? check.reason() : Component.translatable("apoc_gear.dump.full"))
                            .copy().withStyle(ChatFormatting.RED));
                } else if (CarrierDump.canDump(targets, worn)) {
                    lines.add(Component.translatable("apoc_gear.dump.ready").withStyle(ChatFormatting.GREEN));
                } else {
                    lines.add(Component.translatable("apoc_gear.dump.full").withStyle(ChatFormatting.RED));
                }
            }
            g.renderTooltip(mc.font, lines, Optional.empty(), mouseX, mouseY);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
}
