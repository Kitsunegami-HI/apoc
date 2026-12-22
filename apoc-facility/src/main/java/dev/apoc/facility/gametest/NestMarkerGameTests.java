package dev.apoc.facility.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.worldgen.OtherModsProcessor;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The places for raid's nests in the buildings: each building draws one of them at most, by an occupation of its own. */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class NestMarkerGameTests {
    /** How likely each building is to have a nest, of ten; the mall while the infected hold it. */
    private static final Map<String, Double> CHANCES = Map.of("quarantined_building_nest", 8.0, "general_hospital_nest", 5.0, "bio_lab_nest", 5.0,
            "mega_mall_nest", 5.0, "clinic_nest", 3.0, "triage_camp_nest", 3.0);

    private NestMarkerGameTests() {}

    @GameTest(template = "gametest/empty_48")
    public static void eachBuildingDrawsOnePlaceOrNone(GameTestHelper h) {
        // By occupation, then by the way the building is made (woodland or desert, whole or a ruin), the sides its markers wait for.
        Map<String, Map<String, List<String>>> named = new TreeMap<>();
        h.getLevel().registryAccess().registryOrThrow(Registries.PROCESSOR_LIST).entrySet().forEach(list -> {
            String name = list.getKey().location().getPath(), made = (name.contains("desert") ? "desert" : "") + (name.endsWith("_ruined") ? " ruined" : "");
            list.getValue().list().stream().filter(OtherModsProcessor.class::isInstance).flatMap(p -> ((OtherModsProcessor) p).swaps().stream())
                    .filter(s -> s.state().getString("Name").equals("apoc_raid:nest_marker")).forEach(s -> {
                        CompoundTag when = s.nbt().orElseThrow(() -> new GameTestAssertException(name + ": a nest marker that always brings one")).getCompound("when");
                        String nest = null;
                        for (String occupation : when.getAllKeys()) {
                            h.assertTrue(sides(h, occupation).containsKey(when.getString(occupation)), name + ": " + occupation + " has no side " + when.getString(occupation));
                            if (occupation.endsWith("_nest")) nest = occupation.substring(occupation.indexOf(':') + 1);
                        }
                        h.assertTrue(nest != null, name + ": a nest marker drawn by none of the nests' occupations: " + when);
                        h.assertTrue(when.contains("apoc_facility:mega_mall") == nest.equals("mega_mall_nest"), name + ": who holds the mall is asked of " + when);
                        for (String template : templates(name)) {
                            h.assertTrue(airAt(h, template, s.at()), name + ": " + template + " has no air of its own at " + s.at().toShortString() + " for the marker to take the place of");
                        }
                        named.computeIfAbsent(nest, n -> new HashMap<>()).computeIfAbsent(made, m -> new ArrayList<>()).add(when.getString("apoc_facility:" + nest));
                    });
        });
        h.assertTrue(named.keySet().equals(CHANCES.keySet()), "nests in " + named.keySet());
        CHANCES.forEach((nest, chance) -> {
            Map<String, Integer> sides = sides(h, "apoc_facility:" + nest);
            int all = sides.values().stream().mapToInt(i -> i).sum(), some = all - sides.get("none");
            h.assertTrue(Math.abs(10.0 * some / all - chance) < 1e-6, nest + " comes " + some + " times of " + all);
            List<String> each = sides.keySet().stream().filter(s -> !s.equals("none")).sorted().toList();
            named.get(nest).forEach((made, sidesNamed) -> h.assertTrue(sidesNamed.stream().sorted().toList().equals(each), nest + " (" + made + "): places " + sidesNamed + " for " + each));
        });
        h.succeed();
    }

    /** The templates a processor list is for: {@code clinic_desert_ruined}, or a tile of a larger building, {@code bio_lab/tile_0_0_0}. */
    private static List<String> templates(String list) {
        String whole = list.replaceFirst("_ruined$", "");
        int slash = whole.indexOf('/');
        if (slash < 0) return List.of(whole.replaceFirst("_(woodland|desert)$", "/$1"));
        return Stream.of("woodland", "desert").map(v -> whole.substring(0, slash) + "/" + v + whole.substring(slash)).toList();
    }

    private static boolean airAt(GameTestHelper h, String template, BlockPos at) {
        return h.getLevel().getStructureManager().get(ApocFacility.id(template)).orElseThrow(() -> new GameTestAssertException("no template " + template))
                .filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.AIR).stream().anyMatch(b -> b.pos().equals(at));
    }

    /** The sides of an occupation, read from its file: raid, which knows what one is, is not here. */
    private static Map<String, Integer> sides(GameTestHelper h, String occupation) {
        ResourceLocation id = ResourceLocation.parse(occupation);
        try (Reader in = h.getLevel().getServer().getResourceManager().openAsReader(id.withPath(p -> "apoc_raid/occupation/" + p + ".json"))) {
            JsonObject sides = JsonParser.parseReader(in).getAsJsonObject().getAsJsonObject("sides");
            return sides.keySet().stream().collect(Collectors.toMap(s -> s, s -> sides.get(s).getAsInt()));
        } catch (IOException e) {
            throw new GameTestAssertException("no occupation " + occupation);
        }
    }
}
