package dev.apoc.trade.senryou;

import dev.apoc.trade.ApocTrade;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * 千両屋 (Senryō-ya, 千两屋), the shopkeeper's truck, and the fixtures of its stall. They come only with the structure
 * template {@code apoc_trade:senryou_ya} and have no items. Like the ark's fixtures, nobody breaks them in survival,
 * pistons do not move them, explosions leave them, nothing drops from them and nothing spawns on them; none of their
 * models fills its block, so they hide none of the faces next to them ({@code noOcclusion}).
 */
public final class SenryouBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocTrade.MODID);

    public static final DeferredBlock<SenryouTruckBlock> TRUCK = BLOCKS.register("senryou_truck",
            () -> new SenryouTruckBlock(fixture(MapColor.COLOR_YELLOW, SoundType.METAL).isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false).isViewBlocking((s, l, p) -> false)));
    /** On the counter, beckoning. */
    public static final DeferredBlock<ManekiNekoBlock> MANEKI_NEKO = BLOCKS.register("maneki_neko",
            () -> new ManekiNekoBlock(fixture(MapColor.SNOW, SoundType.DECORATED_POT)));
    /** Cloth: one walks through it. */
    public static final DeferredBlock<NorenBlock> NOREN = BLOCKS.register("noren",
            () -> new NorenBlock(fixture(MapColor.COLOR_CYAN, SoundType.WOOL).noCollission()));
    public static final DeferredBlock<ChochinBlock> CHOCHIN = BLOCKS.register("chochin",
            () -> new ChochinBlock(fixture(MapColor.COLOR_RED, SoundType.WOOL).lightLevel(s -> 13)));
    public static final DeferredBlock<CrystalLanternBlock> CRYSTAL_LANTERN = BLOCKS.register("crystal_lantern",
            () -> new CrystalLanternBlock(fixture(MapColor.DIAMOND, SoundType.LANTERN).lightLevel(s -> 15)));

    private SenryouBlocks() {}

    private static BlockBehaviour.Properties fixture(MapColor colour, SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(colour).strength(-1f, 3_600_000f).sound(sound).pushReaction(PushReaction.BLOCK)
                .noLootTable().noOcclusion().isValidSpawn((s, l, p, type) -> false);
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
    }
}
