package dev.apoc.companion;

import net.minecraft.resources.ResourceLocation;

/**
 * What she wears under everything else, each its own model on the same skeleton: the light field clothes she joins a
 * player in (tight, so armour goes on over them), and the trader's clothes she keeps shop in (design doc: the trader).
 */
public enum Outfit {
    FIELD("field", "xiaoman_field"),
    SHOP("shop", "xiaoman_shop");

    private final String serialName;
    private final String model;

    Outfit(String serialName, String model) {
        this.serialName = serialName;
        this.model = model;
    }

    public String serialName() {
        return serialName;
    }

    /** {@code geo/<model>.geo.json}, {@code animations/<model>.animation.json} and {@code textures/entity/<model>.png}. */
    public String model() {
        return model;
    }

    public ResourceLocation geometry() {
        return ApocCompanion.id("geo/" + model + ".geo.json");
    }

    public ResourceLocation animations() {
        return ApocCompanion.id("animations/" + model + ".animation.json");
    }

    public ResourceLocation texture() {
        return ApocCompanion.id("textures/entity/" + model + ".png");
    }

    public Outfit next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static Outfit byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : FIELD;
    }

    public static Outfit byName(String name) {
        for (Outfit o : values()) if (o.serialName.equals(name)) return o;
        return FIELD;
    }
}
