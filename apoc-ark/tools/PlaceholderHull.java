import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * Writes apoc-ark's placeholder hull, a structure template, with nothing but the JDK:
 *
 * <pre>java apoc-ark/tools/PlaceholderHull.java apoc-ark/src/main/resources/data/apoc_ark/structure/ark/placeholder_hull.nbt</pre>
 *
 * A round deck {@value #R} blocks in radius: the free-build zone in the middle (grass, radius {@value #FREE}, the
 * default {@code freeBuildZones} entry), a stone-brick ring marking its edge, the hull around it, and a glass rim. Four
 * rooms stand on the hull, doors towards the middle: the arrivals hall (south, with a warehouse cabinet), the pod bay
 * (north), the infirmary (east, two beds) and the quarantine deck (west); three landing pods stand in the pod bay, each
 * on a pod base. East of the pod bay is the ferry's berth, with its desk. Data markers (structure blocks in data mode) name the points the mod reads when it places the template; they are removed
 * then. The template is 1.21.1 data (DataVersion 3955).
 */
public final class PlaceholderHull {
    static final int R = 40, SIZE = 2 * R + 1, HEIGHT = 8, FREE = 20, C = R;
    static final int DATA_VERSION = 3955;

    record State(String name, Map<String, String> props) {}

    record Placed(int x, int y, int z, int state, Map<String, Object> nbt) {}

