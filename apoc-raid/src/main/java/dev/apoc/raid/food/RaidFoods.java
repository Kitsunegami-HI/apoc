package dev.apoc.raid.food;

import dev.apoc.raid.ApocRaid;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Military rations and high-value meme foods/drinks for apoc-raid: deliberately distinct from ordinary cooking mods.
 */
public final class RaidFoods {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);

    public static final DeferredItem<Item> MRE_RATION = ITEMS.registerItem("mre_ration",
            props -> new RationItem(props, 60, UseAnim.EAT),
            new Item.Properties().rarity(Rarity.UNCOMMON).stacksTo(8)
                    .food(new FoodProperties.Builder().nutrition(10).saturationModifier(0.7f).build()));

    public static final DeferredItem<Item> ISKRA_RATION = ITEMS.registerItem("iskra_ration",
            props -> new RationItem(props, 70, UseAnim.EAT),
            new Item.Properties().rarity(Rarity.RARE).stacksTo(8)
                    .food(new FoodProperties.Builder().nutrition(14).saturationModifier(0.8f).build()));

    public static final DeferredItem<Item> CONDENSED_MILK = ITEMS.registerItem("condensed_milk",
            props -> new RationItem(props, 32, UseAnim.DRINK),
            new Item.Properties().rarity(Rarity.UNCOMMON).stacksTo(16)
                    .food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.8f).fast().build()));

    public static final DeferredItem<Item> UNSTOPPABLE_WATER = ITEMS.registerItem("unstoppable_water",
            UnstoppableWaterItem::new,
            new Item.Properties().rarity(Rarity.EPIC).stacksTo(1));

    public static final DeferredItem<Item> MOONSHINE = ITEMS.registerItem("moonshine",
            MoonshineItem::new,
            new Item.Properties().rarity(Rarity.EPIC).stacksTo(1));

    public static final List<DeferredItem<Item>> ALL = List.of(MRE_RATION, ISKRA_RATION, CONDENSED_MILK, UNSTOPPABLE_WATER, MOONSHINE);

    private RaidFoods() {}

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        modBus.addListener(RaidFoods::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FOOD_AND_DRINKS) ALL.forEach(item -> event.accept(item.get()));
    }

    private static class RationItem extends Item {
        private final int useTicks;
        private final UseAnim anim;

        RationItem(Properties properties, int useTicks, UseAnim anim) {
            super(properties);
            this.useTicks = useTicks;
            this.anim = anim;
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity) {
            return useTicks;
        }

        @Override
        public UseAnim getUseAnimation(ItemStack stack) {
            return anim;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
    }

    /** Once started, triggers {@link UnstoppableDrink}'s forced 18-second hand-lock chug. */
    private static final class UnstoppableWaterItem extends Item {
        UnstoppableWaterItem(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (UnstoppableDrink.isDrinking(player)) return InteractionResultHolder.consume(stack);
            return UnstoppableDrink.start(player, hand) ? InteractionResultHolder.consume(stack) : InteractionResultHolder.fail(stack);
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity) {
            return 72000;
        }

        @Override
        public UseAnim getUseAnimation(ItemStack stack) {
            return UseAnim.DRINK;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
    }

    /** High-value black-market liquor: no confirmation dialog (pillar 6), chugged straight from the jar. */
    private static final class MoonshineItem extends Item {
        MoonshineItem(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            return ItemUtils.startUsingInstantly(level, player, hand);
        }

        @Override
        public int getUseDuration(ItemStack stack, LivingEntity entity) {
            return 50;
        }

        @Override
        public UseAnim getUseAnimation(ItemStack stack) {
            return UseAnim.DRINK;
        }

        @Override
        public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
            if (entity instanceof Player player) {
                player.getFoodData().eat(4, 0.5f);
                if (!player.getAbilities().instabuild) stack.shrink(1);
                if (level instanceof ServerLevel serverLevel) {
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 1800, 0));
                    player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 1200, 0));
                    player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 200, 0));
                    player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 500, 0));
                    serverLevel.playSound(null, player.blockPosition(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.8f, 0.85f);
                    if (player instanceof ServerPlayer server) {
                        server.displayClientMessage(Component.translatable("apoc_raid.moonshine.drank"), true);
                    }
                }
            }
            return stack;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
    }
}
