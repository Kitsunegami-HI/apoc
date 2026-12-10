package dev.apoc.trade.service;

import com.mojang.serialization.Codec;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.shelf.ShelfTrade;
import dev.apoc.trade.value.Values;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What a merchant does to a thing for money. A merchant's JSON lists its own ({@code "services": ["repair", "anvil"]});
 * the prices are the config's {@code [services]}.
 */
public enum Service implements StringRepresentable {
    /** Mends it, for a share of what it is worth; dearer each time the same thing is mended. Only what is in {@code #apoc_trade:repairable}. */
    REPAIR {
        @Override
        public boolean applies(ItemStack stack) {
            return stack.is(REPAIRABLE) && stack.isDamaged();
        }

        @Override
        double cost(ItemStack stack, TradeConfig.ServiceRules rules) {
            double worth = Values.each(stack);
            double point = worth > 0 ? worth * rules.repairShare() / stack.getMaxDamage() : rules.repairPoint();
            return stack.getDamageValue() * point * (1 + rules.repairMore() * stack.getOrDefault(Registry.REPAIRS, 0));
        }

        @Override
        void apply(ServerPlayer player, ItemStack stack) {
            stack.setDamageValue(0);
            stack.set(Registry.REPAIRS, stack.getOrDefault(Registry.REPAIRS, 0) + 1);
        }
    },
    /** Clears what work at the anvil has made later work cost. */
    ANVIL {
        @Override
        public boolean applies(ItemStack stack) {
            return penalty(stack) > 0;
        }

        private int penalty(ItemStack stack) {
            return stack.getOrDefault(DataComponents.REPAIR_COST, 0);
        }

        @Override
        double cost(ItemStack stack, TradeConfig.ServiceRules rules) {
            return penalty(stack) * rules.anvil();
        }

        @Override
        void apply(ServerPlayer player, ItemStack stack) {
            stack.set(DataComponents.REPAIR_COST, 0);
        }
    },
    /** Takes its enchantments off it into a book; its curses stay. */
    DISENCHANT {
        @Override
        public boolean applies(ItemStack stack) {
            return levels(stack, false) > 0;
        }

        @Override
        double cost(ItemStack stack, TradeConfig.ServiceRules rules) {
            return levels(stack, false) * rules.disenchant();
        }

        @Override
        void apply(ServerPlayer player, ItemStack stack) {
            ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
            book.set(DataComponents.STORED_ENCHANTMENTS, stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
            EnchantmentHelper.updateEnchantments(book, all -> all.removeIf(e -> e.is(EnchantmentTags.CURSE)));
            EnchantmentHelper.updateEnchantments(stack, all -> all.removeIf(e -> !e.is(EnchantmentTags.CURSE)));
            if (!player.getInventory().add(book)) player.drop(book, false);
        }
    },
    /** Lifts its curses. */
    UNCURSE {
        @Override
        public boolean applies(ItemStack stack) {
            return levels(stack, true) > 0;
        }

        @Override
        double cost(ItemStack stack, TradeConfig.ServiceRules rules) {
            return levels(stack, true) * rules.uncurse();
        }

        @Override
        void apply(ServerPlayer player, ItemStack stack) {
            EnchantmentHelper.updateEnchantments(stack, all -> all.removeIf(e -> e.is(EnchantmentTags.CURSE)));
        }
    };

    public static final Codec<Service> CODEC = StringRepresentable.fromEnum(Service::values);
    /** The action posted as a {@link PlayerActionEvent} before a service. */
    public static final ResourceLocation ACTION = ApocTrade.id("service");
    static final TagKey<Item> REPAIRABLE = TagKey.create(Registries.ITEM, ApocTrade.id("repairable"));

    private static final class Registry {
        static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocTrade.MODID);
        /** How many times merchants have mended the thing. */
        static final Supplier<DataComponentType<Integer>> REPAIRS = COMPONENTS.registerComponentType("repairs",
                b -> b.persistent(ExtraCodecs.POSITIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT));
    }

    public static void register(IEventBus modBus) {
        Registry.COMPONENTS.register(modBus);
    }

    /** Whether there is anything to do to {@code stack}. */
    public abstract boolean applies(ItemStack stack);

    abstract double cost(ItemStack stack, TradeConfig.ServiceRules rules);

    abstract void apply(ServerPlayer player, ItemStack stack);

    /** The money it costs to do it to {@code stack}. */
    public long price(ItemStack stack) {
        return (long) Math.ceil(cost(stack, TradeConfig.rules().services()) - 1e-6);
    }

    /** {@code price}, as what a player pays. */
    static List<Cost> costs(long price) {
        return price == 0 ? List.of() : List.of(new Costs.Money(price));
    }

    public Component title() {
        return Component.translatable("apoc_trade.service." + getSerializedName());
    }

    /** Does it to what {@code player}'s inventory slot {@code slot} holds, for {@code expected} (what the screen showed); why not, if not. */
    public Optional<Component> serve(ServerPlayer player, int slot, long expected) {
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) return Optional.of(Optional.ofNullable(check.reason()).orElse(Component.translatable("apoc_trade.refused")));
        Inventory inv = player.getInventory();
        ItemStack stack = slot < 0 || slot >= inv.getContainerSize() ? ItemStack.EMPTY : inv.getItem(slot);
        if (!applies(stack) || price(stack) != expected) return Optional.of(Component.translatable("apoc_trade.recycler.changed"));
        Optional<Component> unpaid = ShelfTrade.pay(player, costs(expected), "service " + getSerializedName());
        if (unpaid.isPresent()) return unpaid;
        apply(player, stack);
        inv.setChanged();
        return Optional.empty();
    }

    /** How many levels of enchantments, or of curses, {@code stack} has. */
    private static int levels(ItemStack stack, boolean curses) {
        int sum = 0;
        for (Object2IntMap.Entry<Holder<Enchantment>> e : stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet()) {
            if (e.getKey().is(EnchantmentTags.CURSE) == curses) sum += e.getIntValue();
        }
        return sum;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
