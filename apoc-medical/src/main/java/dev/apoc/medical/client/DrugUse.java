package dev.apoc.medical.client;

import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.DrugItem;
import dev.apoc.medical.drug.DrugMotion;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.UseClock;
import javax.annotation.Nullable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * A drug being used with one of apoc-medical's own motions (#132), as the client sees it on any living entity: which
 * motion, how far along (0–1), and in which hand. Vanilla's own motions (eat, drink) and anything else are left to
 * vanilla.
 *
 * @param itemArm the arm holding the drug
 */
record DrugUse(Drug.Animation animation, float progress, InteractionHand hand, HumanoidArm itemArm) {
    /** The use under way, or null when the entity is not using a drug with a motion of apoc-medical's own. */
    static @Nullable DrugUse of(LivingEntity entity, float partialTick) {
        if (!entity.isUsingItem() || entity.getUseItemRemainingTicks() <= 0) return null;
        ItemStack stack = entity.getUseItem();
        if (!(stack.getItem() instanceof DrugItem item)) return null;
        DrugSync.Info info = DrugSync.info(item);
        if (info == null || !info.animation().custom()) return null;
        int length = UseClock.length(entity, stack.getUseDuration(entity));
        float progress = DrugMotion.progress(length, entity.getUseItemRemainingTicks(), partialTick);
        InteractionHand hand = entity.getUsedItemHand();
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? entity.getMainArm() : entity.getMainArm().getOpposite();
        return new DrugUse(info.animation(), progress, hand, arm);
    }

    /**
     * The use of a drug from the medical screen under way (#135), or null: for the arms' motion in third person only, as
     * the drug is in no hand.
     */
    static @Nullable DrugUse fromScreen(LivingEntity entity, float partialTick) {
        ClientTreatment.Use use = ClientTreatment.use(entity.getId());
        DrugSync.Info info = use == null ? null : DrugSync.info(use.under().item());
        if (info == null || !info.animation().custom()) return null;
        return new DrugUse(info.animation(), use.progress(partialTick), InteractionHand.MAIN_HAND, entity.getMainArm());
    }

    float phase() {
        return DrugMotion.phase(animation, progress);
    }

    float pulse() {
        return DrugMotion.pulse(animation, progress);
    }

    /** The hand going up to the mouth (pill): 0 down, 1 there, by four tenths of the way. */
    float raise() {
        return DrugMotion.ease(progress, 0, 0.4f);
    }
}
