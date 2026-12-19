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
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Ripe Mango Cardboard Box item: normal right-click pulls the 2-block carton over the player's body (HEAD slot),
 * sneak + right-click places the 2-block-tall box on the ground.
 */
public final class RipeMangoBoxItem extends BlockItem implements Equipable {
    public RipeMangoBoxItem(RipeMangoBoxBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public Holder<SoundEvent> getEquipSound() {
        return SoundEvents.ARMOR_EQUIP_LEATHER;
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
        tooltip.add(Component.translatable("item.apoc_raid.ripe_mango_box.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_raid.mango_box.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public String getDescriptionId() {
        return "item.apoc_raid.ripe_mango_box";
    }
}
