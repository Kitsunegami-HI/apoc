package dev.apoc.mobs.horde;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * The hordes there are ({@link HordeService}, which apoc-raid's surges, pursuits, signals and crates ask): the entity layer
 * alone, no proxies further out yet, so those who find no room wait their turn. In memory only.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Hordes implements HordeService {
    public static final Hordes SERVICE = new Hordes();
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<UUID, Horde> ALL = new LinkedHashMap<>();

    private Hordes() {}

    /** None where nothing hostile may spawn, with nobody to be after, or with no spot for the first to come up now. */
    @Override
    public Optional<UUID> request(ServerLevel level, Request request, Collection<UUID> players) {
        HordeMix mix = HordeMix.ALL.entries().get(request.profile().orElse(HordeMix.USUAL));
        if (mix == null || request.size() <= 0 || level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return Optional.empty();
        Horde horde = new Horde(level, request, players, mix, HordeMix.elites(request.size(), DifficultyQuery.get().near(level, request.target()), level.random));
        List<ServerPlayer> after = horde.after();
        if (after.isEmpty() || !horde.bring(after)) return Optional.empty();
        ALL.put(horde.id, horde);
        LOG.debug("A horde of {} for {} at {}", request.size(), request.cause(), request.target().toShortString());
        return Optional.of(horde.id);
    }

    @Override
    public Optional<UUID> request(ServerLevel level, Request request) {
        return request(level, request, List.of());
    }

    @Override
    public boolean dismiss(ServerLevel level, UUID id) {
        Horde horde = ALL.get(id);
        if (horde == null || horde.level != level) return false;
        horde.callBack();
        if (!horde.here().isEmpty()) return true;
        ALL.remove(id);
        return false;
    }

    /** How many of all hordes are here now. */
    static int here() {
        return ALL.values().stream().mapToInt(h -> h.here().size()).sum();
    }

    /** Those of horde {@code id} that are here; empty if there is no such horde. */
    public static List<Mob> of(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? List.of() : horde.here();
    }

    /** How many of it are still to come, or null if there is no such horde. */
    public static @Nullable Integer left(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? null : horde.left();
    }

    /** All of them are gone, wherever they are and whatever they do. */
    public static void clear() {
        ALL.values().forEach(horde -> horde.here().forEach(Mob::discard));
        ALL.clear();
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        // Over a copy: what comes may have another horde asked for.
        for (Horde horde : List.copyOf(ALL.values())) if (!horde.tick()) ALL.remove(horde.id);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ALL.clear();
    }
}
