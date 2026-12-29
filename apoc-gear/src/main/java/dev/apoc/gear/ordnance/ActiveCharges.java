package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * In-memory index of loaded remotely triggerable ordnance blocks ({@code c2_charge}, {@code c4_charge},
 * {@code claymore}) keyed by owner UUID so {@link M57DetonatorItem} resolves targets without scanning chunks.
 */
public final class ActiveCharges {
    // Transient: the level owns the index, and block entities rebuild it as their chunks load.
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocGear.MODID);
    private static final Supplier<AttachmentType<ActiveCharges>> TYPE = ATTACHMENTS.register("active_charges",
            () -> AttachmentType.builder(ActiveCharges::new).build());
    private final Map<UUID, Set<BlockPos>> byOwner = new HashMap<>();

    private ActiveCharges() {}

    static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static void track(UUID owner, Level level, BlockPos pos) {
        if (level.isClientSide) return;
        level.getData(TYPE).byOwner.computeIfAbsent(owner, k -> new HashSet<>()).add(pos.immutable());
    }

    public static void untrack(UUID owner, Level level, BlockPos pos) {
        if (level.isClientSide) return;
        Map<UUID, Set<BlockPos>> byOwner = level.getData(TYPE).byOwner;
        Set<BlockPos> set = byOwner.get(owner);
        if (set == null) return;
        set.remove(pos);
        if (set.isEmpty()) byOwner.remove(owner);
    }

    public static Set<BlockPos> inLevel(UUID owner, Level level) {
        Set<BlockPos> set = level.getData(TYPE).byOwner.get(owner);
        return set == null ? Set.of() : Set.copyOf(set);
    }
}
