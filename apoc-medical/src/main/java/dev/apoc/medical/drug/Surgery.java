package dev.apoc.medical.drug;

import dev.apoc.lib.data.Milestones;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.net.BodyState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Surgery at a surgery bed (#135; design doc, medical): on oneself, a part at a time, from the medical screen the bed
 * opens. It brings back a disabled part, which nothing else does, and ends the lethal wound (on the chest). It runs as a
 * use from the screen does ({@link Treatments#operate}).
 */
public final class Surgery {
    /** The action posted before it. */
    public static final ResourceLocation ACTION = ApocMedical.id("operate");

    private Surgery() {}

    /** Whether there is anything to operate on: a disabled part, or the chest of a lethal wound. */
    public static boolean needed(Part part, BodyState.PartState state, boolean lethal) {
        return part == Part.CHEST && lethal || part != Part.HEAD && state.disabled();
    }

    /** Whether {@code player} has a surgery bed at {@code bed} within reach. */
    public static boolean atBed(Player player, BlockPos bed) {
        return player.canInteractWithBlock(bed, 1) && player.level().getBlockState(bed).is(MedicalItems.SURGERY_BED);
    }

    /** The part is an ordinary heavily hurt one again, with at least a tenth back. */
    static void operate(ServerPlayer patient, Part part) {
        if (part == Part.CHEST) Downed.operate(patient);
        Body body = Reconciler.settle(patient);
        body.set(part, Math.max(body.hp(part), body.max(part) * Downed.REVIVED_CHEST));
        Bodies.apply(patient, body);
        Milestones.grant(patient, Firsts.SURGERY);
    }
}
