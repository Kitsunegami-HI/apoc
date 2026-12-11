package dev.apoc.optics.device;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A lamp for either hand. */
public final class FlashlightItem extends DeviceItem {
    /** With the button held it is used every fourth tick: what comes no later than this is the same press. */
    private static final int HELD = 6;
    /** When each last used one, in game time. On the server. */
    private static final Map<Player, Long> USED = new WeakHashMap<>();

    public FlashlightItem(int minutes, ResourceLocation view) {
        super(Kind.LAMP, minutes, view);
    }

    @Override
    public boolean worksIn(EquipmentSlot slot) {
        return slot.getType() == EquipmentSlot.Type.HAND;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            long now = level.getGameTime();
            Long last = USED.put(player, now);
            if (last == null || now - last > HELD) Switches.flip(player, stack);
        }
        return InteractionResultHolder.consume(stack);
    }
}
