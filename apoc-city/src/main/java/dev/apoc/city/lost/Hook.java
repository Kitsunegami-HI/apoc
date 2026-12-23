package dev.apoc.city.lost;

import com.mojang.logging.LogUtils;
import dev.apoc.city.town.Houses;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Random;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.varia.ChunkCoord;
import mcjty.lostcities.worldgen.ChunkHeightmap;
import mcjty.lostcities.worldgen.DefaultDimensionInfo;
import mcjty.lostcities.worldgen.IDimensionInfo;
import mcjty.lostcities.worldgen.LostCityFeature;
import mcjty.lostcities.worldgen.LostCityTerrainFeature;
import mcjty.lostcities.worldgen.gen.Highways;
import mcjty.lostcities.worldgen.gen.Scattered;
import mcjty.lostcities.worldgen.highway.ApproximateCityPotential;
import mcjty.lostcities.worldgen.highway.IntercityHighwayPlanner;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.City;
import mcjty.lostcities.worldgen.lost.Direction;
import mcjty.lostcities.worldgen.lost.MultiChunk;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.Building;
import mcjty.lostcities.worldgen.lost.cityassets.CityStyle;
import mcjty.lostcities.worldgen.lost.cityassets.MultiBuilding;
import mcjty.lostcities.worldgen.lost.cityassets.ScatteredBuilding;
import mcjty.lostcities.worldgen.lost.regassets.data.ScatteredSettings;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;

/**
 * What this mod changes in The Lost Cities, each by mixins ({@code dev.apoc.city.mixin}) that go round whole methods or, in a few places, round one call in a method. None
 * is required to go in: a version without a method, or another mod at odds with one, leaves it out. A change works only
 * as a whole (towns that follow the seed while the highways between them do not would lead nowhere), so each is looked at
 * once as the game starts: every method it goes round must be there, and each of its mixins must have gone in, which a
 * method of it in the other mod's class tells ({@link MixinMerged}). One that is not whole is off, The Lost Cities does
 * that as it does without this mod, and a line in the log says so. That a method no longer makes the call one goes round
 * is not seen here (highway decks, their piers and what lies under them, the ground of open lots, the wires).
 */
