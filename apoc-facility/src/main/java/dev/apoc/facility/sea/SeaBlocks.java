package dev.apoc.facility.sea;

import dev.apoc.facility.kit.BigBlock;
import dev.apoc.facility.kit.BigContainerBlock;
import dev.apoc.facility.kit.BlockSet;
import dev.apoc.facility.kit.Look;
import dev.apoc.facility.kit.PropBlock;
import dev.apoc.facility.kit.Stuff;
import dev.apoc.facility.town.TownBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * What is out at sea, on open water and on ice: what floats there, what people left standing on the ice or froze into it, and
 * what their ships have aboard. Drawn by {@code tools/art/apoc_art/kits/sea.py}, round water that ends at 14 of the topmost
 * cell it fills.
 */
public final class SeaBlocks {
    public static final BlockSet SEA = new BlockSet();

    // --- What floats (2) ---
    /** Rides with the lowest of its cells in the topmost of the water; its chain hangs from under the cell of its {@code part} 0. */
    public static final DeferredBlock<BuoyBlock> NAV_BUOY = SEA.big("nav_buoy", 2, 3, 2, BuoyBlock::new, Stuff.STEEL, MapColor.COLOR_YELLOW);
    /** Searched as one, at its door; nobody gets in. {@code variant}: its door shut or open. */
    public static final DeferredBlock<BigContainerBlock> LIFEBOAT = SEA.bigContainer("lifeboat", 2, 2, 5, 11, Stuff.TIN, MapColor.TERRACOTTA_ORANGE, Look.VARIANT2);

    // --- Ice (2). No ice of the game's: no lamp melts it. The game's snow lies on neither (#minecraft:snow_layer_cannot_survive_on). ---
    public static final DeferredBlock<ClearIceBlock> CLEAR_ICE = SEA.add("clear_ice", () -> new ClearIceBlock(ice(MapColor.DEEPSLATE, 0.5f)));
    public static final DeferredBlock<ThinIceBlock> THIN_ICE = SEA.add("thin_ice", () -> new ThinIceBlock(ice(MapColor.CLAY, 0.2f)
            .forceSolidOn().isValidSpawn((state, level, pos, type) -> false).pushReaction(PushReaction.DESTROY)));

    // --- On the ice (3) ---
    public static final DeferredBlock<PropBlock> ROUTE_FLAG = SEA.loose("route_flag", false, Stuff.WOOD, MapColor.NONE, SeaLooks.FLAG);
    /** Its hose goes down in the middle of the block before its {@code part} 0: that is where the hole in the ice belongs. */
    public static final DeferredBlock<BigBlock> HAND_AIR_PUMP = SEA.big("hand_air_pump", 2, 2, 1, Stuff.STEEL, MapColor.COLOR_BROWN);
    public static final DeferredBlock<FloatLanternBlock> FLOAT_LANTERN = SEA.add("float_lantern", () -> new FloatLanternBlock("float_lantern",
            BlockSet.thing(Stuff.GLASS, MapColor.WOOD).friction(0.98f).lightLevel(state -> state.getValue(FloatLanternBlock.SAYS.property()) == SeaLooks.Lantern.LIT ? 8 : 0)));

    // --- Aboard (5) ---
    /** {@code of}: the ship, or, smaller, the port she is from. */
    public static final DeferredBlock<BigBlock> SHIP_NAME = SEA.big("ship_name", 4, 1, 1, Stuff.LIGHT, MapColor.NONE, SeaLooks.SHIP);
    /** The icebreaker's, twice as large: for her bow and her stern. */
    public static final DeferredBlock<BigBlock> SHIP_NAME_LARGE = SEA.big("ship_name_large", 8, 2, 1, Stuff.LIGHT, MapColor.NONE);
    public static final DeferredBlock<RadiatorBlock> RADIATOR = SEA.add("radiator", () -> new RadiatorBlock("radiator", BlockSet.thing(Stuff.STEEL, MapColor.SAND)));
    public static final DeferredBlock<WatertightHatchBlock> WATERTIGHT_HATCH = SEA.add("watertight_hatch",
            () -> new WatertightHatchBlock(TownBlocks.METAL_DOOR, BlockSet.thing(Stuff.STEEL, MapColor.METAL)));
    /**
     * Fuel out of a reactor. It shines, always, and that is all it does: the dose near it is a {@code radiation_source}'s. In {@code #apoc_land:hot}: the water
     * over it, up to eight blocks of it, does not freeze.
     */
    public static final DeferredBlock<FuelLatticeBlock> FUEL_LATTICE = SEA.add("fuel_lattice", () -> new FuelLatticeBlock(BlockSet.material(Stuff.STEEL, MapColor.COLOR_LIGHT_BLUE).lightLevel(state -> 15)));

    private static BlockBehaviour.Properties ice(MapColor color, float hardness) {
        return BlockBehaviour.Properties.of().mapColor(color).strength(hardness).friction(0.98f).sound(SoundType.GLASS).noOcclusion()
                .isRedstoneConductor((state, level, pos) -> false).noLootTable();
    }

    private SeaBlocks() {}
}
