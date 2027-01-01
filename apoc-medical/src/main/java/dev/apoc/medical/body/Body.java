package dev.apoc.medical.body;

import dev.apoc.medical.Subsystem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;
import javax.annotation.Nullable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * One player's body: the health of each part, which is the only true record of how hurt they are (design doc,
 * medical, principle 1), and the vanilla health worked out from it. Plus the downed mark, the fatal mark (a death
 * apoc-medical has decided, such as a fall that empties the chest), the wounds on each part, the infection, and doses as
 * recorded through the lib's {@code MedicalApi}.
 *
 * <p>Each part is in one of three states (design doc, medical: three stages of injury; decision 30). Above half its
 * maximum it is lightly hurt and fills up again on its own. Once it drops below half it is <em>heavily</em> hurt, until
 * it is above half again: natural recovery (slowly) and general healing (potions, golden apples, spells) take it no
 * further than half, so only treatment takes it past, after which it fills up on its own. At zero it is
 * <em>disabled</em>: nothing heals it but surgery. The head at zero is death,
 * the chest at zero is downed. With {@link Subsystem#PARTS} off no part is heavily hurt or disabled, and healing fills all
 * of them alike, as health that is one.
 *
 * <p>The part maxima are written for the vanilla 20 health and scale with the player's max health; part health stays as
 * it is when the max changes, as vanilla health does. Surgery off a surgery bed takes a share of a part's maximum away
 * ({@link #reduce}; the lead, 2026-12-19), which surgery on a bed, the nun's treatment and death give back. An arm or a
 * leg can come off ({@link #sever}): it is at zero, and nothing brings it back but a new body, or a prosthetic in its place
 * ({@link #fit}), which is a limb like any other in all that follows. Pure
 * bookkeeping: what to book where is decided by the damage pipeline.
 */
public final class Body implements INBTSerializable<CompoundTag> {
    /** The max health the part maxima are written for: the vanilla player's. */
    public static final float BASE_HEALTH = 20;
    /** The vanilla health of a downed player: still alive to vanilla, and plainly close to death to anyone reading it. */
    public static final float DOWNED_HEALTH = 1;
    /** What {@link #infection} is on a body that is not infected. */
    public static final int NOT_INFECTED = -1;
    /** A well body's core temperature, in degrees Celsius. */
    public static final float NORMAL_CORE = 37;
    /** Below this share of its maximum a part is heavily hurt; natural recovery and general healing stop here. */
    public static final float HEAVY = 0.5f;
    /** The least of a part's maximum surgery off a surgery bed leaves: something, so the part still has a maximum. */
    private static final float MIN_KEPT = 1e-3f;
    /** How far past half a part has to be to count as lightly hurt again: past float rounding, not just at the cap. */
    private static final float ROUNDING = 1e-4f;

    private static final int HEAD = Part.HEAD.ordinal();
    private static final int CHEST = Part.CHEST.ordinal();
    private static final int ABDOMEN = Part.ABDOMEN.ordinal();
    /** How what overflows from a limb is split between the abdomen and the chest: by their size. */
    private static final float ABDOMEN_SHARE = Part.ABDOMEN.baseMax() / (Part.ABDOMEN.baseMax() + Part.CHEST.baseMax());

    private final float[] hp = new float[Part.COUNT];
    /** What is left of each part's maximum after surgery off a surgery bed, 0–1: 1 for all of it. */
    private final float[] kept = new float[Part.COUNT];
    /** Dropped below {@link #HEAVY} and not above it again since. */
    private final boolean[] heavy = new boolean[Part.COUNT];
    /** Come off: an arm or a leg that is no longer there. */
    private final boolean[] severed = new boolean[Part.COUNT];
    /** A prosthetic in the place of an arm or a leg that came off: hurt, healed and lost as the limb was; it only looks other. */
    private final boolean[] prosthetic = new boolean[Part.COUNT];
    @SuppressWarnings("unchecked")
    private final Map<ResourceLocation, Wound>[] wounds = new Map[Part.COUNT];
    private float maxHealth = BASE_HEALTH;
    private boolean downed;
    /** Unconscious while downed (head at zero): lies flat, sees blur, cannot move or act. */
    private boolean unconscious;
    /** Ticks left in a temporary blackout (pain shock, strong drug) without being downed. */
    private int faintTicks;
    /** Ticks before pain shock can strike again after waking. Saved with the faint, so a player who leaves and comes back
     * straight after waking is not knocked out again at once. */
    private int shockCooldown;
    /** Ticks left before a downed player bleeds out. */
    private int downedTicks;
    /**
     * The lethal wound (design doc, medical: downed and lethal wounds; decision 22): from going down until surgery.
     * Once up again the chest is a small hidden bar that drains away over {@link #lethalTicks}.
     */
    private boolean lethal;
    /** Ticks left before a lethally wounded player who is up bleeds out. */
    private int lethalTicks;
    /** The lethal wound's bleeding stopped (a surgery kit): the clock no longer runs. */
    private boolean stabilized;
    /**
     * Held (lib 1.27.0, {@code MedicalApi#isHeld}): a death called off ({@code DownedEvent.Dying} cancelled). Down and still,
     * out of every clock and past harm, until a surgery kit or a surgery bed brings it round, or it is released.
     */
    private boolean held;
    private boolean fatal;
    private final Map<ResourceLocation, Float> doses = new LinkedHashMap<>();
    /** Illnesses, hidden or not, with the ticks since each was caught. */
    private final Map<ResourceLocation, Integer> illnesses = new LinkedHashMap<>();
    /** Drugs taken and still working. */
    private final List<Dose> drugs = new ArrayList<>();
    /** The hidden drug load (design: 医疗 药品与用药): added by each use, metabolised away over time. */
    private float drugLoad;
    private final Dependence dependence = new Dependence();
    private boolean inMiasma;
    /** Ticks since the player was infected; {@link #NOT_INFECTED} otherwise. */
    private int infection = NOT_INFECTED;
    /** Ticks the infection kills later for, by the bites of its last minute. */
    private int respite;
    /** An infection was stopped with an inhibitor: the next one skips its quiet beginning. */
    private boolean carrier;
    /** Core body temperature in degrees Celsius ({@code temperature.Temperature}): 37 is well. */
    private float core = NORMAL_CORE;
    /** Ticks the player stays wet for, out of the water and the rain. */
    private int wetTicks;
    /** Ticks something hot eaten keeps the player warm for. */
    private int warmFoodTicks;
    /** Seconds in a row the cold has been killing the player, towards its next point. Saved: leaving does not start it over. */
    private int freezingSeconds;
    /** The vanilla health apoc-medical last wrote or let vanilla write; NaN when not known yet. Not saved. */
    float expected = Float.NaN;
    /** The part the last hit landed on most, if any; where an injury given without a part goes. Not saved. */
    private Part lastHit;
    /**
     * Both legs disabled and no painkiller to stand on: the player crawls as a downed one does, without being downed
     * (#112). Worked out on the server every tick and sent to clients with the downed mark. Not saved.
     */
    private boolean cannotStand;
    /** Which stumps still bleed, by part: what clients draw them by, sent with which limbs are off. Not saved. */
    private int rawStumps;

    public Body() {
        for (Part p : Part.ALL) {
            hp[p.ordinal()] = p.baseMax();
            kept[p.ordinal()] = 1;
            wounds[p.ordinal()] = new LinkedHashMap<>();
        }
    }

    /** The max health the parts are sized for. */
    public float maxHealth() {
        return maxHealth;
    }

    /** Sizes the parts for {@code maxHealth}; part health above a new, lower maximum is cut. */
    public void sizeFor(float maxHealth) {
        if (!(maxHealth > 0) || maxHealth == this.maxHealth) return;
        this.maxHealth = maxHealth;
        for (Part p : Part.ALL) hp[p.ordinal()] = Math.min(hp[p.ordinal()], max(p));
    }

    /** The part's maximum now: its full one, less what surgery off a surgery bed took ({@link #reduce}). */
    public float max(Part p) {
        return fullMax(p) * kept[p.ordinal()];
    }

    /** The part's maximum with nothing taken off it: what surgery on a surgery bed or the nun's treatment gives back. */
    public float fullMax(Part p) {
        return p.baseMax() * maxHealth / BASE_HEALTH;
    }

    /** What is left of the part's maximum, 0–1: 1 when surgery off a bed has taken none of it. */
    public float kept(Part p) {
        return kept[p.ordinal()];
    }

    /** Whether surgery off a surgery bed has taken some of the part's maximum away. */
    public boolean reduced(Part p) {
        return kept[p.ordinal()] < 1;
    }

    /**
     * Takes {@code share} (0–1) of what is left of the part's maximum away: one surgery after another on the same part
     * multiply. Its health above the new maximum is cut.
     */
    public void reduce(Part p, float share) {
        if (!(share > 0)) return;
        int i = p.ordinal();
        kept[i] = Math.max(MIN_KEPT, kept[i] * (1 - Math.min(1, share)));
        hp[i] = Math.min(hp[i], max(p));
    }

    /**
     * Gives the part its whole maximum back; its health stays as it is, as when the max health grows, and fills up to the
     * new maximum as it would.
     */
    public void restore(Part p) {
        kept[p.ordinal()] = 1;
    }

    public float hp(Part p) {
        return hp[p.ordinal()];
    }

    public void set(Part p, float value) {
        int i = p.ordinal();
        hp[i] = severed[i] ? 0 : Math.max(0, Math.min(value, max(p)));
        settle(i);
    }

    /** Heavily hurt: dropped below half and not above half again since. */
    public boolean heavy(Part p) {
        return heavy[p.ordinal()] && Subsystem.PARTS.on();
    }

    /** Disabled: an arm, a leg, the abdomen or the chest at zero. Only surgery brings it back. */
    public boolean disabled(Part p) {
        return p != Part.HEAD && hp[p.ordinal()] <= 0 && Subsystem.PARTS.on();
    }

    /** Whether the limb has come off. It counts as {@link #disabled} too, and more. */
    public boolean severed(Part p) {
        return severed[p.ordinal()] && Subsystem.PARTS.on();
    }

    /**
     * The arm or leg comes off: at zero for good, and the wounds and what was put on it go with it. Its maximum is its
     * whole one again, as nothing is left of what surgery took from it.
     */
    public void sever(Part p) {
        if (!p.limb()) return;
        int i = p.ordinal();
        severed[i] = true;
        prosthetic[i] = false;
        hp[i] = 0;
        kept[i] = 1;
        settle(i);
        wounds[i].clear();
        drugs.removeIf(d -> d.part() == p);
    }

    /** The limb is there again, its own, at zero: what fills it is the caller's. */
    public void regrow(Part p) {
        severed[p.ordinal()] = false;
        prosthetic[p.ordinal()] = false;
    }

    /** A prosthetic takes the limb's place: whole, and nothing wrong with it. */
    public void fit(Part p) {
        if (!p.limb()) return;
        int i = p.ordinal();
        severed[i] = false;
        prosthetic[i] = true;
        kept[i] = 1;
        wounds[i].clear();
        hp[i] = max(p);
        settle(i);
    }

    /** Whether a prosthetic is in the limb's place. */
    public boolean prosthetic(Part p) {
        return prosthetic[p.ordinal()] && Subsystem.PARTS.on();
    }

    /** Which limbs are off (the low byte, a bit to a part), which of the stumps still bleed (the next), and which are prosthetics (the third). */
    public int stumps() {
        int off = 0, fitted = 0;
        for (int i = 0; i < Part.COUNT; i++) {
            if (severed[i]) off |= 1 << i;
            if (prosthetic[i]) fitted |= 1 << i;
        }
        return off | (rawStumps & off) << 8 | fitted << 16;
    }

    /** On a client, what the server sent ({@link #stumps}). */
    public void setStumps(int stumps) {
        for (Part p : Part.ALL) {
            severed[p.ordinal()] = p.limb() && (stumps >> p.ordinal() & 1) != 0;
            prosthetic[p.ordinal()] = p.limb() && (stumps >> 16 + p.ordinal() & 1) != 0;
        }
        rawStumps = stumps >> 8 & 0xFF;
    }

    /** Notes which stumps still bleed, a bit to a part; whether that is news. */
    public boolean noteRaw(int raw) {
        boolean changed = raw != rawStumps;
        rawStumps = raw;
        return changed;
    }

    /** Whether the limb is off and its stump still bleeds. Either side. */
    public boolean raw(Part p) {
        return severed(p) && (rawStumps >> p.ordinal() & 1) != 0;
    }

    /**
     * How far natural recovery and general healing may fill the part: nothing for a disabled one, half for a heavily
     * hurt one, otherwise all of it.
     */
    public float cap(Part p) {
        if (disabled(p)) return 0;
        // A lethally wounded chest is the wound itself: nothing fills it but surgery.
        if (p == Part.CHEST && lethal) return hp[p.ordinal()];
        return heavy(p) ? max(p) * HEAVY : max(p);
    }

    /**
     * Marks a part heavily hurt once below half, and lets it go once above half (decision 30). Exactly at half it stays as
     * it was: natural recovery and general healing fill a heavily hurt part only to half, so only treatment takes it past.
     */
    private void settle(int i) {
        float half = max(Part.ALL[i]) * HEAVY;
        if (hp[i] < half) heavy[i] = true;
        else if (hp[i] > half + ROUNDING) heavy[i] = false;
    }

    public float total() {
        float sum = 0;
        for (float v : hp) sum += v;
        return sum;
    }

    public float totalMax() {
        return Part.BASE_TOTAL * maxHealth / BASE_HEALTH;
    }

    /** Dead: the head is at zero (unless held in unconscious coma while downed), or apoc-medical has decided this damage kills. */
    public boolean dead() {
        return fatal || !downed && hp[HEAD] <= 0;
    }

    /** Marks the body dead whatever is left in it; health-giving {@link #fitTo} clears it (a totem). */
    public void setFatal(boolean fatal) {
        this.fatal = fatal;
    }

    public boolean downed() {
        return downed;
    }

    public void setDowned(boolean downed) {
        this.downed = downed;
        if (!downed) unconscious = false;
    }

    /** Unconscious while downed (head at zero): immobilized and unable to use items. */
    public boolean unconscious() {
        return downed && unconscious;
    }

    public void setUnconscious(boolean unconscious) {
        this.unconscious = unconscious;
    }

    /** Temporarily blacked out (pain shock or drug), without being downed. */
    public boolean fainted() {
        return !downed && faintTicks > 0;
    }

    public int faintTicks() {
        return faintTicks;
    }

    public void setFaintTicks(int ticks) {
        this.faintTicks = Math.max(0, ticks);
    }

    /** Counts down one tick of a temporary blackout; whether the player wakes this tick. */
    public boolean tickFaint() {
        if (downed || faintTicks <= 0) return false;
        faintTicks--;
        return faintTicks == 0;
    }

    public int shockCooldown() {
        return shockCooldown;
    }

    public void setShockCooldown(int ticks) {
        this.shockCooldown = Math.max(0, ticks);
    }

    public void tickShockCooldown() {
        if (shockCooldown > 0) shockCooldown--;
    }

    /** Ticks left before a downed player bleeds out. */
    public int downedTicks() {
        return downedTicks;
    }

    public void setDownedTicks(int ticks) {
        this.downedTicks = Math.max(0, ticks);
    }

    /** Lethally wounded: from going down until surgery (a surgery bed). */
    public boolean lethal() {
        return lethal;
    }

    public void setLethal(boolean lethal) {
        this.lethal = lethal;
        if (!lethal) {
            lethalTicks = 0;
            stabilized = false;
        }
    }

    /** Ticks left before a lethally wounded player who is up bleeds out. */
    public int lethalTicks() {
        return lethalTicks;
    }

    public void setLethalTicks(int ticks) {
        this.lethalTicks = Math.max(0, ticks);
    }

    /** Whether the lethal wound's bleeding has been stopped (a surgery kit): its clock stands still. */
    public boolean stabilized() {
        return stabilized;
    }

    public void setStabilized(boolean stabilized) {
        this.stabilized = stabilized;
    }

    /** Held: a death called off, waiting to be rescued ({@link #held}). */
    public boolean held() {
        return held;
    }

    public void setHeld(boolean held) {
        this.held = held;
    }

    /** Both legs disabled and no painkiller to stand on: the player crawls. */
    public boolean cannotStand() {
        return cannotStand;
    }

    public void setCannotStand(boolean cannotStand) {
        this.cannotStand = cannotStand;
    }

    /** Counts down one tick of being downed; whether time is up. Never true for a body that is not downed. */
    public boolean tickDowned() {
        if (!downed) return false;
        if (downedTicks > 0) downedTicks--;
        return downedTicks == 0;
    }

    /** How full a part is, 0–1. */
    public float fraction(Part p) {
        return hp[p.ordinal()] / max(p);
    }

    /**
     * The vanilla health this body shows as: zero when dead; {@link #DOWNED_HEALTH} when downed; otherwise the max health
     * times whichever of the head and the chest is emptier, as those two decide death and downed.
     */
    public float health() {
        if (dead()) return 0;
        if (downed) return Math.min(DOWNED_HEALTH, maxHealth);
        float f = Math.min(fraction(Part.HEAD), fraction(Part.CHEST));
        return f >= 1 ? maxHealth : maxHealth * f;
    }

    /**
     * Books {@code amount} of damage split by {@code shares} (one per part, by ordinal, summing to 1). What an empty arm
     * or leg cannot take goes on to the abdomen and the chest (split by their size) times {@code limbOverflow}; what the
     * abdomen cannot take (its own share and what came to it from the limbs) goes on to the chest times
     * {@code abdomenOverflow}, which is more than 1 (decision 15); what the head or the chest cannot take is lost.
     *
     * @return the damage that came to the chest, including what it could not take
     */
    public float hit(float[] shares, float amount, float limbOverflow, float abdomenOverflow) {
        if (!(amount > 0)) return 0;
        float toTrunk = 0;
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            if (i == CHEST || i == ABDOMEN) continue;
            float rest = take(i, amount * shares[i]);
            if (p.limb()) toTrunk += rest * limbOverflow;
        }
        float toChest = take(ABDOMEN, amount * shares[ABDOMEN] + toTrunk * ABDOMEN_SHARE) * abdomenOverflow;
        float d = amount * shares[CHEST] + toTrunk * (1 - ABDOMEN_SHARE) + toChest;
        take(CHEST, d);
        return d;
    }

    /** Takes up to {@code d} from part {@code i}; returns what it could not take. */
    private float take(int i, float d) {
        if (!(d > 0)) return 0;
        float taken = Math.min(hp[i], d);
        hp[i] -= taken;
        settle(i);
        return d - taken;
    }

    /**
     * General healing (a potion, a golden apple, a spell): {@code amount} in proportion to what each part is missing up
     * to its {@link #cap}. It brings no part past half once heavily hurt, and nothing to a disabled one; what the caps
     * leave over is lost.
     */
    public void heal(float amount) {
        if (!(amount > 0)) return;
        if (!Subsystem.PARTS.on()) {
            if (!lethal) fitTo(Math.min(maxHealth, health() + amount));
            return;
        }
        float[] room = new float[Part.COUNT];
        for (Part p : Part.ALL) room[p.ordinal()] = Math.max(0, cap(p) - hp[p.ordinal()]);
        fill(room, amount);
    }

    /**
     * Natural recovery of {@code amount}: lightly hurt parts fill up to full, in proportion to what each is missing;
     * heavily hurt ones get {@code heavyRate} of as much, and no further than half. Returns what was regained.
     */
    public float regen(float amount, float heavyRate) {
        if (!(amount > 0)) return 0;
        if (!Subsystem.PARTS.on()) {
            float before = health(), ofOne = maxHealth / totalMax();
            heal(amount * ofOne);
            return (health() - before) / ofOne;
        }
        float[] light = new float[Part.COUNT], heavyRoom = new float[Part.COUNT];
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            float room = Math.max(0, cap(p) - hp[i]);
            if (heavy(p)) heavyRoom[i] = room;
            else light[i] = room;
        }
        return fill(light, amount) + fill(heavyRoom, amount * heavyRate);
    }

    /** Whether natural recovery has anything to do. */
    public boolean canRegen() {
        for (Part p : Part.ALL) if (cap(p) - hp[p.ordinal()] > 0) return true;
        return false;
    }

    /**
     * Treatment: {@code amount} into one part. Past the half-way cap of a heavily hurt part when {@code pastCap} (a field
     * kit); never into a disabled one or a lethally wounded chest. Returns what went in.
     */
    public float treat(Part p, float amount, boolean pastCap) {
        int i = p.ordinal();
        // A lethally wounded chest is the wound itself: no treatment fills it either (only surgery ends it).
        if (!(amount > 0) || disabled(p) || severed[i] || p == Part.CHEST && lethal) return 0;
        float top = pastCap ? max(p) : cap(p);
        float gained = Math.max(0, Math.min(amount, top - hp[i]));
        hp[i] += gained;
        settle(i);
        return gained;
    }

    /** Adds {@code amount} over the parts in proportion to {@code room}, none past its room; returns what was added. */
    private float fill(float[] room, float amount) {
        float total = 0;
        for (float r : room) total += r;
        if (!(amount > 0) || total <= 0) return 0;
        float k = Math.min(1, amount / total);
        for (int i = 0; i < Part.COUNT; i++) {
            if (room[i] <= 0) continue;
            hp[i] += room[i] * k;
            settle(i);
        }
        return total * k;
    }

    /**
     * Changes the whole body until {@link #health()} comes out at {@code health} (for a downed body, which always shows
     * {@link #DOWNED_HEALTH}, it changes the parts in the same way). A drop scales every part down by the same factor, so
     * none runs out before the others; a rise brings every part that is emptier than the new health up to it. Zero or
     * less empties every part. Asked to live, a dead body is no longer fatal.
     */
    public void fitTo(float health) {
        if (health <= 0) {
            Arrays.fill(hp, 0);
            return;
        }
        fatal = false;
        float current = health();
        if (health < current) {
            float k = health / current;
            for (int i = 0; i < hp.length; i++) {
                hp[i] *= k;
                settle(i);
            }
            return;
        }
        float f = Math.min(1, health / maxHealth);
        for (Part p : Part.ALL) {
            if (severed[p.ordinal()]) continue;
            hp[p.ordinal()] = Math.max(hp[p.ordinal()], f * max(p));
            settle(p.ordinal());
        }
    }

    /**
     * Like {@link #fitTo}, for health another mod wrote: a drop scales every part down alike, but a rise brings no part
     * past its {@link #cap} (a disabled part stays at zero, a heavily hurt one stops at half, a lethal chest stays), so a
     * direct health write is no way round surgery. The body may then show less than asked; the caller writes it back.
     * A dead body asked to live is no longer fatal, its head brought up like any heavily hurt part.
     */
    public void fitWithin(float health) {
        if (health <= 0 || health < health()) {
            fitTo(health);
            return;
        }
        fatal = false;
        float f = Math.min(1, health / maxHealth);
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            if (severed[i]) continue;
            hp[i] = Math.max(hp[i], Math.min(cap(p), f * max(p)));
            settle(i);
        }
    }

    /** The wounds on a part, by injury id. */
    public @UnmodifiableView Map<ResourceLocation, Wound> wounds(Part p) {
        return Collections.unmodifiableMap(wounds[p.ordinal()]);
    }

    public @Nullable Wound wound(Part p, ResourceLocation injury) {
        return wounds[p.ordinal()].get(injury);
    }

    /** Adds an injury to a part, or makes the one there worse (the worse severity, untreated again); the wound it is. */
    public Wound addWound(Part p, ResourceLocation injury, float severity) {
        Wound wound = wounds[p.ordinal()].get(injury);
        if (wound == null) wounds[p.ordinal()].put(injury, wound = new Wound(severity));
        else wound.worsen(severity);
        return wound;
    }

    /**
     * Adds {@code severity} onto the injury on a part, up to 1, fresh and untreated again; a new wound if there is none
     * (pain that builds up with each strain on a disabled leg).
     */
    public void deepenWound(Part p, ResourceLocation injury, float severity) {
        Wound wound = wounds[p.ordinal()].get(injury);
        if (wound == null) wounds[p.ordinal()].put(injury, new Wound(severity));
        else wound.worsen(wound.severity() + severity);
    }

    /** Takes an injury off a part; whether it was there. */
    public boolean removeWound(Part p, ResourceLocation injury) {
        return wounds[p.ordinal()].remove(injury) != null;
    }

    /** Bleeds held by a lock must last until it wears off or they are dressed. */
    public void ageWounds(Predicate<ResourceLocation> paused) {
        for (Map<ResourceLocation, Wound> part : wounds) part.forEach((id, w) -> {
            if (!paused.test(id)) w.tick();
        });
    }

    /** Takes off every wound {@code test} picks. */
    public void removeWoundsIf(BiPredicate<ResourceLocation, Wound> test) {
        for (Map<ResourceLocation, Wound> part : wounds) part.entrySet().removeIf(e -> test.test(e.getKey(), e.getValue()));
    }

    /** Whether there is any wound at all. */
    public boolean wounded() {
        for (Map<ResourceLocation, Wound> part : wounds) if (!part.isEmpty()) return true;
        return false;
    }

    /** The part the last hit landed on most; null before the first. */
    public @Nullable Part lastHit() {
        return lastHit;
    }

    public void setLastHit(@Nullable Part part) {
        this.lastHit = part;
    }

    public void addDose(ResourceLocation dose, float amount) {
        doses.merge(dose, amount, Float::sum);
    }

    /** Sets a dose; nothing of it left at 0 or below. */
    public void setDose(ResourceLocation dose, float amount) {
        if (amount > 0) doses.put(dose, amount);
        else doses.remove(dose);
    }

    /** Drugs taken and still working; the drug code changes this list directly. */
    public List<Dose> drugs() {
        return drugs;
    }

    public Dependence dependence() {
        return dependence;
    }

    public boolean inMiasma() {
        return inMiasma;
    }

    public void setInMiasma(boolean inMiasma) {
        this.inMiasma = inMiasma;
    }

    public float drugLoad() {
        return drugLoad;
    }

    public void setDrugLoad(float load) {
        this.drugLoad = Float.isFinite(load) ? Math.max(0, load) : 0;
    }

    /** Infected, whether it shows yet or not. */
    public boolean infected() {
        return infection >= 0;
    }

    /** Ticks since the player was infected; {@link #NOT_INFECTED} if they are not. */
    public int infection() {
        return infection;
    }

    public void setInfection(int ticks) {
        this.infection = Math.max(NOT_INFECTED, ticks);
        if (!infected()) respite = 0;
    }

    /** How many ticks later than it would the infection kills ({@link dev.apoc.medical.infection.Biting}). */
    public int respite() {
        return respite;
    }

    public void setRespite(int ticks) {
        this.respite = Math.max(0, ticks);
    }

    /** A carrier: an infection was stopped with an inhibitor, and the next one starts at its first stage. */
    public boolean carrier() {
        return carrier;
    }

    public void setCarrier(boolean carrier) {
        this.carrier = carrier;
    }

    public @UnmodifiableView Map<ResourceLocation, Float> doses() {
        return Collections.unmodifiableMap(doses);
    }

    /** The illnesses the body has, whether they show yet or not, with the ticks since each was caught. */
    public @UnmodifiableView Map<ResourceLocation, Integer> illnesses() {
        return Collections.unmodifiableMap(illnesses);
    }

    public float core() {
        return core;
    }

    public void setCore(float core) {
        this.core = Float.isFinite(core) ? core : NORMAL_CORE;
    }

    public int wetTicks() {
        return wetTicks;
    }

    public void setWetTicks(int ticks) {
        this.wetTicks = Math.max(0, ticks);
    }

    public int warmFoodTicks() {
        return warmFoodTicks;
    }

    public void setWarmFoodTicks(int ticks) {
        this.warmFoodTicks = Math.max(0, ticks);
    }

    /** One more second of the cold killing; returns how many in a row. */
    public int freezingSecond() {
        return ++freezingSeconds;
    }

    public void stopFreezing() {
        freezingSeconds = 0;
    }

    /** Has {@code illness}, {@code ticks} after it was caught; a negative number is not having it. */
    public void setIllness(ResourceLocation illness, int ticks) {
        if (ticks < 0) illnesses.remove(illness);
        else illnesses.put(illness, ticks);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        CompoundTag parts = new CompoundTag();
        for (Part p : Part.ALL) parts.putFloat(p.id(), hp[p.ordinal()]);
        tag.put("parts", parts);
        tag.putFloat("max_health", maxHealth);
        tag.putBoolean("downed", downed);
        if (unconscious) tag.putBoolean("unconscious", true);
        if (faintTicks > 0) tag.putInt("faint_ticks", faintTicks);
        if (shockCooldown > 0) tag.putInt("shock_cooldown", shockCooldown);
        tag.putInt("downed_ticks", downedTicks);
        tag.putBoolean("fatal", fatal);
        tag.putBoolean("lethal", lethal);
        tag.putInt("lethal_ticks", lethalTicks);
        tag.putBoolean("stabilized", stabilized);
        if (held) tag.putBoolean("held", true);
        CompoundTag heavyTag = new CompoundTag();
        CompoundTag woundsTag = new CompoundTag();
        CompoundTag keptTag = new CompoundTag();
        CompoundTag severedTag = new CompoundTag(), prostheticTag = new CompoundTag();
        for (Part p : Part.ALL) {
            if (prosthetic[p.ordinal()]) prostheticTag.putBoolean(p.id(), true);
            if (severed[p.ordinal()]) severedTag.putBoolean(p.id(), true);
            if (reduced(p)) keptTag.putFloat(p.id(), kept[p.ordinal()]);
            if (heavy[p.ordinal()]) heavyTag.putBoolean(p.id(), true);
            if (wounds[p.ordinal()].isEmpty()) continue;
            CompoundTag partTag = new CompoundTag();
            wounds[p.ordinal()].forEach((id, w) -> partTag.put(id.toString(), w.save()));
            woundsTag.put(p.id(), partTag);
        }
        tag.put("heavy", heavyTag);
        if (!keptTag.isEmpty()) tag.put("kept", keptTag);
        if (!severedTag.isEmpty()) tag.put("severed", severedTag);
        if (!prostheticTag.isEmpty()) tag.put("prosthetic", prostheticTag);
        tag.put("wounds", woundsTag);
        tag.put("doses", write(doses));
        CompoundTag illnessTag = new CompoundTag();
        illnesses.forEach((id, ticks) -> illnessTag.putInt(id.toString(), ticks));
        tag.put("illnesses", illnessTag);
        ListTag drugList = new ListTag();
        for (Dose d : drugs) drugList.add(d.save());
        tag.put("drugs", drugList);
        tag.putFloat("drug_load", drugLoad);
        tag.put("dependence", dependence.save());
        if (infected()) tag.putInt("infection", infection);
        if (respite > 0) tag.putInt("respite", respite);
        if (carrier) tag.putBoolean("carrier", true);
        if (core != NORMAL_CORE) tag.putFloat("core", core);
        if (wetTicks > 0) tag.putInt("wet_ticks", wetTicks);
        if (warmFoodTicks > 0) tag.putInt("warm_food_ticks", warmFoodTicks);
        if (freezingSeconds > 0) tag.putInt("freezing_seconds", freezingSeconds);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        if (tag.contains("max_health", Tag.TAG_FLOAT)) maxHealth = Math.max(1, tag.getFloat("max_health"));
        CompoundTag parts = tag.getCompound("parts"), keptTag = tag.getCompound("kept"), severedTag = tag.getCompound("severed"),
                prostheticTag = tag.getCompound("prosthetic");
        for (Part p : Part.ALL) {
            severed[p.ordinal()] = p.limb() && severedTag.getBoolean(p.id());
            prosthetic[p.ordinal()] = p.limb() && !severed[p.ordinal()] && prostheticTag.getBoolean(p.id());
            kept[p.ordinal()] = keptTag.contains(p.id(), Tag.TAG_FLOAT) ? Math.max(MIN_KEPT, Math.min(1, keptTag.getFloat(p.id()))) : 1;
            hp[p.ordinal()] = parts.contains(p.id(), Tag.TAG_FLOAT) ? Math.max(0, Math.min(parts.getFloat(p.id()), max(p))) : max(p);
            if (severed[p.ordinal()]) hp[p.ordinal()] = 0;
        }
        downed = tag.getBoolean("downed");
        unconscious = tag.getBoolean("unconscious");
        faintTicks = Math.max(0, tag.getInt("faint_ticks"));
        shockCooldown = Math.max(0, tag.getInt("shock_cooldown"));
        downedTicks = Math.max(0, tag.getInt("downed_ticks"));
        fatal = tag.getBoolean("fatal");
        lethal = tag.getBoolean("lethal");
        lethalTicks = Math.max(0, tag.getInt("lethal_ticks"));
        stabilized = tag.getBoolean("stabilized");
        held = tag.getBoolean("held");
        CompoundTag heavyTag = tag.getCompound("heavy"), woundsTag = tag.getCompound("wounds");
        // Saved before M1 there is no heavy mark: a part below half then is heavily hurt.
        boolean oldSave = !tag.contains("heavy", Tag.TAG_COMPOUND);
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            heavy[i] = heavyTag.getBoolean(p.id());
            if (oldSave) settle(i);
            wounds[i].clear();
            CompoundTag partTag = woundsTag.getCompound(p.id());
            for (String key : partTag.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) wounds[i].put(id, Wound.load(partTag.getCompound(key)));
            }
        }
        // Before M1, injuries had no part (and nothing gave any but MedicalApi): they go on the chest.
        CompoundTag old = tag.getCompound("injuries");
        for (String key : old.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) addWound(Part.CHEST, id, old.getFloat(key));
        }
        read(tag.getCompound("doses"), doses);
        illnesses.clear();
        CompoundTag illnessTag = tag.getCompound("illnesses");
        for (String key : illnessTag.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) setIllness(id, illnessTag.getInt(key));
        }
        drugs.clear();
        ListTag drugList = tag.getList("drugs", Tag.TAG_COMPOUND);
        for (int i = 0; i < drugList.size(); i++) {
            Dose d = Dose.load(drugList.getCompound(i));
            if (d != null) drugs.add(d);
        }
        setDrugLoad(tag.getFloat("drug_load"));
        dependence.load(tag.getCompound("dependence"));
        setInfection(tag.contains("infection", Tag.TAG_INT) ? tag.getInt("infection") : NOT_INFECTED);
        setRespite(tag.getInt("respite"));
        carrier = tag.getBoolean("carrier");
        setCore(tag.contains("core", Tag.TAG_FLOAT) ? tag.getFloat("core") : NORMAL_CORE);
        setWetTicks(tag.getInt("wet_ticks"));
        setWarmFoodTicks(tag.getInt("warm_food_ticks"));
        freezingSeconds = Math.max(0, tag.getInt("freezing_seconds"));
    }

    private static CompoundTag write(Map<ResourceLocation, Float> map) {
        CompoundTag tag = new CompoundTag();
        map.forEach((id, v) -> tag.putFloat(id.toString(), v));
        return tag;
    }

    private static void read(CompoundTag tag, Map<ResourceLocation, Float> into) {
        into.clear();
        for (String key : tag.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) into.put(id, tag.getFloat(key));
        }
    }

    @Override
    public String toString() {
        StringBuilder s = new StringBuilder("Body[");
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            s.append(p.id()).append('=').append(hp[i]);
            if (kept[i] < 1) s.append("/max*").append(kept[i]);
            if (prosthetic[i]) s.append(" prosthetic");
            if (severed[i]) s.append(" off");
            else if (heavy[i]) s.append('!');
            if (!wounds[i].isEmpty()) s.append(wounds[i]);
            s.append(' ');
        }
        return s.append("downed=").append(downed).append(" lethal=").append(lethal).append(" fatal=").append(fatal).append(held ? " held" : "").append(']').toString();
    }
}
