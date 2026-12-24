package dev.apoc.companion.client.wet;

import dev.apoc.companion.client.wet.WetProfile.Surface;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import org.joml.Vector3f;

/** Split colour interpolation at painted seams. No duplicate skin overlay, new UV atlas or extra draw pass. */
public record WetMask(int width, int height, IntBinaryOperator rgb) {
    /** Coordinates in the original quad (0 to 1 along edges 01 and 03), before any mirroring of UVs. */
    public record Tile(Surface surface, GeoVertex[] vertices, float x, float y, float w, float h) {}

    private record Run(int start, int end, boolean skin) {}

    private static int length(GeoVertex a, GeoVertex b, int width, int height) {
        return Math.max(1, Math.round(Math.max(Math.abs(b.texU() - a.texU()) * width, Math.abs(b.texV() - a.texV()) * height)));
    }

    private static float uv(float a, float b, float c, float x, float y) {
        return a + (b - a) * x + (c - a) * y;
    }

    private boolean skin(GeoVertex[] v, float x, float y, Set<Integer> palette) {
        float u = uv(v[0].texU(), v[1].texU(), v[3].texU(), x, y);
        float t = uv(v[0].texV(), v[1].texV(), v[3].texV(), x, y);
        return palette.contains(rgb.applyAsInt(Math.clamp((int) (u * width), 0, width - 1),
                Math.clamp((int) (t * height), 0, height - 1)) & 0xffffff);
    }

    private static GeoVertex at(GeoVertex[] v, float x, float y) {
        Vector3f a = v[0].position(), b = v[1].position(), c = v[3].position();
        Vector3f p = new Vector3f(uv(a.x, b.x, c.x, x, y), uv(a.y, b.y, c.y, x, y), uv(a.z, b.z, c.z, x, y));
        return new GeoVertex(p, uv(v[0].texU(), v[1].texU(), v[3].texU(), x, y),
                uv(v[0].texV(), v[1].texV(), v[3].texV(), x, y));
    }

    /** Bake once at reload. Coalesce identical runs across rows so flat-colour areas remain a single quad. */
    Tile[] split(GeoQuad face, Set<Integer> palette, Surface skin, Surface fabric) {
        GeoVertex[] v = face.vertices();
        int w = length(v[0], v[1], width, height), h = length(v[0], v[3], width, height);
        if ((long) w * h > 262144) throw new IllegalArgumentException("wet mask face too large");
        List<Tile> tiles = new ArrayList<>();
        Map<Run, Integer> open = new HashMap<>();
        for (int y = 0; y <= h; y++) {
            Map<Run, Integer> next = new HashMap<>();
            if (y < h) {
                float row = (y + .5F) / h;
                boolean last = skin(v, .5F / w, row, palette);
                int start = 0;
                for (int x = 1; x <= w; x++) {
                    boolean current = x < w && skin(v, (x + .5F) / w, row, palette);
                    if (x == w || last != current) {
                        Run key = new Run(start, x, last);
                        Integer top = open.remove(key);
                        next.put(key, top == null ? y : top);
                        start = x;
                        last = current;
                    }
                }
            }
            for (var e : open.entrySet()) {
                Run run = e.getKey();
                float x0 = (float) run.start / w, x1 = (float) run.end / w;
                float y0 = (float) e.getValue() / h, y1 = (float) y / h;
                GeoVertex[] vertices = x0 == 0 && y0 == 0 && x1 == 1 && y1 == 1 ? v :
                        new GeoVertex[]{at(v, x0, y0), at(v, x1, y0), at(v, x1, y1), at(v, x0, y1)};
                tiles.add(new Tile(run.skin ? skin : fabric, vertices, x0, y0, x1 - x0, y1 - y0));
                if (tiles.size() > 4096) throw new IllegalArgumentException("wet mask too fragmented");
            }
            open = next;
        }
        return tiles.toArray(Tile[]::new);
    }
}
