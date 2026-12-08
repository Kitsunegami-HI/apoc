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
 * medical, principle 1), and the vanilla health worked out from it. Plus the downed mark, and injuries and doses as
 * recorded through the lib's {@code MedicalApi} (they do nothing yet).
 *
 * <p>The part maxima are written for the vanilla 20 health and scale with the player's max health; part health stays as
 * it is when the max changes, as vanilla health does. Pure bookkeeping: what to book where is decided by the damage
 * pipeline.
 */
public final class Body implements INBTSerializable<CompoundTag> {
    /** The max health the part maxima are written for: the vanilla player's. */
    public static final float BASE_HEALTH = 20;

    private static final int HEAD = Part.HEAD.ordinal();
    private static final int CHEST = Part.CHEST.ordinal();

    private final float[] hp = new float[Part.COUNT];
    private float maxHealth = BASE_HEALTH;
    private boolean downed;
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

    /** With the head at zero the body is dead, whatever else is left. */
    public boolean dead() {
        return hp[HEAD] <= 0;
    }

    public boolean downed() {
        return downed;
    }

    public void setDowned(boolean downed) {
        this.downed = downed;
    }

    /**
     * The vanilla health this body shows as: zero once the head is at zero, otherwise the max health times the share of
     * part health left.
     */
    public float health() {
        if (dead()) return 0;
        float total = total(), max = totalMax();
        return total >= max ? maxHealth : maxHealth * total / max;
    }

    /**
     * Books {@code amount} of damage split by {@code shares} (one per part, by ordinal, summing to 1). What a limb or the
     * abdomen cannot take goes on to the chest; what the head or the chest cannot take is lost.
     */
    public void hit(float[] shares, float amount) {
        if (!(amount > 0)) return;
        float toChest = 0;
        for (Part p : Part.ALL) {
            int i = p.ordinal();
            if (i == CHEST) continue;
            float d = amount * shares[i];
            if (!(d > 0)) continue;
            float take = Math.min(hp[i], d);
            hp[i] -= take;
            if (p.overflow() == Part.CHEST) toChest += d - take;
        }
        float d = amount * shares[CHEST] + toChest;
        if (d > 0) hp[CHEST] = Math.max(0, hp[CHEST] - d);
    }

    /**
     * Takes {@code amount} from the whole body in proportion to what each part has left, so no part runs out before the
     * others: all of it empties every part.
     */
    public void drain(float amount) {
        float total = total();
        if (!(amount > 0) || total <= 0) return;
        if (amount >= total) {
            Arrays.fill(hp, 0);
            return;
        }
        float keep = 1 - amount / total;
        for (int i = 0; i < hp.length; i++) hp[i] *= keep;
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
     * Drains or heals the whole body until {@link #health()} comes out at {@code health}. Zero or less empties every
     * part; a dead body asked to live gets one point of head first.
     */
    public void fitTo(float health) {
        if (health <= 0) {
            Arrays.fill(hp, 0);
            return;
        }
        if (dead()) hp[HEAD] = Math.min(1, max(Part.HEAD));
        float total = total();
        float target = health >= maxHealth ? totalMax() : health / maxHealth * totalMax();
        if (target < total) drain(total - target);
        else heal(target - total);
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
        return s.append("downed=").append(downed).append(']').toString();
    }
}
