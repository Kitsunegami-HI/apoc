package dev.apoc.trade.commission;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.data.Reward;
import dev.apoc.lib.data.Rewards;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.research.Unlock;
import dev.apoc.trade.research.UnlockTypes;
import dev.apoc.trade.trust.Faction;
import dev.apoc.trade.trust.TrustCondition;
import dev.apoc.trade.wallet.TradeRewards;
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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.crafting.Ingredient;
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
     * @param after  the commissions that must be done before it
     * @param names  all commissions its conditions name, those of an {@code any_of} or a {@code not} and its goals' too
     * @param trusts the factions whose trust its conditions ask for, and the highest level of it
     * @param spots  the {@code at} of its goals
     */
    public record Node(String faction, Optional<String> pool, Optional<String> place, Set<String> after, Set<String> names, Map<String, Integer> trusts, Set<String> spots) {}

    /** A place: what its spots are called, and whether all it is are structures, which alone have spots. */
    public record Ground(Set<String> spots, boolean structures) {}

    private CommissionCheck() {}

    /** What is wrong, a line each; empty if nothing is. {@code factions} with the highest level of trust each has. */
    public static List<String> problems(Map<String, Node> commissions, Map<String, Ground> places, Set<String> pools, Map<String, Integer> factions) {
        List<String> out = new ArrayList<>();
        new TreeMap<>(places).forEach((id, place) -> {
            if (!place.spots.isEmpty() && !place.structures) out.add("place " + id + ": it has spots, but not all it is are structures: a moving or a town's building has none");
        });
        new TreeMap<>(commissions).forEach((id, c) -> {
            if (!factions.containsKey(c.faction)) out.add(id + ": no faction " + c.faction);
            new TreeMap<>(c.trusts).forEach((faction, level) -> {
                Integer top = factions.get(faction);
                if (top == null) out.add(id + ": no faction " + faction + " to trust anybody");
                else if (level > top) out.add(id + ": trust " + level + " of " + faction + ", which has " + top + " levels");
            });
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
        Map<String, Integer> trusts = new HashMap<>();
        c.requires().forEach(r -> collect(r, true, after, names, trusts));
        c.goals().forEach(g -> g.common().when().forEach(w -> collect(w, false, after, names, trusts)));
        return new Node(c.faction().toString(), c.offer().pool().map(ResourceLocation::toString), c.place().map(ResourceLocation::toString), after, names, trusts,
                c.goals().stream().flatMap(g -> g.common().at().stream()).collect(Collectors.toSet()));
    }

    private static void collect(Condition condition, boolean must, Set<String> after, Set<String> names, Map<String, Integer> trusts) {
        switch (condition) {
            case Conditions.AllOf all -> all.conditions().forEach(c -> collect(c, must, after, names, trusts));
            case Conditions.AnyOf any -> any.conditions().forEach(c -> collect(c, must && any.conditions().size() == 1, after, names, trusts));
            case Conditions.Not not -> collect(not.condition(), false, after, names, trusts);
            case When.Done done -> {
                names.add(done.commission().toString());
                if (must) after.add(done.commission().toString());
            }
            case TrustCondition trust -> trusts.merge(trust.faction().toString(), trust.level(), Math::max);
            default -> {}
        }
    }

    /** The commissions {@code condition} names. */
    public static Set<String> names(Condition condition) {
        Set<String> names = new HashSet<>();
        collect(condition, true, new HashSet<>(), names, new HashMap<>());
        return names;
    }

    /** What is wrong with the commissions as {@code server} has loaded them. */
    public static List<String> of(MinecraftServer server) {
        Map<String, Node> commissions = new HashMap<>();
        Commission.LOADER.entries().forEach((id, c) -> commissions.put(id.toString(), node(c)));
        Map<String, Ground> places = new HashMap<>();
        List<String> out = new ArrayList<>();
        misread(server, "apoc_trade/commission", Commission.CODEC, out);
        misread(server, "apoc_trade/commission_pool", Pool.CODEC, out);
        misread(server, "apoc_trade/place", Place.CODEC, out);
        new TreeMap<>(Commission.LOADER.entries()).forEach((id, c) -> {
            wordless(c).forEach(problem -> out.add(id + ": " + problem));
            unknown(server, c).forEach(problem -> out.add(id + ": " + problem));
        });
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
                Faction.LOADER.entries().entrySet().stream().collect(Collectors.toMap(e -> e.getKey().toString(), e -> e.getValue().trust().size() + 1))));
        return out;
    }

    /** The goals of {@code c} whose line, which the game puts together, would leave something out or say it wrong. */
    public static List<String> wordless(Commission c) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < c.goals().size(); i++) {
            Goal g = c.goals().get(i);
            if (g.common().text().isPresent()) continue;
            String goal = "goal " + (i + 1) + ", " + g.type() + ": ";
            if (!g.common().when().stream().allMatch(When::spoken)) out.add(goal + "the game has no words for all of its \"when\"; write its \"text\"");
            boolean named = switch (g) {
                case Goal.Deliver d -> When.named(d.ingredient());
                case Goal.Work w -> w.uses().stream().allMatch(When::named);
                default -> true;
            };
            if (!named) out.add(goal + "of a tag or several things only the first is named; write its \"text\"");
        }
        return out;
    }

    /** What {@code c} names by an id that {@code server} knows nothing of: with a mob it takes for a pig, say, it is never done. */
    public static List<String> unknown(MinecraftServer server, Commission c) {
        List<String> out = new ArrayList<>();
        c.requires().forEach(r -> unknown(server, r, out));
        for (Goal g : c.goals()) {
            g.common().when().forEach(w -> unknown(server, w, out));
            if (g instanceof Goal.Kill kill) {
                ResourceLocation id = kill.entity().id();
                boolean there = kill.entity().tag() ? BuiltInRegistries.ENTITY_TYPE.getTag(TagKey.create(Registries.ENTITY_TYPE, id)).isPresent() : BuiltInRegistries.ENTITY_TYPE.containsKey(id);
                if (!there) out.add("no entity " + kill.entity());
            }
            if (g instanceof Goal.Advance a && server.getAdvancements().get(a.advancement()) == null) out.add("no advancement " + a.advancement());
            if (g instanceof Goal.Fetch fetch && !BuiltInRegistries.ITEM.containsKey(fetch.look())) out.add("no item " + fetch.look());
            if (g instanceof Goal.Deliver deliver) nothing(deliver.ingredient(), out);
            if (g instanceof Goal.Work work) work.uses().ifPresent(uses -> nothing(uses, out));
        }
        c.reward().ifPresent(r -> unknown(server, r, out));
        return out;
    }

    /** An item tag nobody has is empty, and nothing is ever of it. */
    private static void nothing(Ingredient ingredient, List<String> out) {
        if (ingredient.hasNoItems()) out.add("no item is of the tag it takes");
    }

    private static void unknown(MinecraftServer server, Condition condition, List<String> out) {
        switch (condition) {
            case When.Wearing wearing -> wearing.items().forEach(i -> nothing(i, out));
            case When.Holding holding -> holding.item().ifPresent(i -> nothing(i, out));
            case Conditions.AllOf all -> all.conditions().forEach(c -> unknown(server, c, out));
            case Conditions.AnyOf any -> any.conditions().forEach(c -> unknown(server, c, out));
            case Conditions.Not not -> unknown(server, not.condition(), out);
            case Conditions.Advancement a when server.getAdvancements().get(a.advancement()) == null -> out.add("no advancement " + a.advancement());
            case UnlockTypes.Unlocked u when Unlock.LOADER.get(u.unlock()).isEmpty() -> out.add("no unlock " + u.unlock());
            // Without apoc-raid there are no regions, and none of these.
            case Conditions.Region region -> server.registryAccess().registry(ResourceKey.createRegistryKey(ApocRegistries.REGION_TYPES)).ifPresent(types ->
                    region.types().stream().filter(t -> !types.containsKey(t)).forEach(t -> out.add("no region type " + t)));
            default -> {}
        }
    }

    private static void unknown(MinecraftServer server, Reward reward, List<String> out) {
        switch (reward) {
            case Rewards.All all -> all.rewards().forEach(r -> unknown(server, r, out));
            case TradeRewards.Chance chance -> unknown(server, chance.reward(), out);
            case Rewards.RunFunction run when server.getFunctions().get(run.function()).isEmpty() -> out.add("no function " + run.function());
            case UnlockTypes.Give give -> give.unlock().stream().filter(u -> Unlock.LOADER.get(u).isEmpty()).forEach(u -> out.add("no unlock " + u));
            default -> {}
        }
    }

    /** The files in {@code folder} that did not load for a mistake in them, and the fields in them that are none. */
    private static <T> void misread(MinecraftServer server, String folder, Codec<T> codec, List<String> out) {
        Codec<Optional<T>> conditional = ConditionalOps.createConditionalCodec(codec);
        new TreeMap<>(server.getResourceManager().listResources(folder, file -> file.getPath().endsWith(".json"))).forEach((file, resource) -> {
            HeededOps heeded = new HeededOps();
            ConditionalOps<JsonElement> ops = new ConditionalOps<>(server.registryAccess().createSerializationContext(heeded), server.getServerResources().managers().getConditionContext());
            try (Reader reader = resource.openAsReader()) {
                DataResult<Optional<T>> read = conditional.parse(ops, GsonHelper.fromJson(new Gson(), reader, JsonElement.class));
                read.error().ifPresent(e -> out.add(file + ": " + e.message()));
                // Of one its conditions leave out nobody read the rest.
                if (read.result().flatMap(r -> r).isPresent()) heeded.unheeded().forEach(field -> out.add(file + ": no such field " + field));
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
