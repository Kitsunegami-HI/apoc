package dev.apoc.lib.tag;

import dev.apoc.lib.ApocLib;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * The shared tags. The lib only names them; each mod fills in its own entries (and the pack the rest). The names are
 * frozen since 1.0.0: within 1.x tags are only added.
 */
public final class ApocTags {
    private ApocTags() {}

    public static final class Entities {
        /** The infected: monsters on the infection's side. They count each other as allies. */
        public static final TagKey<EntityType<?>> INFECTED = tag("infected");
        /** Elites: rare big monsters, at most one or two per region. */
        public static final TagKey<EntityType<?>> ELITE = tag("elite");
        /** Bosses: one per region at most; arena and season-end only. */
        public static final TagKey<EntityType<?>> BOSS = tag("boss");
        /** Those that leave a corpse to search, rather than drop what they have. Lib 1.10.0. */
        public static final TagKey<EntityType<?>> LEAVES_CORPSE = tag("leaves_corpse");
        /** Companions: on the player's side, downed rather than killed. */
        public static final TagKey<EntityType<?>> COMPANION = tag("companion");
        /** What a downed player may still interact with (apoc-medical's whitelist). */
        public static final TagKey<EntityType<?>> INTERACTABLE_WHILE_DOWNED = tag("interactable_while_downed");
        /** What a downed player may ride (nothing else): seats they are put in, which take them where others go. Lib 1.8.0. */
        public static final TagKey<EntityType<?>> CARRIES_DOWNED = tag("carries_downed");
        /**
         * Hostile, but dangerous to wake: companions do not open fire on one of themselves, only once ordered to or once one
         * of their squad has hurt it (a nest's core). Lib 1.41.0.
         */
        public static final TagKey<EntityType<?>> LET_BE = tag("let_be");

        private Entities() {}

        private static TagKey<EntityType<?>> tag(String path) {
            return TagKey.create(Registries.ENTITY_TYPE, ApocLib.id(path));
        }
    }

    public static final class Blocks {
        /** What monsters and surface explosions may break, within their budgets. */
        public static final TagKey<Block> BREAKABLE = tag("breakable");
        /**
         * What monsters take for a door, as they do wooden ones: closed, they path through it and break it down with no
         * more than it takes to break a door. Each has vanilla's {@code open} property, and is in {@link #BREAKABLE} too.
         * Lib 1.43.0.
         */
        public static final TagKey<Block> DOORLIKE = tag("doorlike");
        /** What a downed player may still use (apoc-medical's whitelist). */
        public static final TagKey<Block> INTERACTABLE_WHILE_DOWNED = tag("interactable_while_downed");

        private Blocks() {}

        private static TagKey<Block> tag(String path) {
            return TagKey.create(Registries.BLOCK, ApocLib.id(path));
        }
    }

    public static final class Items {
        /** Clothing that keeps the cold out. */
        public static final TagKey<Item> WARM_CLOTHING = tag("warm_clothing");
        /** Relics from anomalies. */
        public static final TagKey<Item> RELIC = tag("relic");
        /** Intel: settled into permanent unlocks only by extracting with it. */
        public static final TagKey<Item> INTEL = tag("intel");
        /** What a downed player may still use (apoc-medical's whitelist). */
        public static final TagKey<Item> USABLE_WHILE_DOWNED = tag("usable_while_downed");
        /**
         * Melee weapons by the kind of wound they deal, for hits whose damage type says nothing (every melee hit is
         * {@code minecraft:player_attack} or {@code mob_attack}): read the weapon from the damage source. Same paths as
         * the damage type tags in {@link DamageTypes}, which still cover projectiles and other typed damage. Since 1.1.0.
         */
        public static final TagKey<Item> SLASHING = tag("slashing");
        /** See {@link #SLASHING}: stabbing weapons. Since 1.1.0. */
        public static final TagKey<Item> PIERCING = tag("piercing");
        /** See {@link #SLASHING}: blunt weapons. Since 1.1.0. */
        public static final TagKey<Item> BLUNT = tag("blunt");
        /** Worn in the face slot (apoc-gear): masks, gas masks. Since 1.17.0. */
        public static final TagKey<Item> FACE_GEAR = tag("face_gear");
        /** Worn in the eye slot (apoc-gear): goggles, glasses. Since 1.17.0. */
        public static final TagKey<Item> EYE_GEAR = tag("eye_gear");
        /** Covers the face, worn on the head or the face: nothing goes in the face slot beside it. Since 1.17.0. */
        public static final TagKey<Item> COVERS_FACE = tag("covers_face");
        /** Covers the eyes, worn on the head or the face: nothing goes in the eye slot beside it. Since 1.17.0. */
        public static final TagKey<Item> COVERS_EYES = tag("covers_eyes");
        /**
         * Thin enough to wear under what covers the face or eyes (a cloth mask under a visor, glasses under a gas mask): by
         * default a face or eye piece does not go with a helmet or mask that covers it. Since 1.18.0.
         */
        public static final TagKey<Item> FITS_UNDER_VISOR = tag("fits_under_visor");

        private Items() {}

        private static TagKey<Item> tag(String path) {
            return TagKey.create(Registries.ITEM, ApocLib.id(path));
        }
    }

    /** Kinds of damage, for injuries. Fire, explosions and falls use the vanilla tags. */
    public static final class DamageTypes {
        /** Cuts: bleeding. */
        public static final TagKey<DamageType> SLASHING = tag("slashing");
        /** Stabs and bullets: bleeding, deep. */
        public static final TagKey<DamageType> PIERCING = tag("piercing");
        /** Blunt blows: fractures. */
        public static final TagKey<DamageType> BLUNT = tag("blunt");
        /** Bites: infection. */
        public static final TagKey<DamageType> BITE = tag("bite");
        /** Struck by hand, with a weapon or without: the game's own three to begin with, others' as they say. Lib 1.54.0. */
        public static final TagKey<DamageType> MELEE = tag("melee");
        /**
         * Leaves nothing to save: a player dies of it outright, never downed, and a hired companion counts as dead at once
         * rather than waiting to be rescued (crushed by an anomaly). Lib 1.42.0.
         */
        public static final TagKey<DamageType> BEYOND_RESCUE = tag("beyond_rescue");

        private DamageTypes() {}

        private static TagKey<DamageType> tag(String path) {
            return TagKey.create(Registries.DAMAGE_TYPE, ApocLib.id(path));
        }
    }

    /** Tags on kinds of data component. */
    public static final class Components {
        /**
         * What an item has other items in it by, besides the game's own container and bundle: a component whose value is an
         * {@code ItemContainerContents}, there only while something is in it ({@code dev.apoc.lib.data.Contents}). Lib 1.44.0.
         */
        public static final TagKey<DataComponentType<?>> HOLDS_ITEMS = TagKey.create(Registries.DATA_COMPONENT_TYPE, ApocLib.id("holds_items"));

        private Components() {}
    }
}
