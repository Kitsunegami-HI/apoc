package dev.apoc.gear;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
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
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocGear.MODID);

    public static final Supplier<SoundEvent> TUBE_IGNITE = sound("weapon.tube_ignite");
    public static final Supplier<SoundEvent> TUBE_OUT = sound("weapon.tube_extinguish");
    public static final Supplier<SoundEvent> TUBE_SWING = sound("weapon.tube_swing");
    public static final Supplier<SoundEvent> TUBE_CUT = sound("weapon.tube_cut");
    public static final Supplier<SoundEvent> THERMAL_SEAR = sound("weapon.thermal_sear");

    /** A deba from somebody's kitchen: quick, quiet and short, and soon chipped to pieces. */
    public static final DeferredItem<Item> KITCHEN_KNIFE = ITEMS.registerItem("kitchen_knife", p -> new Plain(p.durability(25).attributes(strikes(4, 2, 2.5).build())));
    /** A wooden bat: takes nobody's head off, but throws back whomever it hits, and those beside him. */
    public static final DeferredItem<Item> BASEBALL_BAT = ITEMS.registerItem("baseball_bat", p -> new Plain(p.durability(90).attributes(
            with(with(strikes(5, 1.4, REACH), Attributes.ATTACK_KNOCKBACK, "knockback", 1.5), Attributes.SWEEPING_DAMAGE_RATIO, "sweeping", 0.35).build())));
    /** The long red axe out of a ship's or a factory's fire locker: digs and lasts as a diamond axe does, and strikes as an iron one. */
    public static final DeferredItem<Item> FIRE_AXE = ITEMS.registerItem("fire_axe", p -> new Axe(Tiers.DIAMOND, p.attributes(AxeItem.createAttributes(Tiers.DIAMOND, 5, -3.1F))));
    /** An army's knife: as short as the other, quicker, and of steel that goes in deep. */
    public static final DeferredItem<Item> COMBAT_KNIFE = ITEMS.registerItem("combat_knife", p -> new Plain(p.durability(300).attributes(strikes(5.5, 2.2, 2.5).build())));

    /** A live T8 fluorescent tube wrapped in tape: hums as it swings and shears clean through before shattering. */
    public static final DeferredItem<Item> FLUORESCENT_TUBE = ITEMS.registerItem("fluorescent_tube", p -> new FluorescentTube(p.durability(12).attributes(strikes(15, 1.6, 3.3).build())));
    /** A red steel wrecking bar: tough, blunt, and pushes enemies off balance. */
    public static final DeferredItem<Item> CROWBAR = ITEMS.registerItem("crowbar", p -> new Plain(p.durability(480).attributes(with(strikes(6, 1.5, 2.9), Attributes.ATTACK_KNOCKBACK, "knockback", 0.6).build())));
    /** A riveted Latin machete: sweeps wide and cuts as an iron blade. */
    public static final DeferredItem<Item> MACHETE = ITEMS.registerItem("machete", p -> new Sword(tier(Tiers.IRON, 360), p.attributes(strikes(6.5, 1.6, REACH).build())));
    /** A telescoping steel baton: fast, light, and meant to shove people back. */
    public static final DeferredItem<Item> TACTICAL_BATON = ITEMS.registerItem("tactical_baton", p -> new Plain(p.durability(420).attributes(with(strikes(5, 2.1, 2.8), Attributes.ATTACK_KNOCKBACK, "knockback", 0.9).build())));
    /** An MPL-50 entrenching shovel: digs earth as iron and sweeps cleanly through a crowd. */
    public static final DeferredItem<Item> ENTRENCHING_SHOVEL = ITEMS.registerItem("entrenching_shovel", p -> new Shovel(tier(Tiers.IRON, 520), p.attributes(with(strikes(6.5, 1.3, 2.9), Attributes.ATTACK_KNOCKBACK, "knockback", 0.7).build())));
    /** An M9 military bayonet: silent, sturdy, and tuned for clean ambushes. */
    public static final DeferredItem<Item> M9_BAYONET = ITEMS.registerItem("m9_bayonet", p -> new Plain(p.durability(450).attributes(strikes(6, 2.1, 2.6).build())));
    /** A heavy Nepalese kukri: forward-weighted steel that bites deep into limbs. */
    public static final DeferredItem<Item> KUKRI = ITEMS.registerItem("kukri", p -> new Plain(p.durability(500).attributes(strikes(7.5, 1.5, 2.8).build())));
    /** A skeletonized tactical tomahawk: lighter than the fire axe, chops as diamond. */
    public static final DeferredItem<Item> TACTICAL_TOMAHAWK = ITEMS.registerItem("tactical_tomahawk", p -> new Axe(tier(Tiers.DIAMOND, 780), p.attributes(strikes(7.5, 1.4, 2.8).build())));
    /** The Red Rebel climbing ice pick: mines stone and ice as diamond, punches clean through armor. */
    public static final DeferredItem<Item> RED_REBEL_ICEPICK = ITEMS.registerItem("red_rebel_icepick", p -> new Pick(tier(Tiers.DIAMOND, 950), p.attributes(strikes(7, 1.6, 2.8).build())));
    /** A golden tiger-stripe karambit: blindingly fast, silent, and wicked up close. */
    public static final DeferredItem<Item> KARAMBIT = ITEMS.registerItem("karambit", p -> new Plain(p.durability(420).attributes(strikes(5.5, 2.5, 2.3).build())));
    /** A Fade butterfly knife: flicks fast enough that no target recovers before the next thrust. */
    public static final DeferredItem<Item> BUTTERFLY_KNIFE = ITEMS.registerItem("butterfly_knife", p -> new Plain(p.durability(380).attributes(strikes(5, 2.6, 2.4).build())));
    /** An obsidian-iron dagger inlaid with glowing mana steel: sharp, quiet, and built for ambushes. */
    public static final DeferredItem<Item> REAVER_DAGGER = ITEMS.registerItem("reaver_dagger", p -> new Plain(p.durability(520).attributes(strikes(6, 2.3, 2.5).build())));
    /** A long two-handed uchigatana: sweeping reach and high severing power. */
    public static final DeferredItem<Item> UCHIGATANA = ITEMS.registerItem("uchigatana", p -> new Sword(tier(Tiers.DIAMOND, 850), p.attributes(strikes(8.5, 1.3, 3.4).build())));
    /** A superheated two-handed katana: sears targets aflame with glowing molten edge. */
    public static final DeferredItem<Item> THERMAL_KATANA = ITEMS.registerItem("thermal_katana", p -> new ThermalKatana(tier(Tiers.DIAMOND, 900), p.attributes(strikes(9.5, 1.35, 3.4).build())));

    /** All of them, the most common first. */
    public static final List<DeferredItem<Item>> ALL = List.of(
            KITCHEN_KNIFE, BASEBALL_BAT, FIRE_AXE, COMBAT_KNIFE,
            FLUORESCENT_TUBE, CROWBAR, MACHETE, TACTICAL_BATON, ENTRENCHING_SHOVEL,
            M9_BAYONET, KUKRI, TACTICAL_TOMAHAWK, RED_REBEL_ICEPICK,
            KARAMBIT, BUTTERFLY_KNIFE, REAVER_DAGGER, UCHIGATANA, THERMAL_KATANA);

    /** Extra patterns per weapon item, in the exact order listed in {@code assets/apoc_gear/patterns/<item>.json}. */
    public static final Map<DeferredItem<Item>, List<String>> PATTERNS = Map.of(
            FLUORESCENT_TUBE, List.of("blue", "green", "red", "gold", "purple"),
            UCHIGATANA, List.of("moonveil", "rivers", "yamato"),
            THERMAL_KATANA, List.of("murasama", "cyber_cyan", "overdrive"));

    /** Every plain and patterned weapon item stack in deterministic display order. */
    public static List<ItemStack> allWeaponStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (DeferredItem<Item> item : ALL) {
            stacks.add(item.toStack());
            for (String pattern : PATTERNS.getOrDefault(item, List.of())) {
                stacks.add(Pattern.in(item.toStack(), pattern));
            }
        }
        return List.copyOf(stacks);
    }

    static {
        TABS.register("weapons", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_gear.weapons"))
                .icon(FIRE_AXE::toStack).displayItems((parameters, out) -> allWeaponStacks().forEach(out::accept)).build());
    }

    private Weapons() {}

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        TABS.register(modBus);
        SOUNDS.register(modBus);
        BladeLight.register(modBus);
    }

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocGear.id(name)));
    }

    /** {@code base} with a custom maximum durability (since {@code TieredItem} overrides {@code Properties.durability}). */
    private static Tier tier(Tiers base, int uses) {
        return new Tier() {
            @Override
            public int getUses() {
                return uses;
            }

            @Override
            public float getSpeed() {
                return base.getSpeed();
            }

            @Override
            public float getAttackDamageBonus() {
                return base.getAttackDamageBonus();
            }

            @Override
            public TagKey<Block> getIncorrectBlocksForDrops() {
                return base.getIncorrectBlocksForDrops();
            }

            @Override
            public int getEnchantmentValue() {
                return base.getEnchantmentValue();
            }

            @Override
            public Ingredient getRepairIngredient() {
                return base.getRepairIngredient();
            }
        };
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

    private static Component nameOf(Item item, ItemStack stack, Component plain) {
        String pattern = Pattern.of(stack);
        if (pattern != null) {
            String key = item.getDescriptionId() + ".pattern." + pattern;
            if (Language.getInstance().has(key)) return Component.translatable(key);
        }
        return plain;
    }

    private static void describe(Item item, ItemStack stack, List<Component> tooltip) {
        String pattern = Pattern.of(stack);
        String patternDesc = pattern == null ? null : item.getDescriptionId() + ".pattern." + pattern + ".desc";
        if (patternDesc != null && Language.getInstance().has(patternDesc)) {
            tooltip.add(Component.translatable(patternDesc).withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable(item.getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        }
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
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class FluorescentTube extends Item {
        FluorescentTube(Properties properties) {
            super(properties);
        }

        @Override
        public boolean onEntitySwing(ItemStack stack, LivingEntity entity, InteractionHand hand) {
            if (!entity.level().isClientSide()) {
                float pitch = 0.94F + entity.getRandom().nextFloat() * 0.14F;
                entity.level().playSound(null, entity.getX(), entity.getY(), entity.getZ(), TUBE_SWING.get(), SoundSource.PLAYERS, 0.72F, pitch);
            }
            return false;
        }

        @Override
        public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity by) {
            return true;
        }

        @Override
        public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity by) {
            if (by.level() instanceof ServerLevel server) {
                BladeLight.sparks(server, target, by, stack);
                server.playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        TUBE_CUT.get(), SoundSource.PLAYERS, 0.85F, 0.95F + by.getRandom().nextFloat() * 0.12F);
                if (stack.getDamageValue() + 1 >= stack.getMaxDamage()) {
                    by.level().playSound(null, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                            SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.0F, 1.15F);
                }
            }
            stack.hurtAndBreak(1, by, EquipmentSlot.MAINHAND);
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class Sword extends SwordItem {
        Sword(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class ThermalKatana extends SwordItem {
        ThermalKatana(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @Override
        public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity by) {
            target.igniteForSeconds(4);
            if (by.level() instanceof ServerLevel server) {
                double y = target.getY() + target.getBbHeight() * 0.55;
                server.playSound(null, target.getX(), y, target.getZ(),
                        THERMAL_SEAR.get(), SoundSource.PLAYERS, 0.85F, 0.95F + by.getRandom().nextFloat() * 0.12F);
                BladeLight.sparks(server, target, by, stack);
                server.sendParticles(ParticleTypes.LAVA, target.getX(), y, target.getZ(), 2, 0.25, 0.25, 0.25, 0.05);
                server.sendParticles(ParticleTypes.FLAME, target.getX(), y, target.getZ(), 2, 0.25, 0.25, 0.25, 0.04);
            }
            return true;
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class Axe extends AxeItem {
        Axe(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class Shovel extends ShovelItem {
        Shovel(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }

    private static final class Pick extends PickaxeItem {
        Pick(Tier tier, Properties properties) {
            super(tier, properties);
        }

        @Override
        public Component getName(ItemStack stack) {
            return nameOf(this, stack, super.getName(stack));
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            describe(this, stack, tooltip);
        }
    }
}
