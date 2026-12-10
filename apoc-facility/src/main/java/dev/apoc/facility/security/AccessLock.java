package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.FacilityItems;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Lock configuration stored on a security door, shutter housing, or keycard reader.
 *
 * <p>A lock is active when either {@code facilityId} or at least one entry in {@code allowedCategories} is present. A
 * credential matches when the lock's {@link LockMode} accepts its track (key vs keycard) AND either its
 * {@code facilityId} matches exactly or one of its categories is in {@code allowedCategories}.
 */
public record AccessLock(
        Optional<ResourceLocation> facilityId,
        List<ResourceLocation> allowedCategories,
        LockMode mode,
        int autoCloseSeconds,
        boolean relockOnSurge) {

    public static final Codec<AccessLock> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("facility_id").forGetter(AccessLock::facilityId),
            ResourceLocation.CODEC.listOf().optionalFieldOf("categories", List.of()).forGetter(AccessLock::allowedCategories),
            LockMode.CODEC.optionalFieldOf("mode", LockMode.EITHER).forGetter(AccessLock::mode),
            Codec.INT.optionalFieldOf("auto_close_seconds", 8).forGetter(AccessLock::autoCloseSeconds),
            Codec.BOOL.optionalFieldOf("relock_on_surge", true).forGetter(AccessLock::relockOnSurge)
    ).apply(i, AccessLock::new));

    public AccessLock {
        allowedCategories = List.copyOf(allowedCategories);
        autoCloseSeconds = Math.max(0, autoCloseSeconds);
    }

    public static AccessLock unlocked(LockMode defaultMode, int autoCloseSeconds) {
        return new AccessLock(Optional.empty(), List.of(), defaultMode, autoCloseSeconds, true);
    }

    public boolean isLocked() {
        return facilityId.isPresent() || !allowedCategories.isEmpty();
    }

    public boolean matches(boolean isKey, boolean isKeycard, AccessCredential credential) {
        if (!isLocked()) return true;
        if (!mode.accepts(isKey, isKeycard) || credential == null) return false;
        if (facilityId.isPresent() && credential.facilityId().isPresent() && facilityId.get().equals(credential.facilityId().get())) {
            return true;
        }
        if (!allowedCategories.isEmpty() && !credential.categories().isEmpty()) {
            for (ResourceLocation cat : credential.categories()) {
                if (allowedCategories.contains(cat)) return true;
            }
        }
        return false;
    }

    public boolean matchesStack(ItemStack stack) {
        if (stack.isEmpty()) return false;
        boolean isKey = stack.getItem() instanceof FacilityKeyItem;
        boolean isKeycard = stack.getItem() instanceof FacilityKeycardItem;
        if (!isKey && !isKeycard) return false;
        AccessCredential credential = FacilityItems.credentialOf(stack);
        return matches(isKey, isKeycard, credential);
    }

    public AccessLock withAutoCloseSeconds(int seconds) {
        return new AccessLock(facilityId, allowedCategories, mode, seconds, relockOnSurge);
    }
}
