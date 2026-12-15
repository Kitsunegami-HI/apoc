package dev.apoc.raid.sortie;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.extraction.Camps;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.sortie.SortieSummary.Bearing;
import dev.apoc.raid.sortie.SortieSummary.CorpseReport;
import dev.apoc.raid.sortie.SortieSummary.Outcome;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The summaries of sorties that failed (#129). A sortie given up is summed up as it is given up: its time, its kills and
 * the intel voided. One that ended in death waits on the player ({@link Sorties#FALLEN}, kept through the death and saved
 * with them) until they respawn, and is then put together with the corpse they left ({@link Corpses#LEFT}) as it is by
 * then: what it holds, this sortie's intel among it, where it lies (coordinates, region, the way from the ark's anchorage
 * or, without the ark, from the world spawn) and how long it has, or that it is gone. Where it is found is noted as where
 * it was last seen, for a summary sent again later (its chunk may not be loaded then); one not found where it was last
 * seen may have moved, and is only taken to be gone once its time is up. The client opens it once they are
 * back on their feet, not over the death screen, and says so ({@link SummarySeen}); until it has, both notes stay, and the
 * summary goes again, as things are then, the next time the player logs in alive. Neither grants anything.
 */
public final class Debriefs {
    /**
     * A sortie that ended in death, as it stood then.
     *
     * @param sortie        its id: its intel is stamped with it
     * @param durationTicks game ticks from its start to the death
     */
    public record Fallen(UUID sortie, long durationTicks, int kills) {
        public static final Codec<Fallen> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("sortie").forGetter(Fallen::sortie),
                Codec.LONG.fieldOf("duration").forGetter(Fallen::durationTicks),
                Codec.INT.fieldOf("kills").forGetter(Fallen::kills)
        ).apply(i, Fallen::new));
    }

    private Debriefs() {}

    /** The summary of {@code sortie}, given up just now; {@code voided} is the intel that voided. */
    static SortieSummary abandoned(ServerPlayer player, Sortie sortie, List<ItemStack> voided) {
        return new SortieSummary(Outcome.ABANDONED, sortie.id(), Outcome.ABANDONED.id(), Settlement.duration(player.server, sortie),
                sortie.kills(), SortieSummary.Listing.NONE, Settlement.listed(voided), Optional.empty());
    }

    /** Notes on the dying player the sortie they died on, for the summary at their respawn. */
    static void died(ServerPlayer player, Sortie sortie) {
        player.setData(Sorties.FALLEN, new Fallen(sortie.id(), Settlement.duration(player.server, sortie), sortie.kills()));
    }

    /**
     * Sends {@code player} the summary of the sortie they died on, if one waits and they are alive to see it: as they
     * respawn, and again each time they log in alive until their client says it showed it. The notes stay until then,
     * unless their client cannot show it (nobody would say so). With no sortie to sum up, the corpse note goes.
     *
     * @return the summary sent, if any
     */
    public static Optional<SortieSummary> sendWaiting(ServerPlayer player) {
        if (!player.isAlive()) return Optional.empty();
        Optional<Fallen> fallen = player.getExistingData(Sorties.FALLEN.get());
        if (fallen.isEmpty()) {
            player.removeData(Corpses.LEFT);
            return Optional.empty();
        }
        Optional<Corpses.Look> look = player.getExistingData(Corpses.LEFT.get()).map(l -> Corpses.look(player.server, l));
        look.filter(l -> l.sighting() == Corpses.Sighting.FOUND).ifPresent(l -> player.setData(Corpses.LEFT, l.left()));
        SortieSummary summary = died(player.server, fallen.get(), look);
        summary.sendTo(player);
        if (!SortieSummary.shownTo.test(player)) forget(player);
        return Optional.of(summary);
    }

    /** {@code player}'s client showed the summary of {@code sortie}: if that is the one waiting, its notes go. */
    public static void seen(ServerPlayer player, UUID sortie) {
        if (player.getExistingData(Sorties.FALLEN.get()).map(f -> f.sortie().equals(sortie)).orElse(false)) forget(player);
    }

    private static void forget(ServerPlayer player) {
        player.removeData(Sorties.FALLEN);
        player.removeData(Corpses.LEFT);
    }

    /**
     * The summary of a sortie that ended in death; {@code look} is the corpse as it was looked for, if there is one: what
     * it holds and where it lies as found, or as last seen.
     */
    static SortieSummary died(MinecraftServer server, Fallen fallen, Optional<Corpses.Look> look) {
        List<ItemStack> items = look.map(l -> l.left().items()).orElse(List.of());
        // Intel in a rig or backpack on the corpse is the corpse's too.
        List<ItemStack> intel = items.stream()
                .flatMap(s -> java.util.stream.Stream.concat(java.util.stream.Stream.of(s),
                        s.getOrDefault(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.EMPTY).nonEmptyStream()))
                .filter(s -> Intel.stampedWith(s, fallen.sortie())).toList();
        Optional<CorpseReport> report = look.map(l -> report(server, l.left(), l.sighting() == Corpses.Sighting.MISSING));
        return new SortieSummary(Outcome.DIED, fallen.sortie(), Outcome.DIED.id(), fallen.durationTicks(), fallen.kills(),
                Settlement.listed(items), Settlement.listed(intel), report);
    }

    /**
     * Where the corpse {@code left} was last seen and how long it has from now: gone once its time is up, whether or not
     * it was {@code missing} where it was last seen (it may only have moved).
     */
    static CorpseReport report(MinecraftServer server, Corpses.Left left, boolean missing) {
        GlobalPos at = left.pos();
        BlockPos pos = at.pos();
        ServerLevel level = server.getLevel(at.dimension());
        Optional<RegionPos> region = Optional.empty();
        Optional<ResourceLocation> type = Optional.empty();
        if (level != null && Regions.tracks(level)) {
            region = Optional.of(RegionPos.of(pos));
            type = Regions.info(level, pos).regionType();
        }
        long age = Math.max(0, Regions.now(server) - left.diedAt());
        long privateTicks = Math.max(0, RaidConfig.corpsePrivateMinutes() * 60L * 20L - age);
        long lifeTicks = Math.max(0, RaidConfig.corpseLifetimeMinutes() * 60L * 20L - age);
        return new CorpseReport(at, missing && lifeTicks > 0, region, type, bearing(server, at), privateTicks, lifeTicks);
    }

    /** The way to {@code to} from the ark's anchorage, or without the ark from the world spawn; none from another dimension. */
    public static Optional<Bearing> bearing(MinecraftServer server, GlobalPos to) {
        Optional<GlobalPos> anchorage = Camps.anchorage(server);
        GlobalPos from = anchorage.orElseGet(() -> GlobalPos.of(Level.OVERWORLD, server.overworld().getSharedSpawnPos()));
        if (!from.dimension().equals(to.dimension())) return Optional.empty();
        return Optional.of(new Bearing(anchorage.isPresent(), to.pos().getX() - from.pos().getX(), to.pos().getZ() - from.pos().getZ()));
    }
}
