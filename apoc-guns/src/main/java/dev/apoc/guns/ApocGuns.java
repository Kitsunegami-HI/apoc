package dev.apoc.guns;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.apoc.guns.armour.ArmourItem;
import dev.apoc.guns.armour.ArmourKitItem;
import dev.apoc.guns.armour.Armours;
import dev.apoc.guns.armour.Pattern;
import dev.apoc.guns.bench.BenchBlockEntity;
import dev.apoc.guns.bench.BenchMenu;
import dev.apoc.guns.bench.ReloadingBenchBlock;
import dev.apoc.guns.bench.Tier;
import dev.apoc.guns.magazine.FeedData;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.severing.Severings;
import dev.apoc.guns.tacz.Fills;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Loudness;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.guns.throwable.Grenades;
import dev.apoc.guns.wear.Jams;
import dev.apoc.guns.wear.Repairs;
import dev.apoc.guns.wear.Wear;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.GunshotLoudness;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Unit;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-guns (working name). It adds to Timeless and Classics Zero, which it cannot do without, by its events and a few
 * hooks ({@link Tacz}); of the other apoc mods it needs none but the embedded apoc-lib.
 */
@Mod(ApocGuns.MODID)
public final class ApocGuns {
    public static final String MODID = "apoc_guns";

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MODID);

    /** On ammunition: which special round it is. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ResourceLocation>> ROUND = COMPONENTS.registerComponentType("round",
            type -> type.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));
    /** On ammunition: who pressed it, by hand. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> MADE_BY = COMPONENTS.registerComponentType("made_by",
            type -> type.persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8));
    /** On a gun with special rounds in it: what it has in it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Rounds>> LOADED = COMPONENTS.registerComponentType("loaded",
            type -> type.persistent(Rounds.CODEC).networkSynchronized(Rounds.STREAM_CODEC));

    /** On a magazine: which one it is. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Magazine>> WHICH = COMPONENTS.registerComponentType("magazine",
            type -> type.persistent(Magazine.CODEC).networkSynchronized(Magazine.STREAM_CODEC));
    /** On a gun: how big a magazine it has in it, or {@code none}. One without this is as TaCZ made it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Optional<Magazine.Size>>> INSERTED = COMPONENTS.registerComponentType("inserted",
            type -> type.persistent(Codec.either(Magazine.Size.CODEC, Codec.STRING.validate(none -> none.equals("none") ? DataResult.success(none) : DataResult.error(() -> "No such size: " + none)))
                            .xmap(size -> size.left(), size -> size.<Either<Magazine.Size, String>>map(Either::left).orElseGet(() -> Either.right("none"))))
                    .networkSynchronized(ByteBufCodecs.optional(Magazine.Size.STREAM_CODEC)));

    /** On a gun: how worn it is. One without this is new. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Wear>> WEAR = COMPONENTS.registerComponentType("wear",
            type -> type.persistent(Wear.CODEC).networkSynchronized(Wear.STREAM_CODEC));
    /** On a gun: it has jammed. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> JAMMED = COMPONENTS.registerComponentType("jammed",
            type -> type.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));
    /** On a camouflage or patterned armour piece: its pattern ({@link Pattern}). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PATTERN = COMPONENTS.registerComponentType("pattern",
            type -> type.persistent(Pattern.CODEC).networkSynchronized(Pattern.STREAM_CODEC));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final Map<Tier, DeferredBlock<ReloadingBenchBlock>> BENCHES = new EnumMap<>(Tier.class);

    static {
        for (Tier tier : Tier.values()) {
            BlockBehaviour.Properties properties = tier == Tier.WOODEN ? BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5F).sound(SoundType.WOOD)
                    : BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5F).sound(SoundType.METAL);
            BENCHES.put(tier, BLOCKS.registerBlock(tier.block(), p -> new ReloadingBenchBlock(tier, p), properties.noOcclusion()));
        }
    }

    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MODID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BenchBlockEntity>> BENCH_ENTITY = BLOCK_ENTITIES.register("reloading_bench",
            () -> BlockEntityType.Builder.of(BenchBlockEntity::new, BENCHES.values().stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MODID);
    public static final DeferredHolder<MenuType<?>, MenuType<BenchMenu>> BENCH_MENU = MENUS.register("reloading_bench", () -> IMenuTypeExtension.create(BenchMenu::new));

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredItem<MagazineItem> MAGAZINE = ITEMS.register("magazine", MagazineItem::new);
    /** Helmets and body armour; against bullets as their class says (data, {@code apoc_guns/armour}). */
    public static final List<DeferredItem<ArmourItem>> ARMOUR = List.of(
            armour("bump_helmet", ArmorItem.Type.HELMET, 1),
            armour("riot_helmet", ArmorItem.Type.HELMET, 2),
            armour("steel_helmet", ArmorItem.Type.HELMET, 2),
            armour("kevlar_helmet", ArmorItem.Type.HELMET, 2),
            armour("press_helmet", ArmorItem.Type.HELMET, 2),
            armour("6b47_helmet", ArmorItem.Type.HELMET, 3),
            armour("combat_helmet", ArmorItem.Type.HELMET, 3),
            armour("exfil_helmet", ArmorItem.Type.HELMET, 3),
            armour("mich_helmet", ArmorItem.Type.HELMET, 3),
            armour("zsh_helmet", ArmorItem.Type.HELMET, 3),
            armour("bastion_helmet", ArmorItem.Type.HELMET, 3),
            armour("altyn_helmet", ArmorItem.Type.HELMET, 4),
            armour("maska_helmet", ArmorItem.Type.HELMET, 4),
            armour("soft_vest", ArmorItem.Type.CHESTPLATE, 3),
            armour("module_3m", ArmorItem.Type.CHESTPLATE, 2),
            armour("6b2_vest", ArmorItem.Type.CHESTPLATE, 4),
            armour("police_vest", ArmorItem.Type.CHESTPLATE, 4),
            armour("press_vest", ArmorItem.Type.CHESTPLATE, 3),
            armour("6b23_armor", ArmorItem.Type.CHESTPLATE, 5),
            armour("jpc_carrier", ArmorItem.Type.CHESTPLATE, 4),
            armour("plate_carrier", ArmorItem.Type.CHESTPLATE, 5),
            armour("6b45_armor", ArmorItem.Type.CHESTPLATE, 5),
            armour("slick_carrier", ArmorItem.Type.CHESTPLATE, 4),
            armour("iotv_armor", ArmorItem.Type.CHESTPLATE, 6),
            armour("heavy_armor", ArmorItem.Type.CHESTPLATE, 6),
            armour("ushanka_hat", ArmorItem.Type.HELMET, 0),
            armour("tactical_cap", ArmorItem.Type.HELMET, 0),
            armour("backwards_cap", ArmorItem.Type.HELMET, 0),
            armour("blue_beret", ArmorItem.Type.HELMET, 0),
            armour("red_beret", ArmorItem.Type.HELMET, 0),
            armour("ghillie_hood", ArmorItem.Type.HELMET, 0),
            armour("ghillie_jacket", ArmorItem.Type.CHESTPLATE, 0),
            armour("ghillie_pants", ArmorItem.Type.LEGGINGS, 0),
            armour("ghillie_boots", ArmorItem.Type.BOOTS, 0),
            armour("combat_pants_black", ArmorItem.Type.LEGGINGS, 2),
            armour("combat_pants_tan", ArmorItem.Type.LEGGINGS, 2),
            armour("combat_pants_emr", ArmorItem.Type.LEGGINGS, 2),
            armour("police_pants_navy", ArmorItem.Type.LEGGINGS, 2),
            armour("gorka_pants", ArmorItem.Type.LEGGINGS, 2),
            armour("tactical_jeans", ArmorItem.Type.LEGGINGS, 1),
            armour("tracksuit_pants", ArmorItem.Type.LEGGINGS, 0),
            armour("combat_boots_black", ArmorItem.Type.BOOTS, 2),
            armour("combat_boots_tan", ArmorItem.Type.BOOTS, 2),
            armour("jungle_boots", ArmorItem.Type.BOOTS, 1),
            armour("work_boots", ArmorItem.Type.BOOTS, 0),
            armour("tactical_sneakers", ArmorItem.Type.BOOTS, 0),
            armour("black_fox_helmet", ArmorItem.Type.HELMET, 4),
            armour("black_fox_armor", ArmorItem.Type.CHESTPLATE, 6),
            armour("kirara_helmet", ArmorItem.Type.HELMET, 4),
            armour("kirara_armor", ArmorItem.Type.CHESTPLATE, 5),
            armour("red_phosphorus_6b23", ArmorItem.Type.CHESTPLATE, 5),
            armour("juggernaut_plate_helmet", ArmorItem.Type.HELMET, 5),
            armour("juggernaut_plate_armor", ArmorItem.Type.CHESTPLATE, 7),
            armour("sniper_hood", ArmorItem.Type.HELMET, 2),
            armour("sniper_cloak", ArmorItem.Type.CHESTPLATE, 4),
            armour("juggernaut_plate_pants", ArmorItem.Type.LEGGINGS, 3),
            armour("juggernaut_plate_boots", ArmorItem.Type.BOOTS, 2),
            armour("sniper_pants", ArmorItem.Type.LEGGINGS, 2),
            armour("nikita_skull_mask", ArmorItem.Type.HELMET, 3),
            armour("nikita_assault_carrier", ArmorItem.Type.CHESTPLATE, 5),
            armour("vyacheslav_bandana", ArmorItem.Type.HELMET, 0),
            armour("vyacheslav_grenadier_armor", ArmorItem.Type.CHESTPLATE, 6),
            armour("anton_recon_boonie", ArmorItem.Type.HELMET, 2),
            armour("anton_recon_carrier", ArmorItem.Type.CHESTPLATE, 4));

    /** Biome camouflage patterns shared by Ghillie and Hunter Sniper pieces; plain stacks are woodland. */
    public static final List<String> BIOME_PATTERNS = List.of("desert", "snow");
    public static final Set<String> PATTERNED_ARMOUR = Set.of(
            "ghillie_hood", "ghillie_jacket", "ghillie_pants", "ghillie_boots",
            "sniper_hood", "sniper_cloak", "sniper_pants");

    /** Every plain and biome-patterned armour stack in deterministic display order. */
    public static List<ItemStack> allArmourStacks() {
        List<ItemStack> stacks = new ArrayList<>();
        for (DeferredItem<ArmourItem> item : ARMOUR) {
            stacks.add(item.toStack());
            if (PATTERNED_ARMOUR.contains(item.getId().getPath())) {
                for (String pattern : BIOME_PATTERNS) {
                    stacks.add(Pattern.in(item.toStack(), pattern));
                }
            }
        }
        return List.copyOf(stacks);
    }

    /** Mends the armour worn while held in use ({@link ArmourKitItem}). */
    public static final DeferredItem<ArmourKitItem> ARMOUR_KIT = ITEMS.registerItem("armor_repair_kit", ArmourKitItem::new);

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);
    /** A bullet the armour stopped. */
    public static final DeferredHolder<SoundEvent, SoundEvent> ARMOUR_STOPPED = SOUNDS.register("armor.stopped",
            () -> SoundEvent.createVariableRangeEvent(id("armor.stopped")));

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    static {
        BENCHES.values().forEach(ITEMS::registerSimpleBlockItem);
        TABS.register("rounds", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_guns.rounds"))
                .icon(() -> Loads.ammunition(ResourceLocation.fromNamespaceAndPath("tacz", "556x45"), Round.of(id("armor_piercing")), 1))
                .displayItems((parameters, out) -> {
                    BENCHES.values().forEach(out::accept);
                    Magazines.capacities().all().stream().sorted(Comparator.comparing(m -> m.family().ammo() + m.family().kind() + m.size().ordinal()))
                            .forEach(m -> out.accept(MagazineItem.of(m, Rounds.ordinary(Magazines.capacities().holds(m)))));
                    RoundTypes.all().keySet().stream().sorted().forEach(round -> out.acceptAll(Loads.allOf(round)));
                })
                .build());
        TABS.register("armor", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_guns.armor"))
                .icon(() -> new ItemStack(ARMOUR.get(20).get()))
                .displayItems((parameters, out) -> {
                    allArmourStacks().forEach(out::accept);
                    out.accept(ARMOUR_KIT);
                })
                .build());
    }

    private static DeferredItem<ArmourItem> armour(String name, ArmorItem.Type type, int armour) {
        return ITEMS.registerItem(name, properties -> new ArmourItem(type, armour, properties));
    }

    private static void registerArmourAliases() {
        for (String biome : List.of("woodland", "snow", "desert")) {
            for (String slot : List.of("hood", "jacket", "pants", "boots")) {
                ITEMS.addAlias(id("ghillie_" + biome + "_" + slot), id("ghillie_" + slot));
            }
        }
        ITEMS.addAlias(id("highland_sniper_hood"), id("sniper_hood"));
        ITEMS.addAlias(id("highland_sniper_cloak"), id("sniper_cloak"));
        ITEMS.addAlias(id("highland_hunter_pants"), id("sniper_pants"));
    }

    public ApocGuns(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, GunsConfig.SPEC);
        // What other mods ask of guns: how worn one is, and how loud a shot was, by its round (lib 1.21.0); and what they
        // load guns with (lib 1.22.0); and how well a shot takes a limb off (lib 1.54.0).
        ApocServices.provide(GunWear.KEY, new Wears(), MODID);
        ApocServices.provide(GunshotLoudness.KEY, new Loudness(), MODID);
        ApocServices.provide(GunRounds.KEY, new Fills(), MODID);
        ApocServices.provide(Severing.Shot.KEY, new Severings(), MODID);
        GunConditions.register(modBus);
        COMPONENTS.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        ArmourItem.register(modBus);
        registerArmourAliases();
        ITEMS.register(modBus);
        Grenades.register(modBus);
        SOUNDS.register(modBus);
        TABS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(RoundTypes.Payload.TYPE, RoundTypes.Payload.STREAM_CODEC, (payload, context) -> RoundTypes.Payload.received(payload))
                .playToClient(FeedData.Payload.TYPE, FeedData.Payload.STREAM_CODEC, (payload, context) -> FeedData.Payload.received(payload))
                .playToClient(Armours.Payload.TYPE, Armours.Payload.STREAM_CODEC, (payload, context) -> Armours.Payload.received(payload))
                .playToClient(Repairs.Payload.TYPE, Repairs.Payload.STREAM_CODEC, (payload, context) -> Repairs.Payload.received(payload))
                .playToServer(Jams.Payload.TYPE, Jams.Payload.STREAM_CODEC, (payload, context) -> Jams.clear((ServerPlayer) context.player()))
                .playToServer(Magazines.TakeOut.TYPE, Magazines.TakeOut.STREAM_CODEC, (payload, context) -> Magazines.TakeOut.handle((ServerPlayer) context.player())));
        modBus.addListener((FMLCommonSetupEvent event) -> Tacz.start());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
