package dev.apoc.gear;

import dev.apoc.lib.tag.ApocTags;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * One of our face or eye pieces: put on by using it when its slot is free and nothing covers it. Which slot takes it is
 * the tags' ({@code #apoc:face_gear}, {@code #apoc:eye_gear}); whether it goes under a visor, and what it covers, too.
 * It may come in patterns ({@link Pattern}): named so, drawn so, the same otherwise.
 */
public final class WearableItem extends Item {
    private final GearSlot slot;

    public WearableItem(GearSlot slot, Properties properties) {
        super(properties.stacksTo(1));
        this.slot = slot;
    }

    public GearSlot slot() {
        return slot;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        Gear gear = Gear.of(player);
        if (!gear.get(slot).isEmpty() || !slot.mayWear(player, held)) return InteractionResultHolder.fail(held);
        gear.set(slot, held.copyAndClear());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 1);
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    /** With a pattern, the pattern's name ({@code item.apoc_gear.<item>.pattern.<pattern>}) if there is one. */
    @Override
    public Component getName(ItemStack stack) {
        String pattern = Pattern.of(stack);
        if (pattern != null) {
            String key = getDescriptionId() + ".pattern." + pattern;
            if (Language.getInstance().has(key)) return Component.translatable(key);
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("apoc_gear.worn." + slot.name().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
        String pattern = Pattern.of(stack);
        String patternDesc = pattern == null ? null : getDescriptionId() + ".pattern." + pattern + ".desc";
        if (patternDesc != null && Language.getInstance().has(patternDesc)) {
            tooltip.add(Component.translatable(patternDesc).withStyle(ChatFormatting.GRAY));
        } else if (Language.getInstance().has(getDescriptionId() + ".desc")) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
        if (stack.is(ApocTags.Items.FITS_UNDER_VISOR)) tooltip.add(Component.translatable("apoc_gear.worn.fits_under").withStyle(ChatFormatting.GRAY));
        if (stack.is(ApocTags.Items.COVERS_EYES)) tooltip.add(Component.translatable("apoc_gear.worn.covers_eyes").withStyle(ChatFormatting.GRAY));
        if (stack.is(FilterItem.TAKES_FILTERS)) tooltip.add(Component.translatable("apoc_gear.worn.takes_filters").withStyle(ChatFormatting.GRAY));
    }
}
