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
 * @param limbs       the head, arms and legs, if they are booked and can come off
 * @param coreFactors how much of a core hit's damage the core loses, by kind of blow
 * @param limbFactors how much of a limb hit's damage the limb loses, by kind of blow (how hard it is struck off is another
 *                    matter: {@link Part})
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
     * @param cover       how much what is before it takes before it lies open, a window; 0 for nothing. What of a round goes
     *                    through armour goes through it
     */
    public record Core(float health, float multiplier, float meleeCharge, Vec3 neck, Vec3 offset, float size, float cover) {
        public static final Codec<Core> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.POSITIVE_FLOAT.fieldOf("health").forGetter(Core::health),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("multiplier", 2.0F).forGetter(Core::multiplier),
                Codec.floatRange(0, 1).optionalFieldOf("melee_charge", 0.9F).forGetter(Core::meleeCharge),
                Vec3.CODEC.optionalFieldOf("neck", new Vec3(0, 1.5, 0)).forGetter(Core::neck),
                Vec3.CODEC.optionalFieldOf("offset", new Vec3(0, 0.33, 0.2)).forGetter(Core::offset),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("size", 0.3F).forGetter(Core::size),
                Codec.floatRange(0, 1000).optionalFieldOf("cover", 0F).forGetter(Core::cover)
        ).apply(i, Core::new));
    }

    /**
     * What a part takes, and what takes it off. The weight of a blow is the damage it does after armour times what the
     * weapon is worth against a limb (the lib's {@code Severing}), with all that one shot lands on the part in it.
     *
     * @param health how much it takes before there is nothing left of it
     * @param sever  a blow of this many times its health takes it off, if that blow emptied it or it was empty before; a
     *               lighter one leaves it hanging, crippled
     * @param burst  a blow of this many times its health bursts it, whatever was left of it
     */
    public record Part(float health, float sever, float burst) {
        public static final float SEVER = 0.6F, BURST = 2.5F;
        public static final Codec<Part> CODEC = RecordCodecBuilder.<Part>create(i -> i.group(
                ExtraCodecs.POSITIVE_FLOAT.fieldOf("health").forGetter(Part::health),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("sever", SEVER).forGetter(Part::sever),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("burst", BURST).forGetter(Part::burst)
        ).apply(i, Part::new)).validate(p -> p.sever() <= p.burst() ? DataResult.success(p)
                : DataResult.error(() -> "sever " + p.sever() + " is more than burst " + p.burst()));
    }

    /**
     * The parts that come off. Where a hit lands is read off the bounding box: above three quarters of its height it is
     * the head (the core apart); below {@code legTop} of it a leg; in between, further out to the side than
     * {@code armFrom} of its width, an arm; anything else is the trunk, which never comes off but bursts, all of the body
     * with it.
     *
     * @param arm        an arm
     * @param rightArm   the right arm, where it is not as the left
     * @param leg        a leg
     * @param head       the head: the body dies with it
     * @param trunkBurst a blow to the trunk of this many times the body's full health bursts it
     * @param legTop     the top of the legs, as a share of the box's height
     * @param armFrom    where the arms start, as a share of the box's width from the middle
     */
    public record Limbs(Part arm, Optional<Part> rightArm, Part leg, Part head, float trunkBurst, float legTop, float armFrom) {
        public static final Codec<Limbs> CODEC = RecordCodecBuilder.<Limbs>create(i -> i.group(
                Part.CODEC.fieldOf("arm").forGetter(Limbs::arm),
                Part.CODEC.optionalFieldOf("right_arm").forGetter(Limbs::rightArm),
                Part.CODEC.fieldOf("leg").forGetter(Limbs::leg),
                Part.CODEC.fieldOf("head").forGetter(Limbs::head),
                ExtraCodecs.POSITIVE_FLOAT.optionalFieldOf("trunk_burst", Part.BURST).forGetter(Limbs::trunkBurst),
                Codec.floatRange(0, 1).optionalFieldOf("leg_top", 0.375F).forGetter(Limbs::legTop),
                Codec.floatRange(0, 0.5F).optionalFieldOf("arm_from", 0.375F).forGetter(Limbs::armFrom)
        ).apply(i, Limbs::new)).validate(l -> l.legTop() < 0.75F ? DataResult.success(l)
                : DataResult.error(() -> "leg_top " + l.legTop() + " reaches the head (0.75)"));

        public Part part(Limb limb) {
            return switch (limb) {
                case HEAD -> head;
                case RIGHT_ARM -> rightArm.orElse(arm);
                case LEFT_ARM -> arm;
                case RIGHT_LEG, LEFT_LEG -> leg;
            };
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
