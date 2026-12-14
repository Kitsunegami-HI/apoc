package dev.apoc.gear;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * A filter for a mask that takes them ({@link #TAKES_FILTERS}). Such a mask's durability is its filter: apoc-medical
 * spends it on the miasma it keeps out (its data map {@code apoc_medical:miasma_protection}), and a new filter makes it
 * whole again; what was left of the old one is thrown away. Fitted by using it, held, while wearing the mask, which
 * takes {@link #USE_TICKS}; or by right-clicking it onto the mask in an inventory.
 */
public final class FilterItem extends Item {
    /** The masks a filter fits. */
    public static final TagKey<Item> TAKES_FILTERS = TagKey.create(Registries.ITEM, ApocGear.id("takes_filters"));
    public static final int USE_TICKS = 40;

    public FilterItem(Properties properties) {
        super(properties);
    }

    /** Whether {@code mask} takes a filter and its own is not whole. */
    public static boolean wants(ItemStack mask) {
        return mask.is(TAKES_FILTERS) && mask.isDamageableItem() && mask.getDamageValue() > 0;
    }

    /** Fits one of {@code filters} to {@code mask}, by {@code player}. */
    private static void fit(ItemStack filters, ItemStack mask, Player player) {
        mask.setDamageValue(0);
        filters.consume(1, player);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 1.3f);
    }

    /** Worn masks that take filters are changed whether or not the client knows how spent theirs is: the server decides at the end. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!Gear.of(player).get(GearSlot.FACE).is(TAKES_FILTERS)) return InteractionResultHolder.fail(held);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(held);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return USE_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!level.isClientSide && user instanceof Player player) {
            Gear gear = Gear.of(player);
            ItemStack mask = gear.get(GearSlot.FACE);
            if (wants(mask)) {
                fit(stack, mask, player);
                gear.changed();
            }
        }
        return stack;
    }

    /** Right-clicked onto a mask in an inventory: set back into the slot, which may have given out a copy. */
    @Override
    public boolean overrideStackedOnOther(ItemStack filters, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        ItemStack mask = slot.getItem();
        if (!wants(mask)) return false;
        fit(filters, mask, player);
        slot.set(mask);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
