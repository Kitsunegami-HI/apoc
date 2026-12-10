package dev.apoc.facility;

import dev.apoc.facility.military.MilitaryBlocks;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Creative mode tab grouping restricted-zone blocks, keys/keycards, and field fortifications. */
public final class FacilityCreativeTabs {
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ApocFacility.MODID);

    public static final Supplier<CreativeModeTab> FACILITY_TAB = TABS.register("facility", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.apoc_facility.facility"))
            .icon(() -> new ItemStack(FacilityItems.BUNKER_RED_KEYCARD.get()))
            .displayItems((params, output) -> {
                // Restricted-zone indestructible walls & doors
                output.accept(FacilityBlocks.REINFORCED_BUNKER_CONCRETE.get());
                output.accept(FacilityBlocks.REINFORCED_ARMOR_LINING.get());
                output.accept(FacilityBlocks.REINFORCED_FLOOR_PLATE.get());
                output.accept(FacilityBlocks.REINFORCED_CEILING_BEAM.get());
                output.accept(FacilityBlocks.REINFORCED_DOOR_FRAME.get());
                output.accept(FacilityBlocks.REINFORCED_VIEWPORT.get());
                output.accept(FacilityBlocks.REINFORCED_VENT_SEAL.get());
                output.accept(FacilityBlocks.ARMORY_GRATE_DOOR.get());
                output.accept(FacilityBlocks.VAULT_STEEL_DOOR.get());
                output.accept(FacilityBlocks.BLAST_AIRLOCK_DOOR.get());
                output.accept(FacilityBlocks.SECURITY_SHUTTER_TOP.get());
                output.accept(FacilityBlocks.SECURITY_SHUTTER.get());
                output.accept(FacilityBlocks.KEYCARD_READER.get());
                output.accept(FacilityBlocks.EMERGENCY_EXIT_BUTTON.get());

                // Keys & keycards
                output.accept(FacilityItems.STOREROOM_KEY.get());
                output.accept(FacilityItems.ARMORY_KEY.get());
                output.accept(FacilityItems.MILITARY_GREEN_KEYCARD.get());
                output.accept(FacilityItems.BASE_BLUE_KEYCARD.get());
                output.accept(FacilityItems.BUNKER_RED_KEYCARD.get());
                output.accept(FacilityItems.CONTAINMENT_PURPLE_KEYCARD.get());
                MilitaryBlocks.appendCreativeTab(output);
            })
            .build());

    private FacilityCreativeTabs() {}

    public static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
