package dev.apoc.mobs.horde;

import dev.apoc.mobs.threat.Peril;
import dev.apoc.mobs.MobsConfig;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** The hordes asked for through {@link HordeService}. Both the crowd and the real ones belong to one request. */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Hordes implements HordeService {
    public static final Hordes SERVICE = new Hordes();
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<UUID, Horde> ALL = new LinkedHashMap<>();

    /** The elites' share of a horde at the far end. */
    static final float ELITES = 0.2F;

    private static int searched = Integer.MIN_VALUE;
    private static @Nullable Integer seed;

    private Hordes() {}

    static int seed(ServerLevel level) {
        return seed != null ? seed : level.random.nextInt();
    }

    /** For tests: how the next crowds are scattered and how many a ray brings; null for at random. */
    public static void setSeedForTests(@Nullable Integer seed) {
        Hordes.seed = seed;
    }

    static boolean maySearch(ServerLevel level) {
        int tick = level.getServer().getTickCount();
        if (searched == tick) return false;
        searched = tick;
        return true;
    }

    public static @Nullable Mob leader(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? null : horde.leader;
    }

    public static @Nullable HordeCrowd crowd(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? null : horde.crowd;
    }

    /** None where nothing hostile may spawn, with nobody to be after, or with no spot for the first to come up now. */
    @Override
    public Optional<UUID> request(ServerLevel level, Request request, Collection<UUID> players) {
        HordeMix mix = request.profile().map(HordeMix.ALL.entries()::get).orElseGet(() -> HordeMix.ALL.entries().get(HordeMix.USUAL));
        if (mix == null || request.size() <= 0 || level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)) return Optional.empty();
        // The further out, the more of them come, and of those the more are elites.
        float peril = Peril.at(level, request.target());
        int size = Math.min(mix.grows() ? MobsConfig.hordeSize(request.size(), peril) : request.size(), HordeSea.MOST);
        int elites = Math.max(HordeMix.elites(size, DifficultyQuery.get().near(level, request.target()), level.random), Math.round(size * ELITES * peril));
        for (Horde there : ALL.values()) {
            if (size < HordeSea.LEAST || !there.takes(level, players)) continue;
            there.swell(size, elites);
            return Optional.of(there.id);
        }
        request = new Request(request.target(), size, request.tier(), request.profile(), request.cause());
        Horde horde = new Horde(level, request, players, mix, elites);
        List<ServerPlayer> after = horde.after();
        if (after.isEmpty() || !horde.start(after)) return Optional.empty();
        ALL.put(horde.id, horde);
        LOG.debug("A horde of {} for {} at {}", size, request.cause(), request.target().toShortString());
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
        return !horde.done();
    }

    /**
     * How many there are to be of the sea round {@code player}, from now on: real ones and the others, as near as makes no
     * matter. To get there some turn and go, evenly over {@code seconds}, or come from the horizon; then it is kept at that,
     * until another number is said. At 0 the last of them goes, and with it the horde. Where there is none yet one begins.
     *
     * @return the horde's id; empty if there is none, or none can be there
     */
    public static Optional<UUID> number(ServerLevel level, ServerPlayer player, int number, float seconds) {
        Horde horde = about(level, player);
        if (horde == null) {
            HordeMix mix = HordeMix.ALL.entries().get(HordeMix.USUAL);
            if (number <= 0 || mix == null || level.getDifficulty() == Difficulty.PEACEFUL) return Optional.empty();
            horde = new Horde(level, new Request(player.blockPosition(), 0, 1, Optional.empty(), ApocMobs.id("number")), List.of(player.getUUID()), mix, 0);
            if (!horde.begin(player)) return Optional.empty();
            ALL.put(horde.id, horde);
        }
        horde.number(number, seconds);
        return Optional.of(horde.id);
    }

    /** How many there are now of the sea round {@code player}; 0 if there is none. */
    public static int number(ServerLevel level, ServerPlayer player) {
        Horde horde = about(level, player);
        return horde == null ? 0 : horde.total();
    }

    /** The sea that is after {@code player}, or else about them. */
    private static @Nullable Horde about(ServerLevel level, ServerPlayer player) {
        Horde near = null;
        for (Horde horde : ALL.values()) {
            if (horde.level != level || horde.sea == null || horde.done()) continue;
            if (horde.after().contains(player)) return horde;
            if (horde.sea.distanceTo(player) < 192) near = horde;
        }
        return near;
    }

    /** How many of all hordes are here now. */
    static int here() {
        return ALL.values().stream().mapToInt(Horde::present).sum();
    }

    /** A dismissed horde may still have a few fighting on the ground. Its escort leaves at once. */
    public static boolean active(UUID id) {
        Horde horde = ALL.get(id);
        return horde != null && horde.active();
    }

    public static @Nullable Vec3 rendezvous(UUID id, Vec3 player) {
        return ALL.get(id).rendezvous(player);
    }

    public static void lift(UUID id, Mob load) {
        ALL.get(id).lift(load);
    }

    /** Even a lone ray may pick up somebody already counted in a horde. */
    public static void pickedUp(Mob mob, Mob load) {
        for (Horde horde : ALL.values()) if (horde.pickedUp(mob, load)) return;
    }

    /** A clump can open between the horde's ticks, even after the last one on the ground dies. */
    public static void arrived(UUID id, Mob mob) {
        Horde horde = ALL.get(id);
        if (horde != null) horde.arrived(mob, !mob.onGround() && !mob.isInWater());
    }

    public static @Nullable HordeSea sea(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? null : horde.sea;
    }

    /** Those of horde {@code id} that are here; empty if there is no such horde. */
    public static List<Mob> of(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null ? List.of() : horde.here();
    }

    /** How many of it are still to come, or null if there is no such horde. */
    public static @Nullable Integer left(UUID id) {
        Horde horde = ALL.get(id);
        return horde == null || horde.done() ? null : horde.left();
    }

    /** All of them are gone, wherever they are and whatever they do. */
    public static void clear() {
        ALL.values().forEach(Horde::end);
        ALL.clear();
    }

    /** Before the projectiles move, while vanilla can still find the new targets. */
    @SubscribeEvent
    static void shots(LevelTickEvent.Pre event) {
        if (event.getLevel() instanceof ServerLevel level) shoot(level);
    }

    /** Looks where all shots in {@code level} go next. */
    public static void shoot(ServerLevel level) {
        if (!ALL.isEmpty()) HordeShots.check(level, List.copyOf(ALL.values()));
    }

    @SubscribeEvent
    static void blast(ExplosionEvent.Start event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        int left = 12;
        for (Horde horde : List.copyOf(ALL.values())) {
            if (horde.level == level) horde.strike(event.getExplosion().center(), event.getExplosion().radius() * 1.6);
            if (horde.level == level && horde.crowd != null) left -= horde.blast(event.getExplosion().center(), event.getExplosion().radius() * 2, left);
            if (left == 0) break;
        }
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        // Over a copy: what comes may have another horde asked for.
        for (Horde horde : List.copyOf(ALL.values())) {
            if (!horde.tick()) ALL.remove(horde.id);
            else if (horde.crowd != null) horde.crowd.sendChanges();
        }
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        searched = Integer.MIN_VALUE;
        ALL.clear();
    }
}
