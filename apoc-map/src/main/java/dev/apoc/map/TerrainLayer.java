package dev.apoc.map;

/**
 * The two kinds of terrain summary a client may ask for, each shard and level of detail a tile of its own:
 * <ul>
 *     <li>{@link #SURVEYED}: read from chunks that exist (the map, the landing choice, the terrain below the ark);</li>
 *     <li>{@link #ESTIMATED}: worked out from the world generator's noise for land nobody has generated or surveyed, so
 *     the terrain below the ark goes on to the horizon. Never shown as surveyed: the map leaves it out.</li>
 * </ul>
 */
public enum TerrainLayer {
    SURVEYED,
    ESTIMATED
}