public enum Hook {
    /** Where towns are, how far they reach and how their big buildings lie follow the world's seed. */
    SEED("where towns are does not follow the world's seed",
            new Into(City.class, "CityMixin", t -> {
                t.getDeclaredMethod("isCityCenter", ChunkCoord.class, IDimensionInfo.class);
                t.getDeclaredMethod("getCityRadius", ChunkCoord.class, IDimensionInfo.class);
                t.getDeclaredMethod("getCityStyleForCityCenter", ChunkCoord.class, IDimensionInfo.class);
            }),
            new Into(ApproximateCityPotential.class, "ApproximateCityPotentialMixin", t -> {
                t.getDeclaredConstructor(long.class, LostCityProfile.class, ApproximateCityPotential.Modifier.class, float.class);
                t.getDeclaredMethod("isCityCenter", int.class, int.class);
                t.getDeclaredMethod("getCityRadius", int.class, int.class);
            }),
            new Into(MultiChunk.class, "MultiChunkMixin", t -> t.getDeclaredMethod("calculateBuildings", IDimensionInfo.class))),
    /** No town land in the middle of a region or at the world's spawn, and no highway across it. */
    KEEP_OFF("towns and highways may lie where the ark's camp is set up",
            new Into(City.class, "CityMixin", t -> t.getDeclaredMethod("getCityFactor", ChunkCoord.class, IDimensionInfo.class, LostCityProfile.class)),
            new Into(DefaultDimensionInfo.class, "DefaultDimensionInfoMixin", t -> t.getDeclaredMethod("applyHighwayCityConstraints", int.class, int.class, float.class)),
            new Into(IntercityHighwayPlanner.class, "IntercityHighwayPlannerMixin", t -> {
                t.getDeclaredMethod("moveHubXOffRailwayCorridor", int.class, int.class, int.class);
                t.getDeclaredMethod("moveHubZOffRailwayCorridor", int.class, int.class, int.class);
            })),
    /** A town is of one style. */
    STYLE("every chunk of a town has a style of its own",
            new Into(City.class, "CityMixin", t -> t.getDeclaredMethod("getCityStyleInt", ChunkCoord.class, IDimensionInfo.class, LostCityProfile.class))),
    /** A building suits its lot ({@link Lots}). */
    CHOICE("corner houses stand in the middle of a row, tall ones in lanes, and houses beside their like",
            new Into(BuildingInfo.class, "BuildingInfoMixin", t -> t.getDeclaredMethod("computeChunkCharacteristics", ChunkCoord.class, IDimensionInfo.class)),
            new Into(MultiChunk.class, "MultiChunkMixin", t -> t.getDeclaredMethod("canPlaceBuilding", ChunkCoord.class, IDimensionInfo.class, LostCityProfile.class, CityStyle.class, MultiBuilding.class, int.class, int.class, int.class, int.class))),
    /** A world can be left while its towns are being made. */
    LEAVE("the game may hang as a world is left while its towns are being made",
            new Into(City.class, "CityMixin", t -> t.getDeclaredMethod("cleanCache"))),
    /** Buildings face the street ({@link Fronts}). */
    FRONTS("buildings do not turn to the street",
            new Into(BuildingInfo.class, "BuildingInfoMixin", t -> t.getDeclaredMethod("computeChunkCharacteristics", ChunkCoord.class, IDimensionInfo.class))),
    /** No lot lies far above the next ({@link Levels}). */
    LEVELS("towns on steep land have walls as high as the land is steep, and houses that look at them",
            new Into(BuildingInfo.class, "BuildingInfoMixin", t -> {
                t.getDeclaredMethod("computeCityLevel", ChunkCoord.class, IDimensionInfo.class);
                t.getDeclaredMethod("computeChunkCharacteristics", ChunkCoord.class, IDimensionInfo.class);
            })),
    /** A street goes up by steps where no other joins it, and by a stair up the wall where one does ({@link Climbs}). */
    SLOPES("some streets end at the side of another's steps, or at a wall",
            new Into(BuildingInfo.class, "BuildingInfoMixin", t -> {
                t.getDeclaredMethod("getStreetSlopeDirection");
                t.getDeclaredMethod("getActualStairDirection");
            })),
    /** What stands between a house and the street is made for it ({@link Frontage}). */
    FRONTAGE("nothing stands between the houses and the street",
            new Into(BuildingInfo.class, "BuildingInfoMixin", t -> t.getDeclaredMethod("hasFrontPartFrom", BuildingInfo.class)),
            new Into(LostCityTerrainFeature.class, "LostCityTerrainFeatureMixin", t -> t.getDeclaredMethod("generateFrontPart", BuildingInfo.class, int.class, BuildingInfo.class, Transform.class))),
    /** An open lot comes with its own ground: paths, a yard, a pavement. */
    LOTS("open lots have one ground, whatever stands on them",
            new Into(LostCityTerrainFeature.class, "LostCityTerrainFeatureMixin", t -> {
                t.getDeclaredMethod("generateStreet", BuildingInfo.class, ChunkHeightmap.class);
                t.getDeclaredMethod("generateBorder", BuildingInfo.class, boolean.class, int.class, int.class, BuildingInfo.class, ChunkHeightmap.class);
            })),
    /** The wires over the streets come together where these do ({@link Lines}). */
    LINES("there are no wires over the crossroads",
            new Into(LostCityTerrainFeature.class, "LostCityTerrainFeatureMixin", t -> {
                t.getDeclaredMethod("generateNormalStreetSection", BuildingInfo.class, int.class);
                t.getDeclaredMethod("generateStreetSlopeSection", BuildingInfo.class, int.class, Direction.class);
                for (Method m : t.getDeclaredMethods()) if (m.getName().equals("generateMinorStreetConnector")) return;
                throw new NoSuchMethodException("LostCityTerrainFeature.generateMinorStreetConnector");
            })),
    /** What fell from a highway lies on the street ({@link Under}). */
    UNDER("nothing lies under a broken highway",
            new Into(Highways.class, "HighwaysMixin", t -> {
                for (Method m : t.getDeclaredMethods()) if (m.getName().equals("generateHighwayPart")) return;
                throw new NoSuchMethodException("Highways.generateHighwayPart");
            })),
    /** A highway is broken once in so many chunks, and its piers have a ladder where there is a hatch ({@link Breaks}). */
    BREAKS("highways break anywhere, and no ladder leads up to them",
            new Into(Highways.class, "HighwaysMixin", t -> {
                boolean part = false, decks = false;
                for (Method m : t.getDeclaredMethods()) { part |= m.getName().equals("generateHighwayPart"); decks |= m.getName().equals("getBridgeParts"); }
                if (!part || !decks) throw new NoSuchMethodException("Highways.generateHighwayPart or getBridgeParts");
            })),
    /** Lone buildings between the towns keep off everything else ({@link Wayside}). */
    WAYSIDE("lone buildings may stand on other structures and where the ark's camp is set up",
            new Into(Scattered.class, "ScatteredMixin", t -> t.getDeclaredMethod("generateScattered", LostCityTerrainFeature.class, BuildingInfo.class, ScatteredSettings.class))),
    /** Each chunk keeps which building stands on it ({@link Houses}). */
    HOUSES("the buildings of the towns stay broken when the map is refreshed",
            new Into(LostCityTerrainFeature.class, "LostCityTerrainFeatureMixin", t -> t.getDeclaredMethod("doCityChunk", BuildingInfo.class, ChunkHeightmap.class, ChunkAccess.class)),
            new Into(Scattered.class, "ScatteredMixin", t -> t.getDeclaredMethod("generateScatteredBuilding", LostCityTerrainFeature.class, BuildingInfo.class, Building.class, Random.class, int.class,
                    ScatteredBuilding.TerrainFix.class, String.class, Transform.class))),
    /** A chunk is built where the feature is placed, not in the middle of the area being generated. */
    ORIGIN("a mod that generates many chunks at once (Distant Horizons) gets its towns wrong",
            new Into(LostCityFeature.class, "LostCityFeatureMixin", t -> {
                t.getDeclaredMethod("place", FeaturePlaceContext.class);
                for (Method m : t.getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (m.getName().equals("runWithChunkNeighborhoodLocks") && p.length == 4 && p[0] == ResourceKey.class && p[1] == int.class && p[2] == int.class) return;
                }
                throw new NoSuchMethodException("LostCityFeature.runWithChunkNeighborhoodLocks");
            }));

