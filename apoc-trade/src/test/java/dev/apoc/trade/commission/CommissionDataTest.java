package dev.apoc.trade.commission;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.trade.place.Place;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * Looks over the commissions of the whole repository, whichever mod's data they are in, without the game: by
 * {@link CommissionCheck}'s rules, and for what the game cannot tell because the mod may just not be there: whether the
 * structures, the town's buildings and those that change place exist. And keeps {@code docs/quest-places.md}, which
 * commissions hang on which building: {@code ./gradlew :apoc-trade:test -PquestTable} writes it anew.
 */
class CommissionDataTest {
    private static final Path ROOT = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("../../../..").normalize();
    private static final String TABLE = "docs/quest-places.md";

    /** Of all mods: what is in {@code data/<namespace>/<folder>/}, by id. Not the GameTests'. */
    private static Map<String, JsonObject> all(String folder) throws IOException {
        Map<String, JsonObject> out = new TreeMap<>();
        each(folder, (id, file) -> {
            try {
                // As strictly as the game does.
                out.put(id, GsonHelper.fromJson(new Gson(), Files.readString(file), JsonObject.class));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } catch (JsonParseException e) {
                throw new AssertionError(ROOT.relativize(file) + ": " + e.getMessage(), e);
            }
        });
        return out;
    }

    private static Set<String> ids(String folder) throws IOException {
        Set<String> out = new HashSet<>();
        each(folder, (id, file) -> out.add(id));
        return out;
    }

    private static void each(String folder, BiConsumer<String, Path> found) throws IOException {
        for (Path mod : list(ROOT)) {
            if (!mod.getFileName().toString().startsWith("apoc-")) continue;
            for (Path namespace : list(mod.resolve("src/main/resources/data"))) {
                Path in = namespace.resolve(folder);
                if (!Files.isDirectory(in)) continue;
                try (Stream<Path> files = Files.walk(in)) {
                    for (Path f : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                        String path = in.relativize(f).toString().replace('\\', '/');
                        if (!path.startsWith("gametest/")) found.accept(namespace.getFileName() + ":" + path.substring(0, path.length() - 5), f);
                    }
                }
            }
        }
    }

    private static List<Path> list(Path in) throws IOException {
        if (!Files.isDirectory(in)) return List.of();
        try (Stream<Path> files = Files.list(in)) {
            return files.filter(Files::isDirectory).sorted().toList();
        }
    }

    private static Optional<String> string(JsonObject in, String key) {
        return in.has(key) && in.get(key).isJsonPrimitive() ? Optional.of(in.get(key).getAsString()) : Optional.empty();
    }

    private static JsonArray array(JsonObject in, String key) {
        return in.has(key) ? in.getAsJsonArray(key) : new JsonArray();
    }

    private static List<String> strings(JsonObject in, String key) {
        List<String> out = new ArrayList<>();
        array(in, key).forEach(e -> out.add(e.getAsString()));
        return out;
    }

    private static CommissionCheck.Node node(JsonObject c) {
        Set<String> after = new HashSet<>(), names = new HashSet<>();
        Map<String, Integer> trusts = new HashMap<>();
        array(c, "requires").forEach(r -> collect(r.getAsJsonObject(), true, after, names, trusts));
        array(c, "goals").forEach(g -> array(g.getAsJsonObject(), "when").forEach(w -> collect(w.getAsJsonObject(), false, after, names, trusts)));
        Optional<String> pool = c.has("offer") && c.get("offer").isJsonObject() ? string(c.getAsJsonObject("offer"), "pool") : Optional.empty();
        Set<String> spots = new HashSet<>();
        array(c, "goals").forEach(g -> string(g.getAsJsonObject(), "at").ifPresent(spots::add));
        return new CommissionCheck.Node(c.get("faction").getAsString(), pool, string(c, "place"), after, names, trusts, spots);
    }

    private static void collect(JsonObject condition, boolean must, Set<String> after, Set<String> names, Map<String, Integer> trusts) {
        switch (condition.get("type").getAsString()) {
            case "apoc:all_of" -> array(condition, "conditions").forEach(c -> collect(c.getAsJsonObject(), must, after, names, trusts));
            case "apoc:any_of" -> array(condition, "conditions").forEach(c -> collect(c.getAsJsonObject(), must && array(condition, "conditions").size() == 1, after, names, trusts));
            case "apoc:not" -> collect(condition.getAsJsonObject("condition"), false, after, names, trusts);
            case "apoc_trade:done" -> {
                names.add(condition.get("commission").getAsString());
                if (must) after.add(condition.get("commission").getAsString());
            }
            case "apoc_trade:trust" -> trusts.merge(condition.get("faction").getAsString(), condition.get("level").getAsInt(), Math::max);
            default -> {}
        }
    }

