package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Tuning parameters for Batch 1 & Batch 2 throwable tactical ordnance items. */
public enum OrdnanceSpec {
    // Batch 1: Explosives & Incendiary
    M67("m67_grenade", 80, 20, 1.15F, 8.5, 28.0F, 4.0, -1, 70.0F),
    F1("f1_grenade", 80, 20, 0.95F, 10.0, 34.0F, 5.0, -1, 76.0F),
    RGD5("rgd5_grenade", 70, 18, 1.30F, 6.5, 25.0F, 3.0, -1, 66.0F),
    RGN("rgn_grenade", 70, 2, 1.15F, 6.0, 25.0F, 3.0, 12, 64.0F),
    VOG25("vog25_grenade", 40, 10, 1.10F, 6.2, 26.0F, 3.0, -1, 68.0F),
    MOLOTOV("molotov", 200, 1, 1.00F, 3.5, 4.0F, 1.5, 0, 36.0F),
    THERMITE("an_m14_thermite", 40, 10, 1.05F, 2.2, 7.0F, 0.0, -1, 24.0F),
    M15_WP("m15_wp_grenade", 50, 12, 1.08F, 5.5, 14.0F, 2.0, -1, 56.0F),

    // Batch 2: Non-Lethal, Smoke, Chemical & Decoy
    M84_FLASHBANG("m84_flashbang", 30, 10, 1.18F, 12.0, 0.0F, 0.0, -1, 54.0F),
    ZARYA3_FLASHBANG("zarya3_flashbang", 32, 10, 1.15F, 13.5, 0.0F, 0.0, -1, 58.0F),
    NINE_BANG("nine_bang", 24, 8, 1.12F, 11.5, 0.0F, 0.0, -1, 52.0F),
    STINGER("stinger_grenade", 32, 10, 1.15F, 5.5, 4.0F, 1.8, -1, 52.0F),
    CS_GAS("cs_gas_grenade", 36, 10, 1.12F, 4.5, 1.0F, 0.0, -1, 28.0F),
    M18_SMOKE("m18_smoke", 36, 10, 1.12F, 4.5, 0.0F, 0.0, -1, 24.0F),
    M18_SMOKE_GREEN("m18_smoke_green", 36, 10, 1.12F, 4.5, 0.0F, 0.0, -1, 24.0F),
    M18_SMOKE_RED("m18_smoke_red", 36, 10, 1.12F, 4.5, 0.0F, 0.0, -1, 24.0F),
    RDG2B_SMOKE("rdg2b_smoke", 20, 6, 1.15F, 4.0, 0.0F, 0.0, -1, 22.0F),
    DECOY("decoy_grenade", 24, 6, 1.18F, 0.0, 0.0F, 0.0, -1, 72.0F);

    public final String id;
    public final ResourceLocation noiseKind;
    public final int fuseTicks;
    public final int trapFuseTicks;
    public final float throwSpeed;
    public final double radius;
    public final float maxDamage;
    public final double glassRadius;
    /** {@code -1} = never impact-detonate, {@code 0} = impact always, {@code > 0} = arming ticks before impact trigger. */
    public final int impactArmTicks;
    public final float noiseLoudness;

    OrdnanceSpec(
            String id, int fuseTicks, int trapFuseTicks, float throwSpeed, double radius,
            float maxDamage, double glassRadius, int impactArmTicks, float noiseLoudness) {
        this.id = id;
        this.noiseKind = ApocGear.id(id);
        this.fuseTicks = fuseTicks;
        this.trapFuseTicks = trapFuseTicks;
        this.throwSpeed = throwSpeed;
        this.radius = radius;
        this.maxDamage = maxDamage;
        this.glassRadius = glassRadius;
        this.impactArmTicks = impactArmTicks;
        this.noiseLoudness = noiseLoudness;
    }

    public boolean isIncendiaryPool() {
        return this == MOLOTOV;
    }

    public boolean isThermite() {
        return this == THERMITE;
    }

    public boolean isWhitePhosphorus() {
        return this == M15_WP;
    }

    public boolean isFlashbang() {
        return this == M84_FLASHBANG || this == ZARYA3_FLASHBANG || this == NINE_BANG;
    }

    public boolean isMultiBang() {
        return this == NINE_BANG;
    }

    public boolean isStinger() {
        return this == STINGER;
    }

    public boolean isSmokeOrGas() {
        return this == CS_GAS || this == M18_SMOKE || this == M18_SMOKE_GREEN
                || this == M18_SMOKE_RED || this == RDG2B_SMOKE;
    }

    public boolean isDecoy() {
        return this == DECOY;
    }

    public int cloudDurationTicks() {
        return switch (this) {
            case M18_SMOKE, M18_SMOKE_GREEN, M18_SMOKE_RED -> 400;
            case RDG2B_SMOKE -> 300;
            case CS_GAS -> 320;
            case M15_WP -> 320;
            default -> 200;
        };
    }

    public HazardZoneEntity.Kind hazardKind() {
        return switch (this) {
            case M18_SMOKE -> HazardZoneEntity.Kind.SMOKE_WHITE;
            case M18_SMOKE_GREEN -> HazardZoneEntity.Kind.SMOKE_GREEN;
            case M18_SMOKE_RED -> HazardZoneEntity.Kind.SMOKE_RED;
            case RDG2B_SMOKE -> HazardZoneEntity.Kind.SMOKE_GREY;
            case CS_GAS -> HazardZoneEntity.Kind.CS_GAS;
            case M15_WP -> HazardZoneEntity.Kind.WHITE_PHOSPHORUS;
            default -> HazardZoneEntity.Kind.FIRE;
        };
    }

    public static OrdnanceSpec fromStack(ItemStack stack) {
        if (stack.getItem() instanceof ThrowableOrdnanceItem item) {
            return item.spec();
        }
        return M67;
    }

    public static OrdnanceSpec byId(String id) {
        for (OrdnanceSpec spec : values()) {
            if (spec.id.equals(id)) return spec;
        }
        return M67;
    }
}
