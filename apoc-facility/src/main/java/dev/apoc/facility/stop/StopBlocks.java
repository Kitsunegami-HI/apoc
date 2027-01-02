package dev.apoc.facility.stop;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * What the stops of the last tram are built of. What shines there is dark until somebody has it shine: apoc-instance, at
 * midnight. Drawn by {@code tools/art/apoc_art/kits/stop.py}.
 */
public final class StopBlocks {
    public static final BlockSet STOP = new BlockSet();
    /** How bright the lamps are, and the tube in the shelter. */
    private static final int LAMP = 14, TUBE = 12;
    /** The cell of the shelter its tube is in. */
    public static final int TUBED = 32;

    /** Sleepers that look out of the water, over a block of which it stands. */
    public static final DeferredBlock<BigBlock> RAIL_TRACK_WATER = STOP.big("rail_track_water", 3, 1, 1, Stuff.STEEL, MapColor.WOOD);
    /** Its front to the track. */
    public static final DeferredBlock<PropBlock> PLATFORM_EDGE = STOP.prop("platform_edge", Stuff.CONCRETE, MapColor.STONE);
    public static final DeferredBlock<BigBlock> TRAM_SHELTER = STOP.big("tram_shelter", 5, 4, 3,
            (id, w, h, d, of) -> new BigBlock(id, w, h, d, Look.LIT, of.lightLevel(s -> lit(s) && cell(s) == TUBED ? TUBE : 0)), Stuff.WOOD, MapColor.TERRACOTTA_GREEN);
    /** Its name: three that are in the world, three that are not, and one nobody can read. */
    public static final DeferredBlock<BigBlock> TRAM_STOP_BOARD = STOP.big("tram_stop_board", 2, 2, 1, Stuff.TIN, MapColor.QUARTZ, Look.STOP);
    public static final DeferredBlock<PropBlock> PLATFORM_LAMP_POST = STOP.prop("platform_lamp_post", Stuff.STEEL, MapColor.COLOR_GREEN);
    public static final DeferredBlock<PropBlock> PLATFORM_LAMP = STOP.add("platform_lamp",
            () -> new PropBlock("platform_lamp", false, Look.LIT, BlockSet.thing(Stuff.STEEL, MapColor.COLOR_GREEN).lightLevel(s -> lit(s) ? LAMP : 0)));
    public static final DeferredBlock<BigBlock> CORNER_MIRROR = STOP.big("corner_mirror", 1, 3, 1, Stuff.STEEL, MapColor.COLOR_ORANGE);

    // --- The wire: it hangs in the fifth block over the track, the beam lies in the seventh. ---
    public static final DeferredBlock<PropBlock> CATENARY_POST = STOP.prop("catenary_post", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> CATENARY_BEAM = STOP.prop("catenary_beam", Stuff.STEEL, MapColor.METAL);
    public static final DeferredBlock<PropBlock> CATENARY_HANGER = STOP.loose("catenary_hanger", false, Stuff.LIGHT, MapColor.NONE);
    /** So many blocks past the last mast. */
    public static final DeferredBlock<PropBlock> CONTACT_WIRE = STOP.loose("contact_wire", false, Stuff.LIGHT, MapColor.NONE, Look.SPAN);

    /** Of a cherry tree, on the ground or on the water. */
    public static final DeferredBlock<PropBlock> FALLEN_PETALS = STOP.add("fallen_petals",
            () -> new PropBlock("fallen_petals", false, Look.FLOATS, BlockSet.plant().mapColor(MapColor.NONE).noCollission()));

    private static boolean lit(BlockState state) {
        return state.getValue(BlockStateProperties.LIT);
    }

    /** Which cell of a thing of several {@code state} is. Asked while the block is still being made: by the property's name, for it is not known yet. */
    public static int cell(BlockState state) {
        return state.getValues().entrySet().stream().filter(e -> e.getKey().getName().equals("part")).map(e -> (Integer) e.getValue()).findFirst().orElse(-1);
    }

    private StopBlocks() {}
}