    /** The mods a file waits for. */
    private static Set<String> mods(JsonObject file) {
        Set<String> out = new HashSet<>();
        for (JsonElement c : array(file, "neoforge:conditions")) string(c.getAsJsonObject(), "modid").ifPresent(out::add);
        return out;
    }

    @Test
    void theCommissionsOfAllModsHangTogether() throws IOException {
        Map<String, JsonObject> commissions = all("apoc_trade/commission"), places = all("apoc_trade/place");
        assertTrue(commissions.size() > 25, "found only " + commissions.size() + " commissions under " + ROOT);
        Map<String, CommissionCheck.Node> nodes = new HashMap<>();
        commissions.forEach((id, c) -> nodes.put(id, node(c)));
        Map<String, CommissionCheck.Ground> grounds = new HashMap<>();
        places.forEach((id, p) -> grounds.put(id, new CommissionCheck.Ground(p.has("spots") ? p.getAsJsonObject("spots").keySet() : Set.of(), !p.has("moving") && !p.has("buildings"))));
        List<String> problems = new ArrayList<>(CommissionCheck.problems(nodes, grounds, ids("apoc_trade/commission_pool"),
                all("apoc_trade/faction").entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> array(e.getValue(), "trust").size() + 1))));

        Set<String> structures = ids("worldgen/structure"), tags = ids("tags/worldgen/structure"), moving = ids("apoc_ark/moving_structure");
        Set<String> buildings = ids("lostcities/buildings");
        buildings.addAll(ids("lostcities/multibuildings"));
        places.forEach((id, p) -> {
            for (String s : strings(p, "structures")) {
                boolean ours = s.replace("#", "").startsWith("apoc_");
                if (ours && !(s.startsWith("#") ? tags.contains(s.substring(1)) : structures.contains(s))) problems.add("place " + id + ": no structure " + s);
            }
            if (p.has("mirrored")) p.getAsJsonObject("mirrored").keySet().stream().filter(t -> !template(t)).forEach(t -> problems.add("place " + id + ": no template " + t));
            strings(p, "moving").stream().filter(m -> !moving.contains(m)).forEach(m -> problems.add("place " + id + ": nothing that changes place is " + m));
            strings(p, "buildings").stream().filter(b -> buildings.stream().noneMatch(is -> Place.alike(b, is))).forEach(b -> problems.add("place " + id + ": no building " + b));
        });
        Stream.concat(commissions.keySet().stream(), places.keySet().stream()).filter(id -> ResourceLocation.tryParse(id) == null)
                .forEach(id -> problems.add(id + ": the game takes no file of that name; small letters, digits and _ only"));
        commissions.forEach((id, c) -> {
            Set<String> needed = speaksOf(c);
            string(c, "place").map(places::get).ifPresent(p -> needed.addAll(mods(p)));
            missing(id, needed, c, problems);
        });
        places.forEach((id, p) -> missing("place " + id, speaksOf(p), p, problems));
        assertTrue(problems.isEmpty(), () -> problems.size() + " wrong:\n  " + String.join("\n  ", problems));
    }

    /** Whether some mod has the structure template {@code id}. */
    private static boolean template(String id) {
        String[] parts = id.split(":", 2);
        try {
            for (Path mod : list(ROOT)) if (parts.length == 2 && Files.isRegularFile(mod.resolve("src/main/resources/data/" + parts[0] + "/structure/" + parts[1] + ".nbt"))) return true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return false;
    }

    /** Says what of the mods {@code needed} the file {@code id} does not wait for. */
    private static void missing(String id, Set<String> needed, JsonObject file, List<String> problems) {
        Set<String> missing = new TreeSet<>(needed);
        missing.removeAll(mods(file));
        if (!missing.isEmpty()) problems.add(id + ": it takes " + missing + " to be there; say so in its neoforge:conditions");
        // One that waits for what is no mod never comes, and nobody says so.
        Set<String> strange = new TreeSet<>(mods(file));
        strange.removeIf(m -> m.equals("tacz") || Files.isDirectory(ROOT.resolve(m.replace('_', '-'))));
        if (!strange.isEmpty()) problems.add(id + ": it waits for " + strange + ", no mod of ours; for the guns of a gun pack it is tacz");
    }

    /** The mods whose things {@code file} names, but for those that are always there. */
    private static Set<String> speaksOf(JsonElement file) {
        Set<String> out = new TreeSet<>();
        if (file.isJsonObject()) {
            file.getAsJsonObject().entrySet().stream().filter(e -> !e.getKey().equals("neoforge:conditions")).forEach(e -> {
                // A gun pack is no mod: what its guns, attachments and rounds take is TaCZ.
                if (Set.of("gun", "GunId", "AttachmentId", "AmmoId").contains(e.getKey())) {
                    out.add("tacz");
                    return;
                }
                out.addAll(speaksOf(e.getValue()));
                // The components of an item.
                if (e.getKey().contains(":")) out.addAll(speaksOf(new JsonPrimitive(e.getKey())));
            });
        } else if (file.isJsonArray()) {
            file.getAsJsonArray().forEach(e -> out.addAll(speaksOf(e)));
        } else if (file.isJsonPrimitive() && file.getAsJsonPrimitive().isString() && file.getAsString().matches("#?[a-z0-9_.-]+:[a-z0-9_./*-]+")) {
            out.add(file.getAsString().replace("#", "").split(":")[0]);
        }
        out.removeAll(Set.of("minecraft", "neoforge", "c", "apoc", "apoc_trade"));
        return out;
    }

    /** Every name and text the files translate is in both languages, in whichever mod's. */
    @Test
    void whatTheySayIsInBothLanguages() throws IOException {
        List<String> problems = new ArrayList<>();
        for (String language : List.of("zh_cn", "en_us")) {
            Set<String> words = words(language).keySet();
            for (String folder : List.of("apoc_trade/commission", "apoc_trade/commission_pool", "apoc_trade/place")) {
                all(folder).forEach((id, file) -> Stream.concat(keys(file).stream(), tagged(file).stream()).filter(key -> !words.contains(key)).forEach(key -> problems.add(folder + " " + id + ": " + language + " has no " + key)));
            }
        }
        assertTrue(problems.isEmpty(), () -> String.join("\n  ", problems));
    }

    /** What the kinds of mobs are called that goals without a {@code text} name by a tag: the game has no names for those. */
    private static List<String> tagged(JsonObject commission) {
        return array(commission, "goals").asList().stream().map(JsonElement::getAsJsonObject).filter(g -> !g.has("text")).flatMap(g -> string(g, "entity").stream())
                .filter(e -> e.startsWith("#")).map(e -> "tag.entity_type." + e.substring(1).replace(':', '.').replace('/', '.')).toList();
    }

    private static Set<String> keys(JsonElement in) {
        Set<String> out = new TreeSet<>();
        if (in.isJsonObject()) {
            string(in.getAsJsonObject(), "translate").ifPresent(out::add);
            in.getAsJsonObject().entrySet().forEach(e -> out.addAll(keys(e.getValue())));
        }
        if (in.isJsonArray()) in.getAsJsonArray().forEach(e -> out.addAll(keys(e)));
        return out;
    }

    /** Every file is read as the game reads it; what other mods add to the game's registries is taken on trust. */
    @Test
    void theGameCanReadThem() throws IOException {
        List<String> problems = new ArrayList<>();
        // With the enchantments and whatever else the game itself keeps as data.
        HolderLookup.Provider registries = VanillaRegistries.createLookup();
        read(registries, "apoc_trade/commission", Commission.CODEC, problems);
        read(registries, "apoc_trade/commission_pool", Pool.CODEC, problems);
        read(registries, "apoc_trade/place", Place.CODEC, problems);
        assertTrue(problems.isEmpty(), () -> problems.size() + " wrong:\n  " + String.join("\n  ", problems));
    }

    private static void read(HolderLookup.Provider registries, String folder, Codec<?> codec, List<String> problems) throws IOException {
        all(folder).forEach((id, file) -> {
            HeededOps heeded = new HeededOps();
            DataResult<?> read = codec.parse(registries.createSerializationContext(heeded), ours(file, false));
            read.error().ifPresent(e -> problems.add(folder + " " + id + ": " + e.message()));
            if (read.isSuccess()) heeded.unheeded().forEach(field -> problems.add(folder + " " + id + ": no such field " + field));
            if (read.result().orElse(null) instanceof Commission c) CommissionCheck.wordless(c).forEach(problem -> problems.add(folder + " " + id + ": " + problem));
        });
    }

    /** {@code file} with a stick for every item of another mod, and without the components other mods know. */
    private static JsonElement ours(JsonElement file, boolean stack) {
        if (file.isJsonArray()) {
            JsonArray out = new JsonArray();
            file.getAsJsonArray().forEach(e -> out.add(ours(e, false)));
            return out;
        }
        if (!file.isJsonObject()) return file;
        JsonObject out = new JsonObject();
        file.getAsJsonObject().entrySet().forEach(e -> {
            String key = e.getKey();
            JsonElement value = e.getValue();
            boolean foreign = !speaksOf(value).isEmpty() && value.isJsonPrimitive();
            if (key.equals("neoforge:conditions") || !speaksOf(new JsonPrimitive(key)).isEmpty()) return;
            out.add(key, foreign && (key.equals("item") || stack && key.equals("id")) ? new JsonPrimitive("minecraft:stick") : ours(value, key.equals("item")));
        });
        return out;
    }

    // --- the table

    private static String name(JsonElement text, Map<String, String> words) {
        if (text == null) return "";
        if (text.isJsonPrimitive()) return text.getAsString();
        String key = string(text.getAsJsonObject(), "translate").orElse("");
        return words.getOrDefault(key, key);
    }

    private static Map<String, String> words(String language) throws IOException {
        Map<String, String> words = new HashMap<>();
        for (Path mod : list(ROOT)) {
            for (Path namespace : list(mod.resolve("src/main/resources/assets"))) {
                Path file = namespace.resolve("lang/" + language + ".json");
                if (!Files.isRegularFile(file)) continue;
                JsonParser.parseString(Files.readString(file)).getAsJsonObject().entrySet().forEach(e -> {
                    if (e.getValue().isJsonPrimitive()) words.put(e.getKey(), e.getValue().getAsString());
                });
            }
        }
        return words;
    }

    private static String table() throws IOException {
        Map<String, String> words = words("zh_cn");
        Map<String, JsonObject> commissions = all("apoc_trade/commission");
        StringBuilder out = new StringBuilder("""
                # 哪座建筑绑了哪些委托

                这张表是生成的，不要手改：`./gradlew :apoc-trade:test -PquestTable`。怎么写委托见 [quest-content.md](quest-content.md)。

                | 地方 | 是哪些建筑 | 房间 | 委托 |
                | --- | --- | --- | --- |
                """);
        all("apoc_trade/place").forEach((id, p) -> {
            List<String> is = new ArrayList<>();
            for (String kind : List.of("structures", "moving", "buildings")) strings(p, kind).forEach(s -> is.add("`" + s + "`" + (s.startsWith("#") ? "（" + tagged(s.substring(1), new TreeSet<>()).stream().map(t -> "`" + t + "`").collect(Collectors.joining("、")) + "）" : "")));
            List<String> spots = new ArrayList<>();
            if (p.has("spots")) p.getAsJsonObject("spots").entrySet().forEach(e -> spots.add("`" + e.getKey() + "` " + name(e.getValue().getAsJsonObject().get("name"), words)));
            List<String> bound = new ArrayList<>();
            commissions.forEach((c, commission) -> {
                if (string(commission, "place").filter(id::equals).isEmpty()) return;
                String goals = array(commission, "goals").asList().stream().map(JsonElement::getAsJsonObject)
                        .map(g -> g.get("type").getAsString() + string(g, "at").map(at -> " " + at).orElse("")).collect(Collectors.joining("，"));
                bound.add("`" + c + "` " + name(commission.get("title"), words) + "（" + goals + "）");
            });
            out.append("| `").append(id).append("` ").append(name(p.get("name"), words)).append(" | ").append(String.join("<br>", is)).append(" | ")
                    .append(String.join("<br>", spots)).append(" | ").append(bound.isEmpty() ? "还没有" : String.join("<br>", bound)).append(" |\n");
        });
        return out.toString();
    }

    /** The structures in the tag {@code tag}, those of the tags in it too, of all mods that add to it. */
    private static Set<String> tagged(String tag, Set<String> seen) {
        Set<String> out = new TreeSet<>();
        if (!seen.add(tag)) return out;
        String[] parts = tag.split(":", 2);
        try {
            for (Path mod : list(ROOT)) {
                Path file = mod.resolve("src/main/resources/data/" + parts[0] + "/tags/worldgen/structure/" + parts[1] + ".json");
                if (!Files.isRegularFile(file)) continue;
                for (JsonElement e : array(JsonParser.parseString(Files.readString(file)).getAsJsonObject(), "values")) {
                    String value = e.isJsonObject() ? e.getAsJsonObject().get("id").getAsString() : e.getAsString();
                    if (value.startsWith("#")) out.addAll(tagged(value.substring(1), seen));
                    else out.add(value);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    @Test
    void aTagInTheTableIsSpeltOut() {
        // Of two mods, some with "required".
        Set<String> renewed = tagged("apoc_raid:renewed", new TreeSet<>());
        assertTrue(renewed.contains("apoc_facility:clinic") && renewed.stream().anyMatch(s -> s.startsWith("apoc_land:")), "found " + renewed);
    }

    @Test
    void theTableOfPlacesIsUpToDate() throws IOException {
        Path file = ROOT.resolve(TABLE);
        String table = table();
        if (Boolean.getBoolean("apoc.trade.quest_table")) Files.writeString(file, table);
        String kept = Files.isRegularFile(file) ? Files.readString(file).replace("\r\n", "\n") : "";
        assertTrue(table.equals(kept), TABLE + " is out of date: ./gradlew :apoc-trade:test -PquestTable writes it");
    }
}
