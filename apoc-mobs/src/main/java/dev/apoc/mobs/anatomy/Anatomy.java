package dev.apoc.mobs.anatomy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.phys.Vec3;

/**
 * Where an entity's core and limbs are, and how much they take: {@code data/<namespace>/apoc_mobs/anatomy/<name>.json}
 * (design doc, mobs: the core, parts and severing). Death stays vanilla health's; this only books hits beside it. Any
 * entity can have one (the pack gives third-party infected a core this way); limbs only make a difference to this mod's
 * own infected, whose bodies know how to crawl and bite.
 *
 * @param entities    the entity types it is for
 * @param core        the core
 * @param limbs       the arms and legs, if they are booked
 * @param coreFactors how much of a core hit's damage the core loses, by kind of blow
 * @param limbFactors how much of a limb hit's damage the limb loses, by kind of blow
 */
public record Anatomy(List<ResourceLocation> entities, Core core, Optional<Limbs> limbs, Factors coreFactors, Factors limbFactors) {
    /** Piercing goes for the core: half again. */
    public static final Factors DEFAULT_CORE_FACTORS = new Factors(1.0F, 1.5F, 1.0F, 1.0F);
    /** Blades and blunt blows land in full; points and blows of no kind, by half. */
    public static final Factors DEFAULT_LIMB_FACTORS = new Factors(1.0F, 0.5F, 1.0F, 0.5F);

    public static final Codec<Anatomy> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("entities").forGetter(Anatomy::entities),
            Core.CODEC.fieldOf("core").forGetter(Anatomy::core),
            Limbs.CODEC.optionalFieldOf("limbs").forGetter(Anatomy::limbs),
            Factors.CODEC.optionalFieldOf("core_factors", DEFAULT_CORE_FACTORS).forGetter(Anatomy::coreFactors),
            Factors.CODEC.optionalFieldOf("limb_factors", DEFAULT_LIMB_FACTORS).forGetter(Anatomy::limbFactors)
    ).apply(i, Anatomy::new));

    /**
     * The core: a small box in the forehead. Positions are in blocks at scale 1, along the entity's facing: x to its
     * right, y up, z forward.
     *
     * @param health      how much it takes before it shatters, killing at once
     * @param multiplier  what a core hit's damage is multiplied by (design doc: ×2)
     * @param meleeCharge how charged a melee blow must be to strike the core (vanilla's attack strength, 0–1); a weaker
     *                    one that lands there counts as a body hit
     * @param neck        the head's pivot, from the feet, along the body's facing
     * @param offset      the core's centre from the pivot, along the head's facing (it turns and nods with the head)
     * @param size        the box's edge
     */
    public record Core(float health, float multiplier, float meleeCharge, Vec3 neck, Vec3 offset, float size) {
        public static final Codec<Core> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_FLOAT.fieldOf("health").forGetter(Core::health),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("multiplier", 2.0F).forGetter(Core::multiplier),
                Codec.floatRange(0, 1).optionalFieldOf("melee_charge", 0.9F).forGetter(Core::meleeCharge),
                Vec3.CODEC.optionalFieldOf("neck", new Vec3(0, 1.5, 0)).forGetter(Core::neck),
                Vec3.CODEC.optionalFieldOf("offset", new Vec3(0, 0.33, 0.2)).forGetter(Core::offset),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("size", 0.3F).forGetter(Core::size)
        ).apply(i, Core::new));
    }

    /**
     * The arms and legs (design doc: arms are the body's sides, legs the lower part). Where a hit lands is read off the
     * bounding box: below {@code legTop} of its height it is a leg; up to three quarters of it, further out to the side
     * than {@code armFrom} of its width, an arm; anything else is the trunk.
     *
     * @param arm     an arm's health
     * @param leg     a leg's health
     * @param legTop  the top of the legs, as a share of the box's height
     * @param armFrom where the arms start, as a share of the box's width from the middle
     */
    public record Limbs(float arm, float leg, float legTop, float armFrom) {
        public static final Codec<Limbs> CODEC = RecordCodecBuilder.<Limbs>create(i -> i.group(
                ExtraCodecs.POSITIVE_FLOAT.fieldOf("arm").forGetter(Limbs::arm),
                ExtraCodecs.POSITIVE_FLOAT.fieldOf("leg").forGetter(Limbs::leg),
                Codec.floatRange(0, 1).optionalFieldOf("leg_top", 0.375F).forGetter(Limbs::legTop),
                Codec.floatRange(0, 0.5F).optionalFieldOf("arm_from", 0.375F).forGetter(Limbs::armFrom)
        ).apply(i, Limbs::new)).validate(l -> l.legTop() < 0.75F ? DataResult.success(l)
                : DataResult.error(() -> "leg_top " + l.legTop() + " reaches the head (0.75)"));

        public float health(Limb limb) {
            return limb.isArm() ? arm : leg;
        }
    }

    /** A share of the damage for each kind of blow. */
    public record Factors(float slashing, float piercing, float blunt, float none) {
        public static final Codec<Factors> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 100).optionalFieldOf("slashing", 1.0F).forGetter(Factors::slashing),
                Codec.floatRange(0, 100).optionalFieldOf("piercing", 1.0F).forGetter(Factors::piercing),
                Codec.floatRange(0, 100).optionalFieldOf("blunt", 1.0F).forGetter(Factors::blunt),
                Codec.floatRange(0, 100).optionalFieldOf("none", 1.0F).forGetter(Factors::none)
        ).apply(i, Factors::new));

        public float of(DamageCategory category) {
            return switch (category) {
                case SLASHING -> slashing;
                case PIERCING -> piercing;
                case BLUNT -> blunt;
                case NONE -> none;
            };
        }
    }
}
