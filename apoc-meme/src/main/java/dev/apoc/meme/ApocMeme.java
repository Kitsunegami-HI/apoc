package dev.apoc.meme;

import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(ApocMeme.MODID)
public final class ApocMeme {
    public static final String MODID = "apoc_meme";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final DeferredRegister<BlockEntityType<?>> TILES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, MODID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, MODID);

    public static final DeferredBlock<TubBlock> TUB = BLOCKS.registerBlock("bathtub", TubBlock::new,
            BlockBehaviour.Properties.of().strength(2).noOcclusion().sound(SoundType.CALCITE).pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> TUB_ITEM = ITEMS.registerSimpleBlockItem(TUB);
    public static final DeferredItem<BathBottle> BOTTLE = ITEMS.registerItem("bathwater", BathBottle::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<BathBottle> CAT_BOTTLE = ITEMS.registerItem("cat_bathwater", BathBottle::new,
            BathBottle.catProperties());
    public static final Supplier<BlockEntityType<Tub>> TANK = TILES.register("bathtub",
            () -> BlockEntityType.Builder.of(Tub::new, TUB.get()).build(null));
    public static final Supplier<EntityType<BathSeat>> SEAT = ENTITIES.register("bath_seat",
            () -> EntityType.Builder.<BathSeat>of(BathSeat::new, MobCategory.MISC).sized(.1f, .1f)
                    .noSave().noSummon().fireImmune().clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).build("bath_seat"));
    public static final Supplier<SimpleParticleType> BUBBLE = PARTICLES.register("pink_bubble", () -> new SimpleParticleType(false));

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public ApocMeme(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TILES.register(bus);
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(TUB_ITEM);
        });
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToServer(SkinSample.TYPE, SkinSample.CODEC, (sample, ctx) -> sample.receive(ctx.player())));
    }
}
