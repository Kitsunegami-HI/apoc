package dev.apoc.medical.body;

import net.minecraft.nbt.CompoundTag;

/**
 * One injury on one body part: how bad it is (0–1, its effects scale with it) and whether it has been treated, which
 * swaps its effects for the injury's treated ones (a splinted fracture). Which injury it is, and what that does, is the
 * key it is kept under and the injury data ({@code dev.apoc.medical.injury.Injuries}).
 */
public final class Wound {
    private float severity;
    private boolean treated;
    /** Ticks since it was inflicted (or last made worse). */
    private int age;
    /** Whether it waits for treatment whatever its injury's data says ({@link #last}). */
    private boolean lasting;

    public Wound(float severity) {
        this.severity = clamp(severity);
    }

    public float severity() {
        return severity;
    }

    /** Ease in place so recovery never resets the wound clock or undoes treatment. */
    public void ease(float amount, float floor) {
        if (amount > 0 && severity > floor) severity = Math.max(Math.max(0, floor), severity - amount);
    }

    public boolean treated() {
        return treated;
    }

    /** Whether it stays until it is treated, though its injury goes by itself after a time. */
    public boolean lasting() {
        return lasting;
    }

    /** It stays until it is treated, from now on. */
    public void last() {
        lasting = true;
    }

    public void setTreated(boolean treated) {
        this.treated = treated;
    }

    public int age() {
        return age;
    }

    void tick() {
        if (age < Integer.MAX_VALUE) age++;
    }

    /** The same injury again: the worse severity stays, and it is fresh and untreated (a splinted bone broken again). */
    void worsen(float severity) {
        this.severity = Math.max(this.severity, clamp(severity));
        this.treated = false;
        this.age = 0;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("severity", severity);
        if (treated) tag.putBoolean("treated", true);
        if (lasting) tag.putBoolean("lasting", true);
        tag.putInt("age", age);
        return tag;
    }

    static Wound load(CompoundTag tag) {
        Wound wound = new Wound(tag.getFloat("severity"));
        wound.treated = tag.getBoolean("treated");
        wound.lasting = tag.getBoolean("lasting");
        wound.age = Math.max(0, tag.getInt("age"));
        return wound;
    }

    private static float clamp(float severity) {
        return Float.isNaN(severity) ? 0 : Math.max(0, Math.min(1, severity));
    }

    @Override
    public String toString() {
        return severity + (treated ? " treated" : "");
    }
}
