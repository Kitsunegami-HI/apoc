package dev.apoc.lib.tag;

import dev.apoc.lib.ApocLib;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/**
 * The shared tags. The lib only names them; each mod fills in its own entries (and the pack the rest). Names marked
 * provisional are pending in the design doc and may change before the contracts freeze.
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
        /** Companions: on the player's side, downed rather than killed. */
        public static final TagKey<EntityType<?>> COMPANION = tag("companion");
        /** What a downed player may still interact with (apoc-medical's whitelist; provisional). */
        public static final TagKey<EntityType<?>> INTERACTABLE_WHILE_DOWNED = tag("interactable_while_downed");

        private Entities() {}

        private static TagKey<EntityType<?>> tag(String path) {
            return TagKey.create(Registries.ENTITY_TYPE, ApocLib.id(path));
        }
    }

    public static final class Blocks {
        /** What monsters and surface explosions may break, within their budgets. */
        public static final TagKey<Block> BREAKABLE = tag("breakable");
        /** What a downed player may still use (apoc-medical's whitelist; provisional). */
        public static final TagKey<Block> INTERACTABLE_WHILE_DOWNED = tag("interactable_while_downed");

        private Blocks() {}

        private static TagKey<Block> tag(String path) {
            return TagKey.create(Registries.BLOCK, ApocLib.id(path));
        }
    }

    public static final class Items {
        /** Clothing that keeps the cold out (provisional: warm_clothing or insulating is pending). */
        public static final TagKey<Item> WARM_CLOTHING = tag("warm_clothing");
        /** Relics from anomalies. */
        public static final TagKey<Item> RELIC = tag("relic");
        /** Intel: settled into permanent unlocks only by extracting with it. */
        public static final TagKey<Item> INTEL = tag("intel");
        /** What a downed player may still use (apoc-medical's whitelist; provisional). */
        public static final TagKey<Item> USABLE_WHILE_DOWNED = tag("usable_while_downed");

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

        private DamageTypes() {}

        private static TagKey<DamageType> tag(String path) {
            return TagKey.create(Registries.DAMAGE_TYPE, ApocLib.id(path));
        }
    }
}
