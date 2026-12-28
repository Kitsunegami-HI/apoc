package dev.apoc.facility.kit;

import net.minecraft.world.level.block.SoundType;

/** What a block of the kit is made of: how hard it is, how well it stands a blast, how it sounds. */
public enum Stuff {
    /** A house's outer wall, plastered or tiled: a little weaker than {@code weathered_concrete}. */
    WALL(2.5f, 7.0f, SoundType.STONE),
    /** Poured to last: a viaduct, a tetrapod. */
    CONCRETE(3.0f, 8.0f, SoundType.STONE),
    ROAD(3.0f, 8.0f, SoundType.STONE),
    GRAVEL(1.0f, 2.0f, SoundType.GRAVEL),
    RUBBLE(1.5f, 4.0f, SoundType.STONE),
    CERAMIC(1.5f, 3.0f, SoundType.STONE),
    /** Tiles under deep snow: as hard as they are, but one walks on the snow. */
    SNOWY_TILE(1.5f, 3.0f, SoundType.SNOW),
    TIMBER(2.0f, 4.0f, SoundType.WOOD),
    /** Household furniture. */
    WOOD(1.2f, 3.0f, SoundType.WOOD),
    CARDBOARD(0.6f, 1.5f, SoundType.WOOD),
    PAPER(0.6f, 1.5f, SoundType.CHISELED_BOOKSHELF),
    /** Sheet metal: a shed's wall, a locker, a machine's case. */
    TIN(2.0f, 5.0f, SoundType.METAL),
    /** Beams, plates and what is bolted to the ground. */
    STEEL(3.0f, 8.0f, SoundType.METAL),
    /** A car, a boiler. */
    HULK(3.0f, 8.0f, SoundType.METAL),
    /** Small things of metal or plastic. */
    LIGHT(0.8f, 2.0f, SoundType.METAL),
    GLASS(0.8f, 2.0f, SoundType.GLASS),
    CLOTH(0.5f, 1.0f, SoundType.WOOL),
    /** Filled sacks: as {@code sandbag}. */
    SACK(1.5f, 6.0f, SoundType.SAND),
    STRAW(0.8f, 1.5f, SoundType.GRASS);

    final float hardness, blast;
    final SoundType sound;

    Stuff(float hardness, float blast, SoundType sound) {
        this.hardness = hardness;
        this.blast = blast;
        this.sound = sound;
    }
}
