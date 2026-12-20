package dev.apoc.companion;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What she wears under everything else, each its own model on the same skeleton: the light field clothes she joins a
 * player in (tight, so armour goes on over them), and the clothes she wears before (千两's: the trader's clothes she keeps
 * shop in; design doc: the trader). Each character has her own model for each ({@link #model(ResourceLocation)}); what
 * an outfit is called is hers too ({@link #label(String)}).
 */
public enum Outfit {
    FIELD("field", "senryou_field"),
    SHOP("shop", "senryou_shop");

    private final String serialName;
    private final String model;

    Outfit(String serialName, String model) {
        this.serialName = serialName;
        this.model = model;
    }

    public String serialName() {
        return serialName;
    }

    /** 千两's model in this outfit: {@code geo/<model>.geo.json}, {@code animations/<model>.animation.json} and {@code textures/entity/<model>.png}. */
    public String model() {
        return model;
    }

    /**
     * The model of {@code character} (a character's id, as {@code apoc_companion:kotoba}) in this outfit: her id's path
     * and the outfit's name, in her id's namespace ({@code apoc_companion:kotoba_field}), its files under {@code geo/},
     * {@code animations/} and {@code textures/entity/} as {@link #model()}'s are.
     */
    public ResourceLocation model(ResourceLocation character) {
        return character.withPath(character.getPath() + "_" + serialName);
    }

    /** What this outfit is called on {@code who} (a character's id path): {@code apoc_companion.<who>.outfit.<outfit>}. */
    public Component label(String who) {
        return Component.translatable("apoc_companion." + who + ".outfit." + serialName);
    }

    public static ResourceLocation geometry(ResourceLocation model) {
        return model.withPath("geo/" + model.getPath() + ".geo.json");
    }

    public static ResourceLocation animations(ResourceLocation model) {
        return model.withPath("animations/" + model.getPath() + ".animation.json");
    }

    public static ResourceLocation texture(ResourceLocation model) {
        return model.withPath("textures/entity/" + model.getPath() + ".png");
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