    final List<State> palette = new ArrayList<>();
    final Map<Long, Placed> blocks = new LinkedHashMap<>();

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("usage: PlaceholderHull <out.nbt>");
        PlaceholderHull hull = new PlaceholderHull();
        hull.build();
        Path out = Path.of(args[0]);
        Files.createDirectories(out.toAbsolutePath().getParent());
        try (OutputStream file = Files.newOutputStream(out);
             DataOutputStream nbt = new DataOutputStream(new GZIPOutputStream(file))) {
            hull.write(nbt);
        }
        System.out.println("wrote " + hull.blocks.size() + " blocks to " + out);
    }

    void build() {
        // The deck, one block thick.
        for (int x = 0; x < SIZE; x++) {
            for (int z = 0; z < SIZE; z++) {
                int d2 = (x - C) * (x - C) + (z - C) * (z - C);
                if (d2 > R * R) continue;
                String floor = d2 <= FREE * FREE ? "grass_block" : d2 <= (FREE + 1) * (FREE + 1) ? "stone_bricks" : "smooth_stone";
                set(x, 0, z, floor.equals("grass_block") ? state("grass_block", "snowy", "false") : state(floor));
                if (d2 > (R - 1) * (R - 1)) {
                    set(x, 1, z, state("white_stained_glass"));
                    set(x, 2, z, state("white_stained_glass"));
                }
            }
        }
        // Rooms on the hull, each 9 by 9 outside, doors facing the middle.
        room(C, C + 30, "north");
        room(C, C - 30, "south");
        room(C + 30, C, "west");
        room(C - 30, C, "east");

        marker(C, 1, C + 30, "apoc_ark:arrivals north");
        marker(C, 1, C - 30, "apoc_ark:pod_bay south");
        marker(C + 29, 1, C, "apoc_ark:infirmary west");
        marker(C - 30, 1, C, "apoc_ark:quarantine east");
        // The infirmary's inside, corner to corner: only beds within it set a respawn point.
        marker(C + 27, 1, C - 3, "apoc_ark:infirmary_bounds");
        marker(C + 33, 4, C + 3, "apoc_ark:infirmary_bounds");
        // Three landing pods against the pod bay's north wall, fronts to the room, each standing on a pod base on the floor.
        for (int dx = -2; dx <= 2; dx += 2) {
            set(C + dx, 1, C - 33, state("apoc_ark:landing_pod_base"));
            set(C + dx, 2, C - 33, state("apoc_ark:landing_pod", "facing", "south", "half", "lower"));
            set(C + dx, 3, C - 33, state("apoc_ark:landing_pod", "facing", "south", "half", "upper"));
        }
        // The warehouse cabinet against the arrivals hall's south wall.
        set(C, 1, C + 33, state("apoc_ark:warehouse_cabinet", "facing", "north"));
        // The ferry's berth, 7 by 7, its edge marked: the ferry faces out, so its ramp comes down towards the middle.
        int bx = C + 14, bz = C - 28;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) set(bx + dx, 0, bz + dz, state(Math.abs(dx) == 3 || Math.abs(dz) == 3 ? "yellow_concrete" : "gray_concrete"));
        }
        marker(bx, 1, bz, "apoc_ark:berth north");
        set(bx - 4, 1, bz + 4, state("apoc_ark:ferry_desk", "facing", "south"));
        // Two beds against the infirmary's east wall, heads to the east.
        bed(C + 33, C - 2);
        bed(C + 33, C + 2);
    }

    /** A 9 by 9 room centred on {@code cx, cz}, walls 4 high, a roof with a light, a door in the {@code doorSide} wall. */
    void room(int cx, int cz, String doorSide) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                int x = cx + dx, z = cz + dz;
                boolean wall = Math.abs(dx) == 4 || Math.abs(dz) == 4;
                set(x, 0, z, state("polished_andesite"));
                if (wall) {
                    for (int y = 1; y <= 4; y++) set(x, y, z, state("white_concrete"));
                }
                set(x, 5, z, dx == 0 && dz == 0 ? state("sea_lantern") : state("smooth_stone"));
            }
        }
        int dx = switch (doorSide) { case "east" -> 4; case "west" -> -4; default -> 0; };
        int dz = switch (doorSide) { case "south" -> 4; case "north" -> -4; default -> 0; };
        // The door faces into the room: away from the wall it stands in.
        String facing = switch (doorSide) { case "north" -> "south"; case "south" -> "north"; case "east" -> "west"; default -> "east"; };
        set(cx + dx, 1, cz + dz, state("spruce_door", "facing", facing, "half", "lower", "hinge", "left", "open", "false", "powered", "false"));
        set(cx + dx, 2, cz + dz, state("spruce_door", "facing", facing, "half", "upper", "hinge", "left", "open", "false", "powered", "false"));
    }

    void bed(int headX, int z) {
        set(headX - 1, 1, z, state("white_bed", "facing", "east", "occupied", "false", "part", "foot"));
        set(headX, 1, z, state("white_bed", "facing", "east", "occupied", "false", "part", "head"));
    }

    void marker(int x, int y, int z, String metadata) {
        Map<String, Object> nbt = new LinkedHashMap<>();
        nbt.put("id", "minecraft:structure_block");
        nbt.put("mode", "DATA");
        nbt.put("metadata", metadata);
        put(x, y, z, state("structure_block", "mode", "data"), nbt);
    }

    int state(String block, String... props) {
        Map<String, String> p = new LinkedHashMap<>();
        for (int i = 0; i < props.length; i += 2) p.put(props[i], props[i + 1]);
        State s = new State(block.contains(":") ? block : "minecraft:" + block, p);
        int i = palette.indexOf(s);
        if (i >= 0) return i;
        palette.add(s);
        return palette.size() - 1;
    }

    void set(int x, int y, int z, int state) {
        put(x, y, z, state, null);
    }

    void put(int x, int y, int z, int state, Map<String, Object> nbt) {
        if (x < 0 || y < 0 || z < 0 || x >= SIZE || y >= HEIGHT || z >= SIZE) throw new IllegalArgumentException(x + " " + y + " " + z);
        blocks.put(((long) x << 32) | ((long) y << 16) | z, new Placed(x, y, z, state, nbt));
    }

    // ---- NBT: just the tags a structure template uses.

    static final int END = 0, INT = 3, STRING = 8, LIST = 9, COMPOUND = 10;

    void write(DataOutputStream out) throws IOException {
        out.writeByte(COMPOUND);
        out.writeUTF("");
        intList(out, "size", SIZE, HEIGHT, SIZE);
        listHeader(out, "entities", END, 0);
        listHeader(out, "blocks", COMPOUND, blocks.size());
        for (Placed b : blocks.values()) {
            intList(out, "pos", b.x, b.y, b.z);
            intTag(out, "state", b.state);
            if (b.nbt != null) {
                out.writeByte(COMPOUND);
                out.writeUTF("nbt");
                for (Map.Entry<String, Object> e : b.nbt.entrySet()) stringTag(out, e.getKey(), (String) e.getValue());
                out.writeByte(END);
            }
            out.writeByte(END);
        }
        listHeader(out, "palette", COMPOUND, palette.size());
        for (State s : palette) {
            stringTag(out, "Name", s.name);
            if (!s.props.isEmpty()) {
                out.writeByte(COMPOUND);
                out.writeUTF("Properties");
                for (Map.Entry<String, String> e : s.props.entrySet()) stringTag(out, e.getKey(), e.getValue());
                out.writeByte(END);
            }
            out.writeByte(END);
        }
        intTag(out, "DataVersion", DATA_VERSION);
        out.writeByte(END);
    }

    static void listHeader(DataOutputStream out, String name, int type, int size) throws IOException {
        out.writeByte(LIST);
        out.writeUTF(name);
        out.writeByte(type);
        out.writeInt(size);
    }

    static void intList(DataOutputStream out, String name, int... values) throws IOException {
        listHeader(out, name, INT, values.length);
        for (int v : values) out.writeInt(v);
    }

    static void intTag(DataOutputStream out, String name, int value) throws IOException {
        out.writeByte(INT);
        out.writeUTF(name);
        out.writeInt(value);
    }

    static void stringTag(DataOutputStream out, String name, String value) throws IOException {
        out.writeByte(STRING);
        out.writeUTF(name);
        out.writeUTF(value);
    }
}
