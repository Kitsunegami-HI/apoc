package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.downed.Downed;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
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
 * is the mixin's ({@code LivingEntityMixin}). Only the pose a bed forced is let go when its player gets up, and not if they
 * are to lie flat out cold ({@link Downed#liesFlat}): that one is {@link Downed}'s.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Lying {
    /** Wide enough to be looked at, to be treated; vanilla's sleeper is a fifth of a block. */
    private static final EntityDimensions SIZE = EntityDimensions.fixed(1, 0.5f).withEyeHeight(0.3f);
    /** Players whose pose a bed forced, one set for each side (single player runs both in one process; see Downed). */
    private static final Set<Player> LYING_SERVER = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<Player> LYING_CLIENT = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private Lying() {}

    /** Whether {@code player} is. Either side. */
    public static boolean is(Entity player) {
        return SurgeryBedSeat.of(player) != null;
    }

    /** How long a medical item takes on {@code patient}, of the usual: less on a surgery bed, by which bed it is; 1 off one. Either side. */
    static double pace(Entity patient) {
        SurgeryBedSeat seat = SurgeryBedSeat.of(patient);
        if (seat == null) return 1;
        var bed = seat.level().getBlockState(seat.blockPosition());
        if (SurgeryBedBlock.recovery(bed)) return MedicalConfig.value(MedicalConfig.BED_USE) / 1.70;
        return MedicalConfig.value(bed.is(MedicalItems.FOLDING_SURGERY_BED.get()) ? MedicalConfig.FOLDING_BED_USE : MedicalConfig.BED_USE);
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
        Set<Player> lying = player.level().isClientSide ? LYING_CLIENT : LYING_SERVER;
        if (is(player)) {
            lying.add(player);
            player.setForcedPose(Pose.SLEEPING);
            player.setPose(Pose.SLEEPING);
        } else if (lying.remove(player) && player.getForcedPose() == Pose.SLEEPING && !Downed.liesFlat(player)) {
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
