package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Lying on a surgery bed ({@link SurgeryBedSeat}). Not vanilla's sleep: the night does not pass, nor the screen darken.
 * The pose is forced on both sides, as each client works out the pose of every player it sees; which way the model lies
 * is the mixin's ({@code LivingEntityMixin}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Lying {
    /** Wide enough to be looked at, to be treated; vanilla's sleeper is a fifth of a block. */
    private static final EntityDimensions SIZE = EntityDimensions.fixed(1, 0.5f).withEyeHeight(0.3f);

    private Lying() {}

    /** Whether {@code player} is. Either side. */
    public static boolean is(Player player) {
        return SurgeryBedSeat.of(player) != null;
    }

    @SubscribeEvent
    static void hold(PlayerTickEvent.Pre event) {
        pose(event.getEntity());
    }

    @SubscribeEvent
    static void holdAfter(PlayerTickEvent.Post event) {
        pose(event.getEntity());
    }

    private static void pose(Player player) {
        if (is(player)) {
            player.setForcedPose(Pose.SLEEPING);
            player.setPose(Pose.SLEEPING);
        } else if (player.getForcedPose() == Pose.SLEEPING) {
            player.setForcedPose(null);
            // Vanilla leaves the pose as it is where not even a crawl fits.
            player.setPose(Pose.STANDING);
        }
    }

    @SubscribeEvent
    static void size(EntityEvent.Size event) {
        if (event.getPose() == Pose.SLEEPING && event.getEntity() instanceof Player player && is(player)) event.setNewSize(SIZE);
    }

    /** Up before the player is saved, or the save would have them riding something that is not. */
    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (is(event.getEntity())) event.getEntity().stopRiding();
    }
}
