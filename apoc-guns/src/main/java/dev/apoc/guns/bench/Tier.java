package dev.apoc.guns.bench;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

/** The reloading benches, the humblest first. Each does all that those before it do. */
public enum Tier implements StringRepresentable {
    WOODEN, STEEL, ARCANE;

    public static final Codec<Tier> CODEC = StringRepresentable.fromEnum(Tier::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** What its block is called. */
    public String block() {
        return getSerializedName() + "_reloading_bench";
    }

    /** Whether it does what takes a bench of {@code tier}. */
    public boolean does(Tier tier) {
        return compareTo(tier) >= 0;
    }
}
