package dev.apoc.raid;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.StayRules;
import dev.apoc.raid.director.DirectorRoles;
import dev.apoc.raid.director.DirectorSettings;
import dev.apoc.raid.director.FarOut;
import dev.apoc.raid.director.SpawnZone;
import dev.apoc.raid.director.SpawnPool;
import dev.apoc.raid.nest.NestSettings;
import dev.apoc.raid.noise.NoiseRules;
import dev.apoc.raid.region.RegionRules;
import dev.apoc.raid.disaster.DisasterRules;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.supply.PodRules;
import dev.apoc.raid.supply.SupplyRules;
import dev.apoc.raid.surge.SurgeRules;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.Nullable;

/** apoc-raid's server config ({@code serverconfig/apoc_raid-server.toml}). */
public final class RaidConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("The spawn director: players near each other form a cluster; every 20-40 ticks it weighs the cluster's",
                "budget and spawns monsters out of sight around it, from the data packs' spawn pools (apoc_raid/spawn_pool).",
                "It adds to vanilla's spawning and follows doMobSpawning and peaceful.",
                "What may stop a spawn, first to last (each one alone is enough): the server's spawn-monsters; enabled and",
                "dimensions here; the no-spawn zones (noSpawnZones, /apoc_raid nospawn, the camp, safehouses, region safe zones),",
                "except in a spawn zone (spawnZones, /apoc_raid spawnzone), which outranks them all; then the spot itself",
                "(ground, distance, sight, lightRules, enclosedCheck, and any mod refusing it through MobSpawnEvent.PositionCheck).")
                .push("director");
    }

    static final ModConfigSpec.BooleanValue DIRECTOR_ENABLED = BUILDER
            .comment("Run the director.")
            .define("enabled", true);

    static final ModConfigSpec.ConfigValue<List<? extends String>> DIRECTOR_DIMENSIONS = BUILDER
            .comment("The dimensions it spawns in.")
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    static final ModConfigSpec.IntValue MIN_INTERVAL = BUILDER
            .comment("Ticks between two looks at the same cluster: at least this many...")
            .defineInRange("minIntervalTicks", DirectorSettings.DEFAULT.minInterval(), 1, 1200);

    static final ModConfigSpec.IntValue MAX_INTERVAL = BUILDER
            .comment("...and at most this many (each cluster draws its own, so they do not all land on the same tick).")
            .defineInRange("maxIntervalTicks", DirectorSettings.DEFAULT.maxInterval(), 1, 1200);

    static final ModConfigSpec.DoubleValue CLUSTER_RADIUS = BUILDER
            .comment("Players this close (in blocks, chained) share one cluster and one budget.")
            .defineInRange("clusterRadius", DirectorSettings.DEFAULT.clusterRadius(), 8.0, 256.0);

    static final ModConfigSpec.DoubleValue MIN_DISTANCE = BUILDER
            .comment("Spawn no closer than this to any player...")
            .defineInRange("minDistance", DirectorSettings.DEFAULT.minDistance(), 4.0, 128.0);

    static final ModConfigSpec.DoubleValue MAX_DISTANCE = BUILDER
            .comment("...and no farther than this from the cluster's players.")
            .defineInRange("maxDistance", DirectorSettings.DEFAULT.maxDistance(), 8.0, 128.0);

    static final ModConfigSpec.DoubleValue PER_PLAYER_DAY = BUILDER
            .comment("How many director monsters each active player should have around them by day...")
            .defineInRange("perPlayerDay", DirectorSettings.DEFAULT.perPlayerDay(), 0.0, 64.0);

    static final ModConfigSpec.DoubleValue PER_PLAYER_NIGHT = BUILDER
            .comment("...and by night. Miasma, the surge and noise raise it; an idle player counts as 0.3.")
            .defineInRange("perPlayerNight", DirectorSettings.DEFAULT.perPlayerNight(), 0.0, 64.0);

    static final ModConfigSpec.IntValue MAX_SPAWNS = BUILDER
            .comment("At most this many spawns per look at a cluster.")
            .defineInRange("maxSpawnsPerEvaluation", DirectorSettings.DEFAULT.maxSpawnsPerEvaluation(), 1, 64);

    static final ModConfigSpec.IntValue CAP_PER_PLAYER = BUILDER
            .comment("Caps on director monsters: near a cluster, per player in it...")
            .defineInRange("capPerPlayer", DirectorSettings.DEFAULT.capPerPlayer(), 0, 200);

    static final ModConfigSpec.IntValue CAP_PER_REGION = BUILDER
            .comment("...in one region (see regionSizeChunks in apoc-server.toml)...")
            .defineInRange("capPerRegion", DirectorSettings.DEFAULT.capPerRegion(), 0, 1000);

    static final ModConfigSpec.IntValue CAP_SERVER = BUILDER
            .comment("...and on the whole server.")
            .defineInRange("capServer", DirectorSettings.DEFAULT.capServer(), 0, 5000);

    static final ModConfigSpec.DoubleValue RECLAIM_DISTANCE = BUILDER
            .comment("A director monster farther than this from every player is removed, unless vanilla would keep it too",
                    "(a target, persistence, a name, a leash, an owner) or it rides something not the director's. Kept above maxDistance.")
            .defineInRange("reclaimDistance", DirectorSettings.DEFAULT.reclaimDistance(), 16.0, 512.0);

    static final ModConfigSpec.BooleanValue LIGHT_RULES = BUILDER
            .comment("Monsters only where block light is at most the dimension's limit for monster spawns (0 in the overworld),",
                    "as vanilla's own monster spawning; sky light does not count. Off: in the apocalypse torches keep nothing away.")
            .define("lightRules", DirectorSettings.DEFAULT.lightRules());

    static final ModConfigSpec.ConfigValue<List<? extends String>> NO_SPAWN_ZONES = BUILDER
            .comment("Places the director never spawns in, one per line: \"<dimension> radius <x> <y> <z> <r>\" (every height",
                    "within r blocks of x, z) or \"<dimension> box <x1> <y1> <z1> <x2> <y2> <z2>\". Admins can add more in game",
                    "with /apoc_raid nospawn; those are kept with the world.")
            .defineListAllowEmpty("noSpawnZones", List.of(), () -> "minecraft:overworld radius 0 64 0 64",
                    o -> o instanceof String s && SpawnZone.parse(s).isPresent());

    static final ModConfigSpec.ConfigValue<List<? extends String>> SPAWN_ZONES = BUILDER
            .comment("Places the director may spawn in even where a no-spawn zone, the camp, a safehouse or a safe zone would stop it,",
                    "written as noSpawnZones are: for naming the places in a no-spawn zone where monsters are to come all the same.",
                    "Admins can add more in game with /apoc_raid spawnzone; those are kept with the world.")
            .defineListAllowEmpty("spawnZones", List.of(), () -> "minecraft:overworld radius 0 64 0 16",
                    o -> o instanceof String s && SpawnZone.parse(s).isPresent());

    static final ModConfigSpec.BooleanValue RESPECT_SAFE_ZONES = BUILDER
            .comment("No spawns in the safe zones regions report (RegionQuery).")
            .define("respectSafeZones", DirectorSettings.DEFAULT.respectSafeZones());

    static final ModConfigSpec.BooleanValue ENCLOSED_CHECK = BUILDER
            .comment("No spawns in players' buildings: from each spot it would use, the director walks the open cells around it; if",
                    "it neither reaches the open sky nor enclosedMaxCells cells, the spot is shut in, and if players placed at least",
                    "enclosedPlayerShare of the blocks around it, it is a player's building. Ruins, caves and towns the world made still",
                    "get spawns, even where a player patched a few blocks.")
            .define("enclosedCheck", DirectorSettings.DEFAULT.enclosedCheck());

    static final ModConfigSpec.DoubleValue ENCLOSED_PLAYER_SHARE = BUILDER
            .comment("The share (0-1) of the blocks around a shut-in space players must have placed for it to be their building.",
                    "Structural blocks count when a player places them: full blocks, and the tag apoc_raid:building_blocks (doors,",
                    "trapdoors, panes, fences, walls, slabs, stairs); torches, ladders and rails do not. 0 keeps every shut-in space empty.")
            .defineInRange("enclosedPlayerShare", DirectorSettings.DEFAULT.enclosedPlayerShare(), 0.0, 1.0);

    static final ModConfigSpec.IntValue ENCLOSED_MAX_CELLS = BUILDER
            .comment("A space with this many open cells counts as open even without sky.")
            .defineInRange("enclosedMaxCells", DirectorSettings.DEFAULT.enclosedMaxCells(), 16, 65536);

    static final ModConfigSpec.IntValue ENCLOSED_CELLS_PER_LOOK = BUILDER
            .comment("Cells the shut-in check may visit per look at a cluster, all spots together; past it, no more spawns that look.")
            .defineInRange("enclosedCellsPerLook", DirectorSettings.DEFAULT.enclosedCellsPerLook(), 64, 1_000_000);

    static final ModConfigSpec.IntValue IDLE_MINUTES = BUILDER
            .comment("A player who has done nothing for this many minutes counts as idle.")
            .defineInRange("idleMinutes", (int) (DirectorSettings.DEFAULT.idleMillis() / 60_000), 1, 120);

    static final ModConfigSpec.ConfigValue<List<? extends String>> ROLE_SHARES = BUILDER
            .comment("Each spawn first draws a role by these shares, among the roles some fitting pool entry has, then an entry of it",
                    "by weight. \"<role>=<share>\" for main, mixed_in, elite, boss, ambient, scavenger; a role left out or at 0 is never",
                    "drawn (bosses come from arenas and season ends, not the director).")
            .defineListAllowEmpty("roleShares", DirectorRoles.DEFAULT.shares().entrySet().stream()
                            .sorted(Map.Entry.comparingByKey()).map(e -> e.getKey().getSerializedName() + "=" + e.getValue()).toList(),
                    () -> "main=1.0", o -> o instanceof String s && parseShare(s).isPresent());

    static final ModConfigSpec.DoubleValue SURGE_ELITE_FACTOR = BUILDER
            .comment("During a surge's waves the elites' share is multiplied by this.")
            .defineInRange("surgeEliteFactor", DirectorRoles.DEFAULT.surgeEliteFactor(), 0.0, 100.0);

    static final ModConfigSpec.IntValue CAP_ELITES_PER_REGION = BUILDER
            .comment("Elites in one region at once, at most (the director's, and any mob tagged #apoc:elite among them).")
            .defineInRange("capElitesPerRegion", DirectorRoles.DEFAULT.elitesPerRegion(), 0, 100);

    static final ModConfigSpec.IntValue CAP_BOSSES_PER_REGION = BUILDER
            .comment("Bosses in one region at once, at most (likewise, #apoc:boss).")
            .defineInRange("capBossesPerRegion", DirectorRoles.DEFAULT.bossesPerRegion(), 0, 100);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The spawn gate: every mob let into a level is marked with where it came from (apoc:spawn_origin).",
                "With violationLog on in apoc-server.toml, each one is logged with the route it took, and the counts by",
                "origin and mod are summed up as the server stops.").push("spawnGate");
    }

    static final ModConfigSpec.ConfigValue<List<? extends String>> EXCLUSIVE_DIMENSIONS = BUILDER
            .comment("Pack rule: dimensions where the director alone spawns monsters (such as \"minecraft:overworld\").",
                    "There the gate would turn away vanilla natural spawns, patrols, raids and structure mobs, and charge summons and",
                    "conversions to the monster they came from. Not enforced yet: this version only marks and records. Empty = off.")
            .defineListAllowEmpty("exclusiveDimensions", List.of(), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Noise raid hears for itself (lib NoiseEvent): how far each carries, in blocks; 0 turns it off. Only the players'",
                "side makes noise (players, their projectiles and TNT, pets, familiars, maids); monsters' own sounds do not count.",
                "Noise heats the spots the director leans its spawns towards, and raises the region's miasma.").push("noise");
    }

    static final ModConfigSpec.DoubleValue NOISE_SPRINT = BUILDER
            .comment("A sprinting player, heard every sprintIntervalTicks.")
            .defineInRange("sprint", NoiseRules.DEFAULT.sprint(), 0.0, 1024.0);

    static final ModConfigSpec.IntValue NOISE_SPRINT_INTERVAL = BUILDER
            .comment("How often a sprinting player is heard, in ticks.")
            .defineInRange("sprintIntervalTicks", NoiseRules.DEFAULT.sprintIntervalTicks(), 1, 1200);

    static final ModConfigSpec.DoubleValue NOISE_BLOCK_BREAK = BUILDER
            .comment("A block broken by a player.")
            .defineInRange("blockBreak", NoiseRules.DEFAULT.blockBreak(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NOISE_EXPLOSION = BUILDER
            .comment("An explosion the players' side set off.")
            .defineInRange("explosion", NoiseRules.DEFAULT.explosion(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NOISE_FLARE = BUILDER
            .comment("A firework rocket (a flare) the players' side sent up; not one boosting an elytra glide.")
            .defineInRange("flare", NoiseRules.DEFAULT.flare(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NOISE_GUNSHOT = BUILDER
            .comment("A gun fired by the players' side, with TaCZ or Superb Warfare installed; heard once a second from each shooter...")
            .defineInRange("gunshot", NoiseRules.DEFAULT.gunshot(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NOISE_SILENCED_GUNSHOT = BUILDER
            .comment("...and with a silencer on.")
            .defineInRange("silencedGunshot", NoiseRules.DEFAULT.silencedGunshot(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NOISE_MUSIC = BUILDER
            .comment("An instrument of Starbloom Orchestra: played by a player it is heard every two seconds, from a roll every five.")
            .defineInRange("music", NoiseRules.DEFAULT.music(), 0.0, 1024.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Region state: each region (regionSizeChunks in apoc-server.toml) keeps its miasma, depletion and epoch; its",
                "tier comes from how far it lies from 0,0. Nothing runs for a region: its values are worked out when asked for,",
                "counting active time only (ticks with at least one player online). Rates are per active hour.").push("regions");
    }

    static final ModConfigSpec.ConfigValue<List<? extends String>> REGION_DIMENSIONS = BUILDER
            .comment("The dimensions cut into regions. Everywhere else is neutral: no miasma, no depletion, tier 1.")
            .defineListAllowEmpty("dimensions", List.of("minecraft:overworld"), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    static final ModConfigSpec.DoubleValue PRESENCE_PER_HOUR = BUILDER
            .comment("Miasma a region gains per active hour while anyone is in it.")
            .defineInRange("presencePerHour", RegionRules.DEFAULT.presencePerHour(), 0.0, 1000.0);

    static final ModConfigSpec.DoubleValue MIASMA_RECOVERY_PER_HOUR = BUILDER
            .comment("Miasma an empty region loses per active hour, back down to its base.")
            .defineInRange("miasmaRecoveryPerHour", RegionRules.DEFAULT.miasmaRecoveryPerHour(), 0.0, 1000.0);

    static final ModConfigSpec.DoubleValue DEPLETION_RECOVERY_PER_HOUR = BUILDER
            .comment("Depletion an empty region loses per active hour, down to 0. None while the ark is anchored over it.")
            .defineInRange("depletionRecoveryPerHour", RegionRules.DEFAULT.depletionRecoveryPerHour(), 0.0, 1000.0);

    static final ModConfigSpec.DoubleValue MIASMA_PER_NOISE = BUILDER
            .comment("Miasma per block of loudness of each player-side noise made in a region (a block broken carries 12).")
            .defineInRange("miasmaPerNoise", RegionRules.DEFAULT.miasmaPerNoise(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue MIASMA_PER_DEPLETION = BUILDER
            .comment("Miasma per point of depletion added to a region (opened containers, region impacts).")
            .defineInRange("miasmaPerDepletion", RegionRules.DEFAULT.miasmaPerDepletion(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue EMPTY_EPOCH_HOURS = BUILDER
            .comment("Active hours a region must stand empty for its epoch to tick over (containers reset).")
            .defineInRange("emptyEpochHours", RegionRules.DEFAULT.emptyEpochHours(), 0.1, 10_000.0);

    static final ModConfigSpec.ConfigValue<List<? extends Number>> TIER_DISTANCES = BUILDER
            .comment("How far from 0,0 (in blocks, to the region's centre) tiers 2, 3, 4 and 5 begin. Region profiles add to it.")
            .defineList("tierDistances", RegionRules.DEFAULT.tierDistances(), () -> 1024,
                    o -> o instanceof Number n && n.longValue() >= 0 && n.longValue() <= 30_000_000);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The surge: one clock for the server, in active time (ticks with someone online): calm, warning, waves, ebb,",
                "aftermath. It reaches the dimensions cut into regions ([regions] dimensions). During the waves the director's",
                "budget is tripled and each wave adds a burst around every cluster of players (or a horde, with apoc-mobs);",
                "at the end of the ebb surge monsters not fighting withdraw, and part of them come back next time; the aftermath",
                "ticks every region's epoch over and halves the director's budget. Nobody sleeps from the warning to the aftermath.")
                .push("surge");
    }

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.BooleanValue SURGE_ENABLED = BUILDER
            .comment("Run the surge clock. Off, it stands still where it was and everyone sees the calm; on again, it goes on from there.")
            .define("enabled", SurgeRules.DEFAULT.enabled());

    /** Public for the GameTests, which set it for a moment (with the jitter, to make a calm of a known length). */
    public static final ModConfigSpec.DoubleValue SURGE_CALM = BUILDER
            .comment("Minutes of calm between surges, on average...")
            .defineInRange("calmMinutes", SurgeRules.DEFAULT.calmMinutes(), 1.0, 100_000.0);

    public static final ModConfigSpec.DoubleValue SURGE_CALM_JITTER = BUILDER
            .comment("...give or take this many.")
            .defineInRange("calmJitterMinutes", SurgeRules.DEFAULT.calmJitterMinutes(), 0.0, 100_000.0);

    static final ModConfigSpec.DoubleValue SURGE_WARNING = BUILDER
            .comment("Minutes of warning: a message and a horn, the fog and sky close in.")
            .defineInRange("warningMinutes", SurgeRules.DEFAULT.warningMinutes(), 0.05, 1000.0);

    static final ModConfigSpec.DoubleValue SURGE_WAVES = BUILDER
            .comment("Minutes of waves.")
            .defineInRange("waveMinutes", SurgeRules.DEFAULT.waveMinutes(), 0.05, 1000.0);

    public static final ModConfigSpec.DoubleValue SURGE_WAVE_INTERVAL = BUILDER
            .comment("Seconds between two waves; the first comes as the waves begin.")
            .defineInRange("waveIntervalSeconds", SurgeRules.DEFAULT.waveIntervalSeconds(), 1.0, 3600.0);

    static final ModConfigSpec.IntValue SURGE_WAVE_SPAWNS = BUILDER
            .comment("Monsters each wave adds around each player, at most (within the director's tripled budget and its caps).")
            .defineInRange("waveSpawnsPerPlayer", SurgeRules.DEFAULT.waveSpawnsPerPlayer(), 0, 64);

    static final ModConfigSpec.DoubleValue SURGE_EBB = BUILDER
            .comment("Minutes of ebb; at its end the surge monsters not fighting withdraw.")
            .defineInRange("ebbMinutes", SurgeRules.DEFAULT.ebbMinutes(), 0.05, 1000.0);

    static final ModConfigSpec.DoubleValue SURGE_AFTERMATH_MIN = BUILDER
            .comment("Minutes of aftermath, at least...")
            .defineInRange("aftermathMinMinutes", SurgeRules.DEFAULT.aftermathMinMinutes(), 0.05, 1000.0);

    static final ModConfigSpec.DoubleValue SURGE_AFTERMATH_MAX = BUILDER
            .comment("...and at most.")
            .defineInRange("aftermathMaxMinutes", SurgeRules.DEFAULT.aftermathMaxMinutes(), 0.05, 1000.0);

    static final ModConfigSpec.DoubleValue SURGE_CARRY_OVER = BUILDER
            .comment("The share of withdrawn surge monsters owed to the next surge: its waves bring them above the budget as far as",
                    "there is room, and what does not come stays owed.")
            .defineInRange("carryOver", SurgeRules.DEFAULT.carryOver(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue SURGE_DEBT_MIASMA = BUILDER
            .comment("Miasma each withdrawn monster leaves in its region.")
            .defineInRange("miasmaPerWithdrawn", SurgeRules.DEFAULT.miasmaPerWithdrawn(), 0.0, 100.0);

    public static final ModConfigSpec.IntValue SURGE_SEASON = BUILDER
            .comment("How many surges a season has; after the last comes the peace, a long calm. 0: no seasons, every surge is like the first.")
            .defineInRange("seasonSurges", SurgeRules.DEFAULT.season().surges(), 0, 1000);

    public static final ModConfigSpec.ConfigValue<String> LAST_WAVE_PROFILE = BUILDER
            .comment("Horde profile for the last wave of a season. Empty for the ordinary horde.")
            .define("lastWaveProfile", "apoc_mobs:season_end", o -> o instanceof String s && (s.isEmpty() || ResourceLocation.tryParse(s) != null));

    static final ModConfigSpec.DoubleValue SURGE_GROWTH = BUILDER
            .comment("Each surge of a season is larger than the one before by this factor: the waves, and the director's budget during them.")
            .defineInRange("seasonGrowth", SurgeRules.DEFAULT.season().growth(), 0.1, 10.0);

    static final ModConfigSpec.DoubleValue SURGE_CALM_FACTOR = BUILDER
            .comment("The calm before each surge of a season is this much of the one before.")
            .defineInRange("seasonCalmFactor", SurgeRules.DEFAULT.season().calmFactor(), 0.1, 10.0);

    static final ModConfigSpec.DoubleValue SURGE_PEACE = BUILDER
            .comment("Minutes of peace between two seasons, give or take calmJitterMinutes.")
            .defineInRange("peaceMinutes", SurgeRules.DEFAULT.season().peaceMinutes(), 1.0, 100_000.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Map disasters besides the surge (the ash storm; kinds are data: apoc_raid/disaster). One schedule for the server,",
                "in active time: each surge calm rolls once, and a disaster comes within the calm, over before the next warning",
                "(with the surge off, the schedule cuts calms of its own as long). It gathers over a region near a player, spreads",
                "to the regions around and draws back. /apoc_raid disaster starts, moves on or stops one.")
                .push("disasters");
    }

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.BooleanValue DISASTERS_ENABLED = BUILDER
            .comment("Run the disaster schedule. Off, it stands still where it was and no disaster is on anywhere.")
            .define("enabled", DisasterRules.DEFAULT.enabled());

    public static final ModConfigSpec.DoubleValue DISASTER_CHANCE = BUILDER
            .comment("The chance of a disaster in each surge calm.")
            .defineInRange("chance", DisasterRules.DEFAULT.chance(), 0.0, 1.0);

    static final ModConfigSpec.DoubleValue DISASTER_AFTER_SURGE = BUILDER
            .comment("A disaster begins at least this many minutes after the calm does...")
            .defineInRange("afterSurgeMinutes", DisasterRules.DEFAULT.afterSurgeMinutes(), 0.0, 100_000.0);

    static final ModConfigSpec.DoubleValue DISASTER_BEFORE_SURGE = BUILDER
            .comment("...and is over at least this many minutes before the next surge's warning.")
            .defineInRange("beforeSurgeMinutes", DisasterRules.DEFAULT.beforeSurgeMinutes(), 0.0, 100_000.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Difficulty. Each player has their own, D from 0 to 100: days played (vanilla's play time), extractions and the",
                "gear they took out (armor plus toughness, and the best weapon on the hotbar or in the off hand; a pack ranks guns and",
                "staves with #apoc_raid:loadout/tier_1 to tier_5). Death resets none of it. D decides how many come for each player",
                "(the director's budget, the cap per player, each wave and pursuit), summed over a cluster; a cluster's D, the strongest",
                "player's less half the gap to the average, holds back how strong (the elites' share, the miasma the pools are read at).",
                "Vanilla's difficulty counts too: the world's setting scales how many; the regional difficulty where they stand, how",
                "strong. /apoc_raid difficulty shows a player's.").push("difficulty");
    }

    static final ModConfigSpec.BooleanValue DIFFICULTY_ENABLED = BUILDER
            .comment("Count players' own difficulty. Off, everyone counts as a plain player and only the world's difficulty scales.")
            .define("enabled", DifficultyRules.DEFAULT.enabled());

    static final ModConfigSpec.DoubleValue DAYS_WEIGHT = BUILDER
            .comment("D's weights: days played...")
            .defineInRange("daysWeight", DifficultyRules.DEFAULT.daysWeight(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue EXTRACTIONS_WEIGHT = BUILDER
            .comment("...extractions (while the extraction layer is off, this goes to days)...")
            .defineInRange("extractionsWeight", DifficultyRules.DEFAULT.extractionsWeight(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue GEAR_WEIGHT = BUILDER
            .comment("...and gear (on a sortie, what was taken out; otherwise about the last ten minutes' average).")
            .defineInRange("gearWeight", DifficultyRules.DEFAULT.gearWeight(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue FULL_DAYS = BUILDER
            .comment("Days played (play time / 24000 ticks) at which that part is full.")
            .defineInRange("fullDays", DifficultyRules.DEFAULT.fullDays(), 0.1, 100_000.0);

    static final ModConfigSpec.IntValue FULL_EXTRACTIONS = BUILDER
            .comment("Extractions at which that part is full.")
            .defineInRange("fullExtractions", DifficultyRules.DEFAULT.fullExtractions(), 1, 100_000);

    static final ModConfigSpec.DoubleValue FULL_ARMOR = BUILDER
            .comment("Armor plus toughness at which the armor half of gear is full (full netherite: 32).")
            .defineInRange("fullArmor", DifficultyRules.DEFAULT.fullArmor(), 1.0, 1000.0);

    static final ModConfigSpec.DoubleValue FULL_WEAPON_DAMAGE = BUILDER
            .comment("A weapon's attack damage at which the weapon half is full (bare hands are 1, a netherite sword 8).")
            .defineInRange("fullWeaponDamage", DifficultyRules.DEFAULT.fullWeaponDamage(), 1.5, 1000.0);

    static final ModConfigSpec.DoubleValue COUNT_AT_ZERO = BUILDER
            .comment("How many come for a player of D 0, as a share of the director's own numbers...")
            .defineInRange("countAtZero", DifficultyRules.DEFAULT.countAtZero(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue COUNT_AT_FULL = BUILDER
            .comment("...and of D 100 (linearly between).")
            .defineInRange("countAtFull", DifficultyRules.DEFAULT.countAtFull(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue ELITE_FULL_AT = BUILDER
            .comment("A cluster's D from which elites come at their full share; below it proportionally fewer, none at 0.")
            .defineInRange("eliteFullAt", DifficultyRules.DEFAULT.eliteFullAt(), 0.0, 100.0);

    static final ModConfigSpec.DoubleValue MIASMA_CAP_BASE = BUILDER
            .comment("Spawn pool entries are chosen as if the region's miasma were at most this...")
            .defineInRange("miasmaCapBase", DifficultyRules.DEFAULT.miasmaCapBase(), 0.0, 100.0);

    static final ModConfigSpec.DoubleValue MIASMA_CAP_PER_POINT = BUILDER
            .comment("...plus this per point of the cluster's D (times the regional scale, below).")
            .defineInRange("miasmaCapPerPoint", DifficultyRules.DEFAULT.miasmaCapPerPoint(), 0.0, 10.0);

    static final ModConfigSpec.EnumValue<DifficultyRules.Regional> REGIONAL = BUILDER
            .comment("Vanilla's regional difficulty (the setting, the world's age, the moon, how long the chunk has been lived in) and",
                    "how long players stayed: miasma = the region's miasma stands in for the chunk's inhabited time (miasma 100 = vanilla's",
                    "50 hours), so staying counts once; world = the setting, the world's age and the moon only; off = not used (strength",
                    "follows D alone, monsters finalize as vanilla). Its special multiplier (0-1) where they stand scales the elites'",
                    "share and the pools' miasma cap; the director's monsters finalize with it (vanilla's equipment chances).")
            .defineEnum("regional", DifficultyRules.DEFAULT.regional());

    static final ModConfigSpec.DoubleValue EASY_FACTOR = BUILDER
            .comment("How many come on easy...")
            .defineInRange("easyFactor", DifficultyRules.DEFAULT.easyFactor(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue NORMAL_FACTOR = BUILDER
            .comment("...on normal...")
            .defineInRange("normalFactor", DifficultyRules.DEFAULT.normalFactor(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue HARD_FACTOR = BUILDER
            .comment("...and on hard (peaceful: nothing, as ever).")
            .defineInRange("hardFactor", DifficultyRules.DEFAULT.hardFactor(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue REGIONAL_ELITE_AT_ZERO = BUILDER
            .comment("The elites' share at regional difficulty 0...")
            .defineInRange("regionalEliteAtZero", DifficultyRules.DEFAULT.regionalEliteAtZero(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue REGIONAL_ELITE_AT_FULL = BUILDER
            .comment("...and at 1 (linearly between).")
            .defineInRange("regionalEliteAtFull", DifficultyRules.DEFAULT.regionalEliteAtFull(), 0.0, 10.0);

    static final ModConfigSpec.DoubleValue REGIONAL_CAP_AT_ZERO = BUILDER
            .comment("The share of miasmaCapPerPoint that counts at regional difficulty 0 (all of it at 1).")
            .defineInRange("regionalCapAtZero", DifficultyRules.DEFAULT.regionalCapAtZero(), 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Staying out: each player's time on their sortie while online raises what comes for them, and past a while",
                "pursuits follow them. Without the extraction layer there are no sorties, so none of this happens.").push("stay");
    }

    static final ModConfigSpec.BooleanValue STAY_ENABLED = BUILDER
            .comment("Count how long players stay out.")
            .define("enabled", StayRules.DEFAULT.enabled());

    static final ModConfigSpec.DoubleValue STAY_GRACE = BUILDER
            .comment("Minutes on a sortie before it counts (the player is told once as it starts)...")
            .defineInRange("graceMinutes", StayRules.DEFAULT.graceMinutes(), 0.0, 10_000.0);

    static final ModConfigSpec.DoubleValue STAY_RAMP = BUILDER
            .comment("...minutes from there to the most...")
            .defineInRange("rampMinutes", StayRules.DEFAULT.rampMinutes(), 0.0, 10_000.0);

    static final ModConfigSpec.DoubleValue STAY_MAX = BUILDER
            .comment("...which is this many times as many (on the player's budget, cap per player and wave size).")
            .defineInRange("maxFactor", StayRules.DEFAULT.maxFactor(), 1.0, 100.0);

    static final ModConfigSpec.DoubleValue PURSUIT_AFTER = BUILDER
            .comment("Minutes on a sortie before the first pursuit: a visit to the player's cluster of waveSpawnsPerPlayer (times their",
                    "factor), above the director's budget, or a horde with apoc-mobs. None during a surge's waves.")
            .defineInRange("pursuitAfterMinutes", StayRules.DEFAULT.pursuitAfterMinutes(), 0.0, 10_000.0);

    static final ModConfigSpec.DoubleValue PURSUIT_EVERY = BUILDER
            .comment("Minutes between pursuits after that.")
            .defineInRange("pursuitEveryMinutes", StayRules.DEFAULT.pursuitEveryMinutes(), 0.5, 10_000.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Loot containers: rolled when opened (and again once the region's epoch has changed), searched slot by slot",
                "while open, 0.5 to 5.5 seconds a slot by quality. Their kinds are data (apoc_raid/container_type).").push("loot");
    }

    static final ModConfigSpec.DoubleValue SEARCH_SPEED = BUILDER
            .comment("How fast searching goes: 2 halves every slot's time.")
            .defineInRange("searchSpeed", 1.0, 0.1, 10.0);

    static final ModConfigSpec.DoubleValue LOOT_BUDGET = BUILDER
            .comment("What a plain container holds is worth, in the merchants' money. By its place, its lock and its kind it is worth so many",
                    "times as much (apoc_raid/loot_value and apoc_raid/container_type data).")
            .defineInRange("lootBudget", 20.0, 0.0, 10_000.0);

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.DoubleValue DEPLETION_LOSS = BUILDER
            .comment("The share of a roll's items left out in a fully depleted region (depletion 100); less depleted regions lose",
                    "proportionally less. Loot tables gate rare entries on depletion themselves (apoc_raid:region max_depletion).")
            .defineInRange("depletionLoss", 0.5, 0.0, 1.0);

    static final ModConfigSpec.DoubleValue DEPLETION_PER_VALUE = BUILDER
            .comment("Depletion a roll adds to its region per point of value it gave (a common stack is worth 1, uncommon 2, rare 4,",
                    "epic 8, legendary 16, mythic 32).")
            .defineInRange("depletionPerValue", 0.05, 0.0, 10.0);

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.DoubleValue EXPLOSION_DROP_CHANCE = BUILDER
            .comment("A loot container cannot be mined in survival, but explosions break it: each stack inside, searched or not,",
                    "comes out with this chance; the rest is lost.")
            .defineInRange("explosionDropChance", 0.1, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The extraction layer: a sortie starts as a player enters a risk zone (or lands in one), intel picked up during it",
                "carries its id and becomes permanent unlocks only when the player extracts; dying, or leaving the zone any other way,",
                "ends the sortie without. Where the zone is a distance from spawn, walking out over its edge is extracting too.",
                "By default it is on with apoc-ark, off without (vanilla_plus); loot containers and corpses work either way.").push("sortie");
    }

    /** Whether the extraction layer runs ({@code layer}). */
    public enum SortieLayer { AUTO, ON, OFF }

    /** Public for the GameTests, which switch the layer on for their batch. */
    public static final ModConfigSpec.EnumValue<SortieLayer> SORTIE_LAYER = BUILDER
            .comment("Run the extraction layer: on, off, or auto, which is on when apoc-ark is installed.")
            .defineEnum("layer", SortieLayer.AUTO);

    /** apoc-instance's: a sortie goes on into them. Not up to the config: one from before the last of them was added does not know it, and there the sortie would end. */
    private static final List<ResourceLocation> INSTANCES = Stream.of("open_air", "indoors", "dream").map(name -> ResourceLocation.fromNamespaceAndPath("apoc_instance", name)).toList();

    /** Public for the GameTests. */
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RISK_DIMENSIONS = BUILDER
            .comment("The dimensions with risk zones: the world's surface. Those of apoc-instance always are, whether they are here or not.")
            .defineListAllowEmpty("riskDimensions", List.of("minecraft:overworld"), () -> "minecraft:overworld",
                    o -> o instanceof String s && ResourceLocation.tryParse(s) != null);

    /** Public for the GameTests. */
    public static final ModConfigSpec.DoubleValue RISK_MIN_DISTANCE = BUILDER
            .comment("In those dimensions, the risk zone starts this many blocks (horizontally) from the world spawn; 0 for the whole",
                    "dimension; -1 for 0 with apoc-ark, whose ark nothing on the ground is too near, and 1500 without.")
            .defineInRange("riskDistance", -1.0, -1.0, 30_000_000.0);

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.EnumValue<SortieStart> SORTIE_START = BUILDER
            .comment("What starts a sortie: landing = a landing pod coming down (the ark's LandingEvent); zone = being found in a risk",
                    "zone; auto = landing when apoc-ark is installed, zone without it.")
            .defineEnum("startOn", SortieStart.AUTO);

    /** What starts a sortie ({@code startOn}). */
    public enum SortieStart { AUTO, LANDING, ZONE }

    static final ModConfigSpec.IntValue CHECK_INTERVAL = BUILDER
            .comment("Ticks between two looks at whether a player is in a risk zone (a dimension change is looked at at once).")
            .defineInRange("checkIntervalTicks", 20, 1, 1200);

    static final ModConfigSpec.IntValue MAX_SQUAD_SIZE = BUILDER
            .comment("Total squad places, including all players and on-duty companions (/apoc_raid squad).")
            .defineInRange("maxSquadSize", 6, 2, 64);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The ways out of a sortie. Fixed points: marker blocks the pack or an admin placed. They are open unless told to",
                "want a key (#apoc_raid:extraction_keys, one used up) or intel from the sortie (carried, kept). Stand in the circle",
                "to extract; any point can be used any time, never used up. Signal:",
                "a flare fired under open sky makes a great noise, calls a wave, and extracts the firer after a while if they stayed",
                "near it. Either way the squadmates in the circle, or near the flare, go along, downed or not. Pickup: at the camp under",
                "the ark, and in safehouses (apoc-facility's), someone on a sortie uses the pickup beacon, and everyone on a sortie who is",
                "in the craft that comes (apoc-ark's; with none, on the pad round the beacon) as the pickup leaves goes along.").push("extraction");
    }

    static final ModConfigSpec.IntValue PAD_RADIUS = BUILDER
            .comment("How far the landing pad reaches to each side of its pickup beacon, in blocks: 3 is 7 by 7.")
            .defineInRange("padRadius", 3, 1, 16);

    static final ModConfigSpec.IntValue CALL_SECONDS = BUILDER
            .comment("Seconds from calling a pickup to its coming down on the pad...")
            .defineInRange("callSeconds", 15, 0, 1200);

    static final ModConfigSpec.IntValue STAY_SECONDS = BUILDER
            .comment("...and seconds it stays there before it leaves, whether or not anyone is aboard.")
            .defineInRange("staySeconds", 15, 1, 600);

    static final ModConfigSpec.DoubleValue CALL_LOUDNESS = BUILDER
            .comment("How loud calling a pickup is (a noise event, in blocks).")
            .defineInRange("callLoudness", 48.0, 0.0, 512.0);

    /** Public for the GameTests. */
    public static final ModConfigSpec.BooleanValue CAMP_NO_SPAWN = BUILDER
            .comment("The camp is a no-spawn zone: the director spawns nothing there, as in noSpawnZones. It is not a safe zone:",
                    "fights, casting and mobs breaking in go on as anywhere, and what comes in from outside can overrun it.")
            .define("campNoSpawn", true);

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.IntValue CAMP_NO_SPAWN_RADIUS = BUILDER
            .comment("How far around the camp (in blocks, level distance, all heights) the no-spawn zone reaches.")
            .defineInRange("campNoSpawnRadius", 48, 1, 512);

    static final ModConfigSpec.IntValue FIXED_SECONDS = BUILDER
            .comment("Seconds to stand in a fixed point's circle.")
            .defineInRange("fixedSeconds", 10, 1, 600);

    static final ModConfigSpec.IntValue POINT_RADIUS = BUILDER
            .comment("The circle's radius in blocks, for markers that do not set their own (block entity data \"radius\").")
            .defineInRange("pointRadius", 3, 1, 32);

    static final ModConfigSpec.IntValue SIGNAL_SECONDS = BUILDER
            .comment("Seconds from firing a signal flare to the pickup.")
            .defineInRange("signalSeconds", 75, 1, 1200);

    static final ModConfigSpec.IntValue SIGNAL_RADIUS = BUILDER
            .comment("At the pickup, the firer and the squadmates who go along must be within this many blocks of where it was fired.")
            .defineInRange("signalRadius", 16, 1, 256);

    static final ModConfigSpec.DoubleValue SIGNAL_LOUDNESS = BUILDER
            .comment("How loud the flare is (a noise event, in blocks): it draws the director's spawns.")
            .defineInRange("signalLoudness", 96.0, 0.0, 512.0);

    static final ModConfigSpec.IntValue SIGNAL_WAVE_SIZE = BUILDER
            .comment("The horde a flare asks apoc-mobs for. Without apoc-mobs the director takes three looks around the firer instead.")
            .defineInRange("signalWaveSize", 12, 0, 300);

    static final ModConfigSpec.IntValue BEACON_SECONDS = BUILDER
            .comment("Seconds an extraction beacon takes, its owner standing by it.")
            .defineInRange("beaconSeconds", 30, 1, 600);

    static final ModConfigSpec.DoubleValue BEACON_RADIUS = BUILDER
            .comment("The squadmates within this many blocks of an extraction beacon go along with its owner.")
            .defineInRange("beaconRadius", 3.0, 1.0, 32.0);

    static final ModConfigSpec.DoubleValue BEACON_LOUDNESS = BUILDER
            .comment("How loud a burning extraction beacon is, every three seconds (a noise event, in blocks).")
            .defineInRange("beaconLoudness", 32.0, 0.0, 512.0);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Corpses: a player's final death leaves one holding everything they carried, slot by slot. At first only they and",
                "their squad may open it; then anyone. The owner and their squad see its contents at once, anyone else searches them.",
                "The owner, sneaking, puts it all back on. With keepInventory on there are none. Elites and bosses (#apoc:leaves_corpse)",
                "leave one with all they dropped in it, for anyone to search.").push("corpse");
    }

    static final ModConfigSpec.BooleanValue CORPSES_ENABLED = BUILDER
            .comment("Leave corpses.")
            .define("enabled", true);

    static final ModConfigSpec.IntValue CORPSE_PRIVATE_MINUTES = BUILDER
            .comment("Active minutes (time with someone online) in which only the owner and their squad may open a corpse.")
            .defineInRange("privateMinutes", 60, 0, 100_000);

    static final ModConfigSpec.IntValue CORPSE_LIFETIME_MINUTES = BUILDER
            .comment("Active minutes after which a corpse is gone, with whatever is left on it.")
            .defineInRange("lifetimeMinutes", 120, 1, 100_000);

    static final ModConfigSpec.IntValue MOB_CORPSE_LIFETIME_MINUTES = BUILDER
            .comment("The same for a monster's corpse; the end of a surge clears those away too.")
            .defineInRange("mobLifetimeMinutes", 10, 1, 100_000);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("The secure box: slots every player carries whose contents stay with them through death.").push("secureBox");
    }

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.IntValue SECURE_SLOTS = BUILDER
            .comment("How many slots it has; 0 for no secure box. What lies in slots taken away stays there until they are given back.")
            .defineInRange("secureSlots", 4, 0, SecureBox.MAX_SLOTS);

    static {
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Supply drops. Survivors' supplies come by themselves, up to twice between one refresh of the map and the next, or to a",
                "survivors' flare: a plane flies over, a crate comes down under a parachute, and red smoke stands over it until it is",
                "opened. Minutes are of active time (time with someone online).").push("supply");
    }

    static final ModConfigSpec.BooleanValue SUPPLY_SCHEDULED = BUILDER
            .comment("Survivors' supplies come by themselves. Off, only flares and commands bring them.")
            .define("scheduled", true);

    static final ModConfigSpec.DoubleValue SUPPLY_ROUND_MINUTES = BUILDER
            .comment("With the surge off (surge.enabled), nothing refreshes the map: then a new round of drops begins this often, and",
                    "what the last one left is gone.")
            .defineInRange("roundMinutes", SupplyRules.DEFAULT.roundMinutes(), 1, 100_000);

    static final ModConfigSpec.DoubleValue SUPPLY_FIRST_FROM = BUILDER
            .comment("The first roll of a round comes between firstFrom and firstTo minutes after the refresh, the second between secondFrom",
                    "and secondTo. One that comes due while nobody is outside waits until somebody is.")
            .defineInRange("firstFrom", SupplyRules.DEFAULT.firstFrom(), 0, 100_000);
    static final ModConfigSpec.DoubleValue SUPPLY_FIRST_TO = BUILDER.defineInRange("firstTo", SupplyRules.DEFAULT.firstTo(), 0, 100_000);
    static final ModConfigSpec.DoubleValue SUPPLY_SECOND_FROM = BUILDER.defineInRange("secondFrom", SupplyRules.DEFAULT.secondFrom(), 0, 100_000);
    static final ModConfigSpec.DoubleValue SUPPLY_SECOND_TO = BUILDER.defineInRange("secondTo", SupplyRules.DEFAULT.secondTo(), 0, 100_000);

    static final ModConfigSpec.DoubleValue SUPPLY_CHANCE = BUILDER
            .comment("The chance that a roll brings a crate, give or take up to chanceSpread, drawn anew for each roll.")
            .defineInRange("chance", SupplyRules.DEFAULT.chance(), 0, 1);
    static final ModConfigSpec.DoubleValue SUPPLY_CHANCE_SPREAD = BUILDER.defineInRange("chanceSpread", SupplyRules.DEFAULT.chanceSpread(), 0, 1);

    static final ModConfigSpec.IntValue SUPPLY_SITE_RADIUS = BUILDER
            .comment("How far from the ark's anchorage they come down, in blocks along x and along z: as far as its pods land, by default.",
                    "Without an ark, from someone who is outside.")
            .defineInRange("siteRadius", SupplyRules.DEFAULT.siteRadius(), 16, 4096);

    static final ModConfigSpec.IntValue SUPPLY_FLARE_RADIUS = BUILDER
            .comment("How far from where a survivors' flare was fired its crate comes down.")
            .defineInRange("flareRadius", SupplyRules.DEFAULT.flareRadius(), 8, 1024);

    static final ModConfigSpec.DoubleValue SUPPLY_FLARE_LOUDNESS = BUILDER
            .comment("How loud a survivors' flare is as it is fired (a noise event, in blocks).")
            .defineInRange("flareLoudness", SupplyRules.DEFAULT.flareLoudness(), 0, 512);

    static final ModConfigSpec.DoubleValue SUPPLY_LOUDNESS = BUILDER
            .comment("How loud a crate is as it lands: it draws the director's spawns, and calls a wave to whoever is there first.")
            .defineInRange("loudness", SupplyRules.DEFAULT.loudness(), 0, 512);

    static final ModConfigSpec.IntValue SUPPLY_WAVE_SIZE = BUILDER
            .comment("The horde it asks apoc-mobs for. Without one, the director takes three looks around those there instead.")
            .defineInRange("waveSize", SupplyRules.DEFAULT.waveSize(), 0, 300);

    static final ModConfigSpec.DoubleValue SUPPLY_PLANE_SPEED = BUILDER
            .comment("How fast the plane flies, in blocks a second. It is heard for about ten seconds before it is overhead.")
            .defineInRange("planeSpeed", SupplyRules.DEFAULT.planeSpeed(), 5, 400);

    static final ModConfigSpec.IntValue SUPPLY_FALL_HEIGHT = BUILDER
            .comment("How high over the ground a crate's parachute opens, and how fast it comes down, in blocks a second.")
            .defineInRange("fallHeight", SupplyRules.DEFAULT.fallHeight(), 8, 512);
    static final ModConfigSpec.DoubleValue SUPPLY_FALL_SPEED = BUILDER.defineInRange("fallSpeed", SupplyRules.DEFAULT.fallSpeed(), 0.5, 60);

    static final ModConfigSpec.IntValue SUPPLY_ALONE_RANGE = BUILDER
            .comment("A crate nobody has opened, with no player within aloneRange blocks for guardMinutes, has a squad of bandits by it",
                    "(apoc-mobs); after emptyMinutes they have emptied it, and their leader has the few (taken) dearest things in it.",
                    "Somebody coming near starts the time over.")
            .defineInRange("aloneRange", SupplyRules.DEFAULT.aloneRange(), 8, 512);
    static final ModConfigSpec.DoubleValue SUPPLY_GUARD_MINUTES = BUILDER.defineInRange("guardMinutes", SupplyRules.DEFAULT.guardMinutes(), 0, 100_000);
    static final ModConfigSpec.DoubleValue SUPPLY_EMPTY_MINUTES = BUILDER.defineInRange("emptyMinutes", SupplyRules.DEFAULT.emptyMinutes(), 0, 100_000);
    static final ModConfigSpec.IntValue SUPPLY_TAKEN = BUILDER.defineInRange("taken", SupplyRules.DEFAULT.taken(), 0, 54);

    static final ModConfigSpec.DoubleValue SUPPLY_JACKPOT = BUILDER
            .comment("The chance that there is a mythic item in a survivors' crate.")
            .defineInRange("jackpot", SupplyRules.DEFAULT.jackpot(), 0, 1);

    static final ModConfigSpec.IntValue SUPPLY_SMOKE_HEIGHT = BUILDER
            .comment("How high the red smoke over a crate stands, in blocks.")
            .defineInRange("smokeHeight", SupplyRules.DEFAULT.smokeHeight(), 4, 160);

    static {
        BUILDER.comment("The ark's supply pods, which its flares call for. What is in them is data (supply_kit).").push("ark");
    }

    static final ModConfigSpec.DoubleValue POD_DELAY = BUILDER
            .comment("How many seconds after its flare was fired a pod is down, and how far from there at most, in blocks along x and along z.")
            .defineInRange("delaySeconds", PodRules.DEFAULT.delaySeconds(), 0, 3600);
    static final ModConfigSpec.IntValue POD_RADIUS = BUILDER.defineInRange("radius", PodRules.DEFAULT.radius(), 0, 256);

    static final ModConfigSpec.DoubleValue POD_FLARE_LOUDNESS = BUILDER
            .comment("How loud the flare is as it is fired, and a pod as it lands (noise events, in blocks). A pod calls no wave.")
            .defineInRange("flareLoudness", PodRules.DEFAULT.flareLoudness(), 0, 512);
    static final ModConfigSpec.DoubleValue POD_LOUDNESS = BUILDER.defineInRange("loudness", PodRules.DEFAULT.loudness(), 0, 512);

    static final ModConfigSpec.IntValue POD_FALL_HEIGHT = BUILDER
            .comment("How high over the ground a pod is first seen, and how fast it comes down, in blocks a second; it brakes to a third of that",
                    "near the ground.")
            .defineInRange("fallHeight", PodRules.DEFAULT.fallHeight(), 8, 512);
    static final ModConfigSpec.DoubleValue POD_FALL_SPEED = BUILDER.defineInRange("fallSpeed", PodRules.DEFAULT.fallSpeed(), 1, 60);

    static final ModConfigSpec.IntValue POD_SMOKE_HEIGHT = BUILDER
            .comment("How high the white smoke over a pod stands, in blocks, and for how many minutes if nobody opens it.")
            .defineInRange("smokeHeight", PodRules.DEFAULT.smokeHeight(), 4, 160);
    static final ModConfigSpec.DoubleValue POD_SMOKE_MINUTES = BUILDER.defineInRange("smokeMinutes", PodRules.DEFAULT.smokeMinutes(), 0, 1000);

    static final ModConfigSpec.DoubleValue POD_SPREAD = BUILDER
            .comment("How much more or less of each thing there may be in one, as a share of it. What is for each of the squad is exact.")
            .defineInRange("spread", PodRules.DEFAULT.spread(), 0, 1);

    static {
        BUILDER.pop();
        BUILDER.pop();
    }

    static {
        BUILDER.comment("Nests: a core with its veins over the walls of an infected building, brought by the nest markers in it.",
                "What a nest calls is the director's monsters, within its budget and caps.").push("nests");
    }

    static final ModConfigSpec.BooleanValue NESTS_ENABLED = BUILDER
            .comment("Whether nest markers bring any. Those there already stay.")
            .define("enabled", NestSettings.DEFAULT.enabled());

    static final ModConfigSpec.DoubleValue NESTS_STEP = BUILDER
            .comment("How loud standing on veins is, heard once a second (a noise event, in blocks); 0 is not heard.")
            .defineInRange("step", NestSettings.DEFAULT.step(), 0.0, 1024.0);

    static final ModConfigSpec.DoubleValue NESTS_AMPLIFY = BUILDER
            .comment("How many times as loud whatever else someone standing on veins does is.")
            .defineInRange("amplify", NestSettings.DEFAULT.amplify(), 0.0, 16.0);

    static final ModConfigSpec.DoubleValue NESTS_TEAR = BUILDER
            .comment("How loud tearing veins is, by breaking them or pulling a door free (a noise event, in blocks); 0 is not heard.")
            .defineInRange("tear", NestSettings.DEFAULT.tear(), 0.0, 1024.0);

    /** Public for the GameTests, which set it for a moment. */
    public static final ModConfigSpec.IntValue NESTS_WAVE_COOLDOWN = BUILDER
            .comment("The least time between a nest's waves, in seconds. Its core calls whatever the time when it is down to two thirds and",
                    "a third of its health, and when a living sample is drawn from it.")
            .defineInRange("waveCooldown", NestSettings.DEFAULT.waveCooldown(), 1, 3600);

    static {
        BUILDER.pop();
        BUILDER.comment("The far end: what the director does in regions of tier 5 (regions.tierDistances), times what it does in those of tier 1.",
                "In between it is on a straight line from the one to the other. How strong each monster is there is apoc-mobs' config.").push("farEnd");
    }

    static final ModConfigSpec.BooleanValue FAR_ENABLED = BUILDER
            .comment("Off, the director does everywhere as it does in regions of tier 1.")
            .define("enabled", FarOut.DEFAULT.enabled());
    static final ModConfigSpec.DoubleValue FAR_COUNT = BUILDER
            .comment("Times as many monsters wanted around each player (perPlayerDay, perPlayerNight).")
            .defineInRange("count", FarOut.DEFAULT.count(), 0.0, 100.0);
    static final ModConfigSpec.DoubleValue FAR_CAPS = BUILDER
            .comment("Times capPerPlayer, capPerRegion and maxSpawnsPerEvaluation.")
            .defineInRange("caps", FarOut.DEFAULT.caps(), 0.0, 100.0);
    static final ModConfigSpec.DoubleValue FAR_ELITES = BUILDER
            .comment("Times the elites' share and how many of them a region holds. There they come whoever the players are.")
            .defineInRange("elites", FarOut.DEFAULT.elites(), 0.0, 100.0);
    static final ModConfigSpec.DoubleValue FAR_MIASMA = BUILDER
            .comment("The spawn pools are read as if the miasma were at least this, whoever the players are (0 to 100).")
            .defineInRange("miasma", FarOut.DEFAULT.miasma(), 0.0, 100.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private RaidConfig() {}

    /** What nests do; the defaults until the config has loaded. */
    public static NestSettings nests() {
        if (!SPEC.isLoaded()) return NestSettings.DEFAULT;
        return new NestSettings(NESTS_ENABLED.getAsBoolean(), NESTS_STEP.getAsDouble(), NESTS_AMPLIFY.getAsDouble(), NESTS_TEAR.getAsDouble(),
                NESTS_WAVE_COOLDOWN.getAsInt());
    }

    /** How loud raid's own noises are; the defaults until the config has loaded. */
    public static NoiseRules noise() {
        if (!SPEC.isLoaded()) return NoiseRules.DEFAULT;
        return new NoiseRules(NOISE_SPRINT.getAsDouble(), NOISE_SPRINT_INTERVAL.getAsInt(), NOISE_BLOCK_BREAK.getAsDouble(),
                NOISE_EXPLOSION.getAsDouble(), NOISE_FLARE.getAsDouble(), NOISE_GUNSHOT.getAsDouble(), NOISE_SILENCED_GUNSHOT.getAsDouble(),
                NOISE_MUSIC.getAsDouble());
    }

    /** The dimensions the pack rule names; empty until the config has loaded. */
    public static List<? extends String> exclusiveDimensions() {
        return SPEC.isLoaded() ? EXCLUSIVE_DIMENSIONS.get() : List.of();
    }

    public static boolean directorEnabled() {
        return SPEC.isLoaded() && DIRECTOR_ENABLED.getAsBoolean();
    }

    /** The dimensions the director spawns in; none until the config has loaded. */
    public static List<? extends String> directorDimensions() {
        return SPEC.isLoaded() ? DIRECTOR_DIMENSIONS.get() : List.of();
    }

    public static double searchSpeed() {
        return SPEC.isLoaded() ? SEARCH_SPEED.getAsDouble() : SEARCH_SPEED.getDefault();
    }

    public static double lootBudget() {
        return SPEC.isLoaded() ? LOOT_BUDGET.getAsDouble() : LOOT_BUDGET.getDefault();
    }

    public static double depletionLoss() {
        return SPEC.isLoaded() ? DEPLETION_LOSS.getAsDouble() : DEPLETION_LOSS.getDefault();
    }

    public static double explosionDropChance() {
        return SPEC.isLoaded() ? EXPLOSION_DROP_CHANCE.getAsDouble() : EXPLOSION_DROP_CHANCE.getDefault();
    }

    public static double depletionPerValue() {
        return SPEC.isLoaded() ? DEPLETION_PER_VALUE.getAsDouble() : DEPLETION_PER_VALUE.getDefault();
    }

    public static boolean sortieEnabled() {
        return SPEC.isLoaded() && switch (SORTIE_LAYER.get()) {
            case ON -> true;
            case OFF -> false;
            case AUTO -> ApocServices.present(ArkQuery.KEY);
        };
    }

    /** The dimensions with risk zones; none until the config has loaded. */
    public static List<ResourceLocation> riskDimensions() {
        return SPEC.isLoaded() ? Stream.concat(RISK_DIMENSIONS.get().stream().map(ResourceLocation::tryParse).filter(Objects::nonNull), INSTANCES.stream()).distinct().toList() : List.of();
    }

    public static double riskMinDistance() {
        double distance = SPEC.isLoaded() ? RISK_MIN_DISTANCE.getAsDouble() : RISK_MIN_DISTANCE.getDefault();
        return distance >= 0 ? distance : ApocServices.present(ArkQuery.KEY) ? 0 : 1500;
    }

    public static SortieStart sortieStart() {
        return SPEC.isLoaded() ? SORTIE_START.get() : SORTIE_START.getDefault();
    }

    public static int checkIntervalTicks() {
        return SPEC.isLoaded() ? CHECK_INTERVAL.getAsInt() : CHECK_INTERVAL.getDefault();
    }

    public static int maxSquadSize() {
        return SPEC.isLoaded() ? MAX_SQUAD_SIZE.getAsInt() : MAX_SQUAD_SIZE.getDefault();
    }

    public static int padRadius() {
        return SPEC.isLoaded() ? PAD_RADIUS.getAsInt() : PAD_RADIUS.getDefault();
    }

    public static int callSeconds() {
        return SPEC.isLoaded() ? CALL_SECONDS.getAsInt() : CALL_SECONDS.getDefault();
    }

    public static int staySeconds() {
        return SPEC.isLoaded() ? STAY_SECONDS.getAsInt() : STAY_SECONDS.getDefault();
    }

    public static double callLoudness() {
        return SPEC.isLoaded() ? CALL_LOUDNESS.getAsDouble() : CALL_LOUDNESS.getDefault();
    }

    public static boolean campNoSpawn() {
        return SPEC.isLoaded() ? CAMP_NO_SPAWN.getAsBoolean() : CAMP_NO_SPAWN.getDefault();
    }

    public static int campNoSpawnRadius() {
        return SPEC.isLoaded() ? CAMP_NO_SPAWN_RADIUS.getAsInt() : CAMP_NO_SPAWN_RADIUS.getDefault();
    }

    public static int fixedSeconds() {
        return SPEC.isLoaded() ? FIXED_SECONDS.getAsInt() : FIXED_SECONDS.getDefault();
    }

    public static int pointRadius() {
        return SPEC.isLoaded() ? POINT_RADIUS.getAsInt() : POINT_RADIUS.getDefault();
    }

    public static int signalSeconds() {
        return SPEC.isLoaded() ? SIGNAL_SECONDS.getAsInt() : SIGNAL_SECONDS.getDefault();
    }

    public static int signalRadius() {
        return SPEC.isLoaded() ? SIGNAL_RADIUS.getAsInt() : SIGNAL_RADIUS.getDefault();
    }

    public static double signalLoudness() {
        return SPEC.isLoaded() ? SIGNAL_LOUDNESS.getAsDouble() : SIGNAL_LOUDNESS.getDefault();
    }

    public static int signalWaveSize() {
        return SPEC.isLoaded() ? SIGNAL_WAVE_SIZE.getAsInt() : SIGNAL_WAVE_SIZE.getDefault();
    }

    public static int beaconSeconds() {
        return SPEC.isLoaded() ? BEACON_SECONDS.getAsInt() : BEACON_SECONDS.getDefault();
    }

    public static double beaconRadius() {
        return SPEC.isLoaded() ? BEACON_RADIUS.getAsDouble() : BEACON_RADIUS.getDefault();
    }

    public static double beaconLoudness() {
        return SPEC.isLoaded() ? BEACON_LOUDNESS.getAsDouble() : BEACON_LOUDNESS.getDefault();
    }

    public static boolean corpsesEnabled() {
        return SPEC.isLoaded() ? CORPSES_ENABLED.getAsBoolean() : CORPSES_ENABLED.getDefault();
    }

    public static int corpsePrivateMinutes() {
        return SPEC.isLoaded() ? CORPSE_PRIVATE_MINUTES.getAsInt() : CORPSE_PRIVATE_MINUTES.getDefault();
    }

    public static int mobCorpseLifetimeMinutes() {
        return SPEC.isLoaded() ? MOB_CORPSE_LIFETIME_MINUTES.getAsInt() : MOB_CORPSE_LIFETIME_MINUTES.getDefault();
    }

    public static int corpseLifetimeMinutes() {
        return SPEC.isLoaded() ? CORPSE_LIFETIME_MINUTES.getAsInt() : CORPSE_LIFETIME_MINUTES.getDefault();
    }

    public static int secureSlots() {
        return SPEC.isLoaded() ? SECURE_SLOTS.getAsInt() : SECURE_SLOTS.getDefault();
    }

    /** The config's no-spawn zones and spawn zones, each parsed once per change. */
    private static final Zones NO_SPAWN = new Zones(NO_SPAWN_ZONES), SPAWN = new Zones(SPAWN_ZONES);

    private static final class Zones {
        private final ModConfigSpec.ConfigValue<List<? extends String>> lines;
        private List<? extends String> read = List.of();
        private List<SpawnZone> parsed = List.of();

        Zones(ModConfigSpec.ConfigValue<List<? extends String>> lines) {
            this.lines = lines;
        }

        synchronized List<SpawnZone> get() {
            List<? extends String> raw = lines.get();
            if (!raw.equals(read)) {
                parsed = raw.stream().map(SpawnZone::parse).flatMap(Optional::stream).toList();
                read = List.copyOf(raw);
            }
            return parsed;
        }
    }

    /** The surge clock's numbers from the config, made consistent; the defaults until it has loaded. */
    public static SurgeRules surge() {
        if (!SPEC.isLoaded()) return SurgeRules.DEFAULT;
        double aftermathMin = SURGE_AFTERMATH_MIN.getAsDouble();
        return new SurgeRules(SURGE_ENABLED.getAsBoolean(), SURGE_CALM.getAsDouble(), SURGE_CALM_JITTER.getAsDouble(),
                SURGE_WARNING.getAsDouble(), SURGE_WAVES.getAsDouble(), SURGE_WAVE_INTERVAL.getAsDouble(), SURGE_EBB.getAsDouble(),
                aftermathMin, Math.max(aftermathMin, SURGE_AFTERMATH_MAX.getAsDouble()), SURGE_CARRY_OVER.getAsDouble(),
                SURGE_DEBT_MIASMA.getAsDouble(), SURGE_WAVE_SPAWNS.getAsInt(),
                new SurgeRules.Season(SURGE_SEASON.getAsInt(), SURGE_GROWTH.getAsDouble(), SURGE_CALM_FACTOR.getAsDouble(), SURGE_PEACE.getAsDouble()));
    }

    /** The supply drops' numbers from the config; the defaults until it has loaded. */
    public static SupplyRules supplies() {
        if (!SPEC.isLoaded()) return SupplyRules.DEFAULT;
        return new SupplyRules(SUPPLY_SCHEDULED.getAsBoolean(), SUPPLY_ROUND_MINUTES.getAsDouble(), SUPPLY_FIRST_FROM.getAsDouble(),
                SUPPLY_FIRST_TO.getAsDouble(), SUPPLY_SECOND_FROM.getAsDouble(), SUPPLY_SECOND_TO.getAsDouble(), SUPPLY_CHANCE.getAsDouble(),
                SUPPLY_CHANCE_SPREAD.getAsDouble(), SUPPLY_SITE_RADIUS.getAsInt(), SUPPLY_FLARE_RADIUS.getAsInt(), SUPPLY_FLARE_LOUDNESS.getAsDouble(),
                SUPPLY_LOUDNESS.getAsDouble(), SUPPLY_WAVE_SIZE.getAsInt(), SUPPLY_PLANE_SPEED.getAsDouble(), SUPPLY_FALL_HEIGHT.getAsInt(),
                SUPPLY_FALL_SPEED.getAsDouble(), SUPPLY_ALONE_RANGE.getAsInt(), SUPPLY_GUARD_MINUTES.getAsDouble(), SUPPLY_EMPTY_MINUTES.getAsDouble(),
                SUPPLY_TAKEN.getAsInt(), SUPPLY_JACKPOT.getAsDouble(), SUPPLY_SMOKE_HEIGHT.getAsInt());
    }

    /** The ark's supply pods' numbers from the config; the defaults until it has loaded. */
    public static PodRules pods() {
        if (!SPEC.isLoaded()) return PodRules.DEFAULT;
        return new PodRules(POD_DELAY.getAsDouble(), POD_RADIUS.getAsInt(), POD_FLARE_LOUDNESS.getAsDouble(), POD_LOUDNESS.getAsDouble(),
                POD_FALL_HEIGHT.getAsInt(), POD_FALL_SPEED.getAsDouble(), POD_SMOKE_HEIGHT.getAsInt(), POD_SMOKE_MINUTES.getAsDouble(),
                POD_SPREAD.getAsDouble());
    }

    /** The disaster schedule's numbers from the config; the defaults until it has loaded. */
    public static DisasterRules disasters() {
        if (!SPEC.isLoaded()) return DisasterRules.DEFAULT;
        return new DisasterRules(DISASTERS_ENABLED.getAsBoolean(), DISASTER_CHANCE.getAsDouble(), DISASTER_AFTER_SURGE.getAsDouble(),
                DISASTER_BEFORE_SURGE.getAsDouble());
    }

    /** How difficulty scales the director and the surge; the defaults until the config has loaded. */
    public static DifficultyRules difficulty() {
        if (!SPEC.isLoaded()) return DifficultyRules.DEFAULT;
        return new DifficultyRules(DIFFICULTY_ENABLED.getAsBoolean(), DAYS_WEIGHT.getAsDouble(), EXTRACTIONS_WEIGHT.getAsDouble(),
                GEAR_WEIGHT.getAsDouble(), FULL_DAYS.getAsDouble(), FULL_EXTRACTIONS.getAsInt(), FULL_ARMOR.getAsDouble(),
                FULL_WEAPON_DAMAGE.getAsDouble(), COUNT_AT_ZERO.getAsDouble(), COUNT_AT_FULL.getAsDouble(), ELITE_FULL_AT.getAsDouble(),
                MIASMA_CAP_BASE.getAsDouble(), MIASMA_CAP_PER_POINT.getAsDouble(), REGIONAL.get(), EASY_FACTOR.getAsDouble(),
                NORMAL_FACTOR.getAsDouble(), HARD_FACTOR.getAsDouble(), REGIONAL_ELITE_AT_ZERO.getAsDouble(),
                REGIONAL_ELITE_AT_FULL.getAsDouble(), REGIONAL_CAP_AT_ZERO.getAsDouble());
    }

    /** How staying out raises the pressure; the defaults until the config has loaded. */
    public static StayRules stay() {
        if (!SPEC.isLoaded()) return StayRules.DEFAULT;
        return new StayRules(STAY_ENABLED.getAsBoolean(), STAY_GRACE.getAsDouble(), STAY_RAMP.getAsDouble(), STAY_MAX.getAsDouble(),
                PURSUIT_AFTER.getAsDouble(), PURSUIT_EVERY.getAsDouble());
    }

    /** Region state's numbers from the config; the defaults until it has loaded. */
    public static RegionRules regions() {
        if (!SPEC.isLoaded()) return RegionRules.DEFAULT;
        return new RegionRules(REGION_DIMENSIONS.get().stream().map(ResourceLocation::tryParse).filter(Objects::nonNull).toList(),
                PRESENCE_PER_HOUR.getAsDouble(), MIASMA_RECOVERY_PER_HOUR.getAsDouble(), DEPLETION_RECOVERY_PER_HOUR.getAsDouble(),
                MIASMA_PER_NOISE.getAsDouble(), MIASMA_PER_DEPLETION.getAsDouble(), EMPTY_EPOCH_HOURS.getAsDouble(),
                TIER_DISTANCES.get().stream().map(Number::intValue).toList());
    }

    /** "role=share", read. */
    static Optional<Map.Entry<SpawnPool.Role, Double>> parseShare(String line) {
        String[] parts = line.split("=", 2);
        if (parts.length != 2) return Optional.empty();
        for (SpawnPool.Role role : SpawnPool.Role.values()) {
            if (!role.getSerializedName().equals(parts[0].trim())) continue;
            try {
                double share = Double.parseDouble(parts[1].trim());
                return share >= 0 && Double.isFinite(share) ? Optional.of(Map.entry(role, share)) : Optional.empty();
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** How the director shares its spawns among roles, and the caps on elites and bosses; the defaults until loaded. */
    public static DirectorRoles roles() {
        if (!SPEC.isLoaded()) return DirectorRoles.DEFAULT;
        Map<SpawnPool.Role, Double> shares = new EnumMap<>(SpawnPool.Role.class);
        for (String line : ROLE_SHARES.get()) parseShare(line).ifPresent(e -> shares.put(e.getKey(), e.getValue()));
        return new DirectorRoles(shares, SURGE_ELITE_FACTOR.getAsDouble(), CAP_ELITES_PER_REGION.getAsInt(), CAP_BOSSES_PER_REGION.getAsInt());
    }

    /** The director's numbers from the config, made consistent; the defaults until it has loaded. */
    private static @Nullable FarOut farForTests;

    /** For tests: what {@link #farOut} is instead; null for the config's again. Returns what it was. */
    public static @Nullable FarOut setFarOutForTests(@Nullable FarOut far) {
        FarOut was = farForTests;
        farForTests = far;
        return was;
    }

    /** What changes with the distance from 0,0. */
    public static FarOut farOut() {
        if (farForTests != null) return farForTests;
        return SPEC.isLoaded() ? new FarOut(FAR_ENABLED.getAsBoolean(), FAR_COUNT.getAsDouble(), FAR_CAPS.getAsDouble(), FAR_ELITES.getAsDouble(), FAR_MIASMA.getAsDouble()) : FarOut.DEFAULT;
    }

    public static DirectorSettings director() {
        if (!SPEC.isLoaded()) return DirectorSettings.DEFAULT;
        int minInterval = MIN_INTERVAL.getAsInt();
        double minDistance = MIN_DISTANCE.getAsDouble();
        double maxDistance = Math.max(MAX_DISTANCE.getAsDouble(), minDistance + 4);
        return new DirectorSettings(minInterval, Math.max(MAX_INTERVAL.getAsInt(), minInterval), CLUSTER_RADIUS.getAsDouble(),
                minDistance, maxDistance, PER_PLAYER_DAY.getAsDouble(), PER_PLAYER_NIGHT.getAsDouble(), MAX_SPAWNS.getAsInt(),
                CAP_PER_PLAYER.getAsInt(), CAP_PER_REGION.getAsInt(), CAP_SERVER.getAsInt(),
                Math.max(RECLAIM_DISTANCE.getAsDouble(), maxDistance + 16), IDLE_MINUTES.getAsInt() * 60_000L,
                DirectorSettings.DEFAULT.spawnAttempts(), LIGHT_RULES.getAsBoolean(), DIRECTOR_ENABLED.getAsBoolean(),
                DIRECTOR_DIMENSIONS.get().stream().map(ResourceLocation::tryParse).filter(Objects::nonNull).toList(),
                NO_SPAWN.get(), RESPECT_SAFE_ZONES.getAsBoolean(), ENCLOSED_CHECK.getAsBoolean(), ENCLOSED_MAX_CELLS.getAsInt(),
                ENCLOSED_CELLS_PER_LOOK.getAsInt(), ENCLOSED_PLAYER_SHARE.getAsDouble(), SPAWN.get());
    }
}
