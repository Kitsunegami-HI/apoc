package dev.apoc.companion;

import java.util.Map;
import net.minecraft.util.RandomSource;

/**
 * 千两's lines, which the lead approved on 2026-12-18 (the pack folder's {@code 方案/千两 小队台词（AGY 草稿）.md}): all of
 * them are in the lang files, each event's as {@code apoc_companion.line.senryou.<event>.<n>} and, said quietly,
 * {@code apoc_companion.line.senryou.<event>.quiet.<n>}, n from 1. {@code {clock}} and the like are left in them for the
 * game to fill in. She speaks a few of the events so far ({@link #COUNT}); the callout work adds the rest and their
 * triggers.
 */
public final class Lines {
    public static final String PREFIX = "apoc_companion.line.senryou.";
    /** Taken on; her rounds running low and out; her medicine running low; her owner changing her look. */
    public static final String RECRUITED = "recruited", LOW_AMMO = "low_ammo", OUT_OF_AMMO = "out_of_ammo", LOW_MEDS = "low_meds",
            OUTFIT_SHOP = "outfit_shop", OUTFIT_FIELD = "outfit_field";
    /** How many lines each event she speaks has. */
    static final Map<String, Integer> COUNT = Map.of(RECRUITED, 4, LOW_AMMO, 4, OUT_OF_AMMO, 4, LOW_MEDS, 4, OUTFIT_SHOP, 4, OUTFIT_FIELD, 4);

    private Lines() {}

    /** One of {@code event}'s lines, at random: its translation key. */
    public static String pick(String event, RandomSource random) {
        return PREFIX + event + "." + (1 + random.nextInt(COUNT.getOrDefault(event, 1)));
    }
}
