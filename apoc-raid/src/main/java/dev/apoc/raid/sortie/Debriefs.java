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
 * with them) until they respawn, and is then put together with the corpse they left ({@link Corpses#LEFT}): what it
 * holds, this sortie's intel among it, where it lies (coordinates, region, the way from the ark's anchorage or, without
 * the ark, from the world spawn) and how long it has. The client opens it once they are back on their feet, not over the
 * death screen. Neither grants anything.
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
        return new SortieSummary(Outcome.ABANDONED, Outcome.ABANDONED.id(), Settlement.duration(player.server, sortie), sortie.kills(),
                List.of(), Settlement.listed(voided), Optional.empty());
    }

    /** Notes on the dying player the sortie they died on, for the summary at their respawn. */
    static void died(ServerPlayer player, Sortie sortie) {
        player.setData(Sorties.FALLEN, new Fallen(sortie.id(), Settlement.duration(player.server, sortie), sortie.kills()));
    }

    /**
     * {@code player} has respawned: if they died on a sortie, its summary is sent. What was noted on them for it goes,
     * the corpse note too whether they were on a sortie or not.
     *
     * @return the summary sent, if any
     */
    public static Optional<SortieSummary> respawned(ServerPlayer player) {
        Optional<Fallen> fallen = player.getExistingData(Sorties.FALLEN.get());
        Optional<Corpses.Left> left = player.getExistingData(Corpses.LEFT.get());
        player.removeData(Sorties.FALLEN);
        player.removeData(Corpses.LEFT);
        if (fallen.isEmpty()) return Optional.empty();
        SortieSummary summary = died(player.server, fallen.get(), left);
        summary.sendTo(player);
        return Optional.of(summary);
    }

    /** The summary of a sortie that ended in death; {@code left} is the corpse, if there is one. */
    static SortieSummary died(MinecraftServer server, Fallen fallen, Optional<Corpses.Left> left) {
        List<ItemStack> items = left.map(Corpses.Left::items).orElse(List.of());
        List<ItemStack> intel = items.stream().filter(s -> Intel.stampedWith(s, fallen.sortie())).toList();
        return new SortieSummary(Outcome.DIED, Outcome.DIED.id(), fallen.durationTicks(), fallen.kills(), Settlement.listed(items),
                Settlement.listed(intel), left.map(l -> report(server, l)));
    }

    /** Where the corpse lies and how long it has, from now. */
    static CorpseReport report(MinecraftServer server, Corpses.Left left) {
        BlockPos pos = left.pos().pos();
        ServerLevel level = server.getLevel(left.pos().dimension());
        Optional<RegionPos> region = Optional.empty();
        Optional<ResourceLocation> type = Optional.empty();
        if (level != null && Regions.tracks(level)) {
            region = Optional.of(RegionPos.of(pos));
            type = Regions.info(level, pos).regionType();
        }
        long age = Math.max(0, Regions.now(server) - left.diedAt());
        long privateTicks = Math.max(0, RaidConfig.corpsePrivateMinutes() * 60L * 20L - age);
        long lifeTicks = Math.max(0, RaidConfig.corpseLifetimeMinutes() * 60L * 20L - age);
        return new CorpseReport(left.pos(), region, type, bearing(server, left.pos()), privateTicks, lifeTicks);
    }

    /** The way to {@code to} from the ark's anchorage, or without the ark from the world spawn; none from another dimension. */
    public static Optional<Bearing> bearing(MinecraftServer server, GlobalPos to) {
        Optional<GlobalPos> anchorage = Camps.anchorage(server);
        GlobalPos from = anchorage.orElseGet(() -> GlobalPos.of(Level.OVERWORLD, server.overworld().getSharedSpawnPos()));
        if (!from.dimension().equals(to.dimension())) return Optional.empty();
        return Optional.of(new Bearing(anchorage.isPresent(), to.pos().getX() - from.pos().getX(), to.pos().getZ() - from.pos().getZ()));
    }
}
