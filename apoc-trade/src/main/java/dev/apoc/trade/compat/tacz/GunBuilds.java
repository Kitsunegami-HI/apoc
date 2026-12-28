package dev.apoc.trade.compat.tacz;

import com.tacz.guns.api.DefaultAssets;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.util.AttachmentDataUtils;
import dev.apoc.trade.commission.GunSpec;
import dev.apoc.trade.compat.GunMods;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.entity.PartEntity;

/** What a TaCZ gun is made up of, and which hits of one were to the head. Loaded only when it is installed. */
public final class GunBuilds {
    private GunBuilds() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GunBuilds::onHit);
    }

    /** Told before the damage is done, so before whoever it kills dies. */
    private static void onHit(EntityHurtByGunEvent.Pre event) {
        // Struck in a piece of its body (an infected lying there), it is hit all the same.
        Entity struck = event.getHurtEntity() instanceof PartEntity<?> part ? part.getParent() : event.getHurtEntity();
        if (event.getLogicalSide().isServer() && struck instanceof LivingEntity victim) GunMods.hit(victim, event.isHeadShot());
    }

    public static Optional<GunSpec.Build> of(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return Optional.empty();
        ResourceLocation id = gun.getGunId(stack);
        return TimelessAPI.getCommonGunIndex(id).map(index -> {
            Map<String, ResourceLocation> attachments = new HashMap<>();
            for (AttachmentType type : AttachmentType.values()) {
                if (type == AttachmentType.NONE) continue;
                ResourceLocation fitted = gun.getAttachmentId(stack, type);
                if (DefaultAssets.isEmptyAttachmentId(fitted)) fitted = gun.getBuiltInAttachmentId(stack, type);
                if (!DefaultAssets.isEmptyAttachmentId(fitted)) attachments.put(type.getSerializedName(), fitted);
            }
            return new GunSpec.Build(id, index.getType(), attachments, AttachmentDataUtils.getAmmoCountWithAttachment(stack, index.getGunData()));
        });
    }

    public static Optional<Component> gunName(ResourceLocation id) {
        return TimelessAPI.getCommonGunIndex(id).map(i -> Component.translatable(i.getPojo().getName()));
    }

    public static Optional<Component> attachmentName(ResourceLocation id) {
        return TimelessAPI.getCommonAttachmentIndex(id).map(i -> Component.translatable(i.getPojo().getName()));
    }
}
