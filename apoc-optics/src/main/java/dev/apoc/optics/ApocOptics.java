package dev.apoc.optics;

import com.mojang.serialization.Codec;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.LampQuery;
import dev.apoc.lib.service.MountQuery;
import dev.apoc.optics.device.Carried;
import dev.apoc.optics.device.DeviceItem;
import dev.apoc.optics.device.FlashlightItem;
import dev.apoc.optics.device.HeadDeviceItem;
import dev.apoc.optics.device.Kind;
import dev.apoc.optics.device.Mounted;
import dev.apoc.optics.device.Switches;
import dev.apoc.optics.device.WeaponLightItem;
import java.util.List;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-optics (working name): nights that are dark, and what to see by. What one sees is drawn by the embedded apoc-fx;
 * of the other apoc mods it needs none but that and apoc-lib.
 */
@Mod(ApocOptics.MODID)
public final class ApocOptics {
    public static final String MODID = "apoc_optics";

    private static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MODID);

    /** On a device: how much of its battery's charge is left, 0–1. One without this is full. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Float>> CHARGE = COMPONENTS.registerComponentType("charge",
            type -> type.persistent(Codec.floatRange(0, 1)).networkSynchronized(ByteBufCodecs.FLOAT));
    /** On a device: whether it is on. One without this is off. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Boolean>> ON = COMPONENTS.registerComponentType("on",
            type -> type.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    /** On a helmet or a gun: the device mounted on it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Mounted>> MOUNTED = COMPONENTS.registerComponentType("mounted",
            type -> type.persistent(Mounted.CODEC).networkSynchronized(Mounted.STREAM_CODEC));

    /** What charges a device. */
    public static final TagKey<Item> BATTERIES = TagKey.create(Registries.ITEM, id("batteries"));
    /** The guns a weapon light can be mounted on. */
    public static final TagKey<Item> TAKES_WEAPON_LIGHT = TagKey.create(Registries.ITEM, id("takes_weapon_light"));

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    public static final DeferredItem<DeviceItem> FLASHLIGHT = ITEMS.register("flashlight", () -> new FlashlightItem(20, fx("torch")));
    public static final DeferredItem<DeviceItem> HEADLAMP = head("headlamp", Kind.LAMP, 20);
    public static final DeferredItem<DeviceItem> WEAPON_LIGHT = ITEMS.register("weapon_light", () -> new WeaponLightItem(20, fx("weapon_light")));
    public static final DeferredItem<DeviceItem> OLD_MONOCULAR = head("old_monocular", Kind.GOGGLES, 10);
    public static final DeferredItem<DeviceItem> OLD_BINOCULAR = head("old_binocular", Kind.GOGGLES, 10);
    public static final DeferredItem<DeviceItem> NEW_BINOCULAR = head("new_binocular", Kind.GOGGLES, 12);
    public static final DeferredItem<DeviceItem> QUAD = head("quad", Kind.GOGGLES, 12);
    public static final DeferredItem<DeviceItem> WHITE_PHOSPHOR = head("white_phosphor", Kind.GOGGLES, 15);
    public static final DeferredItem<DeviceItem> THERMAL = head("thermal", Kind.GOGGLES, 6);
    /** Every device, from the cheapest to the best. */
    public static final List<DeferredItem<DeviceItem>> DEVICES = List.of(FLASHLIGHT, HEADLAMP, WEAPON_LIGHT, OLD_MONOCULAR, OLD_BINOCULAR, NEW_BINOCULAR, QUAD, WHITE_PHOSPHOR, THERMAL);

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    static {
        TABS.register("devices", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_optics.devices"))
                .icon(() -> QUAD.toStack())
                .displayItems((parameters, out) -> DEVICES.forEach(out::accept))
                .build());
    }

    public ApocOptics(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, OpticsConfig.SPEC);
        ApocServices.provide(LampQuery.KEY, Carried::lit, MODID);
        ApocServices.provide(MountQuery.KEY, ApocOptics::mounted, MODID);
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToServer(Switches.Payload.TYPE, Switches.Payload.STREAM_CODEC, (payload, context) -> Switches.pressed(context.player(), payload.kind())));
    }

    /** What is mounted on {@code stack} (lib's {@link MountQuery}): the device, or nothing. */
    static ItemStack mounted(ItemStack stack) {
        Mounted mounted = stack.get(MOUNTED);
        return mounted == null ? ItemStack.EMPTY : mounted.device();
    }

    /** One for the head, with the view of apoc-fx that has its name. */
    private static DeferredItem<DeviceItem> head(String name, Kind kind, int minutes) {
        return ITEMS.register(name, () -> new HeadDeviceItem(kind, minutes, fx(name)));
    }

    private static ResourceLocation fx(String view) {
        return ResourceLocation.fromNamespaceAndPath("apoc_fx", view);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
