package dev.apoc.meme;

import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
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
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);

    public static final DeferredItem<GunnerItem> GUNNER_ITEM = ITEMS.registerItem("dage", GunnerItem::new,
            new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC));
    public static final Supplier<EntityType<Gunner>> GUNNER = ENTITIES.register("dage",
            () -> EntityType.Builder.<Gunner>of(Gunner::new, MobCategory.MISC).sized(.6f, 1.85f)
                    .fireImmune().noSummon().clientTrackingRange(5).updateInterval(1).build("dage"));
    public static final Supplier<SoundEvent> TRACK = SOUNDS.register("dage.music", () -> SoundEvent.createVariableRangeEvent(id("dage.music")));
    public static final Supplier<SoundEvent> SHOT = SOUNDS.register("dage.shot", () -> SoundEvent.createVariableRangeEvent(id("dage.shot")));

    public static final DeferredBlock<TubBlock> TUB = BLOCKS.registerBlock("bathtub", TubBlock::new,
            BlockBehaviour.Properties.of().strength(.3f).noOcclusion().sound(SoundType.GLASS).pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<BlockItem> TUB_ITEM = ITEMS.registerSimpleBlockItem(TUB);
    public static final DeferredItem<BathBottle> COMPANION_BOTTLE = ITEMS.registerItem("companion_bathwater", BathBottle::new,
            BathBottle.specialProperties(BathBottle.COMPANION_COLOR));
    public static final DeferredItem<BathBottle> BOTTLE = ITEMS.registerItem("bathwater", BathBottle::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<BathBottle> CAT_BOTTLE = ITEMS.registerItem("cat_bathwater", BathBottle::new,
            BathBottle.specialProperties(BathBottle.CAT_COLOR));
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
        SOUNDS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(TUB_ITEM);
            if (event.getTabKey() == CreativeModeTabs.COMBAT) event.accept(GUNNER_ITEM);
        });
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToServer(SkinSample.TYPE, SkinSample.CODEC, (sample, ctx) -> sample.receive(ctx.player())));
    }
}
