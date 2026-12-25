package dev.apoc.trade.commission;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.trade.ApocTrade;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What a {@link Goal.Fetch} is about: one item for all of them, worth nothing and good for nothing but to be handed in,
 * so taking it twice gains nobody anything. What it is called and whose picture it has is in its component.
 */
public final class CommissionItem extends Item {
    /**
     * What a commission's item is.
     *
     * @param goal  which of the commission's goals it is for
     * @param title the commission's, for the tooltip
     * @param look  the item whose picture it has
     */
    public record Thing(ResourceLocation commission, int goal, Component title, Component name, ResourceLocation look) {
        public static final Codec<Thing> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("commission").forGetter(Thing::commission),
                Codec.INT.fieldOf("goal").forGetter(Thing::goal),
                ComponentSerialization.CODEC.fieldOf("title").forGetter(Thing::title),
                ComponentSerialization.CODEC.fieldOf("name").forGetter(Thing::name),
                ResourceLocation.CODEC.fieldOf("look").forGetter(Thing::look)
        ).apply(i, Thing::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Thing> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Thing::commission,
                ByteBufCodecs.VAR_INT, Thing::goal,
                ComponentSerialization.STREAM_CODEC, Thing::title,
                ComponentSerialization.STREAM_CODEC, Thing::name,
                ResourceLocation.STREAM_CODEC, Thing::look,
                Thing::new);
    }

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocTrade.MODID);
    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, ApocTrade.MODID);
    public static final DeferredItem<CommissionItem> ITEM = ITEMS.registerItem("commission_item", CommissionItem::new, new Item.Properties().stacksTo(1));
    public static final Supplier<DataComponentType<Thing>> THING = COMPONENTS.registerComponentType("commission_item",
            b -> b.persistent(Thing.CODEC).networkSynchronized(Thing.STREAM_CODEC));

    private CommissionItem(Properties properties) {
        super(properties);
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
    }

    /** What lies there for goal {@code goal} of {@code commission}, {@code id}. */
    static ItemStack of(ResourceLocation id, Commission commission, int goal) {
        Goal.Fetch fetch = (Goal.Fetch) commission.goals().get(goal);
        ItemStack stack = new ItemStack(ITEM.get());
        stack.set(THING.get(), new Thing(id, goal, commission.title(), fetch.name(), fetch.look()));
        return stack;
    }

    /** Whether {@code stack} is the thing goal {@code goal} of the commission {@code id} asks for. */
    static boolean is(ItemStack stack, ResourceLocation id, int goal) {
        Thing thing = stack.get(THING.get());
        return thing != null && thing.commission.equals(id) && thing.goal == goal;
    }

    @Override
    public Component getName(ItemStack stack) {
        Thing thing = stack.get(THING.get());
        return thing == null ? super.getName(stack) : thing.name;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        Thing thing = stack.get(THING.get());
        if (thing != null) lines.add(Component.translatable("apoc_trade.commission.item", thing.title).withStyle(ChatFormatting.GRAY));
    }
}
