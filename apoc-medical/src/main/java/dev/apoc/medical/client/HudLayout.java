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
 * replace it). Written to match the figure the art session draws (#90, #131): a mark between the lines of its part, over
 * none of them ({@code HudLayoutTest}). The sprites' size comes from the sprites themselves.
 *
 * @param padding how far the panel reaches past the figure on every side, in figure pixels
 * @param marks   per part, where its wound marks go (each mark's top left, in figure pixels), one kind of wound to a
 *                spot; a part has as many spots as it can show marks
 */
public record HudLayout(int padding, Map<Part, List<Spot>> marks) {
    public static final ResourceLocation FILE = ApocMedical.id("hud/body.json");
    /** Used while the file is missing or broken: no marks on the figure. */
    public static final HudLayout NONE = new HudLayout(3, Map.of());

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Codec<Part> PART = Codec.STRING.comapFlatMap(
            s -> Optional.ofNullable(Part.byId(s)).map(DataResult::success).orElseGet(() -> DataResult.error(() -> "no part " + s)),
            Part::id);

    /** Where a mark goes: its top left, in figure pixels. Written {@code [x, y]}. */
    public record Spot(int x, int y) {
        static final Codec<Spot> CODEC = Codec.INT.listOf().comapFlatMap(
                l -> l.size() == 2 ? DataResult.success(new Spot(l.get(0), l.get(1))) : DataResult.error(() -> "expected [x, y], got " + l),
                s -> List.of(s.x, s.y));
    }

    public static final Codec<HudLayout> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.NON_NEGATIVE_INT.optionalFieldOf("padding", 3).forGetter(HudLayout::padding),
            Codec.unboundedMap(PART, Spot.CODEC.listOf()).fieldOf("marks").forGetter(HudLayout::marks)
    ).apply(i, (padding, marks) -> new HudLayout(padding, marks.isEmpty() ? Map.of() : new EnumMap<>(marks))));

    /** {@code part}'s spots; none when the layout gives it none. */
    public List<Spot> spots(Part part) {
        return marks.getOrDefault(part, List.of());
    }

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
