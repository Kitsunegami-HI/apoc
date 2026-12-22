package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.ApocAnomaly;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 封印匣: takes one relic, which does nothing while it is in there ({@link Relics} does not look inside). Worked as a bundle
 * is, by clicks in an inventory. What is in it is a component of its own, not the game's container: what refuses things
 * that hold things (a backpack, a rig, the secure box) is to take it.
 */
public class SealingCaseItem extends Item {
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocAnomaly.MODID);
    private static final Supplier<DataComponentType<ItemContainerContents>> SEALED = COMPONENTS.registerComponentType("sealed",
            b -> b.persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC).cacheEncoding());

    public SealingCaseItem(Properties properties) {
        super(properties.stacksTo(1).fireResistant());
    }

    static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    /** The relic in {@code box}, a copy; empty for none. */
    public static ItemStack inside(ItemStack box) {
        return box.getOrDefault(SEALED.get(), ItemContainerContents.EMPTY).copyOne();
    }

    /** Puts {@code relic} into {@code box}, one of it, if that is a relic and there is none in it; whether it did. {@code relic} itself is left as it is. */
    public static boolean seal(ItemStack box, ItemStack relic) {
        if (Relics.of(relic) == null || !inside(box).isEmpty()) return false;
        box.set(SEALED.get(), ItemContainerContents.fromItems(List.of(relic.copyWithCount(1))));
        return true;
    }

    private static void empty(ItemStack box) {
        box.remove(SEALED.get());
    }

    /** With the case in hand, clicked on {@code slot}: takes the relic there in, or with the other button puts its own there. */
    @Override
    public boolean overrideStackedOnOther(ItemStack box, Slot slot, ClickAction action, Player player) {
        ItemStack there = slot.getItem(), inside = inside(box);
        if (there.isEmpty()) {
            if (action != ClickAction.SECONDARY || inside.isEmpty() || !slot.safeInsert(inside).isEmpty()) return false;
            empty(box);
            sound(player, "open");
            return true;
        }
        if (!inside.isEmpty() || Relics.of(there) == null || !slot.allowModification(player)) return false;
        seal(box, slot.safeTake(1, 1, player));
        sound(player, "close");
        return true;
    }

    /** The case clicked with {@code on} in hand: takes it in if it is a relic, or with nothing in hand and the other button gives its own out. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack box, ItemStack on, Slot slot, ClickAction action, Player player, SlotAccess cursor) {
        if (!slot.allowModification(player)) return false;
        if (on.isEmpty()) {
            ItemStack inside = inside(box);
            if (action != ClickAction.SECONDARY || inside.isEmpty()) return false;
            empty(box);
            cursor.set(inside);
            sound(player, "open");
            return true;
        }
        if (!seal(box, on)) return false;
        on.shrink(1);
        sound(player, "close");
        return true;
    }

    private static void sound(Player player, String which) {
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ApocAnomaly.id("sealing_case." + which));
        if (sound != null) player.playSound(sound, 0.6f, 0.95f + player.getRandom().nextFloat() * 0.1f);
    }

    /** Broken where it lies, it leaves the relic. */
    @Override
    public void onDestroyed(ItemEntity lies) {
        ItemStack inside = inside(lies.getItem());
        if (inside.isEmpty()) return;
        empty(lies.getItem());
        ItemUtils.onContainerDestroyed(lies, List.of(inside));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        ItemStack inside = inside(stack);
        lines.add(inside.isEmpty() ? Component.translatable(getDescriptionId() + ".empty").withStyle(ChatFormatting.GRAY)
                : Component.translatable(getDescriptionId() + ".inside", inside.getHoverName().copy().withStyle(ChatFormatting.WHITE)).withStyle(ChatFormatting.GRAY));
        for (int i = 1; i <= 2; i++) lines.add(Component.translatable(getDescriptionId() + ".tip." + i).withStyle(ChatFormatting.DARK_GRAY));
    }
}
