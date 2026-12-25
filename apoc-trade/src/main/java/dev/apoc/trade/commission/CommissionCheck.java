package dev.apoc.trade.commission;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.trust.Faction;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;

/**
 * Looks over commissions for what no single file shows: a spot its place does not have, a pool or a faction that is not
 * there, commissions that wait for each other. The same rules over the data as the game has loaded it ({@link #of}: at the
 * server's start, after a /reload, and {@code /apoc_trade commission check}) and over the files of the repository, which
 * the unit test {@code CommissionDataTest} reads.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class CommissionCheck {
    private static final Logger LOG = LogUtils.getLogger();

    /**
     * A commission, as far as it speaks of anything else.
     *
     * @param after the commissions that must be done before it
     * @param names all commissions its conditions name, those of an {@code any_of} or a {@code not} too
     * @param spots the {@code at} of its goals
     */
    public record Node(String faction, Optional<String> pool, Optional<String> place, Set<String> after, Set<String> names, Set<String> spots) {}

    /** A place: what its spots are called, and whether all it is are structures, which alone have spots. */
    public record Ground(Set<String> spots, boolean structures) {}

    private CommissionCheck() {}

    /** What is wrong, a line each; empty if nothing is. */
    public static List<String> problems(Map<String, Node> commissions, Map<String, Ground> places, Set<String> pools, Set<String> factions) {
        List<String> out = new ArrayList<>();
        new TreeMap<>(places).forEach((id, place) -> {
            if (!place.spots.isEmpty() && !place.structures) out.add("place " + id + ": it has spots, but not all it is are structures: a moving or a town's building has none");
        });
        new TreeMap<>(commissions).forEach((id, c) -> {
            if (!factions.contains(c.faction)) out.add(id + ": no faction " + c.faction);
            c.pool.filter(p -> !pools.contains(p)).ifPresent(p -> out.add(id + ": no pool " + p));
            new TreeSet<>(c.names).stream().filter(n -> !commissions.containsKey(n)).forEach(n -> out.add(id + ": no commission " + n));
            if (c.place.isEmpty()) return;
            Ground place = places.get(c.place.get());
            if (place == null) {
                out.add(id + ": no place " + c.place.get());
                return;
            }
            for (String spot : new TreeSet<>(c.spots)) {
                if (!spot.equals(Place.INSIDE) && !place.spots.contains(spot)) out.add(id + ": " + c.place.get() + " has no spot " + spot + ", only " + new TreeSet<>(place.spots));
            }
        });
        out.addAll(circles(commissions));
        return out;
    }

    /** Commissions each of which must be done before the next, and the last before the first: nobody ever gets any. */
    private static List<String> circles(Map<String, Node> commissions) {
        List<String> out = new ArrayList<>();
        Set<String> clear = new HashSet<>();
        for (String id : new TreeSet<>(commissions.keySet())) follow(id, commissions, new ArrayList<>(), clear, out);
        return out;
    }

    private static void follow(String id, Map<String, Node> commissions, List<String> way, Set<String> clear, List<String> out) {
        if (clear.contains(id) || !commissions.containsKey(id)) return;
        int before = way.indexOf(id);
        if (before >= 0) {
            out.add("waiting for each other: " + String.join(" -> ", way.subList(before, way.size())) + " -> " + id);
            return;
        }
        way.add(id);
        for (String next : new TreeSet<>(commissions.get(id).after)) follow(next, commissions, way, clear, out);
        way.removeLast();
        clear.add(id);
    }

    // --- as the game has it

    private static Node node(Commission c) {
        Set<String> after = new HashSet<>(), names = new HashSet<>();
        c.requires().forEach(r -> collect(r, true, after, names));
        return new Node(c.faction().toString(), c.offer().pool().map(ResourceLocation::toString), c.place().map(ResourceLocation::toString), after, names,
                c.goals().stream().flatMap(g -> g.common().at().stream()).collect(Collectors.toSet()));
    }

    private static void collect(Condition condition, boolean must, Set<String> after, Set<String> names) {
        switch (condition) {
            case Conditions.AllOf all -> all.conditions().forEach(c -> collect(c, must, after, names));
            case Conditions.AnyOf any -> any.conditions().forEach(c -> collect(c, must && any.conditions().size() == 1, after, names));
            case Conditions.Not not -> collect(not.condition(), false, after, names);
            case When.Done done -> {
                names.add(done.commission().toString());
                if (must) after.add(done.commission().toString());
            }
            default -> {}
        }
    }

    /** The commissions {@code condition} names. */
    public static Set<String> names(Condition condition) {
        Set<String> names = new HashSet<>();
        collect(condition, true, new HashSet<>(), names);
        return names;
    }

    /** What is wrong with the commissions as {@code server} has loaded them. */
    public static List<String> of(MinecraftServer server) {
        Map<String, Node> commissions = new HashMap<>();
        Commission.LOADER.entries().forEach((id, c) -> commissions.put(id.toString(), node(c)));
        Map<String, Ground> places = new HashMap<>();
        // The files that did not load for a mistake in them, which nothing else here would miss.
        List<String> out = new ArrayList<>();
        unread(server, "apoc_trade/commission", Commission.CODEC, out);
        unread(server, "apoc_trade/commission_pool", Pool.CODEC, out);
        unread(server, "apoc_trade/place", Place.CODEC, out);
        HolderLookup.RegistryLookup<Structure> structures = server.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        new TreeMap<>(Place.LOADER.entries()).forEach((id, p) -> {
            places.put(id.toString(), new Ground(p.spots().keySet(), p.moving().isEmpty() && p.buildings().isEmpty()));
            p.structures().forEach(s -> {
                boolean there = s.tag() ? structures.get(TagKey.create(Registries.STRUCTURE, s.id())).isPresent()
                        : structures.get(ResourceKey.create(Registries.STRUCTURE, s.id())).isPresent();
                if (!there) out.add("place " + id + ": no structure " + s);
            });
        });
        out.addAll(problems(commissions, places, Pool.LOADER.entries().keySet().stream().map(ResourceLocation::toString).collect(Collectors.toSet()),
                Faction.LOADER.entries().keySet().stream().map(ResourceLocation::toString).collect(Collectors.toSet())));
        return out;
    }

    private static <T> void unread(MinecraftServer server, String folder, Codec<T> codec, List<String> out) {
        ConditionalOps<JsonElement> ops = new ConditionalOps<>(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), server.getServerResources().managers().getConditionContext());
        Codec<Optional<T>> conditional = ConditionalOps.createConditionalCodec(codec);
        new TreeMap<>(server.getResourceManager().listResources(folder, file -> file.getPath().endsWith(".json"))).forEach((file, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                conditional.parse(ops, JsonParser.parseReader(reader)).error().ifPresent(e -> out.add(file + ": " + e.message()));
            } catch (IOException | JsonParseException e) {
                out.add(file + ": " + e.getMessage());
            }
        });
    }

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        log(event.getServer());
    }

    @SubscribeEvent
    static void onReload(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) log(event.getPlayerList().getServer());
    }

    private static void log(MinecraftServer server) {
        of(server).forEach(problem -> LOG.error("Commissions: {}", problem));
    }
}
