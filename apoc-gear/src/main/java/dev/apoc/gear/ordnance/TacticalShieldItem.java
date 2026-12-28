package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Handheld tactical shields extending vanilla {@link ShieldItem} so blocking, off-hand loadout display, and
 * {@code apoc-guns} bullet checks integrate cleanly while adding ballistic AP/blast interception and carry ergonomics.
 */
public final class TacticalShieldItem extends ShieldItem {
    /** cos(50 deg): front 100-degree protection cone when raised. */
    public static final double CONE_COS = Math.cos(Math.toRadians(50.0));

    /** What TaCZ's guns fire: not in {@code #minecraft:is_projectile}; the half of a bullet that pierces armour passes any shield. */
    private static final TagKey<DamageType> BULLETS =
            TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("tacz", "bullets"));

    public enum Kind {
        RIOT(360, 0.0, 0.0, 0.0, 0.0F, 0.0F),
        BALLISTIC(900, -0.22, 0.35, 0.0, 0.85F, 0.85F),
        BRIEFCASE(420, 0.0, 0.0, 3.0, 0.50F, 0.0F);

        public final int durability;
        public final double moveSpeedMult;
        public final double knockbackResist;
        public final double bashDamage;
        public final float apIntercept;
        public final float blastIntercept;

        Kind(int durability, double moveSpeedMult, double knockbackResist, double bashDamage,
             float apIntercept, float blastIntercept) {
            this.durability = durability;
            this.moveSpeedMult = moveSpeedMult;
            this.knockbackResist = knockbackResist;
            this.bashDamage = bashDamage;
            this.apIntercept = apIntercept;
            this.blastIntercept = blastIntercept;
        }
    }

    private final Kind kind;

    public TacticalShieldItem(Kind kind, Item.Properties properties) {
        super(properties.durability(kind.durability).attributes(buildModifiers(kind)));
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    private static ItemAttributeModifiers buildModifiers(Kind kind) {
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        if (kind.moveSpeedMult != 0.0) {
            builder.add(Attributes.MOVEMENT_SPEED,
                    new AttributeModifier(ApocGear.id("shield_move_speed"), kind.moveSpeedMult,
                            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL),
                    EquipmentSlotGroup.HAND);
        }
        if (kind.knockbackResist != 0.0) {
            builder.add(Attributes.KNOCKBACK_RESISTANCE,
                    new AttributeModifier(ApocGear.id("shield_knockback_resist"), kind.knockbackResist,
                            AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.HAND);
        }
        if (kind.bashDamage != 0.0) {
            builder.add(Attributes.ATTACK_DAMAGE,
                    new AttributeModifier(ApocGear.id("briefcase_bash"), kind.bashDamage,
                            AttributeModifier.Operation.ADD_VALUE),
                    EquipmentSlotGroup.MAINHAND);
        }
        return builder.build();
    }

    @Override
    public String getDescriptionId(ItemStack stack) {
        // Override ShieldItem's dyed-banner description suffix logic.
        return getDescriptionId();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }

    /** Intercepts frontal armour-piercing projectile and blast damage on raised ballistic and briefcase shields. */
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide || event.isCanceled() || !(event.getAmount() > 0.0F)) return;
        ItemStack active = entity.getUseItem();
        if (!(active.getItem() instanceof TacticalShieldItem shield)) return;
        Kind kind = shield.kind();
        if (kind.apIntercept <= 0.0F && kind.blastIntercept <= 0.0F) return;

        boolean raised = entity.isBlocking()
                || (kind == Kind.BRIEFCASE && entity.isUsingItem() && entity.getTicksUsingItem() >= 2);
        if (!raised) return;

        DamageSource source = event.getSource();
        if (!source.is(DamageTypeTags.BYPASSES_SHIELD)) return;

        float intercept = 0.0F;
        if ((source.is(DamageTypeTags.IS_PROJECTILE) || source.is(BULLETS)) && kind.apIntercept > 0.0F) {
            intercept = Math.max(intercept, kind.apIntercept);
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION) && kind.blastIntercept > 0.0F) {
            intercept = Math.max(intercept, kind.blastIntercept);
        }
        if (intercept <= 0.0F) return;

        Vec3 srcPos = source.getSourcePosition();
        if (srcPos == null && source.getEntity() != null) {
            srcPos = source.getEntity().position();
        }
        if (srcPos != null) {
            Vec3 look = entity.getLookAngle();
            Vec3 toSrc = srcPos.subtract(entity.position());
            double horizLen = Math.hypot(toSrc.x, toSrc.z);
            double lookLen = Math.hypot(look.x, look.z);
            if (horizLen > 1.0e-4 && lookLen > 1.0e-4) {
                double dot = (toSrc.x * look.x + toSrc.z * look.z) / (horizLen * lookLen);
                if (dot < CONE_COS) return;
            }
        }

        float incoming = event.getAmount();
        float blocked = incoming * intercept;
        event.setAmount(Math.max(0.0F, incoming - blocked));
        active.hurtAndBreak(Math.max(1, Math.round(blocked)), entity,
                LivingEntity.getSlotForHand(entity.getUsedItemHand()));
        entity.level().playSound(null, entity.getX(), entity.getY() + 1.0, entity.getZ(),
                SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.45F,
                1.55F + entity.getRandom().nextFloat() * 0.25F);
    }
}
