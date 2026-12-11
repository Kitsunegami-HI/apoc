package dev.apoc.optics.device;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Something to see by in the dark, that runs on batteries ({@link Batteries}) and is turned on and off ({@link Switches}). */
public abstract class DeviceItem extends Item {
    private final Kind kind;
    private final int minutes;
    private final ResourceLocation view;

    /**
     * @param minutes how long it runs on one battery
     * @param view    what one sees by it, one of apoc-fx's views
     */
    protected DeviceItem(Kind kind, int minutes, ResourceLocation view) {
        super(new Properties().stacksTo(1));
        this.kind = kind;
        this.minutes = minutes;
        this.view = view;
    }

    public Kind kind() {
        return kind;
    }

    public int minutes() {
        return minutes;
    }

    public ResourceLocation view() {
        return view;
    }

    /** Whether it does anything there. */
    public abstract boolean worksIn(EquipmentSlot slot);

    /** Whether {@code player} can mount it on {@code stack} ({@link Fitting}). */
    public boolean fits(Player player, ItemStack stack) {
        return false;
    }

    /** For a tooltip: how long {@code device} will do yet. */
    public static Component chargeLeft(ItemStack device) {
        float charge = Devices.charge(device);
        int left = Charge.minutes(charge, ((DeviceItem) device.getItem()).minutes);
        return (charge <= 0 ? Component.translatable("gui.apoc_optics.charge.none") : Component.translatable("gui.apoc_optics.charge", left)).withStyle(ChatFormatting.GRAY);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(chargeLeft(stack));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return Devices.charge(stack) < 1;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13 * Devices.charge(stack));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return Mth.hsvToRgb(Devices.charge(stack) / 3, 1, 1);
    }

    // Its charge goes down all the time: that is neither another one in the hand, nor a reason to start on a block anew.

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack before, ItemStack now, boolean slotChanged) {
        return slotChanged || !ItemStack.isSameItem(before, now);
    }

    @Override
    public boolean shouldCauseBlockBreakReset(ItemStack before, ItemStack now) {
        return !ItemStack.isSameItem(before, now);
    }
}
