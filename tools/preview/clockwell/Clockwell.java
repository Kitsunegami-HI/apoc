import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Offline lighting for the Clockwell studies. Does not affect the game or other preview jobs. */
public final class Clockwell {
    private static Preview.Colour light(Preview.View view, Preview.Hit hit, double r, double g, double b,
                                        double face, double sky, double lamp, double day) {
        String block = hit.block == null ? "" : hit.block.name;
        String texture = hit.quad.tex.id;
        if (block.equals("apoc_facility:town_plaster_white")) {
            r = r * .38 + 215 * .62;
            g = g * .38 + 210 * .62;
            b = b * .38 + 195 * .62;
        }
        // Warm bounce under the eaves and softer side shading on timber.
        if (hit.quad.shade) face *= 1 + .12 * hit.quad.nx * hit.quad.nx / Preview.shade(hit.quad);
        double room = (1 - sky) * (.36 + lamp * .88);
        r *= face * (Math.max(day, lamp) * 1.09 + room * .39);
        g *= face * (Math.max(day, lamp * .93) * 1.055 + room * .15);
        b *= face * (Math.max(day, lamp * .8) * .99 + room * .02);
        if (lamp > .05) {
            r += 36 * lamp;
            g += 18 * lamp;
            b += 4 * lamp;
        }
        boolean dusk = view.ambient < .5;
        if (dusk) {
            double pool = Math.max(0, lamp - .03);
            r = r * (.54 + .72 * pool) + 84 * pool;
            g = g * (.63 + .42 * pool) + 41 * pool;
            b = b * (.86 + .1 * pool) + 9 * pool;
        }
        if (texture.endsWith("/amber.png") || texture.endsWith("/warm.png")) {
            double glow = (texture.endsWith("/amber.png") ? 1 : .68) * (dusk ? 1 : .27);
            double pane = Math.min(1, (hit.quad.texel(hit.s, hit.r) >> 8 & 255) / 154.);
            r += 194 * glow * pane;
            g += 115 * glow * pane;
            b += 41 * glow * pane;
        }
        if (texture.endsWith("/bottle.png")) {
            r += 10;
            g += 54;
            b += 43;
        }
        if (block.equals("minecraft:lantern")) {
            r += 39;
            g += 18;
        }
        return new Preview.Colour(r, g, b);
    }

    public static void main(String[] args) throws Exception {
        JsonObject job = JsonParser.parseString(Files.readString(Path.of("scene/render.json"))).getAsJsonObject();
        var roots = new ArrayList<>(List.of(Path.of(args[0])));
        var jars = new ArrayList<Path>();
        if (args.length > 1) jars.add(Path.of(args[1]));
        else roots.add(Path.of("fallback"));
        var assets = new Preview.Assets(roots, jars);
        Preview.scene(assets, new Preview.Baker(assets), job, Clockwell::light);
        if (!Preview.MISSING.isEmpty()) throw new IllegalStateException("Missing assets: " + Preview.MISSING);
    }
}
