package dev.apoc.companion;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * What she wears under everything else, each its own model on the same skeleton: the light field clothes she joins a
 * player in (tight, so armour goes on over them), the clothes she wears before (千两's: the trader's clothes she keeps
 * shop in; design doc: the trader), and her swimwear, for the beach (with something loose over it) and for the water.
 * Each character has her own model for each available outfit ({@link #model(ResourceLocation)}); what an outfit is called is hers too
 * ({@link #label(String)}). Which she wears is her owner's choice alone: the water changes nothing.
 *
 * <p>Their order is what her clients are sent ({@link #byOrdinal}); her save has their names.
 */
public enum Outfit implements net.minecraft.util.StringRepresentable {
    FIELD("field", "senryou_field", true, Lines.OUTFIT_FIELD),
    SHOP("shop", "senryou_shop", false, Lines.OUTFIT_SHOP),
    BEACH("beach", "senryou_beach", true, null),
    SWIM("swim", "senryou_swim", true, null);

    private final String serialName;
    private final String model;
    private final boolean showsGear;
    private final @Nullable String line;

    Outfit(String serialName, String model, boolean showsGear, @Nullable String line) {
        this.serialName = serialName;
        this.model = model;
        this.showsGear = showsGear;
        this.line = line;
    }

    @Override
    public String getSerializedName() { return serialName; }

    public String serialName() {
        return serialName;
    }

    /** Whether what she wears over it (armour, a rig, a backpack) is drawn on her; it guards her all the same. */
    public boolean showsGear() {
        return showsGear;
    }

    /** Puts this on {@code her}, as her owner chose, unless she wears it; she has something to say of her field clothes and her everyday ones. */
    public void putOn(CompanionEntity her) {
        if (her.outfit() == this) return;
        her.setOutfit(this);
        if (!her.level().isClientSide()) her.together().changedLook();
        if (line != null) her.say(line);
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

    public static Outfit byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : FIELD;
    }

    public static Outfit byName(String name) {
        for (Outfit o : values()) if (o.serialName.equals(name)) return o;
        return FIELD;
    }
}
