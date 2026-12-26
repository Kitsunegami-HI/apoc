package dev.apoc.medical.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apoc.lib.event.InventoryButtonsEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.net.TreatPackets;
import dev.apoc.medical.scan.Scan;
import dev.apoc.ui.client.UiButton;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Opening the medical screen (#135): a key, on the player looked at or oneself; a button in the inventory; a scan; lying
 * down on a surgery bed.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class MedicalKeys {
    public static final KeyMapping OPEN = new KeyMapping("key.apoc_medical.wounds", InputConstants.KEY_J, "key.categories.apoc_medical"); // not H, with which TaCZ has one look a gun over

    /** Whether the player lay on a surgery bed the last tick. */
    private static boolean lying;

    private MedicalKeys() {}

    @SubscribeEvent
    static void register(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN.consumeClick()) if (mc.screen == null && mc.player != null) open(mc, lookedAt(mc, mc.player));
        boolean lies = mc.player != null && Lying.is(mc.player);
        if (lies && !lying && mc.screen == null) open(mc, mc.player);
        lying = lies;
    }

    /**
     * The player, or non-player with a body (a companion), in the crosshairs, if near enough to treat; oneself otherwise,
     * and always while downed.
     */
    private static LivingEntity lookedAt(Minecraft mc, LocalPlayer player) {
        return mc.crosshairPickEntity instanceof LivingEntity other && Bodies.has(other) && !Downed.is(player)
                && near(player, other) ? other : player;
    }

    /** By how far they are, or by how far what is seen of them is: a companion lying there may be drawn a block from where she is. */
    static boolean near(net.minecraft.world.entity.player.Player player, LivingEntity other) {
        double range = MedicalConfig.value(MedicalConfig.TREAT_RANGE);
        return player.distanceTo(other) <= range || other.getBoundingBox().distanceToSqr(player.getEyePosition()) <= range * range;
    }

    private static void open(Minecraft mc, LivingEntity patient) {
        if (mc.getConnection() != null && mc.getConnection().hasChannel(TreatPackets.UseOnPart.TYPE)) mc.setScreen(new MedicalScreen(mc.player, patient, null));
    }

    /** A scan is done (#158): the screen opens on the player scanned, with what was found, unless something else is open. */
    public static void scanned(Scan scan) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.level != null && mc.level.getEntity(scan.patient()) instanceof AbstractClientPlayer patient) {
            mc.setScreen(new MedicalScreen(mc.player, patient, scan));
        }
    }

    @SubscribeEvent
    static void addButton(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inventory) event.addListener(new InventoryButton(inventory));
    }

    /** On apoc-gear's inventory screen, which takes the vanilla one's place, the same button (lib 1.17.0). */
    @SubscribeEvent
    static void addToGear(InventoryButtonsEvent event) {
        event.add(new ItemStack(MedicalItems.BANDAGE.get()), Component.translatable("apoc_medical.screen.title"), () -> {
            Minecraft mc = Minecraft.getInstance();
            mc.player.closeContainer();
            open(mc, mc.player);
        });
    }

    /** In the recipe book button's row, one place over: apoc-raid's secure box has the first. */
    static final class InventoryButton extends UiButton {
        private static final ItemStack ICON = new ItemStack(MedicalItems.BANDAGE.get());
        private final InventoryScreen screen;

        private InventoryButton(InventoryScreen screen) {
            super(0, 0, 20, 18, Component.empty(), b -> {
                Minecraft mc = Minecraft.getInstance();
                // What the mouse holds goes back to the inventory, as on shutting it.
                mc.player.closeContainer();
                open(mc, mc.player);
            });
            this.screen = screen;
            icon((g, x, y) -> g.renderFakeItem(ICON, getX() + 2, getY() + 1));
            setTooltip(Tooltip.create(Component.translatable("apoc_medical.screen.title")));
            place();
        }

        /** It moves with the inventory as the recipe book opens. */
        private void place() {
            setPosition(screen.getGuiLeft() + 148, screen.height / 2 - 22);
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            place();
            super.renderWidget(g, mouseX, mouseY, partialTick);
        }
    }
}
