package dev.apoc.raid.search;

import dev.apoc.raid.ApocRaid;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * How good a find is: how long it takes to reveal while searching (0.5 to 5.5 seconds), the colour it shows in, and how much
 * it depletes a region. The item tags {@code #apoc_raid:quality/<name>} decide first, the best tag winning; an item in
 * none of them goes by its vanilla rarity (common, uncommon, rare, epic; enchanting raises it as vanilla does).
 */
public enum Quality {
    COMMON("common", 10, 0xFFFFFF, 1),
    UNCOMMON("uncommon", 20, 0x55FF55, 2),
    RARE("rare", 40, 0x55AAFF, 4),
    EPIC("epic", 60, 0xC266FF, 8),
    LEGENDARY("legendary", 85, 0xFFAA00, 16),
    MYTHIC("mythic", 110, 0xFF3344, 32);

    private final String name;
    private final int ticks;
    private final int color;
    private final int value;
    private final TagKey<Item> tag;

    Quality(String name, int ticks, int color, int value) {
        this.name = name;
        this.ticks = ticks;
        this.color = color;
        this.value = value;
        this.tag = TagKey.create(Registries.ITEM, ApocRaid.id("quality/" + name));
    }

    public String serializedName() {
        return name;
    }

    /** Ticks to reveal one stack of this quality, before the container's and the config's speed. */
    public int ticks() {
        return ticks;
    }

    /** RGB. */
    public int color() {
        return color;
    }

    /** What one stack counts towards a region's depletion (doubling with each step up). */
    public int value() {
        return value;
    }

    /** {@code #apoc_raid:quality/<name>}: items of this quality whatever their rarity. */
    public TagKey<Item> tag() {
        return tag;
    }

    public static Quality of(ItemStack stack) {
        Quality[] all = values();
        for (int i = all.length - 1; i > 0; i--) {
            if (stack.is(all[i].tag)) return all[i];
        }
        if (stack.is(COMMON.tag)) return COMMON;
        return switch (stack.getRarity()) {
            case COMMON -> COMMON;
            case UNCOMMON -> UNCOMMON;
            case RARE -> RARE;
            // EPIC, and rarities other mods add beyond it.
            default -> EPIC;
        };
    }
}
