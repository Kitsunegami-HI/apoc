package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * The ark's supply pods, provided by raid. Without raid nothing is a pod.
 * Only recognition is available on the client. All allocation and transfers run on the server thread.
 */
public interface SupplyPod {
    enum Kind { AMMO, PERSONAL, SHARED }

    /**
     * A snapshot of one allowance. The sample is a detached copy. The index is good until {@link #allocate}, which numbers
     * the lots anew: ask for the offers again after it, and keep no index over a restart.
     * Initially eligible lists every eligible player and companion. After allocation, only the owner's
     * remaining companion shares are returned, each with its intended recipient.
     */
    record Offer(int index, Kind kind, ItemStack sample, int amount, @Nullable UUID intended, List<UUID> eligible) {}

    /** A landed ark pod, whether or not its lid is open. */
    boolean landed(Entity entity);

    record Portion(int index, UUID recipient, int amount) {}

    /** Preview live stock without opening or reserving the pod. */
    List<Offer> offers(ServerPlayer owner, Entity pod);

    /**
     * Commit a server-side squad allocation once. Players' shares stay in the pod for manual looting.
     * There is no item transfer here. Unallocated stock stays available for manual pickup as well.
     *
     * @return false, and nothing changed, if the pod is not to be had, was allocated before, a portion does not hold, or
     *         none is for a companion of the owner
     */
    boolean allocate(ServerPlayer owner, Entity pod, List<Portion> plan);

    /**
     * Move up to count from a still-valid allowance to the nearby recipient's storage.
     * Return the amount actually transferred. A stale request, refusal or full bag costs nothing.
     */
    int collect(ServerPlayer owner, Entity pod, LivingEntity recipient, int index, int count, IItemHandler storage);

    SupplyPod ABSENT = new SupplyPod() {
        @Override public boolean landed(Entity entity) { return false; }
        @Override public List<Offer> offers(ServerPlayer owner, Entity pod) { return List.of(); }
        @Override public boolean allocate(ServerPlayer owner, Entity pod, List<Portion> plan) { return false; }
        @Override public int collect(ServerPlayer owner, Entity pod, LivingEntity recipient, int index, int count, IItemHandler storage) { return 0; }
    };
    ServiceKey<SupplyPod> KEY = new ServiceKey<>(ApocLib.id("supply_pod"), SupplyPod.class, ABSENT);

    static SupplyPod get() {
        return ApocServices.get(KEY);
    }
}
