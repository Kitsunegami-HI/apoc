package dev.apoc.companion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** The companion models in the mod's resources: {@code geo/<character>_<outfit>.geo.json} ({@link Outfit#model(net.minecraft.resources.ResourceLocation)}). */
public final class ModelFiles {
    static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    private ModelFiles() {}

    /** Every model, by name ({@code senryou_field}, {@code kotoba_shop}, ...), sorted. */
    public static List<String> all() throws IOException {
        try (Stream<Path> files = Files.list(RESOURCES.resolve("assets/apoc_companion/geo"))) {
            return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".geo.json"))
                    .map(n -> n.substring(0, n.length() - ".geo.json".length()))
                    .filter(n -> Stream.of(Outfit.values()).anyMatch(o -> n.endsWith("_" + o.serialName()))).sorted().toList();
        }
    }

    /** Every model in an outfit that takes gear ({@link Outfit#showsGear}). */
    static List<String> geared() throws IOException {
        return all().stream().filter(n -> Stream.of(Outfit.values()).anyMatch(o -> o.showsGear() && n.endsWith("_" + o.serialName()))).toList();
    }
}
