package dev.apoc.medical.drug;

import dev.apoc.lib.data.Milestones;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.net.BodyState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Surgery (#135; design doc, medical; decision 69): a surgery kit ({@link MedicalTags#SURGERY_KITS}) used on someone lying
 * on a surgery bed ({@link Lying}), by themselves or anyone near. Besides what the kit does anywhere (a part's fracture
 * and heavy bleeding, a lethal wound's drain stopped), it brings back a part at zero, which nothing else does, and ends
 * the lethal wound (on the chest). Off a bed a kit cannot. The bed does nothing by itself: dragging a kit onto the part on
 * the medical screen, holding one in hand, or the screen's surgery button (a charge of the first kit in the presser's
 * inventory, {@link Treatments#operate}) all spend a charge of a kit, as any use of it does ({@link Drugs#administer}).
 */
public final class Surgery {
    /** The action posted before the surgery button's use. */
    public static final ResourceLocation ACTION = ApocMedical.id("operate");

    private Surgery() {}

    /** Whether there is anything to operate on: a part at zero (not the head), or the chest of a lethal wound. */
    public static boolean needed(Part part, BodyState.PartState state, boolean lethal) {
        return part == Part.CHEST && lethal || part != Part.HEAD && state.disabled();
    }

    /** Whether {@code item} is a surgery kit. Either side: item tags reach the clients. */
    public static boolean kit(Item item) {
        return item.builtInRegistryHolder().is(MedicalTags.SURGERY_KITS);
    }

    public static boolean kit(ItemStack stack) {
        return !stack.isEmpty() && stack.is(MedicalTags.SURGERY_KITS);
    }

    /** The part is an ordinary heavily hurt one again, with at least a tenth back. */
    static void operate(LivingEntity patient, Part part) {
        if (part == Part.CHEST) Downed.operate(patient);
        Body body = Reconciler.settle(patient);
        body.set(part, Math.max(body.hp(part), body.max(part) * Downed.REVIVED_CHEST));
        Bodies.apply(patient, body);
        if (patient instanceof ServerPlayer player) Milestones.grant(player, Firsts.SURGERY);
    }
}
