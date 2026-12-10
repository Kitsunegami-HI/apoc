package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.site.Site;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Lock configuration stored on a security door, shutter housing, or keycard reader.
 *
 * <p>A lock is active when either {@code facilityId} or at least one entry in {@code allowedCategories} is present. Its
 * {@link LockMode} must accept a credential's track (key vs keycard), and what the credential says must hold: one with a
 * {@code facilityId} is for that facility, whether the lock names it or stands in that {@link Site}; one with categories
 * is for locks with one of them; one with both is for such locks of that facility.
 *
 * @param autoCloseSeconds how long after it is opened it closes; 0: when the sortie of whoever opened it ends
 */
public record AccessLock(
        Optional<ResourceLocation> facilityId,
        List<ResourceLocation> allowedCategories,
        LockMode mode,
        int autoCloseSeconds) {

    public static final Codec<AccessLock> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("facility_id").forGetter(AccessLock::facilityId),
            ResourceLocation.CODEC.listOf().optionalFieldOf("categories", List.of()).forGetter(AccessLock::allowedCategories),
            LockMode.CODEC.optionalFieldOf("mode", LockMode.EITHER).forGetter(AccessLock::mode),
            Codec.INT.optionalFieldOf("auto_close_seconds", 0).forGetter(AccessLock::autoCloseSeconds)
    ).apply(i, AccessLock::new));

    public AccessLock {
        allowedCategories = List.copyOf(allowedCategories);
        autoCloseSeconds = Math.max(0, autoCloseSeconds);
    }

    public static AccessLock unlocked(LockMode defaultMode, int autoCloseSeconds) {
        return new AccessLock(Optional.empty(), List.of(), defaultMode, autoCloseSeconds);
    }

    public boolean isLocked() {
        return facilityId.isPresent() || !allowedCategories.isEmpty();
    }

    /** @param site the building the lock stands in, if it is one the world generated */
    public boolean matches(boolean isKey, boolean isKeycard, AccessCredential credential, Optional<ResourceLocation> site) {
        if (!isLocked()) return true;
        if (!mode.accepts(isKey, isKeycard) || credential == null) return false;
        boolean room = credential.categories().stream().anyMatch(allowedCategories::contains);
        if (credential.facilityId().isEmpty()) return room;
        boolean here = credential.facilityId().equals(facilityId) || credential.facilityId().equals(site);
        return here && (room || credential.categories().isEmpty() || allowedCategories.isEmpty());
    }

    public boolean matchesStack(ItemStack stack, Optional<ResourceLocation> site) {
        if (stack.isEmpty()) return false;
        boolean isKey = stack.getItem() instanceof FacilityKeyItem;
        boolean isKeycard = stack.getItem() instanceof FacilityKeycardItem;
        if (!isKey && !isKeycard) return false;
        AccessCredential credential = FacilityItems.credentialOf(stack);
        return matches(isKey, isKeycard, credential, site);
    }

    /** The rooms, by category, that a key opens here: none for a lock that takes keycards alone. */
    public List<ResourceLocation> keyRooms() {
        return mode.accepts(true, false) ? allowedCategories : List.of();
    }

    public AccessLock withAutoCloseSeconds(int seconds) {
        return new AccessLock(facilityId, allowedCategories, mode, seconds);
    }
}
