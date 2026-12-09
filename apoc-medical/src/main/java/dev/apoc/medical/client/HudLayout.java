package dev.apoc.medical.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Part;
import java.io.Reader;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/**
 * Where the body HUD puts things on its figure, read from {@code assets/apoc_medical/hud/body.json} (a resource pack can
 * replace it). The art session draws the figure's sprites and writes this file to match them (#90); the sprites' size
 * comes from the sprites themselves.
 *
 * @param padding  how far the panel reaches past the figure on every side, in figure pixels
 * @param maxMarks the most wound marks drawn on one part
 * @param marks    per part, where its first wound mark goes and how far each next one moves
 */
public record HudLayout(int padding, int maxMarks, Map<Part, Anchor> marks) {
    public static final ResourceLocation FILE = ApocMedical.id("hud/body.json");
    /** Used while the file is missing or broken: no marks on the figure. */
    public static final HudLayout NONE = new HudLayout(3, 3, Map.of());

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Codec<int[]> PAIR = Codec.INT.listOf().comapFlatMap(
            l -> l.size() == 2 ? DataResult.success(new int[] {l.get(0), l.get(1)}) : DataResult.error(() -> "expected [x, y], got " + l),
            a -> List.of(a[0], a[1]));
    private static final Codec<Part> PART = Codec.STRING.comapFlatMap(
            s -> Optional.ofNullable(Part.byId(s)).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "no part " + s)),
            Part::id);

    /** A part's first mark goes at {@code (x, y)} (the mark's top left, in figure pixels); each next one {@code (dx, dy)} on. */
    public record Anchor(int x, int y, int dx, int dy) {
        static final Codec<Anchor> CODEC = RecordCodecBuilder.create(i -> i.group(
                PAIR.fieldOf("at").forGetter(a -> new int[] {a.x, a.y}),
                PAIR.fieldOf("step").forGetter(a -> new int[] {a.dx, a.dy})
        ).apply(i, (at, step) -> new Anchor(at[0], at[1], step[0], step[1])));

        /** Where the {@code n}th mark (from 0) goes. */
        public int[] at(int n) {
            return new int[] {x + n * dx, y + n * dy};
        }
    }

    public static final Codec<HudLayout> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("padding", 3).forGetter(HudLayout::padding),
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("max_marks", 3).forGetter(HudLayout::maxMarks),
            Codec.unboundedMap(PART, Anchor.CODEC).fieldOf("marks").forGetter(HudLayout::marks)
    ).apply(i, (padding, max, marks) -> new HudLayout(padding, max, marks.isEmpty() ? Map.of() : new EnumMap<>(marks))));

    private static volatile HudLayout current = NONE;

    /** The layout in use. */
    public static HudLayout current() {
        return current;
    }

    /** Reads a layout; {@link #NONE} (and a warning) when the JSON is not a layout, even in part. */
    public static HudLayout parse(JsonElement json) {
        DataResult<HudLayout> result = CODEC.parse(JsonOps.INSTANCE, json);
        result.error().ifPresent(e -> LOGGER.warn("{}: {}", FILE, e.message()));
        return result.error().isPresent() ? NONE : result.getOrThrow();
    }

    /** Re-reads the file when resources reload. Client only (registered by {@code ApocMedical}). */
    public static final class Loader extends SimplePreparableReloadListener<HudLayout> {
        @Override
        protected HudLayout prepare(ResourceManager manager, ProfilerFiller profiler) {
            Optional<Resource> resource = manager.getResource(FILE);
            if (resource.isEmpty()) {
                LOGGER.warn("{} is missing; the body HUD draws no wound marks on its figure", FILE);
                return NONE;
            }
            try (Reader reader = resource.get().openAsReader()) {
                return parse(JsonParser.parseReader(reader));
            } catch (Exception e) {
                LOGGER.warn("{} could not be read", FILE, e);
                return NONE;
            }
        }

        @Override
        protected void apply(HudLayout layout, ResourceManager manager, ProfilerFiller profiler) {
            current = layout;
        }
    }
}