    private static final Logger LOG = LogUtils.getLogger();
    private static final String MIXINS = "dev.apoc.city.mixin.";

    /** One mixin and what it goes into; {@code targets} throws if a method it goes round is not there. */
    record Into(Class<?> target, String mixin, Targets targets) {}

    @FunctionalInterface
    interface Targets {
        void find(Class<?> in) throws ReflectiveOperationException;
    }

    private final String without;
    private final List<Into> into;
    private volatile boolean on, told;

    Hook(String without, Into... into) {
        this.without = without;
        this.into = List.of(into);
    }

    public boolean on() {
        return on;
    }

    /** Looks at them all, once, as the game starts. */
    public static void start() {
        for (Hook hook : values()) hook.on = whole(hook, hook.into);
    }

    static boolean whole(Hook hook, List<Into> into) {
        try {
            for (Into i : into) {
                i.targets().find(i.target());
                wentIn(i.target(), i.mixin());
            }
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.error("apoc-city's change {} to The Lost Cities is left out: {}. {}", hook, hook.without, e.toString());
            return false;
        }
    }

    private static void wentIn(Class<?> target, String mixin) throws NoSuchMethodException {
        for (Method method : target.getDeclaredMethods()) {
            MixinMerged merged = method.getAnnotation(MixinMerged.class);
            if (merged != null && merged.mixin().equals(MIXINS + mixin)) return;
        }
        throw new NoSuchMethodException(MIXINS + mixin + " did not go into " + target.getName());
    }

    /** What one is found only as it runs not to do: told once, and the rest of it stays. */
    public void missed(String what) {
        if (!on || told) return;
        told = true;
        LOG.error("Part of apoc-city's change {} to The Lost Cities did not go in: {}", this, what);
    }
}
