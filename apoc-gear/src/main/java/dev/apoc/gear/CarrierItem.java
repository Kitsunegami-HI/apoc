package dev.apoc.gear;

import dev.apoc.gear.ground.GroundBackpacks;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** One of our chest rigs or backpacks: put on by using it when its slot is free; what is in it shown on its tooltip. */
public final class CarrierItem extends Item {
    public CarrierItem(Carrier carrier, Properties properties) {
        super(properties.stacksTo(1).component(ApocGear.CARRIER.get(), carrier));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        Carrier carrier = Carrier.of(held);
        if (carrier == null) return InteractionResultHolder.pass(held);
        Gear gear = Gear.of(player);
        GearSlot slot = GearSlot.of(carrier.kind());
        if (!gear.get(slot).isEmpty()) return InteractionResultHolder.fail(held);
        gear.set(slot, held.copyAndClear());
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1, 1);
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    /** Empty, it goes anywhere other things do; with anything in it, only on someone or on the ground. */
    @Override
    public boolean canFitInsideContainerItems(ItemStack stack) {
        return !Carrier.full(stack);
    }

    /** Dropped backpacks rest on the ground as interactive 3D models rather than flat floating item entities. */
    @Override
    public boolean hasCustomEntity(ItemStack stack) {
        return Carrier.is(stack, Carrier.Kind.BACKPACK);
    }

    @Override
    public Entity createEntity(Level level, Entity location, ItemStack stack) {
        return level.isClientSide ? null : GroundBackpacks.fromItemEntity(level, location, stack);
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
        Carrier carrier = Carrier.of(stack);
        if (carrier == null) return;
        tooltip.add(Component.translatable("apoc_gear.carrier." + carrier.kind().getSerializedName(), carrier.slots()).withStyle(ChatFormatting.GRAY));
        String pattern = Pattern.of(stack);
        String patternDesc = pattern == null ? null : getDescriptionId() + ".pattern." + pattern + ".desc";
        if (patternDesc != null && Language.getInstance().has(patternDesc)) {
            tooltip.add(Component.translatable(patternDesc).withStyle(ChatFormatting.GRAY));
        } else if (Language.getInstance().has(getDescriptionId() + ".desc")) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
        int held = 0;
        for (ItemStack inside : CarrierInventory.contents(stack).nonEmptyItems()) held++;
        if (held > 0) tooltip.add(Component.translatable("apoc_gear.carrier.holds", held).withStyle(ChatFormatting.GRAY));
    }
}
