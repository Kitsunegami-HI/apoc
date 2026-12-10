package dev.apoc.ui;

import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * The skins' ids and where their files are. A skin is a style json ({@link SkinSpec}) and a folder of sprites, in any
 * resource pack or mod:
 *
 * <pre>
 * assets/&lt;namespace&gt;/apoc_ui/skin/&lt;path&gt;.json
 * assets/&lt;namespace&gt;/textures/gui/sprites/skin/&lt;path&gt;/&lt;sprite&gt;.png   (and .png.mcmeta)
 * </pre>
 *
 * It exists if it has a json, which may be as good as empty: what a skin leaves out is the {@link #DEFAULT} one's.
 *
 * <p>Common code (no client classes): data names skins too (a shelf's {@code style}).
 */
public final class Skins {
    /** Ark copper and rivets. */
    public static final ResourceLocation COPPER = ApocUi.id("copper");
    /** Ration-ticket paper, for the medical details screen. */
    public static final ResourceLocation LEDGER = ApocUi.id("ledger");
    /** Arcane terminal, for the magic side's merchants. */
    public static final ResourceLocation ARCANE = ApocUi.id("arcane");
    public static final ResourceLocation DEFAULT = COPPER;
    /** The skins apoc-ui ships. */
    public static final List<ResourceLocation> BUILT_IN = List.of(COPPER, LEDGER, ARCANE);

    public static final String STYLE_FOLDER = "apoc_ui/skin";
    private static final String GUI_SPRITES = "textures/gui/sprites/";
    public static final String PICTURE_FOLDER = GUI_SPRITES + "skin";

    private Skins() {}

    /** The style json of {@code skin}. */
    public static ResourceLocation styleFile(ResourceLocation skin) {
        return skin.withPath(p -> STYLE_FOLDER + "/" + p + ".json");
    }

    /** The skin whose style json is {@code file}. */
    public static ResourceLocation ofStyleFile(ResourceLocation file) {
        return file.withPath(p -> p.substring(STYLE_FOLDER.length() + 1, p.length() - ".json".length()));
    }

    /** The id in the GUI atlas of {@code skin}'s sprite {@code name}. */
    public static ResourceLocation sprite(ResourceLocation skin, String name) {
        return skin.withPath(p -> "skin/" + p + "/" + name);
    }

    /** The file of a sprite of the GUI atlas. */
    public static ResourceLocation picture(ResourceLocation sprite) {
        return sprite.withPath(p -> GUI_SPRITES + p + ".png");
    }

    /** The sprite of the GUI atlas whose file is {@code file}. */
    public static ResourceLocation ofPicture(ResourceLocation file) {
        return file.withPath(p -> p.substring(GUI_SPRITES.length(), p.length() - ".png".length()));
    }
}
