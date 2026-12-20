package dev.apoc.raid.collectible;

import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Blue-and-white striped porcelain bowl: equips onto the head on normal right-click (Class 6 ballistic protection with
 * 1 durability via {@code data/apoc_raid/apoc_guns/armor/collectibles.json}), or places on the ground when sneaking.
 */
public final class BlueWhiteBowlItem extends CollectibleItem implements Equipable {
    public BlueWhiteBowlItem(CollectibleBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public Holder<SoundEvent> getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_GENERIC;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            if (!PlayerActionEvent.allowed(player, Collectibles.PLACE_ACTION)) return InteractionResult.FAIL;
            return super.useOn(context);
        }
        if (player != null) {
            return swapWithEquipmentSlot(this, context.getLevel(), player, context.getHand()).getResult();
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return swapWithEquipmentSlot(this, level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid.blue_white_bowl.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_raid.wearable_collectible.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
