package dev.apoc.medical.body;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;
import org.jetbrains.annotations.UnmodifiableView;

/**
 * One player's body: the health of each part, which is the only true record of how hurt they are (design doc,
 * medical, principle 1), and the vanilla health worked out from it. Plus the downed mark, the fatal mark (a death
 * apoc-medical has decided, such as a fall that empties the chest), and injuries and doses as recorded through the
 * lib's {@code MedicalApi} (they do nothing yet).
 *
 * <p>The part maxima are written for the vanilla 20 health and scale with the player's max health; part health stays as
 * it is when the max changes, as vanilla health does. Pure bookkeeping: what to book where is decided by the damage
 * pipeline.
 */
public final class Body implements INBTSerializable<CompoundTag> {
    /** The max health the part maxima are written for: the vanilla player's. */
    public static final float BASE_HEALTH = 20;
    /** The vanilla health of a downed player: still alive to vanilla, and plainly close to death to anyone reading it. */
    public static final float DOWNED_HEALTH = 1;

    private static final int HEAD = Part.HEAD.ordinal();
    private static final int CHEST = Part.CHEST.ordinal();
    private static final int ABDOMEN = Part.ABDOMEN.ordinal();
    /** How what overflows from a limb is split between the abdomen and the chest: by their size. */
    private static final float ABDOMEN_SHARE = Part.ABDOMEN.baseMax() / (Part.ABDOMEN.baseMax() + Part.CHEST.baseMax());

    private final float[] hp = new float[Part.COUNT];
    private float maxHealth = BASE_HEALTH;
    private boolean downed;
    /** Ticks left before a downed player bleeds out. */
    private int downedTicks;
    private boolean fatal;
    private final Map<ResourceLocation, Float> injuries = new LinkedHashMap<>();
    private final Map<ResourceLocation, Float> doses = new LinkedHashMap<>();
    /** The vanilla health apoc-medical last wrote or let vanilla write; NaN when not known yet. Not saved. */
    float expected = Float.NaN;

    public Body() {
        for (Part p : Part.ALL) hp[p.ordinal()] = p.baseMax();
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

    public float max(Part p) {
        return p.baseMax() * maxHealth / BASE_HEALTH;
    }

    public float hp(Part p) {
        return hp[p.ordinal()];
    }

    public void set(Part p, float value) {
        hp[p.ordinal()] = Math.max(0, Math.min(value, max(p)));
    }

    public float total() {
        float sum = 0;
        for (float v : hp) sum += v;
        return sum;
    }

    public float totalMax() {
        return Part.BASE_TOTAL * maxHealth / BASE_HEALTH;
    }

    /** Dead: the head is at zero, or apoc-medical has decided this damage kills (a fall that empties the chest). */
    public boolean dead() {
        return fatal || hp[HEAD] <= 0;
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
    }

    /** Ticks left before a downed player bleeds out. */
    public int downedTicks() {
        return downedTicks;
    }

    public void setDownedTicks(int ticks) {
        this.downedTicks = Math.max(0, ticks);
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
     * abdomen cannot take goes on to the chest; what the head or the chest cannot take is lost.
     *
     * @return the damage that came to the chest, including what it could not take
     */
    public float hit(float[] shares, float amount, float limbOverflow) {
        if (!(amount > 0)) return 0;
        float toTrunk = 0;
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            if (i == CHEST || i == ABDOMEN) continue;
            float rest = take(i, amount * shares[i]);
            if (p.limb()) toTrunk += rest * limbOverflow;
        }
        float toChest = take(ABDOMEN, amount * shares[ABDOMEN] + toTrunk * ABDOMEN_SHARE);
        float d = amount * shares[CHEST] + toTrunk * (1 - ABDOMEN_SHARE) + toChest;
        take(CHEST, d);
        return d;
    }

    /** Takes up to {@code d} from part {@code i}; returns what it could not take. */
    private float take(int i, float d) {
        if (!(d > 0)) return 0;
        float taken = Math.min(hp[i], d);
        hp[i] -= taken;
        return d - taken;
    }

    /** Adds {@code amount} in proportion to what each part is missing. */
    public void heal(float amount) {
        float missing = totalMax() - total();
        if (!(amount > 0) || missing <= 0) return;
        boolean all = amount >= missing;
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            hp[i] = all ? max(p) : Math.min(max(p), hp[i] + amount * (max(p) - hp[i]) / missing);
        }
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
            for (int i = 0; i < hp.length; i++) hp[i] *= k;
            return;
        }
        float f = Math.min(1, health / maxHealth);
        for (Part p : Part.ALL) hp[p.ordinal()] = Math.max(hp[p.ordinal()], f * max(p));
    }

    /** Keeps the worse severity, 0–1, of each injury. */
    public void addInjury(ResourceLocation injury, float severity) {
        injuries.merge(injury, Math.max(0, Math.min(1, severity)), Math::max);
    }

    public @UnmodifiableView Map<ResourceLocation, Float> injuries() {
        return Collections.unmodifiableMap(injuries);
    }

    public void addDose(ResourceLocation dose, float amount) {
        doses.merge(dose, amount, Float::sum);
    }

    public @UnmodifiableView Map<ResourceLocation, Float> doses() {
        return Collections.unmodifiableMap(doses);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = new CompoundTag();
        CompoundTag parts = new CompoundTag();
        for (Part p : Part.ALL) parts.putFloat(p.id(), hp[p.ordinal()]);
        tag.put("parts", parts);
        tag.putFloat("max_health", maxHealth);
        tag.putBoolean("downed", downed);
        tag.putInt("downed_ticks", downedTicks);
        tag.putBoolean("fatal", fatal);
        tag.put("injuries", write(injuries));
        tag.put("doses", write(doses));
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        if (tag.contains("max_health", Tag.TAG_FLOAT)) maxHealth = Math.max(1, tag.getFloat("max_health"));
        CompoundTag parts = tag.getCompound("parts");
        for (Part p : Part.ALL) {
            hp[p.ordinal()] = parts.contains(p.id(), Tag.TAG_FLOAT) ? Math.max(0, Math.min(parts.getFloat(p.id()), max(p))) : max(p);
        }
        downed = tag.getBoolean("downed");
        downedTicks = Math.max(0, tag.getInt("downed_ticks"));
        fatal = tag.getBoolean("fatal");
        read(tag.getCompound("injuries"), injuries);
        read(tag.getCompound("doses"), doses);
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
        for (Part p : Part.ALL) s.append(p.id()).append('=').append(hp[p.ordinal()]).append(' ');
        return s.append("downed=").append(downed).append(" fatal=").append(fatal).append(']').toString();
    }
}
