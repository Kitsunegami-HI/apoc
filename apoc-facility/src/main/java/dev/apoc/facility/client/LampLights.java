package dev.apoc.facility.client;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.TallPowerBlock;
import dev.apoc.facility.sea.BuoyBlock;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.stop.StopBlocks;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.fx.client.light.Flicker;
import dev.apoc.fx.client.light.LocalLight;
import dev.apoc.fx.client.light.LocalLights;
import java.util.function.Predicate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** The lamps' light, as apoc-fx draws it: a beacon's is red, a broken lamp's flickers. */
@EventBusSubscriber(modid = ApocFacility.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LampLights {
    private LampLights() {}

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            lamp(MilitaryBlocks.EMERGENCY_BEACON.get(), 0xFF3020, 0.92f, 0.6f);
            lamp(MilitaryBlocks.INDUSTRIAL_LAMP.get(), 0xFFFFFF, 0, 0);
            lamp(MilitaryBlocks.FLOODLIGHT.get(), 0xFFFFFF, 0, 0);
            lamp(MedicalBlocks.CLEANROOM_LIGHT_PANEL.get(), 0xE8FAFF, 0.18f, 0.15f);
            lamp(MedicalBlocks.BIO_SPECIMEN_TANK.get(), 0x20F0D8, 0.78f, 0.55f);
            lamp(MedicalBlocks.XRAY_LIGHTBOX.get(), 0xB8ECFF, 0.45f, 0.25f);
            lamp(CommercialBlocks.MALL_CEILING_LIGHT.get(), 0xFFF4DC, 0.14f, 0.14f);
            // A machine is one lamp, not two: its upper half, where the lit front and shelves are.
            Predicate<BlockState> upper = state -> state.getValue(TallPowerBlock.HALF) == DoubleBlockHalf.UPPER;
            lamp(CommercialBlocks.DISPLAY_COOLER.get(), 0xD4F4FF, 0.30f, 0.22f, upper);
            lamp(CommercialBlocks.VENDING_MACHINE.get(), 0xFFE0B8, 0.38f, 0.25f, upper);
            lamp(CommercialBlocks.MALL_NEON_SIGN.get(), 0xFF70A8, 0.72f, 0.50f);
            lamp(CommercialBlocks.ATM_KIOSK.get(), 0x60E8B8, 0.42f, 0.28f);
            lamp(CoastalBlocks.LIGHTHOUSE_BEACON_LAMP.get(), 0xFFE898, 0.25f, 0.45f);
            lamp(CoastalBlocks.PORT_WARNING_STROBE.get(), 0xFFA820, 0.75f, 0.50f);
            lamp(InteriorBlocks.HIGH_BAY_LAMP.get(), 0xFFF0D0, 0.20f, 0.20f);
            lamp(InteriorBlocks.PACHINKO_MACHINE.get(), 0xFFC890, 0.42f, 0.28f, upper);
            lamp(TownBlocks.BARBER_POLE.get(), 0xFFEFDC, 0.20f, 0.30f);
            lamp(WildBlocks.GAS_LAMP.get(), 0xFFD49A, 0.34f, 0.40f, upper);
            // Its lamp stands where four blocks meet: a quarter of its haze round the middle of each.
            LocalLights.register(SeaBlocks.NAV_BUOY.get(), state -> BuoyBlock.isRoundTheLamp(state) ? new LocalLight(0xFFB040, 0.35f, BuoyBlock.LIGHT, Flicker.STEADY, 0.22f) : null);
            LocalLights.register(StopBlocks.PLATFORM_LAMP.get(), state -> state.getLightEmission() == 0 ? null : new LocalLight(0xFFD9A0, 0.30f, state.getLightEmission(), Flicker.STEADY, 0.35f));
            LocalLights.register(StopBlocks.TRAM_SHELTER.get(), state -> state.getLightEmission() == 0 ? null : new LocalLight(0xEAF6E4, 0.16f, state.getLightEmission(), Flicker.STEADY, 0.18f));
            LocalLights.register(SeaBlocks.FLOAT_LANTERN.get(), state -> {
                int reach = state.getLightEmission();
                return reach == 0 ? null : new LocalLight(0xFFC070, 0.20f, reach, Flicker.STEADY, 0.35f);
            });
            // Blue near it and no further, or by day a whole deck would be blue over it. No haze round each: there are ninety in a heap.
            LocalLights.register(SeaBlocks.FUEL_LATTICE.get(), state -> new LocalLight(0x58B4FF, 0.36f, 9, Flicker.STEADY, 0));
            // One of its two lamps is lit all the while it rings: the light on the ground stays, they blink over it (CrossingLamps).
            for (Block signal : new Block[] {TownBlocks.LEVEL_CROSSING_SIGNAL.get(), LandBlocks.LEVEL_CROSSING_SIGNAL_SNOW.get()}) LocalLights.register(signal, state -> {
                int reach = state.getLightEmission();
                return reach == 0 ? null : new LocalLight(0xFF2C1A, reach < 10 ? 0.6f : 0.78f, reach, Flicker.STEADY, 0.3f);
            });
            LocalLights.register(MilitaryBlocks.RAIL_MOTOR.get(), state -> {
                int reach = state.getLightEmission();
                return reach == 0 ? null : new LocalLight(0x40FF78, 0.50f, reach, Flicker.STEADY, 0.30f);
            });
        });
    }

    private static void lamp(Block block, int color, float tint, float glow) {
        lamp(block, color, tint, glow, state -> true);
    }

    private static void lamp(Block block, int color, float tint, float glow, Predicate<BlockState> lights) {
        LocalLights.register(block, state -> {
            int reach = state.getLightEmission();
            boolean broken = state.getValue(PowerState.STATE) == PowerState.BROKEN;
            return reach == 0 || !lights.test(state) ? null : new LocalLight(color, tint, reach, broken ? Flicker.FAULTY : Flicker.STEADY, broken ? Math.max(glow, 0.2f) : glow);
        });
    }
}
