package dev.apoc.guns;

import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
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
    /** On a gun with special rounds in it: what it has in it. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Rounds>> LOADED = COMPONENTS.registerComponentType("loaded",
            type -> type.persistent(Rounds.CODEC).networkSynchronized(Rounds.STREAM_CODEC));

    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    static {
        TABS.register("rounds", () -> CreativeModeTab.builder().title(Component.translatable("itemGroup.apoc_guns.rounds"))
                .icon(() -> Loads.ammunition(ResourceLocation.fromNamespaceAndPath("tacz", "556x45"), id("armor_piercing"), 1))
                .displayItems((parameters, out) -> RoundTypes.all().keySet().stream().sorted().forEach(round -> out.acceptAll(Loads.allOf(round))))
                .build());
    }

    public ApocGuns(IEventBus modBus) {
        COMPONENTS.register(modBus);
        TABS.register(modBus);
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(RoundTypes.Payload.TYPE, RoundTypes.Payload.STREAM_CODEC, (payload, context) -> RoundTypes.Payload.received(payload)));
        modBus.addListener((FMLCommonSetupEvent event) -> Tacz.start());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
