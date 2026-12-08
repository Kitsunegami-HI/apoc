package dev.apoc.medical.pending;

import dev.apoc.medical.ApocMedical;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Temporary, until contract request #52 is in the lib: which melee weapons cut, stab or strike blunt, as item tags in
 * apoc-medical's own namespace ({@code #apoc_medical:weapons/slashing} and so on). Once the lib names the shared item
 * tags, the data moves there and this class goes.
 */
public final class WeaponTags {
    public static final TagKey<Item> SLASHING = tag("weapons/slashing");
    public static final TagKey<Item> PIERCING = tag("weapons/piercing");
    public static final TagKey<Item> BLUNT = tag("weapons/blunt");

    private WeaponTags() {}

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ApocMedical.id(path));
    }
}
