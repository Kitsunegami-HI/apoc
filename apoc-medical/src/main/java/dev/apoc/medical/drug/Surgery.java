package dev.apoc.medical.drug;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.service.Skills;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Surgery (#135; design doc, medical; decision 69; the lead, 2026-12-19): a surgery kit ({@link MedicalTags#SURGERY_KITS})
 * used on someone by themselves or anyone near. Besides what the kit does anywhere (a part's fracture and heavy bleeding,
 * a lethal wound's drain stopped), it operates:
 *
 * <ul>
 *   <li>on someone lying on a surgery bed ({@link Lying}): it brings back a part at zero, ends the lethal wound (on the
 *   chest), and gives a part back the maximum surgery off a bed took from it;</li>
 *   <li>off a bed: it brings back an arm, a leg or the abdomen at zero as on a bed, but the part loses the kit's
 *   {@code max_loss} share of its maximum ({@link Body#reduce}: a simple suture kit more, a trauma kit less; one surgery
 *   after another on it multiply). The head and the chest go down or out instead, and only a bed does more for them.</li>
 * </ul>
 *
 * The bed does nothing by itself: dragging a kit onto the part on the medical screen, holding one in hand, or the
 * screen's surgery button on a bed (a charge of the first kit in the presser's inventory, {@link Treatments#operate}) all
 * spend a charge of a kit, as any use of it does ({@link Drugs#administer}).
 */
public final class Surgery {
    /** The action posted before the surgery button's use. */
    public static final ResourceLocation ACTION = ApocMedical.id("operate");

    /** Where a use may operate: not at all (a plain use), off a surgery bed ({@code FIELD}), or on one. */
    public enum Site {
        NONE, FIELD, BED;

        /** Where a use begun now may operate: on a bed if the patient lies on one, else off one. */
        public static Site of(boolean bed) {
            return bed ? BED : FIELD;
        }
    }

    private Surgery() {}

    /**
     * Whether there is anything to operate on there. On a surgery bed ({@code bed}): a part at zero (not the head), the
     * chest of a lethal wound, a part that lost some of its maximum to surgery off a bed, or the bleeding stump of a limb
     * that came off. Off one: an arm, a leg or the abdomen at zero.
     */
    public static boolean needed(Part part, BodyState.PartState state, boolean lethal, boolean bed) {
        // A limb that is off is not brought back: a bed stops its stump bleeding.
        if (state.severed()) return bed && state.has(Injuries.HEMORRHAGE);
        if (bed) return part == Part.CHEST && lethal || part != Part.HEAD && (state.disabled() || state.reduced());
        return (part.limb() || part == Part.ABDOMEN) && state.disabled();
    }

    /** Whether {@code item} is a surgery kit. Either side: item tags reach the clients. */
    public static boolean kit(Item item) {
        return item.builtInRegistryHolder().is(MedicalTags.SURGERY_KITS);
    }

    public static boolean kit(ItemStack stack) {
        return !stack.isEmpty() && stack.is(MedicalTags.SURGERY_KITS);
    }

    /**
     * The part is an ordinary heavily hurt one again, with at least a tenth back. On a bed the lethal wound ends (on the
     * chest) and the part's whole maximum is back; off one, a part at zero loses {@code drug}'s share of its maximum first,
     * less of it the more {@code by} has operated (lib 1.55.0 {@link Skills}).
     * A prosthetic takes the place of the limb that is off, whole.
     */
    static void operate(LivingEntity by, LivingEntity patient, Part part, Site site, Drug drug) {
        boolean bed = site == Site.BED;
        if (bed && part == Part.CHEST) Downed.operate(patient);
        Body body = Reconciler.settle(patient);
        if (drug.has(Drug.EffectTypes.PROSTHETIC)) {
            body.fit(part);
            Bodies.apply(patient, body);
            Bodies.sync(patient);
            if (patient instanceof ServerPlayer player) Milestones.grant(player, Firsts.SURGERY);
            return;
        }
        if (body.severed(part)) {
            // Closed as it should be: no burn, no more pain than there was.
            body.removeWound(part, Injuries.HEMORRHAGE);
            if (patient instanceof ServerPlayer player) Milestones.grant(player, Firsts.SURGERY);
            return;
        }
        if (bed) body.restore(part);
        else if (body.disabled(part)) body.reduce(part, (float) (drug.maxLoss() * Skills.get().times(by, Skills.SURGERY, Skills.MAX_LOSS)));
        body.set(part, Math.max(body.hp(part), body.max(part) * Downed.REVIVED_CHEST));
        Bodies.apply(patient, body);
        if (patient instanceof ServerPlayer player) Milestones.grant(player, Firsts.SURGERY);
    }
}
