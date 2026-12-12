package dev.apoc.medical.body;

import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/**
 * A drug taken and still working: which drug (its data id), on which part (null for one used on the body or the
 * person), how long ago, and whether it has treated its wounds yet (it does so once, on reaching full strength).
 */
public final class Dose {
    private final ResourceLocation drug;
    private final @Nullable Part part;
    private int age;
    private boolean treated;
    private boolean aftermathStarted;

    public Dose(ResourceLocation drug, @Nullable Part part) {
        this.drug = drug;
        this.part = part;
    }

    public ResourceLocation drug() {
        return drug;
    }

    public @Nullable Part part() {
        return part;
    }

    /** Ticks since it was taken. */
    public int age() {
        return age;
    }

    public void setAge(int age) {
        this.age = Math.max(0, age);
    }

    public void tick() {
        if (age < Integer.MAX_VALUE) age++;
    }

    public boolean treated() {
        return treated;
    }

    public void setTreated(boolean treated) {
        this.treated = treated;
    }

    public boolean aftermathStarted() {
        return aftermathStarted;
    }

    public void setAftermathStarted(boolean aftermathStarted) {
        this.aftermathStarted = aftermathStarted;
    }

    /** Whether this is {@code drug} on {@code part} (the same drug taken again refreshes it rather than adding up). */
    public boolean same(ResourceLocation drug, @Nullable Part part) {
        return this.drug.equals(drug) && this.part == part;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("drug", drug.toString());
        if (part != null) tag.putString("part", part.id());
        tag.putInt("age", age);
        if (treated) tag.putBoolean("treated", true);
        if (aftermathStarted) tag.putBoolean("aftermath", true);
        return tag;
    }

    static @Nullable Dose load(CompoundTag tag) {
        ResourceLocation drug = ResourceLocation.tryParse(tag.getString("drug"));
        if (drug == null) return null;
        Dose dose = new Dose(drug, tag.contains("part") ? Part.byId(tag.getString("part")) : null);
        dose.age = Math.max(0, tag.getInt("age"));
        dose.treated = tag.getBoolean("treated");
        dose.aftermathStarted = tag.getBoolean("aftermath");
        return dose;
    }

    @Override
    public String toString() {
        return drug + (part != null ? "@" + part.id() : "") + " t=" + age;
    }
}
