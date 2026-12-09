package dev.apoc.ui;

import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

/**
 * Named skins: their ids and where their files are. A skin is a style json and a folder of sprites, both in resource
 * packs, so a pack (or a mod's own assets) can restyle a skin or add one:
 *
 * <pre>
 * assets/&lt;namespace&gt;/apoc_ui/skin/&lt;path&gt;.json                       the style (colours, sizes; {@link SkinSpec})
 * assets/&lt;namespace&gt;/textures/gui/sprites/skin/&lt;path&gt;/&lt;name&gt;.png   the sprites (with .png.mcmeta), id &lt;namespace&gt;:skin/&lt;path&gt;/&lt;name&gt;
 * </pre>
 *
 * Skin {@code apoc_ui:ledger} is {@code assets/apoc_ui/apoc_ui/skin/ledger.json} and
 * {@code assets/apoc_ui/textures/gui/sprites/skin/ledger/panel.png} and so on. A skin exists when some pack has its
 * style json; whatever it leaves out (a colour, a size, a sprite) comes from the default skin, {@link #COPPER}.
 *
 * <p>Common code (no client classes): the server sends skin ids (a shelf's {@code style}) and tests check the files.
 */
public final class Skins {
    /** Ark copper and rivets: the default, for every screen that names no skin. */
    public static final ResourceLocation COPPER = ApocUi.id("copper");
    /** Ration-ticket paper: the medical injury details screen (#135). */
    public static final ResourceLocation LEDGER = ApocUi.id("ledger");
    /** Arcane terminal: the magic side's merchants' shelves. */
    public static final ResourceLocation ARCANE = ApocUi.id("arcane");
    public static final ResourceLocation DEFAULT = COPPER;
    /** The skins apoc-ui ships. */
    public static final List<ResourceLocation> BUILT_IN = List.of(COPPER, LEDGER, ARCANE);

    /** The folder, in each namespace's assets, of skins' style json. */
    public static final String STYLE_FOLDER = "apoc_ui/skin";
    /** The folder, in the GUI sprites ({@code textures/gui/sprites}), of skins' sprite folders. */
    public static final String SPRITE_FOLDER = "skin";
    /** Where the GUI atlas takes its sprites from, in each namespace's assets. */
    public static final String GUI_SPRITES = "textures/gui/sprites/";

    private Skins() {}

    /** The style json of {@code skin}. */
    public static ResourceLocation styleFile(ResourceLocation skin) {
        return skin.withPath(STYLE_FOLDER + "/" + skin.getPath() + ".json");
    }

    /** The skin whose style json is {@code file}, if it is one. */
    public static Optional<ResourceLocation> ofStyleFile(ResourceLocation file) {
        String path = file.getPath();
        String prefix = STYLE_FOLDER + "/";
        if (!path.startsWith(prefix) || !path.endsWith(".json") || path.length() <= prefix.length() + 5) return Optional.empty();
        return Optional.of(file.withPath(path.substring(prefix.length(), path.length() - 5)));
    }

    /** The id (in the GUI atlas) of sprite {@code name} of {@code skin}. */
    public static ResourceLocation sprite(ResourceLocation skin, String name) {
        return skin.withPath(SPRITE_FOLDER + "/" + skin.getPath() + "/" + name);
    }

    /** The picture of a sprite: {@code <namespace>:textures/gui/sprites/<path>.png}. */
    public static ResourceLocation spriteFile(ResourceLocation sprite) {
        return sprite.withPath(GUI_SPRITES + sprite.getPath() + ".png");
    }

    /** The sprite a picture under {@code textures/gui/sprites} is, if it is one. */
    public static Optional<ResourceLocation> ofSpriteFile(ResourceLocation file) {
        String path = file.getPath();
        if (!path.startsWith(GUI_SPRITES) || !path.endsWith(".png")) return Optional.empty();
        return Optional.of(file.withPath(path.substring(GUI_SPRITES.length(), path.length() - 4)));
    }
}
