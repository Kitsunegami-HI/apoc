package dev.apoc.raid.region;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.Mth;

/**
 * What one region remembers, as it stood at active tick {@link #settledAt}. Nothing runs for a region: its values at any
 * later time follow from this and {@link RegionRules} ({@link #at}), and it is settled anew only when something changes
 * the way it moves (someone comes or goes, the ark anchors over it or leaves) or adds to it (a noise, an opened
 * container, a {@code RegionImpactEvent}). Between those, every value moves in a straight line, so settling at any time in
 * between and then again later gives what settling once later would.
 *
 * @param miasma      0-100
 * @param depletion   0-100
 * @param settledAt   the active tick these values are for
 * @param occupied    whether anyone was in the region from then on
 * @param emptySince  while empty: the active tick from which the next stretch towards an epoch is counted
 * @param emptyEpochs how many times the region's epoch has ticked over for standing empty
 * @param arkAnchored whether the ark was anchored over the region from then on (depletion does not recover)
 * @param refreshes   how many times a disaster's end has ticked the region's epoch over (an ash storm's eye, M2)
 */
public record RegionState(float miasma, float depletion, long settledAt, boolean occupied, long emptySince, int emptyEpochs,
                          boolean arkAnchored, int refreshes) {
    public static final MapCodec<RegionState> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 100).fieldOf("miasma").forGetter(RegionState::miasma),
            Codec.floatRange(0, 100).fieldOf("depletion").forGetter(RegionState::depletion),
            Codec.LONG.fieldOf("settled_at").forGetter(RegionState::settledAt),
            Codec.BOOL.optionalFieldOf("occupied", false).forGetter(RegionState::occupied),
            Codec.LONG.fieldOf("empty_since").forGetter(RegionState::emptySince),
            Codec.INT.optionalFieldOf("empty_epochs", 0).forGetter(RegionState::emptyEpochs),
            Codec.BOOL.optionalFieldOf("ark_anchored", false).forGetter(RegionState::arkAnchored),
            Codec.INT.optionalFieldOf("refreshes", 0).forGetter(RegionState::refreshes)
    ).apply(i, RegionState::new));

    /** Never refreshed by a disaster. */
    public RegionState(float miasma, float depletion, long settledAt, boolean occupied, long emptySince, int emptyEpochs,
                       boolean arkAnchored) {
        this(miasma, depletion, settledAt, occupied, emptySince, emptyEpochs, arkAnchored, 0);
    }

    /** A region nobody has been to: at its base miasma, not depleted, empty from {@code now}. */
    public static RegionState fresh(long now, float baseMiasma) {
        return new RegionState(Mth.clamp(baseMiasma, 0, 100), 0, now, false, now, 0, false);
    }

    /**
     * The region at active tick {@code now}. While occupied, miasma rises by {@code presencePerHour}. While empty,
     * miasma moves back towards {@code baseMiasma} and depletion falls towards 0 (unless the ark is anchored over it),
     * and every {@code emptyEpochHours} of it ticks the epoch over. A {@code now} before {@link #settledAt} changes
     * nothing.
     */
    public RegionState at(long now, RegionRules rules, float baseMiasma) {
        if (now <= settledAt) return this;
        double hours = (double) (now - settledAt) / RegionRules.TICKS_PER_HOUR;
        if (occupied) {
            float m = clamp(miasma + rules.presencePerHour() * hours);
            return new RegionState(m, depletion, now, true, emptySince, emptyEpochs, arkAnchored, refreshes);
        }
        float m = toward(miasma, Mth.clamp(baseMiasma, 0, 100), rules.miasmaRecoveryPerHour() * hours);
        float d = arkAnchored ? depletion : clamp(depletion - rules.depletionRecoveryPerHour() * hours);
        long stretch = rules.emptyEpochTicks();
        long passed = (now - emptySince) / stretch;
        return new RegionState(m, d, now, false, emptySince + passed * stretch, (int) Math.min(Integer.MAX_VALUE, emptyEpochs + passed),
                arkAnchored, refreshes);
    }

    /** Settled at {@code now}, then occupied or left empty from there on. */
    public RegionState withOccupied(boolean on, long now, RegionRules rules, float baseMiasma) {
        RegionState s = at(now, rules, baseMiasma);
        if (s.occupied == on) return s;
        long since = on ? s.emptySince : Math.max(now, s.settledAt);
        return new RegionState(s.miasma, s.depletion, s.settledAt, on, since, s.emptyEpochs, s.arkAnchored, s.refreshes);
    }

    /** Settled at {@code now}, then with the ark anchored over it or not from there on. */
    public RegionState withArkAnchored(boolean on, long now, RegionRules rules, float baseMiasma) {
        RegionState s = at(now, rules, baseMiasma);
        return s.arkAnchored == on ? s : new RegionState(s.miasma, s.depletion, s.settledAt, s.occupied, s.emptySince, s.emptyEpochs, on, s.refreshes);
    }

    /**
     * Settled at {@code now}, then with miasma and depletion added (negative takes away), each kept within 0-100. Added
     * depletion also adds {@code miasmaPerDepletion} miasma per point: a picked-over region draws the miasma in. An amount
     * that is not a finite number adds nothing.
     */
    public RegionState plus(float addMiasma, float addDepletion, long now, RegionRules rules, float baseMiasma) {
        // Not a number, or endless: nothing is added (NaN would pass every bound and could not be saved).
        if (!Float.isFinite(addMiasma)) addMiasma = 0;
        if (!Float.isFinite(addDepletion)) addDepletion = 0;
        RegionState s = at(now, rules, baseMiasma);
        float fromDepletion = addDepletion > 0 ? (float) (addDepletion * rules.miasmaPerDepletion()) : 0;
        return new RegionState(clamp(s.miasma + addMiasma + fromDepletion), clamp(s.depletion + addDepletion), s.settledAt, s.occupied,
                s.emptySince, s.emptyEpochs, s.arkAnchored, s.refreshes);
    }

    /** Settled at {@code now}, with the epoch ticked over once more (a disaster's eye has cleared). */
    public RegionState refreshed(long now, RegionRules rules, float baseMiasma) {
        RegionState s = at(now, rules, baseMiasma);
        return new RegionState(s.miasma, s.depletion, s.settledAt, s.occupied, s.emptySince, s.emptyEpochs, s.arkAnchored,
                (int) Math.min(Integer.MAX_VALUE, s.refreshes + 1L));
    }

    private static float clamp(double v) {
        return (float) Mth.clamp(v, 0, 100);
    }

    private static float toward(float value, float target, double step) {
        return value > target ? (float) Math.max(target, value - step) : (float) Math.min(target, value + step);
    }
}
