package dev.apoc.meme;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** A companion uses the same pose and wake-up rules as on an ordinary bed. Never mount a mob on a no-save seat. */
@EventBusSubscriber(modid = ApocMeme.MODID)
final class CompanionBath {
    private LivingEntity sleeper;
    private final Soak soak = new Soak();

    private static boolean awake(LivingEntity guest) {
        return guest.isAlive() && !MedicalApi.get().isDowned(guest) && !MedicalApi.get().isOut(guest);
    }

    boolean enter(Player carrier, BlockPos head) {
        Entity passenger = carrier.getFirstPassenger();
        if (!(passenger instanceof LivingEntity guest) || guest instanceof Player || !awake(guest)
                || !carrier.getUUID().equals(CompanionQuery.get().ownerOf(guest))) return false;
        guest.stopRiding();
        if (guest.isPassenger()) return false;
        guest.resetFallDistance();
        guest.startSleeping(head);
        guest.refreshDimensions();
        if (sleeper != null) leave(sleeper);
        sleeper = guest;
        return true;
    }

    void leave(LivingEntity entity) {
        if (sleeper != entity) return;
        soak.leave(entity);
        sleeper = null;
    }

    void empty(BlockPos head) {
        LivingEntity guest = sleeper;
        if (guest == null) return;
        leave(guest);
        if (guest.isAlive() && guest.getSleepingPos().filter(head::equals).isPresent()) guest.stopSleeping();
    }

    // Sleeping positions survive chunk saves. Reattach the timer on the first tick after loading.
    @SubscribeEvent
    static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity guest) || guest instanceof Player || !guest.isSleeping()
                || guest.level().isClientSide) return;
        BlockPos head = guest.getSleepingPos().orElse(null);
        if (head == null || !(guest.level().getBlockEntity(head) instanceof Tub tub)) return;
        if (tub.amount() == 0 || CompanionQuery.get().ownerOf(guest) == null || !awake(guest)) {
            guest.stopSleeping();
            return;
        }
        if (tub.guest.sleeper != null && tub.guest.sleeper != guest) tub.guest.leave(tub.guest.sleeper);
        tub.guest.sleeper = guest;
        if (tub.guest.soak.tick(guest) && !tub.ready()) tub.infuseCompanion(guest.getName());
    }
}
