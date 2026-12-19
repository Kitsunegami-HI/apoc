package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Injuries, doses and the downed state. Provided by apoc-medical. Without it there are no injuries or doses: a call
 * applies the vanilla effect the caller wrote as its fallback, if any, and nobody is ever downed.
 */
public interface MedicalApi {
    /** Down and waiting for rescue: not dead, no corpse yet. */
    boolean isDowned(LivingEntity entity);

    /**
     * Out cold (lib 1.25.0): in a dying coma (down, the head at zero) or blacked out a while (from pain, say). One out
     * cold neither moves nor acts. False without apoc-medical.
     */
    default boolean isOut(LivingEntity entity) {
        return false;
    }

    /**
     * Adds an injury.
     *
     * @param injury   which (an id apoc-medical knows, such as a bleed or a fracture)
     * @param severity how bad, 0–1
     * @param fallback what to apply instead when apoc-medical is not installed; null for nothing
     */
    void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback);

    /**
     * Adds to a dose the body keeps count of (miasma, radiation-like exposure, a drug).
     *
     * @param fallback what to apply instead when apoc-medical is not installed; null for nothing
     */
    void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback);

    /**
     * {@code rescuer}, not a player (a companion, say), helps {@code downed} up this tick, as a player holding the use key on
     * them does: call it each tick it keeps at it, near them and seeing them (lib 1.23.0).
     *
     * @return whether it counts: they are down or fainted, and it may help (up itself, near enough, seeing them)
     */
    default boolean help(LivingEntity rescuer, LivingEntity downed) {
        return false;
    }

    /**
     * {@code user}, not a player (a companion), is at a use of a medical item on {@code patient} this tick, between
     * {@link #plan(LivingEntity, LivingEntity, ItemStack)} and {@link #use(LivingEntity, LivingEntity, ItemStack)} (lib
     * 1.37.0): call it each tick she keeps at it, near them. While anyone is at a use on one down or out cold, their downed
     * clock stands still, as while they are helped up; and they count as {@link #tended}.
     *
     * @return whether it counts: {@code patient} has a body, is not {@code user}, and is near enough to treat
     */
    default boolean tend(LivingEntity user, LivingEntity patient) {
        return false;
    }

    /**
     * Whether someone else is at a use of a medical item on {@code patient} now (lib 1.37.0): a player from the medical
     * screen (surgery too), or one not a player who {@link #tend tends} them. False without apoc-medical.
     */
    default boolean tended(LivingEntity patient) {
        return false;
    }

    /**
     * Whether {@code user}'s use of {@code drug} on {@code patient} now, as {@link #plan(LivingEntity, LivingEntity, ItemStack)}
     * would have it, stops or holds back bleeding of theirs (lib 1.37.0): it goes on a part with a bleed it treats, takes
     * off or holds back. So one who gets one down up can stop their bleeding first. False when the use would not happen,
     * and without apoc-medical.
     */
    default boolean stopsBleeding(LivingEntity user, LivingEntity patient, ItemStack drug) {
        return false;
    }

    /**
     * A medical item's use by a non-player on itself (lib 1.23.0): how long it takes, in ticks, and how it is done
     * ({@code wrap}, {@code tighten}, {@code splint}, {@code pill}, {@code drink}, {@code eat}, {@code kit}, {@code inject}, {@code none}).
     */
    record Use(int ticks, String motion) {}

    /** Whether {@code user}, not a player, would use {@code drug} on itself now (there is something for it to treat), and how; null for no. */
    default @Nullable Use plan(LivingEntity user, ItemStack drug) {
        return null;
    }

    /**
     * {@code user}, not a player, uses {@code drug} on itself, as finishing the item's use does for a player (the caller
     * takes the time {@link #plan} gave). Whether it was used; the stack is not shrunk (the caller does that).
     */
    default boolean use(LivingEntity user, ItemStack drug) {
        return false;
    }

    /**
     * Whether {@code user}, not a player (a companion), would use {@code drug} on {@code patient} now, and how (lib 1.26.0):
     * {@code patient} a player or a non-player with a body, or {@code user} itself (as {@link #plan(LivingEntity, ItemStack)}).
     * Null for no: nothing on them for it to treat.
     */
    default @Nullable Use plan(LivingEntity user, LivingEntity patient, ItemStack drug) {
        return user == patient ? plan(user, drug) : null;
    }

    /**
     * {@code user}, not a player, uses {@code drug} on {@code patient} (lib 1.26.0), as a player using it on them from the
     * medical screen does once the use is done (the caller takes the time {@link #plan(LivingEntity, LivingEntity, ItemStack)}
     * gave): near them and seeing them. Whether it was used; the stack is not shrunk (the caller does that).
     */
    default boolean use(LivingEntity user, LivingEntity patient, ItemStack drug) {
        return user == patient && use(user, drug);
    }

    /**
     * Held (lib 1.27.0): one with a body whose death was called off ({@code DownedEvent.Dying} cancelled: a hired
     * companion's 待救, waiting to be rescued). Held, it lies where it is, down and still, out of every clock (nothing runs
     * out), and takes no harm; it is not got up by hand. A surgery kit held on it as getting one up is (for the kit's
     * time, a charge spent) while it lies on a surgery bed ({@link #onSurgeryBed}; lib 1.31.0: off a bed a kit does
     * nothing, and the bed alone does nothing either) brings it round, up with a lethal wound ({@code DownedEvent.Revive});
     * so do {@link #release} and {@link #extracted}, without the wound, and {@link #bringRound} (lib 1.33.0), whole.
     * {@link #isDowned} holds for it too. False without apoc-medical.
     */
    default boolean isHeld(LivingEntity entity) {
        return false;
    }

    /**
     * Brings one {@link #isHeld held} round without a rescue (lib 1.27.0): up, every part heavily hurt, no lethal wound (a
     * companion revived aboard). Posts {@code DownedEvent.Revive} with no rescuer. Nothing for one not held, or without
     * apoc-medical.
     */
    default void release(LivingEntity entity) {}

    /**
     * How {@code rescuer}, not a player (a companion), would bring one {@link #isHeld held} round with {@code kit} (lib
     * 1.29.0): the kit's use time, in ticks, as a player holding it on them takes, and its motion ({@code kit}). Null for no:
     * {@code held} is not held, or does not lie on a surgery bed (lib 1.31.0, {@link #onSurgeryBed}), {@code kit} is no
     * surgery kit, or the rescue is not hers (she is down herself, or, by apoc-medical's squad rule, not of their squad).
     * Whether she is near enough and sees them is {@link #rescue}'s.
     */
    default @Nullable Use planRescue(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        return null;
    }

    /**
     * {@code rescuer}, not a player (a companion), holds the surgery kit {@code kit} on one {@link #isHeld held} this tick, as
     * a player holding the use key on them with a kit in hand does (lib 1.29.0): call it each tick she keeps at it, near
     * them and seeing them. By the player's clock: the first rescuer's kit's use time, rescuers adding up, players and not.
     * Once it is done they are brought round as a player brings them ({@code DownedEvent.Revive} naming the first rescuer),
     * and a charge of the first rescuer's kit is spent: for one not a player, of {@code kit} as she last handed it in,
     * changed where it lies (the caller writes it back wherever it keeps it). False without apoc-medical.
     *
     * @return whether it counts: {@link #planRescue} would say how, and she is near enough and sees them
     */
    default boolean rescue(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        return false;
    }

    /**
     * What a paid treatment would mend on {@code patient} now (lib 1.30.0; design doc: trade, 治疗, the nun's and the ark
     * infirmary's): the wounds to the body, all of them. The health the parts are short of, every injury on a part
     * (bleeding of any kind, a fracture, a burn, pain), every part at zero, the max health a part lost to surgery off a
     * surgery bed (lib 1.37.0) and the lethal wound. Never what is inside:
     * illnesses (seen or not yet), infection, radiation and miasma, drugs and what they leave. Empty when there is
     * nothing of that, for one without a body or who is down (held too: got up first, or brought round by
     * {@link #bringRound}), and without apoc-medical. Server side.
     */
    default Optional<Treatment> treatment(LivingEntity patient) {
        return Optional.empty();
    }

    /**
     * Mends at once what {@link #treatment} lists on {@code patient} (lib 1.30.0): every part's max health whole again (lib
     * 1.37.0) and the part full, no injury on any, no lethal wound; what is inside stays as it was. Whether there was anything to mend. Server side; nothing without
     * apoc-medical.
     */
    default boolean treat(LivingEntity patient) {
        return false;
    }

    /**
     * What a paid treatment that brings {@code patient} round would mend (lib 1.33.0; the lead, 2026-12-19: the nun treats
     * the dying too): for one {@link #isDowned down}, {@link #isHeld held} too, what is wrong with the body, counted as
     * {@link #treatment} counts it for one up (the health the parts are short of, every injury, every part at zero, the
     * lethal wound) and a line for each hurt part. Never what is inside. Present for anyone down, even with nothing
     * counted; empty for one up (that is {@link #treatment}'s), dead, without a body, and without apoc-medical. Server
     * side.
     */
    default Optional<Treatment> bringingRound(LivingEntity patient) {
        return Optional.empty();
    }

    /**
     * Brings {@code patient}, {@link #isDowned down} or {@link #isHeld held}, round and mends at once what
     * {@link #bringingRound} lists (lib 1.33.0): up, every part full, no injury on any, no lethal wound; what is inside
     * stays as it was. One held is rescued by it as by a surgery kit, but up whole. Posts {@code DownedEvent.Revive} with
     * no rescuer. Whether anyone was brought round. Server side; nothing for one up, nor without apoc-medical.
     */
    default boolean bringRound(LivingEntity patient) {
        return false;
    }

    /**
     * Whether {@code entity} lies on a surgery bed (lib 1.31.0): a player who lay down on one, one laid on it (carried
     * there, down or up), or a non-player who lay down on it awake ({@link #lieOnSurgeryBed}, lib 1.32.0). Only there does
     * a surgery kit bring one {@link #isHeld held} round, or bring back a part at zero. Either side. False without
     * apoc-medical.
     */
    default boolean onSurgeryBed(LivingEntity entity) {
        return false;
    }

    /**
     * The surgery bed at {@code pos} (lib 1.32.0), either half of it: where its head is, the way from its foot to its head,
     * and whether somebody lies on it. Null where there is none, and without apoc-medical. Either side.
     */
    default @Nullable SurgeryBed surgeryBed(Level level, BlockPos pos) {
        return null;
    }

    /**
     * A surgery bed (lib 1.32.0).
     *
     * @param head   its head block
     * @param facing from its foot to its head
     * @param taken  whether somebody lies on it
     */
    record SurgeryBed(BlockPos head, Direction facing, boolean taken) {}

    /**
     * {@code entity}, a non-player with a body who is up (a companion), lies down on the surgery bed at {@code pos}, either
     * half, awake (lib 1.32.0): as a player lying down on one, along it, its head at the pillow. She stays there, up, until
     * she gets off ({@code stopRiding}), goes down there, or the bed is gone; one laid on it while down gets off once up
     * again, she does not. Whether she lies there: not if there is no bed there, somebody lies on it, she is not within
     * reach of it (5 blocks of its middle), is down, rides something or sleeps. On the server; false without apoc-medical.
     */
    default boolean lieOnSurgeryBed(LivingEntity entity, BlockPos pos) {
        return false;
    }

    /**
     * What a paid treatment would mend on someone (lib 1.30.0).
     *
     * @param missing  the health the parts are short of their full maxima, added up, in points of health (the parts'
     *                 maxima scale with the patient's max health)
     * @param wounds   how many injuries there are on the parts
     * @param disabled how many parts are at zero (an arm, a leg, the abdomen or the chest)
     * @param lethal   whether there is a lethal wound
     * @param lines    what is wrong, for the patient's owner to read: a line for each part that is hurt
     * @param reduced  how many parts have lost some of their max health (lib 1.37.0: surgery off a surgery bed takes a
     *                 share of it); the treatment gives it back
     */
    record Treatment(float missing, int wounds, int disabled, boolean lethal, List<Component> lines, int reduced) {
        public Treatment {
            lines = List.copyOf(lines);
        }

        /** As before lib 1.37.0: no part has lost any of its max health. */
        public Treatment(float missing, int wounds, int disabled, boolean lethal, List<Component> lines) {
            this(missing, wounds, disabled, lethal, lines, 0);
        }
    }

    /**
     * {@code entity} has extracted (lib 1.31.0; the lead, 2026-12-19): a player sent home from a sortie, or a companion
     * coming aboard with one. Its lethal wound and all its bleeding are gone; everything else stays (part damage,
     * fractures, pain, burns, infection, doses, illness). One down or {@link #isHeld held} is brought round as
     * {@link #release} brings one held: up, every part heavily hurt, no lethal wound, no bleeding ({@code DownedEvent.Revive}
     * with no rescuer). Call it once it has arrived. On the server; nothing without apoc-medical.
     */
    default void extracted(LivingEntity entity) {}

    MedicalApi ABSENT = new MedicalApi() {
        @Override
        public boolean isDowned(LivingEntity entity) {
            return false;
        }

        @Override
        public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {
            if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
        }

        @Override
        public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {
            if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
        }
    };
    ServiceKey<MedicalApi> KEY = new ServiceKey<>(ApocLib.id("medical"), MedicalApi.class, ABSENT);

    static MedicalApi get() {
        return ApocServices.get(KEY);
    }
}
