package dev.apoc.mobs.npc;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.service.FixedWeaponQuery;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * How someone fights, beyond seeing and shooting (design doc, mobs: the first block of the creature AI, "四"): {@code
 * data/<namespace>/apoc_mobs/tactics/<path>.json}.
 *
 * @param coverRadius  how far, in blocks, it looks for somewhere out of sight
 * @param retreatBelow below this share of its health it falls back, out of its foe's reach, and fights on from there
 * @param retreatTo    how far from its foe, in blocks, it falls back to
 * @param investigate  how likely it is to go and look at a noise it hears, with no one to fight; else it only looks that way
 * @param throwScatter how far from where it aims what it throws lands, at most: blocks right before it, and more for each block further off
 * @param smokeFire    how ready it is to fire at one it lost sight of in smoke (in it or behind it), where it reckons they
 *                     are: 0 never, 1 always; tried again every few seconds while they stay hidden
 * @param emplacement  how ready it is to man a fixed weapon in a fight: what that is worth, 0–1
 * @param fixedWeapons how it fires a fixed weapon
 * @param rush         how long, in seconds, one it has seen may stay hidden from it before it charges them: straight to
 *                     where they were, quicker, firing as soon as it sees them; never, below 0
 * @param rushSpeed    how much quicker it goes charging
 * @param pinnedAt     how suppressed it has to be to hold its fire and get into cover; it comes out again 0.3 below that
 * @param keepOff      how near, in blocks, it lets one it knows of come before it falls back ({@code retreat_to} off),
 *                     seen or not: a marksman who keeps his distance; 0 for none
 * @param smokeWithin  how near, in blocks, one it sees may come before it throws smoke between them, to fall back
 *                     behind it ({@code #apoc_mobs:smokes}); 0 for never
 * @param decoy        whether, the one it was shooting at hidden from it a while, it throws a decoy off to its side to
 *                     draw them that way ({@code #apoc_mobs:decoys})
 * @param flashWithin  how near, in blocks, one it fights may come before it throws a flashbang at them to hold them off
 *                     without charging; 0 for never
 */
public record Tactics(float coverRadius, float retreatBelow, float retreatTo, float investigate, Scatter throwScatter, float smokeFire,
        float emplacement, FixedWeapons fixedWeapons, float rush, float rushSpeed, float pinnedAt, float keepOff, float smokeWithin, boolean decoy,
        float flashWithin) {
    public static final Codec<Tactics> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.floatRange(1, 64).optionalFieldOf("cover_radius", 12F).forGetter(Tactics::coverRadius),
            Codec.floatRange(0, 1).optionalFieldOf("retreat_below", 0.3F).forGetter(Tactics::retreatBelow),
            Codec.floatRange(0, 128).optionalFieldOf("retreat_to", 16F).forGetter(Tactics::retreatTo),
            Codec.floatRange(0, 1).optionalFieldOf("investigate", 0.6F).forGetter(Tactics::investigate),
            Scatter.CODEC.optionalFieldOf("throw_scatter", Scatter.DEFAULT).forGetter(Tactics::throwScatter),
            Codec.floatRange(0, 1).optionalFieldOf("smoke_fire", 0.3F).forGetter(Tactics::smokeFire),
            Codec.floatRange(0, 1).optionalFieldOf("emplacement", 0.5F).forGetter(Tactics::emplacement),
            FixedWeapons.CODEC.optionalFieldOf("fixed_weapons", FixedWeapons.DEFAULT).forGetter(Tactics::fixedWeapons),
            Codec.floatRange(-1, 60).optionalFieldOf("rush", -1F).forGetter(Tactics::rush),
            Codec.floatRange(0.5F, 3).optionalFieldOf("rush_speed", 1.3F).forGetter(Tactics::rushSpeed),
            Codec.floatRange(0.3F, 1).optionalFieldOf("pinned_at", 0.7F).forGetter(Tactics::pinnedAt),
            Codec.floatRange(0, 128).optionalFieldOf("keep_off", 0F).forGetter(Tactics::keepOff),
            Codec.floatRange(0, 64).optionalFieldOf("smoke_within", 0F).forGetter(Tactics::smokeWithin),
            Codec.BOOL.optionalFieldOf("decoy", false).forGetter(Tactics::decoy),
            Codec.floatRange(0, 64).optionalFieldOf("flash_within", 0F).forGetter(Tactics::flashWithin)
    ).apply(i, Tactics::new));

    public static final CodecJsonLoader<Tactics> LOADER = new CodecJsonLoader<>("apoc_mobs/tactics", CODEC) {};
    /** What one has whose tactics are not in the data: a thug's. */
    public static final Tactics DEFAULT = new Tactics(12, 0.3F, 16, 0.6F, Scatter.DEFAULT, 0.3F, 0.5F, FixedWeapons.DEFAULT, -1, 1.3F, 0.7F, 0, 0, false, 0F);

    /** Whether it charges one hidden from it at all. */
    public boolean rushes() {
        return rush >= 0;
    }

    public static Tactics of(ResourceLocation id) {
        return LOADER.get(id).orElse(DEFAULT);
    }

    /**
     * How it fires a fixed weapon (design doc, mobs: "六"; with its marksmanship's spread).
     *
     * @param spread times its own spread, by kind of weapon (a heavy gun on a mount strays otherwise than a rifle)
     * @param burst  a machine gun's rounds at a time
     * @param pause  ticks between bursts (and between shots of the others)
     * @param mortar where a mortar's shells fall
     */
    public record FixedWeapons(Map<FixedWeaponQuery.Kind, Float> spreads, Marksmanship.Range burst, Marksmanship.Range pause, Mortar mortar) {
        private static final Codec<FixedWeaponQuery.Kind> KIND = Codec.STRING.comapFlatMap(
                s -> {
                    for (FixedWeaponQuery.Kind k : FixedWeaponQuery.Kind.values()) if (k.name().toLowerCase(java.util.Locale.ROOT).equals(s)) return DataResult.success(k);
                    return DataResult.error(() -> "no fixed weapon kind " + s);
                },
                k -> k.name().toLowerCase(java.util.Locale.ROOT));
        private static final Map<FixedWeaponQuery.Kind, Float> SPREADS = Map.of(
                FixedWeaponQuery.Kind.MACHINE_GUN, 1.5F, FixedWeaponQuery.Kind.GRENADE_LAUNCHER, 1F,
                FixedWeaponQuery.Kind.RECOILLESS_RIFLE, 0.6F, FixedWeaponQuery.Kind.MORTAR, 1F);
        public static final FixedWeapons DEFAULT = new FixedWeapons(SPREADS, new Marksmanship.Range(6, 12), new Marksmanship.Range(16, 30), Mortar.DEFAULT);
        static final Codec<FixedWeapons> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.unboundedMap(KIND, Codec.floatRange(0, 100)).optionalFieldOf("spread", SPREADS).forGetter(FixedWeapons::spreads),
                Marksmanship.Range.CODEC.optionalFieldOf("burst", DEFAULT.burst).forGetter(FixedWeapons::burst),
                Marksmanship.Range.CODEC.optionalFieldOf("pause", DEFAULT.pause).forGetter(FixedWeapons::pause),
                Mortar.CODEC.optionalFieldOf("mortar", Mortar.DEFAULT).forGetter(FixedWeapons::mortar)
        ).apply(i, FixedWeapons::new));

        /** Times its own spread, on a weapon of {@code kind}. */
        public float spread(FixedWeaponQuery.Kind kind) {
            return spreads.getOrDefault(kind, SPREADS.getOrDefault(kind, 1F));
        }
    }

    /**
     * Where a mortar's shells fall (the simple mortar: no spotter): the first within {@code scatter} blocks of where they
     * are known to be; each after that, while they keep within {@code area} blocks of that first place, times
     * {@code shrink}, down to {@code least}; gone from there, from {@code scatter} again.
     */
    public record Mortar(float scatter, float area, float shrink, float least) {
        public static final Mortar DEFAULT = new Mortar(12, 8, 0.7F, 2);
        static final Codec<Mortar> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.floatRange(0, 64).optionalFieldOf("scatter", DEFAULT.scatter).forGetter(Mortar::scatter),
                Codec.floatRange(0, 64).optionalFieldOf("area", DEFAULT.area).forGetter(Mortar::area),
                Codec.floatRange(0, 1).optionalFieldOf("shrink", DEFAULT.shrink).forGetter(Mortar::shrink),
                Codec.floatRange(0, 64).optionalFieldOf("least", DEFAULT.least).forGetter(Mortar::least)
        ).apply(i, Mortar::new));
    }

    /** {@code [blocks near, blocks more per block off]}. */
    public record Scatter(float near, float perBlock) {
        public static final Scatter DEFAULT = new Scatter(3, 0.1F);
        static final Codec<Scatter> CODEC = Codec.floatRange(0, 100).listOf(2, 2).xmap(l -> new Scatter(l.get(0), l.get(1)), s -> java.util.List.of(s.near, s.perBlock));
    }
}
