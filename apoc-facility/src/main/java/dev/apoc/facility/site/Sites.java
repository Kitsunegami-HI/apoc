package dev.apoc.facility.site;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityMilestones;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The {@link Site}s: which of the buildings the world generated a place is in or near, by what the chunks remember of
 * their structures. Every structure of apoc-facility's is one, and those in {@code #apoc_facility:facilities}. One put
 * down by a command ({@code /place}) is not: the chunks know nothing of it.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class Sites {
    /** {@code #apoc_facility:facilities}: other mods' structures that are sites too. */
    public static final TagKey<Structure> FACILITIES = TagKey.create(Registries.STRUCTURE, ApocFacility.id("facilities"));
    /** {@code #apoc_facility:unannounced}: small scenes, which one comes upon and is told nothing of. Sites like any other but for that. */
    public static final TagKey<Structure> UNANNOUNCED = TagKey.create(Registries.STRUCTURE, ApocFacility.id("unannounced"));
    /** Where each player is looked at this often (ticks). */
    private static final int LOOK_EVERY = 20;

    /** The site each player is in. */
    private static final Map<UUID, ResourceLocation> IN = new HashMap<>();

    private Sites() {}

    /** The site {@code pos} is in, if its chunk is loaded. */
    public static Optional<Site> at(ServerLevel level, BlockPos pos) {
        return starts(level, SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))
                .filter(start -> start.getPieces().stream().anyMatch(piece -> piece.getBoundingBox().isInside(pos)))
                .findFirst().map(start -> site(level, start));
    }

    /** The nearest site within {@code range} blocks of {@code pos} among those in loaded chunks; the one it is in, if it is. */
    public static Optional<Site> near(ServerLevel level, BlockPos pos, int range) {
        ChunkPos low = new ChunkPos(pos.offset(-range, 0, -range)), high = new ChunkPos(pos.offset(range, 0, range));
        Set<StructureStart> starts = new LinkedHashSet<>();
        for (int x = low.x; x <= high.x; x++) {
            for (int z = low.z; z <= high.z; z++) starts(level, x, z).forEach(starts::add);
        }
        return starts.stream().map(start -> site(level, start)).filter(site -> site.distanceSqr(pos) <= (double) range * range)
                .min(Comparator.comparingDouble(site -> site.distanceSqr(pos)));
    }

    /** The sites' structures that reach into the chunk at {@code x}, {@code z}; none if it is not loaded. */
    private static Stream<StructureStart> starts(ServerLevel level, int x, int z) {
        if (level.getChunkSource().getChunkNow(x, z) == null) return Stream.empty();
        Registry<Structure> structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        return level.structureManager().startsForStructure(new ChunkPos(x, z), structure -> {
            ResourceLocation id = structures.getKey(structure);
            return id != null && id.getNamespace().equals(ApocFacility.MODID) || structures.wrapAsHolder(structure).is(FACILITIES);
        }).stream().filter(StructureStart::isValid);
    }

    private static Site site(ServerLevel level, StructureStart start) {
        ResourceLocation kind = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
        // Not the start's own box, which takes in the ground round it that is levelled for it.
        BoundingBox box = BoundingBox.encapsulatingBoxes(start.getPieces().stream().map(StructurePiece::getBoundingBox).toList())
                .orElseGet(start::getBoundingBox);
        return Site.of(level.getSeed(), level.dimension().location(), kind, start.getChunkPos().x, start.getChunkPos().z, box);
    }

    /** Whoever comes into one is told its name, unless it is one of {@link #UNANNOUNCED}. */
    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % LOOK_EVERY == 0) look(player);
    }

    /** Looks at where {@code player} is now. */
    public static void look(ServerPlayer player) {
        Site site = at(player.serverLevel(), player.blockPosition()).orElse(null);
        ResourceLocation now = site == null ? null : site.id();
        ResourceLocation before = now == null ? IN.remove(player.getUUID()) : IN.put(player.getUUID(), now);
        if (now != null && !now.equals(before) && !player.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(site.kind()).filter(kind -> kind.is(UNANNOUNCED)).isPresent()) {
            player.displayClientMessage(Component.translatable("apoc_facility.site.entered", site.kindName(), site.name()), true);
            FacilityMilestones.grant(player, FacilityMilestones.SITE);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        IN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        IN.clear();
    }
}
