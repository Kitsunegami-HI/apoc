package dev.apoc.facility.weapon;

import com.mojang.serialization.Codec;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.HorizontalPropBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

/** Parameterizes the three modern military ground fixed weapons sharing {@link EmplacementBlock}. */
public enum EmplacementKind implements StringRepresentable {
    GRENADE_LAUNCHER("grenade_launcher", HorizontalPropBlock.ShapePreset.HEAVY_MG,
            new Vec3(0.5, 19.6 / 16, 0.5), 19.0 / 16, 0.0, 5.4 / 16, 0.0F),
    MORTAR("mortar", HorizontalPropBlock.ShapePreset.MORTAR,
            new Vec3(0.5, 4.0 / 16, 0.5), 18.0 / 16, 0.0, 0.0, -62.0F),
    RECOILLESS_RIFLE("recoilless_rifle", HorizontalPropBlock.ShapePreset.HEAVY_MG,
            new Vec3(0.5, 19.6 / 16, 0.5), 22.0 / 16, 14.0 / 16, 4.8 / 16, 0.0F);

    public static final Codec<EmplacementKind> CODEC = StringRepresentable.fromEnum(EmplacementKind::values);
    public static final float MORTAR_VIEW_UP = 30.0F;
    public static final float MORTAR_VIEW_DOWN = 15.0F;

    private final String id;
    private final HorizontalPropBlock.ShapePreset preset;
    private final Vec3 pivot;
    private final double barrel;
    private final double breechBack;
    private final double sights;
    private final float defaultPitch;
    private final ResourceLocation noiseId;

    EmplacementKind(String id, HorizontalPropBlock.ShapePreset preset, Vec3 pivot,
                    double barrel, double breechBack, double sights, float defaultPitch) {
        this.id = id;
        this.preset = preset;
        this.pivot = pivot;
        this.barrel = barrel;
        this.breechBack = breechBack;
        this.sights = sights;
        this.defaultPitch = defaultPitch;
        this.noiseId = ApocFacility.id(id);
    }

    @Override
    public String getSerializedName() {
        return id;
    }

    public HorizontalPropBlock.ShapePreset preset() {
        return preset;
    }

    public Vec3 pivot() {
        return pivot;
    }

    public double barrel() {
        return barrel;
    }

    public double breechBack() {
        return breechBack;
    }

    public double sights() {
        return sights;
    }

    public float defaultPitch() {
        return defaultPitch;
    }

    public ResourceLocation noiseId() {
        return noiseId;
    }

    public int ammoMin() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherAmmoMin();
            case MORTAR -> FacilityConfig.mortarAmmoMin();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessAmmoMin();
        };
    }

    public int ammoMax() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherAmmoMax();
            case MORTAR -> FacilityConfig.mortarAmmoMax();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessAmmoMax();
        };
    }

    public float rate() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherRate();
            case MORTAR -> FacilityConfig.mortarRate();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessRate();
        };
    }

    public double speed() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherSpeed();
            case MORTAR -> FacilityConfig.mortarSpeed();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessSpeed();
        };
    }

    /** What is left of a round's speed after each tick it flies. */
    public double drag() {
        return switch (this) {
            case GRENADE_LAUNCHER -> 0.99;
            case MORTAR -> 1.0;
            case RECOILLESS_RIFLE -> 0.995;
        };
    }

    /** How much faster a round falls each tick it flies, in blocks a tick. */
    public double gravity() {
        return switch (this) {
            case GRENADE_LAUNCHER -> 0.04;
            case MORTAR -> 0.05;
            case RECOILLESS_RIFLE -> 0.008;
        };
    }

    public float arc() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherArc();
            case MORTAR -> FacilityConfig.mortarArc();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessArc();
        };
    }

    public float minPitch() {
        return switch (this) {
            case GRENADE_LAUNCHER -> -FacilityConfig.grenadeLauncherUp();
            case MORTAR -> -MORTAR_VIEW_UP;
            case RECOILLESS_RIFLE -> -FacilityConfig.recoillessUp();
        };
    }

    public float maxPitch() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherDown();
            case MORTAR -> MORTAR_VIEW_DOWN;
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessDown();
        };
    }

    public float recoil() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherRecoil();
            case MORTAR -> FacilityConfig.mortarRecoil();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessRecoil();
        };
    }

    public float noise() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FacilityConfig.grenadeLauncherNoise();
            case MORTAR -> FacilityConfig.mortarNoise();
            case RECOILLESS_RIFLE -> FacilityConfig.recoillessNoise();
        };
    }

    public SoundEvent fireSound() {
        return switch (this) {
            case GRENADE_LAUNCHER -> FixedWeapons.GRENADE_FIRE.get();
            case MORTAR -> FixedWeapons.MORTAR_FIRE.get();
            case RECOILLESS_RIFLE -> FixedWeapons.RECOILLESS_FIRE.get();
        };
    }
}
