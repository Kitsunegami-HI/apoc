package dev.apoc.raid.extraction;

import net.minecraft.util.StringRepresentable;

/** What an extraction point asks of whoever wants out through it (decided item 28). */
public enum Requirement implements StringRepresentable {
    /** Open to anyone on a sortie. */
    NONE("none"),
    /** A key ({@code #apoc_raid:extraction_keys}), one used up per extraction. */
    KEY("key"),
    /** Intel from the sortie, carried, not used up. */
    INTEL("intel");

    public static final StringRepresentable.EnumCodec<Requirement> CODEC = StringRepresentable.fromEnum(Requirement::values);
    private final String name;

    Requirement(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
