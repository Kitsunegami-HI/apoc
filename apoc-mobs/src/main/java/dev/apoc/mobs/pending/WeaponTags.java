package dev.apoc.mobs.pending;

import dev.apoc.mobs.ApocMobs;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Temporary, until the lib has item tags for kinds of melee weapon (contract request #52). Vanilla's melee is all one
 * damage type, {@code minecraft:player_attack}, sword and mace alike, so a hit's kind has to come from the weapon. These
 * live in apoc-mobs' own namespace ({@code data/apoc_mobs/tags/item/weapons/}) so nothing claims a lib name early; when the
 * lib's tags come out, the data moves there and this class goes.
 */
public final class WeaponTags {
    /** Blades: swords, axes, knives. They sever limbs. */
    public static final TagKey<Item> SLASHING = tag("weapons/slashing");
    /** Points: spears, tridents, rapiers. They go for the core. */
    public static final TagKey<Item> PIERCING = tag("weapons/piercing");
    /** Hammers, maces, clubs, shovels. They cripple but never sever. */
    public static final TagKey<Item> BLUNT = tag("weapons/blunt");

    private WeaponTags() {}

    private static TagKey<Item> tag(String path) {
        return TagKey.create(Registries.ITEM, ApocMobs.id(path));
    }
}
