package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.downed.Carry;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.net.CarryPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The use key while carrying someone ({@link Carry}): on a surgery bed it lays them there; sneaking, anywhere else, it puts
 * them down. Each once a press: holding the key (vanilla repeats it every four ticks) does no more until it is let go, so
 * a sneaking pick-up held on is not a putting-down a moment later. Otherwise the key is the hand's as ever (a pistol).
 */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class CarryInput {
    /** A carry action was taken on this press: nothing more until the key is let go. */
    private static boolean pressed;

    private CarryInput() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void use(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (!event.isUseItem() || player == null || mc.level == null) return;
        HitResult hit = mc.hitResult;
        if (Carry.carried(player) == null) {
            // Sneaking onto one down: a pick-up (the server's, by the use on them); the press is spent on it.
            if (player.isShiftKeyDown() && hit instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity target && Downed.is(target)) pressed = true;
            return;
        }
        boolean bed = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockState(b.getBlockPos()).getBlock() instanceof SurgeryBedBlock;
        if (!bed && !player.isShiftKeyDown()) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (pressed) return;
        pressed = true;
        if (bed) PacketDistributor.sendToServer(new CarryPackets.Lay(((BlockHitResult) hit).getBlockPos()));
        else PacketDistributor.sendToServer(new CarryPackets.PutDown());
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (pressed && !Minecraft.getInstance().options.keyUse.isDown()) pressed = false;
    }
}
