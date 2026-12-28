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
 * Writes apoc-ark's placeholder buildings, structure templates, with nothing but the JDK:
 *
 * <pre>java apoc-ark/tools/Placeholders.java apoc-ark/src/main/resources/data/apoc_ark/structure</pre>
 *
 * <p>The templates are 1.21.1 data (DataVersion 3955). Data markers in them (structure blocks in data mode) name what the
 * mod puts in when it places one; they are removed then.
 *
 * <p>{@code ark/placeholder_hull}, the ark: a round deck {@value #R} blocks in radius: the free-build zone in the middle (grass, radius {@value #FREE}, the
 * default {@code freeBuildZones} entry), a stone-brick ring marking its edge, the hull around it, and a glass rim. Four
 * rooms stand on the hull, doors towards the middle: the arrivals hall (south, with a warehouse cabinet and the cabin lift), the pod bay
 * (north), the infirmary (east, two beds) and the quarantine deck (west); three landing pods stand in the pod bay, each
 * on a pod base. Two ferry berths, each with its desk, lie between the pod bay and the infirmary: berth 1 east of the
 * pod bay, its ferry facing north, and berth 2 north of the infirmary, facing east. One mirrors the other across the
 * diagonal between them, so a desk there, halfway, is as near the one as the other. The bridge stands north-west of the
 * middle, its entrance to the south, with the chart table in it and the repair station against its west wall.
 *
 * <p>{@code camp/placeholder_camp}, the camp under the ark: {@value #CAMP} blocks square, its bottom layer the floor. In
 * the middle is the ferry's pad; the ferry needs five blocks round the pad's middle free. Two merchants keep the counter
 * under the awning to the north, the delivery machine is under the one to the south-east, a fire burns in the
 * south-west, and a low fence runs round, open to the west, the south and the east.
 *
 * <p>{@code camp/sniper_nest}, a concealed high-ground sniper blind ({@value #NEST} blocks square, {@value #NEST_HEIGHT} high):
 * low brush, logs and firing parapet at the front (north, {@code Z = 0..1}), four corner posts carrying a camo canopy,
 * interior tactical gear and search containers, and Alpha Wolf's boss marker ({@code apoc_mobs:alpha_wolf}) facing north.
 */
public final class Placeholders {
    static final int R = 40, SIZE = 2 * R + 1, HEIGHT = 8, FREE = 20, C = R;
    static final int CAMP = 21, CAMP_HEIGHT = 6, M = CAMP / 2;
    static final int NEST = 7, NEST_HEIGHT = 4;
    static final int DATA_VERSION = 3955;

    record State(String name, Map<String, String> props) {}

    record Placed(int x, int y, int z, int state, Map<String, Object> nbt) {}

    final List<State> palette = new ArrayList<>();
    final Map<Long, Placed> blocks = new LinkedHashMap<>();

    final int width, height;

    Placeholders(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("usage: Placeholders <the structure folder>");
        Placeholders hull = new Placeholders(SIZE, HEIGHT), camp = new Placeholders(CAMP, CAMP_HEIGHT), nest = new Placeholders(NEST, NEST_HEIGHT);
        hull.hull();
        hull.write(Path.of(args[0], "ark", "placeholder_hull.nbt"));
        Placeholders bridge = new Placeholders(17, HEIGHT);
        bridge.bridge(8, 8);
        bridge.write(Path.of(args[0], "ark", "bridge.nbt"));
        camp.camp();
        camp.write(Path.of(args[0], "camp", "placeholder_camp.nbt"));
        nest.sniperNest();
        nest.write(Path.of(args[0], "camp", "sniper_nest.nbt"));
    }

    void write(Path out) throws IOException {
        Files.createDirectories(out.toAbsolutePath().getParent());
        try (OutputStream file = Files.newOutputStream(out);
             DataOutputStream nbt = new DataOutputStream(new GZIPOutputStream(file))) {
            write(nbt);
        }
        System.out.println("wrote " + blocks.size() + " blocks to " + out);
    }

    void hull() {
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
        // The warehouse cabinet against the arrivals hall's south wall, and the cabin lift two blocks east of it.
        set(C, 1, C + 33, state("apoc_ark:warehouse_cabinet", "facing", "north"));
        set(C + 2, 1, C + 33, state("apoc_ark:cabin_lift", "facing", "north", "half", "lower"));
        set(C + 2, 2, C + 33, state("apoc_ark:cabin_lift", "facing", "north", "half", "upper"));
        // The ferry berths, each with its desk off the corner towards the middle; the second mirrors the first.
        berth(C + 14, C - 28, "north", C + 10, C - 24, "south");
        berth(C + 28, C - 14, "east", C + 24, C - 10, "west");
        // The bridge, north-west of the middle: the chart table in the room's middle, its front to the door.
        bridge(C - 22, C - 22);
        // Clear approaches from the centre to the aft battery and the paired drives.
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                set(C - 22 + x, 0, C + 22 + z, state("apoc_ark:ark_graphite_frame"));
                set(C + 18 + x, 0, C + 24 + z, state("apoc_ark:bridge_marble"));
            }
        }
        for (int s : new int[]{-1, 1}) {
            for (int i = 0; i < 7; i++)
                set(C - 25 + i, 0, C + 22 + s * 4, panel("border", "north"));
        }
        marker(C - 22, 1, C + 22, "apoc_ark:main_gun west");
        marker(C + 18, 1, C + 24, "apoc_ark:drive_engine north");
        marker(C + 15, 1, C + 30, "apoc_ark:vector_thruster south");
        marker(C + 21, 1, C + 28, "apoc_ark:vector_thruster south");
        // Two beds against the infirmary's east wall, heads to the east.
        bed(C + 33, C - 2);
        bed(C + 33, C + 2);
    }

    /** The same bridge can be placed alone by a builder. All dimensions below are relative to the projector. */
    void bridge(int cx, int cz) {
        int floor = state("apoc_ark:bridge_marble");
        int ceiling = state("apoc_ark:bridge_coffer");
        int dark = state("apoc_ark:ark_graphite_frame");
        int ivory = state("apoc_ark:ark_ivory_panel");
        int skirt = state("apoc_ark:ark_ivory_panel_trimmed");
        int air = state("air");
        for (int dx = -8; dx <= 8; dx++) {
            for (int dz = -8; dz <= 8; dz++) {
                int u = Math.abs(dx), v = Math.abs(dz), radius = Math.max(u, v);
                if (u + v > 12) continue;
                int x = cx + dx, z = cz + dz;
                String in = u > v ? (dx > 0 ? "west" : "east") : (dz > 0 ? "north" : "south");
                String out = u > v ? (dx > 0 ? "east" : "west") : (dz > 0 ? "south" : "north");
                boolean aisle = dz >= 4 && u <= 1;
                // Explicit air clears the old nine-wide bridge when the template is placed over it.
                for (int y = 1; y <= 6; y++) set(x, y, z, air);
                set(x, 0, z, radius <= 2 ? dark : radius == 3 || aisle && u == 1
                        ? panel("border", aisle ? "west" : in) : floor);
                set(x, 7, z, radius >= 7 || u + v >= 11 ? skirt : ceiling);

                if (radius >= 5 && !aisle) {
                    set(x, 1, z, radius == 5 && Math.min(u, v) <= 1
                            ? state("apoc_ark:ark_stone_tiles_stairs", "facing", out, "half", "bottom", "shape", "straight", "waterlogged", "false")
                            : radius == 5 ? panel("border", in) : floor);
                    if (radius == 5 && Math.min(u, v) >= 2 && Math.min(u, v) <= 4) {
                        set(x, 1, z, panel("fascia", in));
                        set(x, 2, z, panel("rail", in));
                    }
                }
                if (radius == 8 || u + v == 12) {
                    int along = Math.min(u, v);
                    if (aisle) {
                        set(x, 5, z, panel("beam", in));
                        set(x, 6, z, u == 0 ? state("apoc_ark:ark_rune_panel") : skirt);
                    } else if (radius < 8) {
                        String diagonal = dx > 0 ? (dz > 0 ? "north" : "west") : (dz > 0 ? "east" : "south");
                        for (int y = 2; y <= 6; y++) {
                            set(x, y, z, panel(y == 4 && u == v ? "arms" : "chamfer", diagonal));
                        }
                    } else if (radius == 8 && along < 4 && (dz != 8 || u > 2)) {
                        set(x, 2, z, skirt);
                        for (int y = 3; y <= 5; y++) set(x, y, z, panel("window", in));
                        set(x, 6, z, panel("vault", in));
                    } else {
                        for (int y = 1; y <= 6; y++) {
                            boolean jamb = radius == 8 && (along == 4 || dz == 8 && u == 2);
                            set(x, y, z, jamb ? panel("pier", in)
                                    : y == 1 || y == 6 ? skirt : y == 3 ? state("apoc_ark:ark_rune_panel") : ivory);
                        }
                    }
                } else if (radius == 6 && u + v <= 10) {
                    set(x, 6, z, panel("beam", in));
                } else if (radius == 4 && Math.min(u, v) == 4) {
                    set(x, 6, z, panel("dial", in));
                }
                if (radius == 3) set(x, 7, z, panel(u == v ? "dial" : "beam", in));
            }
        }
        set(cx, 7, cz, panel("dial", "north"));

        // A continuous five-by-five chart, with physical panels for every selectable cell.
        for (int i = 0; i < 25; i++) {
            set(cx + i % 5 - 2, 1, cz + i / 5 - 2, i == 12
                    ? state("apoc_ark:chart_table", "facing", "north", "wide", "true") : wing(i, "north"));
        }
        for (int x : new int[] {-2, 2}) {
            console(cx + x, cz - 7, "south", -1, 0);
            set(cx + x, 2, cz - 6, panel("chair", "north"));
        }
        for (int sign : new int[] {-1, 1}) {
            String front = sign < 0 ? "east" : "west";
            console(cx + sign * 7, cz - 2, front, 0, -sign);
            set(cx + sign * 6, 2, cz - 2, panel("chair", sign < 0 ? "west" : "east"));
            if (sign < 0) {
                set(cx - 7, 2, cz + 2, state("apoc_ark:repair_station", "facing", front));
                set(cx - 7, 2, cz + 3, state("apoc_ark:warehouse_cabinet", "facing", front));
            } else {
                console(cx + 7, cz + 2, front, 0, -1);
                set(cx + 6, 2, cz + 2, panel("chair", "east"));
            }
        }
    }

    int panel(String id, String facing) {
        return state("apoc_ark:bridge_" + id, "facing", facing);
    }

    int wing(int index, String facing) {
        return state("apoc_ark:bridge_wing", "facing", facing, "panel", Integer.toString(index));
    }

    void console(int x, int z, String front, int dx, int dz) {
        set(x, 2, z, panel("console", front));
        set(x - dx, 2, z - dz, wing(25, front));
        set(x + dx, 2, z + dz, wing(26, front));
    }

    void camp() {
        // Trodden ground, and paths from the pad to the ways in.
        String[] ground = {"coarse_dirt", "gravel", "packed_mud", "coarse_dirt", "cobblestone"};
        for (int dx = -M; dx <= M; dx++) {
            for (int dz = -M; dz <= M; dz++) {
                boolean path = Math.abs(dx) <= 1 && dz > 0 || Math.abs(dz) <= 1;
                at(dx, 0, dz, state(path ? "dirt_path" : ground[Math.floorMod(scatter(dx, dz), ground.length)]));
            }
        }
        // The pad, its edge marked, lights in the floor off its corners, the pickup beacon in its middle.
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) at(dx, 0, dz, state(Math.max(Math.abs(dx), Math.abs(dz)) == 3 ? "yellow_concrete" : "gray_concrete"));
        }
        for (int dx : new int[] {-4, 4}) {
            for (int dz : new int[] {-4, 4}) at(dx, 0, dz, state("sea_lantern"));
        }
        marker(M, 0, M, "apoc_ark:block apoc_raid:pickup_beacon minecraft:light_gray_concrete");
        // The fence, and a lamp in each corner.
        for (int along = -M; along <= M; along++) {
            boolean gap = Math.abs(along) <= 2;
            at(along, 1, -M, fence());
            if (gap) continue;
            at(along, 1, M, fence());
            at(-M, 1, along, fence());
            at(M, 1, along, fence());
        }
        for (int dx : new int[] {-M, M}) {
            for (int dz : new int[] {-M, M}) {
                for (int y = 2; y <= 3; y++) at(dx, y, dz, fence());
                at(dx, 4, dz, state("lantern", "hanging", "false", "waterlogged", "false"));
            }
        }
        // To the north, the merchants' counter.
        awning(-6, -9, 6, -6, "green_wool");
        for (int dx : new int[] {-4, -3, -2, 2, 3, 4}) at(dx, 1, -7, state("barrel", "facing", "up", "open", "false"));
        marker(M - 3, 1, M - 8, "apoc_ark:entity apoc_trade:merchant south {merchant:\"apoc_trade:scavengers\"}");
        marker(M + 3, 1, M - 8, "apoc_ark:entity apoc_trade:merchant south {merchant:\"apoc_trade:clinic\"}");
        at(0, 1, -9, state("crafting_table"));
        at(-6, 1, -8, state("hay_block", "axis", "x"));
        at(6, 1, -8, state("hay_block", "axis", "z"));
        // To the south-east, the delivery machine and crates.
        awning(6, 6, 9, 9, "white_wool");
        at(9, 1, 7, state("apoc_ark:delivery_machine", "facing", "west"));
        at(9, 1, 8, state("barrel", "facing", "up", "open", "false"));
        at(8, 1, 9, state("barrel", "facing", "north", "open", "false"));
        at(8, 2, 9, state("barrel", "facing", "up", "open", "false"));
        // To the south-west, a fire, and logs to sit on.
        at(-7, 1, 7, state("campfire", "facing", "north", "lit", "true", "signal_fire", "false", "waterlogged", "false"));
        for (int d = -1; d <= 1; d++) {
            at(-9, 1, 7 + d, state("spruce_log", "axis", "z"));
            at(-7 + d, 1, 9, state("spruce_log", "axis", "x"));
        }
    }

    /** A 7 by 4 by 7 concealed sniper blind facing north (firing embrasure at Z = 0..1, rear opening at X = 3, Z = 5..6). */
    void sniperNest() {
        int air = state("air");
        for (int x = 0; x < NEST; x++) {
            for (int y = 0; y < NEST_HEIGHT; y++) {
                for (int z = 0; z < NEST; z++) set(x, y, z, air);
            }
        }
        int leaves = state("spruce_leaves", "distance", "7", "persistent", "true", "waterlogged", "false");
        int slab = state("cobblestone_slab", "type", "bottom", "waterlogged", "false");
        int moss = state("moss_block");
        int mossCarpet = state("moss_carpet");
        int mossyCobble = state("mossy_cobblestone");
        int logZ = state("spruce_log", "axis", "z");

        // Outer camouflage apron (Y = 0), keeping Y = 1..2 completely clear along the north front for line of sight.
        set(1, 0, 0, moss);
        set(2, 0, 0, slab);
        set(3, 0, 0, mossCarpet);
        set(4, 0, 0, slab);
        set(5, 0, 0, leaves);
        for (int z : new int[] {1, 4, 5}) {
            set(0, 0, z, leaves);
            set(6, 0, z, leaves);
        }
        set(0, 0, 2, logZ);
        set(6, 0, 2, logZ);
        set(0, 0, 3, moss);
        set(6, 0, 3, moss);

        // Front firing parapet (Z = 1, X = 2..4) and side revetments (X = 1, 5; Z = 2..4).
        for (int x = 2; x <= 4; x++) {
            marker(x, 0, 1, "apoc_ark:block apoc_facility:sandbag[damaged=false,facing=north,layers=2] "
                    + "minecraft:mossy_cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        }
        marker(1, 0, 2, "apoc_ark:block apoc_facility:sandbag[damaged=false,facing=west,layers=2] "
                + "minecraft:cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        marker(5, 0, 2, "apoc_ark:block apoc_facility:sandbag[damaged=false,facing=east,layers=2] "
                + "minecraft:cobblestone_wall[east=none,north=none,south=none,up=true,waterlogged=false,west=none]");
        set(1, 0, 3, logZ);
        set(5, 0, 3, logZ);
        set(1, 0, 4, mossyCobble);
        set(5, 0, 4, mossyCobble);
        set(2, 0, 5, leaves);
        set(4, 0, 5, leaves);

        // Corner posts rising into Y = 3 so they meet the overhead camo net flush.
        for (int px : new int[] {1, 5}) {
            for (int pz : new int[] {1, 5}) {
                for (int y = 0; y <= 3; y++) set(px, y, pz, fence());
            }
        }

        // Overhead camouflage net roof (Y = 3, X = 1..5, Z = 1..5, omitting corner posts).
        String canopyMarker = "apoc_ark:block apoc_facility:camouflage_net[facing=north] "
                + "minecraft:spruce_trapdoor[facing=north,half=top,open=false,powered=false,waterlogged=false]";
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 5; z++) {
                if ((x == 1 || x == 5) && (z == 1 || z == 5)) continue;
                if (z == 5 && (x == 2 || x == 4)) set(x, 3, z, leaves);
                else marker(x, 3, z, canopyMarker);
            }
        }

        // Interior gear, loot containers, and Alpha Wolf's sniper post behind the central sandbags.
        marker(2, 0, 2, "apoc_ark:block apoc_raid:loot_container[facing=south,look=ammo_box,waterlogged=false]{type:\"apoc_raid:ammo_box\"} "
                + "minecraft:barrel[facing=up,open=false]");
        marker(4, 0, 2, "apoc_ark:block apoc_facility:radio_station[facing=south,state=on] "
                + "minecraft:lectern[facing=south,has_book=false,powered=false]");
        set(2, 0, 3, state("campfire", "facing", "east", "lit", "false", "signal_fire", "false", "waterlogged", "false"));
        marker(2, 0, 4, "apoc_ark:block apoc_facility:sleeping_bag[facing=north] minecraft:green_carpet");
        marker(4, 0, 4, "apoc_ark:block apoc_raid:loot_container[facing=north,look=weapon_crate,waterlogged=false]{type:\"apoc_raid:weapon_crate\"} "
                + "minecraft:barrel[facing=up,open=false]");
        marker(3, 0, 2, "apoc_ark:entity apoc_mobs:boss north {tier:\"apoc_mobs:alpha_wolf\",PersistenceRequired:1b}");
    }

    /** An awning over a corner of the camp, from {@code x0, z0} to {@code x1, z1}: posts, a roof, a lantern under it. */
    void awning(int x0, int z0, int x1, int z1, String roof) {
        for (int dx = x0; dx <= x1; dx++) {
            for (int dz = z0; dz <= z1; dz++) {
                at(dx, 4, dz, state(roof));
                if ((dx == x0 || dx == x1) && (dz == z0 || dz == z1)) {
                    for (int y = 1; y <= 3; y++) at(dx, y, dz, fence());
                }
            }
        }
        at((x0 + x1) / 2, 3, (z0 + z1) / 2, state("lantern", "hanging", "true", "waterlogged", "false"));
    }

    /** Its sides join up as it is placed. */
    int fence() {
        return state("spruce_fence", "east", "false", "north", "false", "south", "false", "waterlogged", "false", "west", "false");
    }

    /** A number that looks picked at random for each place. */
    static int scatter(int x, int z) {
        int n = x * 374761393 + z * 668265263;
        n = (n ^ n >>> 13) * 1274126177;
        return n ^ n >>> 16;
    }

    /** A block of the camp, from its middle. */
    void at(int dx, int y, int dz, int state) {
        set(M + dx, y, M + dz, state);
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

    /**
     * A ferry berth, 7 by 7 round {@code x, z}, its edge marked: the ferry faces out ({@code facing}), so its ramp comes
     * down towards the middle. Its desk stands at {@code deskX, deskZ}, facing {@code deskFacing}.
     */
    void berth(int x, int z, String facing, int deskX, int deskZ, String deskFacing) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) set(x + dx, 0, z + dz, state(Math.abs(dx) == 3 || Math.abs(dz) == 3 ? "yellow_concrete" : "gray_concrete"));
        }
        marker(x, 1, z, "apoc_ark:berth " + facing);
        set(deskX, 1, deskZ, state("apoc_ark:ferry_desk", "facing", deskFacing));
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
        if (x < 0 || y < 0 || z < 0 || x >= width || y >= height || z >= width) throw new IllegalArgumentException(x + " " + y + " " + z);
        blocks.put(((long) x << 32) | ((long) y << 16) | z, new Placed(x, y, z, state, nbt));
    }

    // ---- NBT: just the tags a structure template uses.

    static final int END = 0, INT = 3, STRING = 8, LIST = 9, COMPOUND = 10;

    void write(DataOutputStream out) throws IOException {
        out.writeByte(COMPOUND);
        out.writeUTF("");
        intList(out, "size", width, height, width);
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
