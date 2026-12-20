package dev.apoc.ark;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.warehouse.Warehouse;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * apoc-ark's server config ({@code serverconfig/apoc_ark-server.toml}; a pack ships its copy in {@code defaultconfigs/}).
 * What the mod does on its own is on by default; the pack's stricter rules are off until the pack turns them on (design
 * doc, "core guardrails").
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkConfig {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    private static final ModConfigSpec.ConfigValue<List<? extends String>> ARK_DIMENSIONS = BUILDER
            .comment("Server: the dimensions that make up the ark. Nothing enters one without a travel permit, and on them fire",
                    "does not spread and only the infirmary's beds set a respawn point. [ark] dimension and [cabins] dimension count",
                    "whether listed or not.")
            .defineListAllowEmpty("arkDimensions", List.of(ArkDimension.ARK.location().toString()), () -> "minecraft:the_end", ArkConfig::isDimensionId);

    static {
        BUILDER.push("ark");
    }

    private static final ModConfigSpec.ConfigValue<String> DIMENSION = BUILDER
            .comment("Server: the dimension the hull is placed in and players come aboard to. apoc-ark's own is apoc_ark:ark",
                    "(open sky, warm: it rains but never snows); a pack may bring its own.")
            .define("dimension", ArkDimension.ARK.location().toString(), ArkConfig::isDimensionId);

    private static final ModConfigSpec.ConfigValue<String> SURFACE = BUILDER
            .comment("Server: the dimension the ark flies over, where landing pods drop.")
            .define("surface", "minecraft:overworld", ArkConfig::isDimensionId);

    /**
     * The widest {@code landingRadius}: the area is surveyed in one go, and apoc-map surveys at most
     * {@code TerrainSummary.MAX_SURVEY_CHUNKS} chunks at a time (2000 gives 252 by 252 at worst, 63,504).
     */
    public static final int MAX_LANDING_RADIUS = 2000;

    private static final ModConfigSpec.ConfigValue<String> ANCHOR = BUILDER
            .comment("Server: the point on the surface the ark is anchored over, \"<x> <z>\" in blocks; empty (the default) is the",
                    "world spawn. Landing pods set people down round it (landingRadius), and apoc-raid's camp is here. Once the ark",
                    "has sailed (/apoc_ark voyage), it is where it last moored, kept with the world; changing this (or surface) puts",
                    "it back here.")
            .define("anchor", "", ArkConfig::isAnchor);

    private static final ModConfigSpec.IntValue LANDING_RADIUS = BUILDER
            .comment("Server: half the side of the landing area, in blocks: the square round the anchor where landing pods set",
                    "people down, at most this far from it along x and along z. It is pre-generated in the background the first",
                    "time the ark stops here ([pregen]). At most 2000: the area is surveyed in one go, and apoc-map surveys at most",
                    "65,536 chunks at a time (2000 gives 252 by 252 at worst). Keep the area inside the world border: pods land only",
                    "inside it.")
            .defineInRange("landingRadius", 256, 32, MAX_LANDING_RADIUS);

    private static final ModConfigSpec.ConfigValue<String> RETIRED_REGION = BUILDER
            .comment("Retired (#130): the ark used to hover over a whole region; the landing area is now centred on anchor.",
                    "Ignored: leave it empty. A value left here only logs a warning when the config loads.")
            .define("region", "", o -> o instanceof String);

    private static final ModConfigSpec.ConfigValue<String> HULL_TEMPLATE = BUILDER
            .comment("Server: the structure template placed as the ark's hull the first time the server starts with the ark.",
                    "Data markers in it (structure blocks in data mode) name the points: apoc_ark:arrivals, apoc_ark:pod_bay,",
                    "apoc_ark:infirmary, apoc_ark:quarantine (each optionally followed by a facing, such as \"apoc_ark:arrivals north\"),",
                    "and two apoc_ark:infirmary_bounds at opposite corners of the infirmary, where beds set the respawn point.")
            .define("hullTemplate", ApocArk.id("ark/placeholder_hull").toString(), ArkConfig::isId);

    private static final ModConfigSpec.ConfigValue<String> HULL_CENTER = BUILDER
            .comment("Server: where the hull goes, \"<x> <y> <z>\": the template is centred on x and z, its bottom at y.",
                    "Move the free-build zones with it.")
            .define("hullCenter", "0 200 0", ArkConfig::isBlockPos);

    private static final ModConfigSpec.ConfigValue<String> CAMP_TEMPLATE = BUILDER
            .comment("Server: the structure template of the camp on the ground under the ark; empty for no camp. One is put at the",
                    "anchor, centred on it, the first time the ark stops there, once the landing area has been prepared; /apoc_ark camp",
                    "place puts one there again. Its bottom layer is the floor; the ground is levelled for it. Data markers in it:",
                    "\"apoc_ark:block <block> <other>\" is that block, or the other if its mod is missing;",
                    "\"apoc_ark:entity <type> <facing> <nbt>\" is that entity, if its mod is there. apoc-raid's pickup beacon must be within",
                    "8 blocks of the middle along x and along z, or it adds one of its own.")
            .define("campTemplate", ApocArk.id("camp/placeholder_camp").toString(), o -> o instanceof String s && (s.isBlank() || isId(s)));

    private static final ModConfigSpec.ConfigValue<String> STALL_TEMPLATE = BUILDER
            .comment("Server: the structure template of the stall that stands somewhere in the landing area, one in the world at a time;",
                    "empty for none. apoc-trade's 千両屋 (apoc_trade:senryou_ya) by default: without apoc-trade there is no such template",
                    "and no stall. Once the landing area has been prepared it is put on dry, nearly level ground in it, away from",
                    "structures and stallDistance from the anchor and from safehouses, turned any way; when the ark moves to another",
                    "landing area it goes (its blocks, and whoever keeps shop there) and comes in the new one. Data markers in it as in",
                    "campTemplate; apoc-companion's shopkeeper comes in by one.")
            .define("stallTemplate", "apoc_trade:senryou_ya", o -> o instanceof String s && (s.isBlank() || isId(s)));

    private static final ModConfigSpec.IntValue STALL_DISTANCE = BUILDER
            .comment("Server: how near the stall may be to the anchor (where the camp is) and to any safehouse, in blocks, measured flat.")
            .defineInRange("stallDistance", 128, 0, MAX_LANDING_RADIUS);

    private static final ModConfigSpec.ConfigValue<String> SNIPER_NEST_TEMPLATE = BUILDER
            .comment("Server: the structure template of the moving high-ground sniper nest in the landing area, one at a time;",
                    "empty for none. Prefers snowy or grassy high ground (#apoc_ark:sniper_nest_biomes) and moves when the ark",
                    "anchors over a new landing area or the landing area's region epoch advances.")
            .define("sniperNestTemplate", ApocArk.id("camp/sniper_nest").toString(), o -> o instanceof String s && (s.isBlank() || isId(s)));

    private static final ModConfigSpec.IntValue SNIPER_NEST_DISTANCE = BUILDER
            .comment("Server: how near the sniper nest may be to the anchor (where the camp is) and to any safehouse, in blocks, measured flat.")
            .defineInRange("sniperNestDistance", 128, 0, MAX_LANDING_RADIUS);

    private static final ModConfigSpec.IntValue HOVER_HEIGHT = BUILDER
            .comment("Server: how high over the surface the ark is seen, as a y there: the hull's bottom hangs at this height over the",
                    "anchor. Only for looks (the silhouette in the sky from the ground, the ground far below from aboard): the ark",
                    "is a dimension of its own. The default is above the build height, so nobody can climb up into it.")
            .defineInRange("hoverHeight", 400, 64, 1000);

    private static final ModConfigSpec.IntValue JUMP_DEPTH = BUILDER
            .comment("Server: how far below the bottom of the hull, in blocks, someone falling off the ark is taken down to the",
                    "surface: to where they were seen to be, the same x, z and height over the ground shown below the ark, still",
                    "falling. It counts as coming down (apoc-raid starts a sortie); whether they live through the fall is theirs to",
                    "see. Never lower than 32 blocks below the bottom of the world, well before the void hurts.")
            .defineInRange("jumpDepth", 16, 1, 128);

    static {
        BUILDER.pop();
        BUILDER.push("travelGate");
    }

    private static final ModConfigSpec.BooleanValue PERMIT_ONLY_TRAVEL = BUILDER
            .comment("Server, a pack rule: every change of dimension needs a travel permit, nether and end portals included.",
                    "Off (the default): only entering the ark does.")
            .define("permitOnly", false);

    static {
        BUILDER.pop();
        BUILDER.push("blockProtection");
    }

    private static final ModConfigSpec.BooleanValue PROTECT_BLOCKS = BUILDER
            .comment("Server: on the ark's hull (its dimensions, outside the free-build zones) only builders (/apoc_ark builder)",
                    "place, break and change blocks. Everyone else still opens doors and chests (the block tag",
                    "apoc_ark:usable_by_non_builders); explosions break nothing.")
            .define("enabled", true);

    private static final ModConfigSpec.ConfigValue<List<? extends String>> FREE_BUILD_ZONES = BUILDER
            .comment("Server: the free-build zones, where nothing is protected, as in any other world: the city in the middle of the ark.",
                    "Each is \"<dimension> <centerX> <centerZ> <radius>\", a column of blocks from the bottom of the world to the top:",
                    "a block is inside when (x - centerX)^2 + (z - centerZ)^2 <= radius^2. For example \"apoc_ark:ark 0 0 160\".",
                    "None: the ark's dimensions are hull throughout. The default is the grass in the middle of the placeholder hull.")
            .defineListAllowEmpty("freeBuildZones", List.of(ArkDimension.ARK.location() + " 0 0 20"), () -> "minecraft:overworld 0 0 64", ArkConfig::isZone);

    static {
        BUILDER.pop();
        BUILDER.push("pregen");
    }

    private static final ModConfigSpec.IntValue PREGEN_CHUNKS_PER_TICK = BUILDER
            .comment("Server: how many chunks of the landing area pre-generation asks for each tick, the first time the ark stops",
                    "somewhere. Each is generated off the main thread, then loaded and let go (saved) on it; at most 64 wait at",
                    "once. 0 turns generation off: the area is only surveyed, so the chunks that already exist show on the map.",
                    "Turned to 0 part-way, generation stops; turned back on (a config reload), it carries on by itself.")
            .defineInRange("chunksPerTick", 4, 0, 64);

    private static final ModConfigSpec.IntValue PREGEN_PAUSE_ABOVE_MSPT = BUILDER
            .comment("Server: while the server's average tick takes longer than this, in milliseconds, pre-generation slows to one",
                    "chunk a second, so a server that is always busy still gets there. 0: it never slows.")
            .defineInRange("pauseAboveMspt", 25, 0, 1000);

    static {
        BUILDER.pop();
        BUILDER.push("voyage");
    }

    private static final ModConfigSpec.IntValue VOYAGE_DEPART_SECONDS = BUILDER
            .comment("Server: how long after a voyage is ordered the ark sets off, in seconds. Everyone is told at once, and again",
                    "as it nears, so those on the ground can come back (a pickup by the ferry takes less).")
            .defineInRange("departSeconds", 180, 0, 3600);

    private static final ModConfigSpec.DoubleValue VOYAGE_SPEED = BUILDER
            .comment("Server: how fast the ark sails, in blocks a second. The default crosses a region (512 blocks) in 2.5 minutes.")
            .defineInRange("speed", 3.4, 0.5, 100.0);

    private static final ModConfigSpec.IntValue VOYAGE_MIN_FLIGHT_SECONDS = BUILDER
            .comment("Server: the shortest a voyage takes, from setting off to mooring, in seconds: a short hop sails slower.")
            .defineInRange("minFlightSeconds", 90, 0, 3600);

    private static final ModConfigSpec.IntValue VOYAGE_HOLD_RADIUS = BUILDER
            .comment("Server: the radius, in blocks, of the circle the ark sails round its destination while the landing area there",
                    "is still being generated ([pregen]); it moors once that is done.")
            .defineInRange("holdRadius", 128, 16, 1024);

    private static final ModConfigSpec.IntValue VOTE_SECONDS = BUILDER
            .comment("Server: how long a vote on a voyage proposed at the chart table runs, in seconds. Everyone online counts, and",
                    "those who do not vote count against: more than half of them for it and the ark sets off ([voyage] departSeconds",
                    "later). It ends sooner once everyone online has voted.")
            .defineInRange("voteSeconds", 60, 10, 600);

    private static final ModConfigSpec.IntValue MIN_STAY_MINUTES = BUILDER
            .comment("Server: how long the ark stays where it has moored before anyone may propose another voyage, in minutes of",
                    "game time. An operator's order (/apoc_ark voyage to) does not wait.")
            .defineInRange("minStayMinutes", 10, 0, 240);

    private static final ModConfigSpec.IntValue FUEL_PER_REGION = BUILDER
            .comment("Server: the fuel a voyage burns for each region it crosses: each region's width of the way (512 blocks by",
                    "default) or part of it. It comes out of the ark's tank as the ark sets off; a voyage the tank cannot pay for",
                    "cannot be proposed. 0: voyages burn nothing. An operator's order burns nothing either.")
            .defineInRange("fuelPerRegion", 4, 0, 10_000);

    private static final ModConfigSpec.IntValue CHART_RADIUS = BUILDER
            .comment("Server: how many regions out from the one the ark is over the chart table shows, each way: the regions a",
                    "voyage may be proposed to. 3 shows 7 by 7.")
            .defineInRange("chartRadius", 3, 1, 8);

    static {
        BUILDER.pop();
        BUILDER.push("aboard");
    }

    private static final ModConfigSpec.BooleanValue RESPAWN_ABOARD = BUILDER
            .comment("Server, a pack rule: a player with no valid respawn point (no bed, the bed gone, or a respawn point outside",
                    "the ark's dimensions) respawns aboard: in the infirmary, or in the arrivals hall while the infirmary is out of",
                    "action. Off (the default): the world spawn, as in vanilla.")
            .define("respawnAboard", false);

    private static final ModConfigSpec.BooleanValue START_ABOARD = BUILDER
            .comment("Server, a pack rule: a player joining the server for the first time starts aboard, in the arrivals hall.",
                    "Off (the default): at the world spawn, as in vanilla.")
            .define("startAboard", false);

    static {
        BUILDER.pop();
        BUILDER.push("warehouse");
    }

    private static final ModConfigSpec.IntValue WAREHOUSE_SLOTS = BUILDER
            .comment("Server: how many slots each player's own warehouse has. Made smaller, what lies in the slots past it stays",
                    "there, out of reach, until it is made larger again.")
            .defineInRange("slots", Warehouse.MAX_SLOTS, 1, Warehouse.MAX_SLOTS);

    private static final ModConfigSpec.IntValue DELIVERY_PRICE = BUILDER
            .comment("Server: what a delivery machine asks for each stack it sends to the player's warehouse, in apoc-trade's",
                    "money. Without apoc-trade the fee is waived. With apoc-raid, materials are required from T3 onwards.")
            .defineInRange("deliveryPrice", 20, 0, 1_000_000);

    static {
        BUILDER.pop();
        BUILDER.push("cabins");
    }

    private static final ModConfigSpec.ConfigValue<String> CABINS_DIMENSION = BUILDER
            .comment("Server: the dimension the personal cabins are in, one room for each player on a grid, reached only by the",
                    "cabin lifts. apoc-ark's own is apoc_ark:cabins (empty sky, warm, no weather shown). It counts as one of the",
                    "ark's dimensions (arkDimensions) whether listed or not, but the hull's block protection does not apply in it:",
                    "each cabin has its owner's rules. Changed once there are cabins, they stay in the old dimension: nothing is moved.")
            .define("dimension", ArkDimension.CABINS.location().toString(), ArkConfig::isDimensionId);

    private static final ModConfigSpec.IntValue UPGRADE_TO_T2 = BUILDER
            .comment("Server: what growing a cabin from T1 (7 by 7, 5 high, 8 entities) to T2 (9 by 9, 6 high, 12 entities) costs,",
                    "in apoc-trade's money. Without apoc-trade it is free. Everyone's first cabin, T1, is free.")
            .defineInRange("upgradeToT2", 1500, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue UPGRADE_TO_T3 = BUILDER
            .comment("Server: what growing a cabin from T2 to T3 (13 by 13, 7 high, 16 entities) costs, in apoc-trade's money.",
                    "Without apoc-trade the fee is waived. With apoc-raid, materials are required from T3 onwards.")
            .defineInRange("upgradeToT3", 4500, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue UPGRADE_TO_T4 = BUILDER
            .comment("Server: price of a 17 by 17 by 8 cabin, in addition to salvage.")
            .defineInRange("upgradeToT4", 13500, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue UPGRADE_TO_T5 = BUILDER
            .comment("Server: price of a 25 by 25 by 10 cabin, in addition to salvage.")
            .defineInRange("upgradeToT5", 40500, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue CATCH_UP_MINUTES = BUILDER
            .comment("Server: a cabin is kept loaded while its owner is online. Coming back after being offline, its crops",
                    "(#apoc_ark:cabin_crops) and young animals catch up on the time they missed, at most this many minutes of game",
                    "time (20 is a day, about what wheat takes to grow). Nothing else ticks while the owner is away. 0: no catching up.")
            .defineInRange("catchUpMinutes", 20, 0, 24 * 60);

    static {
        BUILDER.pop();
        BUILDER.push("modules");
    }

    private static final ModConfigSpec.IntValue MODULES_DAMAGED_BELOW = BUILDER
            .comment("Server: the ark's modules (engine, pod bay, infirmary) each have a condition from 0 to 100. Below this one is",
                    "shown as damaged; what that slows is still to come.")
            .defineInRange("damagedBelow", 70, 1, 100);

    private static final ModConfigSpec.IntValue MODULES_DISABLED_BELOW = BUILDER
            .comment("Server: below this a module is out of action: the engine sails nowhere, the pod bay sends people only to the",
                    "camp, the infirmary takes no respawns and its surgery beds do not work. Repairs are made at the repair station;",
                    "what one costs is data (data/<namespace>/apoc_ark/hull_repair/<module>.json).")
            .defineInRange("disabledBelow", 40, 1, 100);

    static {
        BUILDER.pop();
        BUILDER.push("raids");
    }

    private static final ModConfigSpec.BooleanValue RAIDS_ON = BUILDER
            .comment("Server: air raids on the ark. While it is moored, pressure builds up; when it is full, raiders come to dive at",
                    "its modules. Off: no pressure, no raids, no wearing down.")
            .define("enabled", true);

    private static final ModConfigSpec.IntValue RAID_PRESSURE_MINUTES = BUILDER
            .comment("Server: how many minutes moored over a calm tier-1 region it takes for a raid to come. Harder regions, miasma",
                    "and depletion fill it faster; a surge twice as fast.")
            .defineInRange("pressureMinutes", 45, 1, 24 * 60);

    private static final ModConfigSpec.IntValue RAID_WARNING_MIN = BUILDER
            .comment("Server: the warning before a raid, in seconds: at least this many ...")
            .defineInRange("warningSecondsMin", 60, 1, 600);

    private static final ModConfigSpec.IntValue RAID_WARNING_MAX = BUILDER
            .comment("Server: ... and at most this many (picked at random between).")
            .defineInRange("warningSecondsMax", 90, 1, 600);

    private static final ModConfigSpec.IntValue RAID_MINUTES = BUILDER
            .comment("Server: how long a raid lasts at most: raiders still alive then fly off.")
            .defineInRange("raidMinutes", 5, 1, 60);

    private static final ModConfigSpec.IntValue RAIDERS_MIN = BUILDER
            .comment("Server: raiders in a raid over a tier-1 region; one more for each tier above, up to raidersMax.")
            .defineInRange("raidersMin", 4, 1, 64);

    private static final ModConfigSpec.IntValue RAIDERS_MAX = BUILDER
            .comment("Server: the most raiders in a raid.")
            .defineInRange("raidersMax", 10, 1, 64);

    private static final ModConfigSpec.IntValue RAID_DIVE_DAMAGE = BUILDER
            .comment("Server: what a raider's dive takes off a module's condition.")
            .defineInRange("diveDamage", 4, 0, 100);

    private static final ModConfigSpec.IntValue RAID_MAX_DAMAGE = BUILDER
            .comment("Server: the most one raid takes off each module.")
            .defineInRange("maxDamagePerRaid", 20, 0, 100);

    private static final ModConfigSpec.IntValue RAID_CORRODE_MINUTES = BUILDER
            .comment("Server: with the pressure full and nobody aboard, no raid comes: instead a module wears down a point this often,",
                    "in minutes, never below corrodeFloor. 0: no wearing down.")
            .defineInRange("corrodeEveryMinutes", 10, 0, 24 * 60);

    private static final ModConfigSpec.IntValue RAID_CORRODE_FLOOR = BUILDER
            .comment("Server: wearing down stops at this condition, so a server nobody is on never puts the ark out of action.")
            .defineInRange("corrodeFloor", 50, 0, 100);

    static {
        BUILDER.pop();
        BUILDER.push("deck");
    }

    private static final ModConfigSpec.DoubleValue DECK_COLD = BUILDER
            .comment("Server: degrees Celsius the open deck adds to how warm it feels (body temperature, apoc-medical's): out under the",
                    "sky in the hull's dimension, not under a roof or in the cabins. Without apoc-medical, at -10 or colder it freezes as",
                    "vanilla's cold does, a point every twenty seconds for each piece of warm clothing (#apoc:warm_clothing) missing.")
            .defineInRange("cold", -25.0, -100.0, 100.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** {@code [deck] cold}: what the open deck adds to how warm it feels, in degrees Celsius. */
    public static float deckCold() {
        return (float) (SPEC.isLoaded() ? DECK_COLD.getAsDouble() : DECK_COLD.getDefault());
    }

    /** What the guards go by: the config as loaded, or what a GameTest put in its place. */
    public record Rules(Set<ResourceKey<Level>> arkDimensions, boolean permitOnlyTravel, boolean protectBlocks,
                        List<FreeBuildZone> freeBuildZones) {
        public static final Rules DEFAULT = new Rules(Set.of(), false, true, List.of());

        public boolean isArk(ResourceKey<Level> dimension) {
            return arkDimensions.contains(dimension);
        }

        public boolean inFreeBuildZone(ResourceKey<Level> dimension, BlockPos pos) {
            for (FreeBuildZone zone : freeBuildZones) {
                if (zone.contains(dimension, pos)) return true;
            }
            return false;
        }

        public Rules withFreeBuildZones(List<FreeBuildZone> zones) {
            return new Rules(arkDimensions, permitOnlyTravel, protectBlocks, List.copyOf(zones));
        }
    }

    /**
     * Where the ark is and what it is made of.
     *
     * @param dimension     the dimension its hull is placed in
     * @param surface       the dimension it flies over
     * @param anchor        the surface column it is anchored over; empty for the world spawn
     * @param landingRadius half the side of the landing area round the anchor, in blocks
     * @param hullTemplate  the structure template placed as its hull
     * @param hullCenter    where the template goes: centred on x and z, its bottom at y
     * @param hoverHeight   how high over the surface its bottom is seen
     * @param campTemplate  the structure template of the camp under it; empty for no camp
     */
    public record Ship(ResourceKey<Level> dimension, ResourceKey<Level> surface, Optional<ColumnPos> anchor, int landingRadius,
                       ResourceLocation hullTemplate, BlockPos hullCenter, int hoverHeight, Optional<ResourceLocation> campTemplate) {
        public static final Ship DEFAULT = new Ship(ArkDimension.ARK, Level.OVERWORLD, Optional.empty(), 256,
                ApocArk.id("ark/placeholder_hull"), new BlockPos(0, 200, 0), 400, Optional.of(ApocArk.id("camp/placeholder_camp")));

        public Ship inDimension(ResourceKey<Level> other) {
            return new Ship(other, surface, anchor, landingRadius, hullTemplate, hullCenter, hoverHeight, campTemplate);
        }

        /**
         * For the GameTests: the same ship over {@code surface}, anchored at {@code x, z} with a landing area of
         * {@code radius}, and no camp, which would come down on the ground the tests prepare.
         */
        public Ship over(ResourceKey<Level> otherSurface, int x, int z, int radius) {
            return new Ship(dimension, otherSurface, Optional.of(new ColumnPos(x, z)), radius, hullTemplate, hullCenter, hoverHeight, Optional.empty());
        }

        /** The same ship with the camp {@code template}. */
        public Ship withCamp(ResourceLocation template) {
            return new Ship(dimension, surface, anchor, landingRadius, hullTemplate, hullCenter, hoverHeight, Optional.of(template));
        }
    }

    /**
     * The stall in the landing area ({@code Stalls}).
     *
     * @param template its structure template; empty for none
     * @param distance how near it may be to the anchor and to a safehouse, in blocks, measured flat
     */
    public record Stall(Optional<ResourceLocation> template, int distance) {
        public static final Stall DEFAULT = new Stall(Optional.of(ResourceLocation.fromNamespaceAndPath("apoc_trade", "senryou_ya")), 128);
    }

    /**
     * The moving sniper nest in the landing area ({@code SniperNests}).
     *
     * @param template its structure template; empty for none
     * @param distance how near it may be to the anchor and to a safehouse, in blocks, measured flat
     */
    public record SniperNest(Optional<ResourceLocation> template, int distance) {
        public static final SniperNest DEFAULT = new SniperNest(Optional.of(ApocArk.id("camp/sniper_nest")), 128);
    }

    /**
     * Pre-generating the landing area.
     *
     * @param chunksPerTick  chunks asked for each tick; 0 surveys what exists and generates nothing
     * @param pauseAboveMspt waits while the average tick takes longer than this, in milliseconds; 0 never waits
     */
    public record Pregen(int chunksPerTick, int pauseAboveMspt) {
        public static final Pregen DEFAULT = new Pregen(4, 25);
        /** Generates nothing: the area is only surveyed. */
        public static final Pregen OFF = new Pregen(0, 25);
    }

    /**
     * Sailing the ark somewhere else.
     *
     * @param departTicks    ticks from ordering a voyage to setting off
     * @param speed          blocks a second
     * @param minFlightTicks the shortest a voyage takes from setting off to mooring
     * @param holdRadius     the circle it sails round its destination while the landing area there is not ready
     */
    public record Voyage(int departTicks, double speed, int minFlightTicks, int holdRadius) {
        public static final Voyage DEFAULT = new Voyage(180 * 20, 3.4, 90 * 20, 128);
    }

    /**
     * Voting where the ark goes next, at the chart table, and what it costs.
     *
     * @param voteTicks     how long a vote runs
     * @param minStayTicks  how long after mooring before another voyage may be proposed
     * @param fuelPerRegion fuel burnt for each region a voyage crosses
     * @param radius        how many regions out from the ark's the chart shows and a voyage may go
     */
    public record Chart(int voteTicks, int minStayTicks, int fuelPerRegion, int radius) {
        public static final Chart DEFAULT = new Chart(60 * 20, 10 * 60 * 20, 4, 3);
    }

    /**
     * The pack's rules for coming aboard (both off on their own).
     *
     * @param respawnAboard a player with no valid respawn point respawns aboard
     * @param startAboard   a player joining for the first time starts aboard
     */
    public record Aboard(boolean respawnAboard, boolean startAboard) {
        public static final Aboard DEFAULT = new Aboard(false, false);
    }

    /**
     * The players' warehouses.
     *
     * @param slots         how many slots each has
     * @param deliveryPrice what a delivery machine asks for a stack
     */
    public record Storage(int slots, int deliveryPrice) {
        public static final Storage DEFAULT = new Storage(Warehouse.MAX_SLOTS, 20);
    }

    /**
     * The personal cabins.
     *
     * @param dimension    the dimension their rooms are in
     * @param upgradeTo    what growing a cabin to each tier costs, from T2 on: the first is T1 to T2
     * @param catchUpTicks the most game time a cabin's crops and young animals catch up on when its owner comes back
     * @param gridX        where the grid of plots starts, x: a multiple of 16
     * @param gridZ        the same, z
     * @param row          plots in a row of the grid. The grid is not in the config file: the GameTests make it narrow
     *                     and move it off the island in the middle of the end, their stand-in
     */
    public record Cabins(ResourceKey<Level> dimension, List<Integer> upgradeTo, int catchUpTicks, int gridX, int gridZ, int row) {
        public static final Cabins DEFAULT = new Cabins(ArkDimension.CABINS, List.of(1500, 4500, 13500, 40500), 20 * 60 * 20, 0, 0, 32);

        public Cabins {
            upgradeTo = List.copyOf(upgradeTo);
            if (Math.floorMod(gridX, 16) != 0 || Math.floorMod(gridZ, 16) != 0) throw new IllegalArgumentException("the grid starts off a chunk's corner");
            if (row < 1) throw new IllegalArgumentException("rows of " + row);
        }

        /** What growing a cabin to {@code tier} costs; T1 is free. */
        public long price(int tier) {
            int i = tier - 2;
            return i < 0 ? 0 : i < upgradeTo.size() ? upgradeTo.get(i) : Long.MAX_VALUE;
        }

        /** For the GameTests: the same cabins in {@code other}, the grid starting at {@code x, z}, {@code row} plots a row. */
        public Cabins in(ResourceKey<Level> other, int x, int z, int plotsInARow) {
            return new Cabins(other, upgradeTo, catchUpTicks, x, z, plotsInARow);
        }
    }

    /**
     * The ark's modules ({@code HullModules}).
     *
     * @param damagedBelow  below this condition a module shows as damaged
     * @param disabledBelow below this it is out of action
     */
    public record Modules(int damagedBelow, int disabledBelow) {
        public static final Modules DEFAULT = new Modules(70, 40);
    }

    /**
     * Air raids ({@code ArkRaids}).
     *
     * @param enabled           whether pressure builds up and raids come
     * @param pressureTicks     ticks moored over a calm tier-1 region until a raid comes
     * @param warningTicksMin   the shortest warning
     * @param warningTicksMax   the longest
     * @param raidTicks         how long a raid lasts at most
     * @param raidersMin        raiders over a tier-1 region
     * @param raidersMax        the most raiders
     * @param diveDamage        what a dive takes off a module
     * @param maxDamagePerRaid  the most one raid takes off a module
     * @param corrodeEveryTicks how often a module wears down with nobody aboard; 0 never
     * @param corrodeFloor      the condition wearing down stops at
     */
    public record Raids(boolean enabled, int pressureTicks, int warningTicksMin, int warningTicksMax, int raidTicks, int raidersMin, int raidersMax,
                        int diveDamage, int maxDamagePerRaid, int corrodeEveryTicks, int corrodeFloor) {
        public static final Raids DEFAULT = new Raids(true, 45 * 60 * 20, 60 * 20, 90 * 20, 5 * 60 * 20, 4, 10, 4, 20, 10 * 60 * 20, 50);
    }

    private static volatile Rules loaded = Rules.DEFAULT;
    private static volatile @Nullable Rules override;
    private static volatile Ship loadedShip = Ship.DEFAULT;
    private static volatile @Nullable Ship shipOverride;
    private static volatile Stall loadedStall = Stall.DEFAULT;
    private static volatile @Nullable Stall stallOverride;
    private static volatile SniperNest loadedSniperNest = SniperNest.DEFAULT;
    private static volatile @Nullable SniperNest sniperNestOverride;
    private static volatile Pregen loadedPregen = Pregen.DEFAULT;
    private static volatile @Nullable Pregen pregenOverride;
    private static volatile Voyage loadedVoyage = Voyage.DEFAULT;
    private static volatile @Nullable Voyage voyageOverride;
    private static volatile Chart loadedChart = Chart.DEFAULT;
    private static volatile @Nullable Chart chartOverride;
    private static volatile Aboard loadedAboard = Aboard.DEFAULT;
    private static volatile @Nullable Aboard aboardOverride;
    private static volatile Storage loadedStorage = Storage.DEFAULT;
    private static volatile @Nullable Storage storageOverride;
    private static volatile Cabins loadedCabins = Cabins.DEFAULT;
    private static volatile @Nullable Cabins cabinsOverride;
    private static volatile Modules loadedModules = Modules.DEFAULT;
    private static volatile @Nullable Modules modulesOverride;
    private static volatile Raids loadedRaids = Raids.DEFAULT;
    private static volatile @Nullable Raids raidsOverride;

    private ArkConfig() {}

    public static Rules rules() {
        Rules o = override;
        return o != null ? o : loaded;
    }

    /** For GameTests: go by {@code rules} instead of the config until called again with null. */
    public static void override(@Nullable Rules rules) {
        override = rules;
    }

    public static Ship ship() {
        Ship o = shipOverride;
        return o != null ? o : loadedShip;
    }

    /** For GameTests: go by {@code ship} instead of the config until called again with null. */
    public static void overrideShip(@Nullable Ship ship) {
        shipOverride = ship;
    }

    public static Stall stall() {
        Stall o = stallOverride;
        return o != null ? o : loadedStall;
    }

    /** For GameTests: go by {@code stall} instead of the config until called again with null. */
    public static void overrideStall(@Nullable Stall stall) {
        stallOverride = stall;
    }

    public static SniperNest sniperNest() {
        SniperNest o = sniperNestOverride;
        return o != null ? o : loadedSniperNest;
    }

    /** For GameTests: go by {@code sniperNest} instead of the config until called again with null. */
    public static void overrideSniperNest(@Nullable SniperNest sniperNest) {
        sniperNestOverride = sniperNest;
    }

    /** For GameTests: whether a test has set the sniper nest ({@link #overrideSniperNest}). */
    public static boolean sniperNestOverridden() {
        return sniperNestOverride != null;
    }

    public static Pregen pregen() {
        Pregen o = pregenOverride;
        return o != null ? o : loadedPregen;
    }

    /** For GameTests: go by {@code pregen} instead of the config until called again with null. */
    public static void overridePregen(@Nullable Pregen pregen) {
        pregenOverride = pregen;
    }

    public static Voyage voyage() {
        Voyage o = voyageOverride;
        return o != null ? o : loadedVoyage;
    }

    /** For GameTests: go by {@code voyage} instead of the config until called again with null. */
    public static void overrideVoyage(@Nullable Voyage voyage) {
        voyageOverride = voyage;
    }

    public static Chart chart() {
        Chart o = chartOverride;
        return o != null ? o : loadedChart;
    }

    /** For GameTests: go by {@code chart} instead of the config until called again with null. */
    public static void overrideChart(@Nullable Chart chart) {
        chartOverride = chart;
    }

    public static Aboard aboard() {
        Aboard o = aboardOverride;
        return o != null ? o : loadedAboard;
    }

    /** For GameTests: go by {@code aboard} instead of the config until called again with null. */
    public static void overrideAboard(@Nullable Aboard aboard) {
        aboardOverride = aboard;
    }

    public static Storage storage() {
        Storage o = storageOverride;
        return o != null ? o : loadedStorage;
    }

    /** For GameTests: go by {@code storage} instead of the config until called again with null. */
    public static void overrideStorage(@Nullable Storage storage) {
        storageOverride = storage;
    }

    public static Cabins cabins() {
        Cabins o = cabinsOverride;
        return o != null ? o : loadedCabins;
    }

    /** For GameTests: go by {@code cabins} instead of the config until called again with null. */
    public static void overrideCabins(@Nullable Cabins cabins) {
        cabinsOverride = cabins;
    }

    public static Modules modules() {
        Modules o = modulesOverride;
        return o != null ? o : loadedModules;
    }

    /** For GameTests: go by {@code modules} instead of the config until called again with null. */
    public static void overrideModules(@Nullable Modules modules) {
        modulesOverride = modules;
    }

    public static Raids raids() {
        Raids o = raidsOverride;
        return o != null ? o : loadedRaids;
    }

    /** For GameTests: go by {@code raids} instead of the config until called again with null. */
    public static void overrideRaids(@Nullable Raids raids) {
        raidsOverride = raids;
    }

    private static volatile @Nullable Integer jumpDepthOverride;

    /** {@code [ark] jumpDepth}: how far below the bottom of the hull someone falling off is taken down. */
    public static int jumpDepth() {
        Integer o = jumpDepthOverride;
        if (o != null) return o;
        return SPEC.isLoaded() ? JUMP_DEPTH.getAsInt() : JUMP_DEPTH.getDefault();
    }

    /** For GameTests: go by {@code depth} instead of the config until called again with null. */
    public static void overrideJumpDepth(@Nullable Integer depth) {
        jumpDepthOverride = depth;
    }

    /** The jump depth a freshly written config gives. */
    public static int defaultJumpDepth() {
        return JUMP_DEPTH.getDefault();
    }

    @SubscribeEvent
    static void onLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == SPEC) reload();
    }

    @SubscribeEvent
    static void onReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == SPEC) reload();
    }

    @SubscribeEvent
    static void onUnload(ModConfigEvent.Unloading event) {
        if (event.getConfig().getSpec() == SPEC) {
            loaded = Rules.DEFAULT;
            loadedShip = Ship.DEFAULT;
            loadedStall = Stall.DEFAULT;
            loadedSniperNest = SniperNest.DEFAULT;
            loadedPregen = Pregen.DEFAULT;
            loadedVoyage = Voyage.DEFAULT;
            loadedChart = Chart.DEFAULT;
            loadedAboard = Aboard.DEFAULT;
            loadedStorage = Storage.DEFAULT;
            loadedCabins = Cabins.DEFAULT;
            loadedModules = Modules.DEFAULT;
            loadedRaids = Raids.DEFAULT;
        }
    }

    private static void reload() {
        loaded = rulesFrom(ARK_DIMENSIONS.get(), DIMENSION.get(), CABINS_DIMENSION.get(), PERMIT_ONLY_TRAVEL.get(), PROTECT_BLOCKS.get(),
                FREE_BUILD_ZONES.get());
        loadedShip = shipFrom(DIMENSION.get(), SURFACE.get(), ANCHOR.get(), LANDING_RADIUS.get(), HULL_TEMPLATE.get(), HULL_CENTER.get(), HOVER_HEIGHT.get(),
                CAMP_TEMPLATE.get());
        String stallTemplate = STALL_TEMPLATE.get();
        loadedStall = new Stall(stallTemplate.isBlank() ? Optional.empty() : Optional.of(ResourceLocation.parse(stallTemplate)), STALL_DISTANCE.get());
        String sniperNestTemplate = SNIPER_NEST_TEMPLATE.get();
        loadedSniperNest = new SniperNest(sniperNestTemplate.isBlank() ? Optional.empty() : Optional.of(ResourceLocation.parse(sniperNestTemplate)),
                SNIPER_NEST_DISTANCE.get());
        loadedPregen = new Pregen(PREGEN_CHUNKS_PER_TICK.get(), PREGEN_PAUSE_ABOVE_MSPT.get());
        loadedVoyage = new Voyage(VOYAGE_DEPART_SECONDS.get() * 20, VOYAGE_SPEED.get(), VOYAGE_MIN_FLIGHT_SECONDS.get() * 20, VOYAGE_HOLD_RADIUS.get());
        loadedChart = new Chart(VOTE_SECONDS.get() * 20, MIN_STAY_MINUTES.get() * 60 * 20, FUEL_PER_REGION.get(), CHART_RADIUS.get());
        loadedAboard = new Aboard(RESPAWN_ABOARD.get(), START_ABOARD.get());
        loadedStorage = new Storage(WAREHOUSE_SLOTS.get(), DELIVERY_PRICE.get());
        loadedCabins = cabinsFrom(CABINS_DIMENSION.get(), UPGRADE_TO_T2.get(), UPGRADE_TO_T3.get(), UPGRADE_TO_T4.get(), UPGRADE_TO_T5.get(), CATCH_UP_MINUTES.get());
        loadedModules = new Modules(MODULES_DAMAGED_BELOW.get(), MODULES_DISABLED_BELOW.get());
        int warnMin = RAID_WARNING_MIN.get() * 20;
        loadedRaids = new Raids(RAIDS_ON.get(), RAID_PRESSURE_MINUTES.get() * 60 * 20, warnMin, Math.max(warnMin, RAID_WARNING_MAX.get() * 20),
                RAID_MINUTES.get() * 60 * 20, RAIDERS_MIN.get(), Math.max(RAIDERS_MIN.get(), RAIDERS_MAX.get()), RAID_DIVE_DAMAGE.get(),
                RAID_MAX_DAMAGE.get(), RAID_CORRODE_MINUTES.get() * 60 * 20, RAID_CORRODE_FLOOR.get());
        String region = RETIRED_REGION.get();
        if (!region.isBlank()) {
            LOG.warn("apoc_ark-server.toml: [ark] region = \"{}\" is retired and ignored (#130). The landing area is now the square of"
                    + " landingRadius ({}) blocks round [ark] anchor (empty: the world spawn). Clear region to silence this.",
                    region, LANDING_RADIUS.get());
        }
    }

    /**
     * The rules a freshly written config gives: what a server gets that has no {@code apoc_ark-server.toml} yet. One that
     * has a file keeps what the file says; NeoForge fills in only keys the file is missing, so a file from before a
     * default changed (an M0 server's empty {@code freeBuildZones}) keeps the old value.
     */
    public static Rules defaultRules() {
        return rulesFrom(ARK_DIMENSIONS.getDefault(), DIMENSION.getDefault(), CABINS_DIMENSION.getDefault(), PERMIT_ONLY_TRAVEL.getDefault(),
                PROTECT_BLOCKS.getDefault(), FREE_BUILD_ZONES.getDefault());
    }

    /** The ship a freshly written config gives (see {@link #defaultRules}). */
    public static Ship defaultShip() {
        return shipFrom(DIMENSION.getDefault(), SURFACE.getDefault(), ANCHOR.getDefault(), LANDING_RADIUS.getDefault(), HULL_TEMPLATE.getDefault(),
                HULL_CENTER.getDefault(), HOVER_HEIGHT.getDefault(), CAMP_TEMPLATE.getDefault());
    }

    /** The stall a freshly written config gives. */
    public static Stall defaultStall() {
        String template = STALL_TEMPLATE.getDefault();
        return new Stall(template.isBlank() ? Optional.empty() : Optional.of(ResourceLocation.parse(template)), STALL_DISTANCE.getDefault());
    }

    /** The sniper nest a freshly written config gives. */
    public static SniperNest defaultSniperNest() {
        String template = SNIPER_NEST_TEMPLATE.getDefault();
        return new SniperNest(template.isBlank() ? Optional.empty() : Optional.of(ResourceLocation.parse(template)),
                SNIPER_NEST_DISTANCE.getDefault());
    }

    /** The pre-generation budget a freshly written config gives. */
    public static Pregen defaultPregen() {
        return new Pregen(PREGEN_CHUNKS_PER_TICK.getDefault(), PREGEN_PAUSE_ABOVE_MSPT.getDefault());
    }

    /** The voyage settings a freshly written config gives. */
    public static Voyage defaultVoyage() {
        return new Voyage(VOYAGE_DEPART_SECONDS.getDefault() * 20, VOYAGE_SPEED.getDefault(), VOYAGE_MIN_FLIGHT_SECONDS.getDefault() * 20,
                VOYAGE_HOLD_RADIUS.getDefault());
    }

    /** The voting and fuel settings a freshly written config gives. */
    public static Chart defaultChart() {
        return new Chart(VOTE_SECONDS.getDefault() * 20, MIN_STAY_MINUTES.getDefault() * 60 * 20, FUEL_PER_REGION.getDefault(), CHART_RADIUS.getDefault());
    }

    /** The cabins a freshly written config gives. */
    public static Cabins defaultCabins() {
        return cabinsFrom(CABINS_DIMENSION.getDefault(), UPGRADE_TO_T2.getDefault(), UPGRADE_TO_T3.getDefault(), UPGRADE_TO_T4.getDefault(), UPGRADE_TO_T5.getDefault(), CATCH_UP_MINUTES.getDefault());
    }

    private static Cabins cabinsFrom(String dimension, int toT2, int toT3, int toT4, int toT5, int catchUpMinutes) {
        return new Cabins(dimension(dimension), List.of(toT2, toT3, toT4, toT5), catchUpMinutes * 60 * 20, 0, 0, Cabins.DEFAULT.row());
    }

    /** The modules' thresholds a freshly written config gives. */
    public static Modules defaultModules() {
        return new Modules(MODULES_DAMAGED_BELOW.getDefault(), MODULES_DISABLED_BELOW.getDefault());
    }

    /** The rules for coming aboard a freshly written config gives: both off, for the pack to turn on. */
    public static Aboard defaultAboard() {
        return new Aboard(RESPAWN_ABOARD.getDefault(), START_ABOARD.getDefault());
    }

    private static Rules rulesFrom(List<? extends String> arkDimensions, String hullDimension, String cabinsDimension, boolean permitOnly,
                                   boolean protect, List<? extends String> zones) {
        List<FreeBuildZone> parsed = zones.stream().flatMap(z -> FreeBuildZone.parse(z).stream()).toList();
        return new Rules(arkDimensions(arkDimensions, dimension(hullDimension), dimension(cabinsDimension)), permitOnly, protect, parsed);
    }

    private static Ship shipFrom(String hullDimension, String surface, String anchor, int landingRadius, String template, String center, int hoverHeight,
                                 String campTemplate) {
        return new Ship(dimension(hullDimension), dimension(surface), parseAnchor(anchor).orElse(Optional.empty()), landingRadius,
                ResourceLocation.parse(template), parseBlockPos(center).orElse(Ship.DEFAULT.hullCenter()), hoverHeight,
                campTemplate.isBlank() ? Optional.empty() : Optional.of(ResourceLocation.parse(campTemplate)));
    }

    /**
     * The ark's dimensions: those listed, and the hull's and the cabins' whatever the list says. A server config written
     * before the hull (or the cabins) existed keeps its old list (M0's was empty), and neither may go unguarded.
     */
    static Set<ResourceKey<Level>> arkDimensions(List<? extends String> listed, ResourceKey<Level> hull, ResourceKey<Level> cabins) {
        return Stream.concat(listed.stream().map(ArkConfig::dimension), Stream.of(hull, cabins)).collect(Collectors.toUnmodifiableSet());
    }

    private static ResourceKey<Level> dimension(String id) {
        return ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id));
    }

    /**
     * The anchor: {@code "<x> <z>"}, two integers, or blank for the world spawn ({@code Optional.of(Optional.empty())}).
     * Empty if it is neither.
     */
    static Optional<Optional<ColumnPos>> parseAnchor(String s) {
        if (s.isBlank()) return Optional.of(Optional.empty());
        int[] v = ints(s, 2);
        return v == null ? Optional.empty() : Optional.of(Optional.of(new ColumnPos(v[0], v[1])));
    }

    /** {@code "<x> <y> <z>"}, three integers. */
    static Optional<BlockPos> parseBlockPos(String s) {
        int[] v = ints(s, 3);
        return v == null ? Optional.empty() : Optional.of(new BlockPos(v[0], v[1], v[2]));
    }

    private static @Nullable int[] ints(String s, int count) {
        String[] parts = s.trim().split("\\s+");
        if (parts.length != count) return null;
        int[] v = new int[count];
        try {
            for (int i = 0; i < count; i++) v[i] = Integer.parseInt(parts[i]);
        } catch (NumberFormatException e) {
            return null;
        }
        return v;
    }

    private static boolean isZone(Object o) {
        return o instanceof String s && FreeBuildZone.parse(s).isPresent();
    }

    private static boolean isDimensionId(Object o) {
        return isId(o);
    }

    private static boolean isId(Object o) {
        return o instanceof String s && ResourceLocation.tryParse(s) != null;
    }

    private static boolean isAnchor(Object o) {
        return o instanceof String s && parseAnchor(s).isPresent();
    }

    private static boolean isBlockPos(Object o) {
        return o instanceof String s && parseBlockPos(s).isPresent();
    }
}
