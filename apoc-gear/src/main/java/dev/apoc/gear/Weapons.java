package dev.apoc.gear;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Weapons for the hand (design doc, gear: melee): what people had about them. How hard, how fast and how far each strikes is
 * here; what they are besides is data: slashing, piercing or blunt ({@code #apoc:…}), what they are worth against a limb
 * (the lib's {@code severing}), how much harder on one who has not noticed the striker and how far they are heard
 * (apoc-mobs' {@code blow}), whether they sweep ({@link Melee#SWEEPING}), whether they take both hands
 * ({@code #apoc_medical:two_handed}).
 */
public final class Weapons {
    /** What a bare hand does, how often, and how far off, which a weapon's modifiers go on top of. */
    private static final double HAND = 1, OFTEN = 4, REACH = 3;

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocGear.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocGear.MODID);

    /** A deba from somebody's kitchen: quick, quiet and short, and soon chipped to pieces. */
    public static final DeferredItem<Item> KITCHEN_KNIFE = ITEMS.registerItem("kitchen_knife", p -> new Plain(p.durability(25).attributes(strikes(4, 2, 2.5).build())));
    /** A wooden bat: takes nobody's head off, but throws back whomever it hits, and those beside him. */
    public static final DeferredItem<Item> BASEBALL_BAT = ITEMS.registerItem("baseball_bat", p -> new Plain(p.durability(90).attributes(
            with(with(strikes(5, 1.4, REACH), Attributes.ATTACK_KNOCKBACK, "knockback", 1.5), Attributes.SWEEPING_DAMAGE_RATIO, "sweeping", 0.35).build())));
    /** The long red axe out of a ship's or a factory's fire locker: digs and lasts as a diamond axe does, and strikes as an iron one. */
    public static final DeferredItem<Item> FIRE_AXE = ITEMS.registerItem("fire_axe", p -> new Axe(p.attributes(AxeItem.createAttributes(Tiers.DIAMOND, 5, -3.1F))));
    /** An army's knife: as short as the other, quicker, and of steel that goes in deep. */
    public static final DeferredItem<Item> COMBAT_KNIFE = ITEMS.registerItem("combat_knife", p -> new Plain(p.durability(300).attributes(strikes(5.5, 2.2, 2.5).build())));

    /** All of them, the most common first. */
    public static final List<DeferredItem<Item>> ALL = List.of(KITCHEN_KNIFE, BASEBALL_BAT, FIRE_AXE, COMBAT_KNIFE);

    static {
        TABS.register("weapons", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_gear.weapons"))
                .icon(FIRE_AXE::toStack).displayItems((parameters, out) -> ALL.forEach(out::accept)).build());
    }

    private Weapons() {}

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        TABS.register(modBus);
    }

    /** The modifiers of one that does {@code damage}, {@code often} a second, from {@code reach} blocks off. */
    private static ItemAttributeModifiers.Builder strikes(double damage, double often, double reach) {
        ItemAttributeModifiers.Builder all = ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, damage - HAND, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, often - OFTEN, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
        return reach == REACH ? all : with(all, Attributes.ENTITY_INTERACTION_RANGE, "reach", reach - REACH);
    }

    private static ItemAttributeModifiers.Builder with(ItemAttributeModifiers.Builder all, Holder<Attribute> attribute, String name, double by) {
        return all.add(attribute, new AttributeModifier(ApocGear.id(name), by, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
    }

    private static void describe(Item item, List<Component> tooltip) {
        tooltip.add(Component.translatable(item.getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }

    /** One that is nothing but a weapon: each blow that lands wears it by one. */
    private static final class Plain extends Item {
        Plain(Properties properties) {
            super(properties);
        }

        @Override
        public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity by) {
            return true;
        }

        @Override
        public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity by) {
            stack.hurtAndBreak(1, by, EquipmentSlot.MAINHAND);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, tooltip);
        }
    }

    private static final class Axe extends AxeItem {
        Axe(Properties properties) {
            super(Tiers.DIAMOND, properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, tooltip);
        }
    }
}
