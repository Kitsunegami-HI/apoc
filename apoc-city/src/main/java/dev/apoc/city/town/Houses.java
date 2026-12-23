package dev.apoc.city.town;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.city.ApocCity;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.TownQuery;
import java.util.Optional;
import java.util.function.Supplier;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The buildings of the towns, and the lone ones between them, for those that ask which one a place is in: each is put back
 * as it was built with every refresh of the map, by itself, and its time is told at the middle of its lot. A street is
 * none, nor is a lot without a house. Each chunk keeps what stands on it from when it was made, so that nobody has to ask
 * The Lost Cities, which goes by the chunks round it.
 */
public final class Houses implements BuildingQuery {
    /**
     * What stands on a chunk.
     *
     * @param lot    the building, and all the chunks it is on
     * @param bottom its ground floor's height
     * @param top    the highest it reaches
     */
    public record House(TownQuery.Building lot, int bottom, int top) {
        private static final Codec<House> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(h -> h.lot.id()),
                Codec.INT.fieldOf("x").forGetter(h -> h.lot.corner().x),
                Codec.INT.fieldOf("z").forGetter(h -> h.lot.corner().z),
                Codec.INT.optionalFieldOf("width", 1).forGetter(h -> h.lot.width()),
                Codec.INT.optionalFieldOf("depth", 1).forGetter(h -> h.lot.depth()),
                Codec.INT.fieldOf("bottom").forGetter(House::bottom),
                Codec.INT.fieldOf("top").forGetter(House::top)
        ).apply(i, (id, x, z, width, depth, bottom, top) -> new House(new TownQuery.Building(id, new ChunkPos(x, z), width, depth), bottom, top)));

        /** The middle of its lot. */
        BlockPos home() {
            return new BlockPos(lot.corner().getMinBlockX() + 8 * lot.width(), 0, lot.corner().getMinBlockZ() + 8 * lot.depth());
        }
    }

    /** How high The Lost Cities' storeys are. */
    private static final int STOREY = 6;
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocCity.MODID);
    /** On chunks with a building only: ask for it where it is. */
    public static final Supplier<AttachmentType<House>> HOUSE = ATTACHMENTS.register("house", () -> AttachmentType.<House>builder(() -> {
        throw new IllegalStateException("No building stands on this chunk");
    }).serialize(House.CODEC).build());

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        BuildingQuery.add(new Houses());
    }

    /** As The Lost Cities has built a chunk of a town. */
    public static void built(ChunkAccess chunk, BuildingInfo info) {
        Towns.building(info, chunk.getPos()).ifPresent(b -> chunk.setData(HOUSE, new House(b, info.getCityGroundLevel(), info.getMaxHeight())));
    }

    /** As a lone building of one chunk has been put on {@code chunk}, out of town. */
    public static void lone(ChunkAccess chunk, ResourceLocation id, int ground, int storeys) {
        chunk.setData(HOUSE, new House(new TownQuery.Building(id, chunk.getPos(), 1, 1), ground, ground + STOREY * storeys));
    }

    @Override
    public Optional<Building> at(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? Optional.empty() : chunk.getExistingData(HOUSE).filter(h -> pos.getY() >= h.bottom && pos.getY() <= h.top)
                .map(h -> new Building(h.lot.id(), h.home(), h.lot.corner().toLong(), true));
    }

    @Override
    public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
        return chunk.hasData(HOUSE);
    }
}
