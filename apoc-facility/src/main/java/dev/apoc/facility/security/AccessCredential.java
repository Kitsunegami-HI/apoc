package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/**
 * Credential carried by a physical key or electronic keycard via {@code apoc_facility:access_credential}.
 *
 * <ul>
 *   <li>{@code facilityId}: exact single-facility ID this credential opens (e.g. {@code apoc:bunker_04_core}).</li>
 *   <li>{@code categories}: facility category tags this credential opens (e.g. {@code apoc_facility:military_storage}).</li>
 * </ul>
 */
public record AccessCredential(Optional<ResourceLocation> facilityId, List<ResourceLocation> categories) {
    public static final AccessCredential EMPTY = new AccessCredential(Optional.empty(), List.of());

    public static final Codec<AccessCredential> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("facility_id").forGetter(AccessCredential::facilityId),
            ResourceLocation.CODEC.listOf().optionalFieldOf("categories", List.of()).forGetter(AccessCredential::categories)
    ).apply(i, AccessCredential::new));

    public static final StreamCodec<ByteBuf, AccessCredential> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), AccessCredential::facilityId,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), AccessCredential::categories,
            AccessCredential::new);

    public AccessCredential {
        categories = List.copyOf(categories);
    }

    public static AccessCredential ofFacility(ResourceLocation facilityId) {
        return new AccessCredential(Optional.of(facilityId), List.of());
    }

    public static AccessCredential ofCategories(ResourceLocation... categories) {
        return new AccessCredential(Optional.empty(), List.of(categories));
    }

    public static AccessCredential of(Optional<ResourceLocation> facilityId, List<ResourceLocation> categories) {
        return new AccessCredential(facilityId, categories);
    }
}
