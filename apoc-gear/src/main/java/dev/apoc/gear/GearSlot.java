package dev.apoc.gear;

import dev.apoc.lib.tag.ApocTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** The slots apoc-gear adds to the vanilla ones, in the order they are kept. */
public enum GearSlot {
    /** Goggles, glasses: {@code #apoc:eye_gear}. */
    EYES(ApocTags.Items.EYE_GEAR, null),
    /** Masks, gas masks: {@code #apoc:face_gear}. */
    FACE(ApocTags.Items.FACE_GEAR, null),
    /** A chest rig: a carrier of kind {@code rig}. */
    RIG(null, Carrier.Kind.RIG),
    /** A backpack: a carrier of kind {@code backpack}. */
    BACKPACK(null, Carrier.Kind.BACKPACK);

    @Nullable
    private final TagKey<Item> tag;
    @Nullable
    private final Carrier.Kind kind;

    GearSlot(@Nullable TagKey<Item> tag, @Nullable Carrier.Kind kind) {
        this.tag = tag;
        this.kind = kind;
    }

    /** The slot carriers of {@code kind} are worn in. */
    public static GearSlot of(Carrier.Kind kind) {
        return kind == Carrier.Kind.RIG ? RIG : BACKPACK;
    }

    /** Whether {@code stack} is the kind of thing worn here, whatever else is worn. */
    public boolean accepts(ItemStack stack) {
        return tag != null ? stack.is(tag) : Carrier.is(stack, kind);
    }

    /**
     * Whether something else {@code wearer} has on covers this slot, so that {@code piece} does not go in it: the face, a
     * helmet in {@code #apoc:covers_face}; the eyes, a helmet or a face piece in {@code #apoc:covers_eyes}. The piece says
     * whether it goes under them all the same ({@code #apoc:fits_under_visor}: a cloth mask, glasses); by default it does
     * not. The helmet only says what it covers.
     */
    public boolean covered(LivingEntity wearer, ItemStack piece) {
        if (piece.is(ApocTags.Items.FITS_UNDER_VISOR)) return false;
        ItemStack head = wearer.getItemBySlot(EquipmentSlot.HEAD);
        return switch (this) {
            case FACE -> head.is(ApocTags.Items.COVERS_FACE);
            case EYES -> head.is(ApocTags.Items.COVERS_EYES) || Gear.of(wearer).get(FACE).is(ApocTags.Items.COVERS_EYES);
            default -> false;
        };
    }

    /**
     * Whether {@code piece} may be put on here by {@code wearer} now: it is worn here, nothing covers it, and it covers
     * nothing worn already that does not go under it (a gas mask over goggles). What was on first stays on.
     */
    public boolean mayWear(LivingEntity wearer, ItemStack piece) {
        if (!accepts(piece) || covered(wearer, piece)) return false;
        ItemStack eyes = Gear.of(wearer).get(EYES);
        return this != FACE || !piece.is(ApocTags.Items.COVERS_EYES) || eyes.isEmpty() || eyes.is(ApocTags.Items.FITS_UNDER_VISOR);
    }

    /** Whether what {@code wearer} has in this slot is covered now (a helmet put on over it, say). */
    public boolean covered(LivingEntity wearer) {
        ItemStack piece = Gear.of(wearer).get(this);
        return !piece.isEmpty() && covered(wearer, piece);
    }

    /** What an empty slot of this kind shows: a sprite in the block atlas. */
    public ResourceLocation emptyIcon() {
        return ApocGear.id("item/slot/" + name().toLowerCase(java.util.Locale.ROOT));
    }
}
