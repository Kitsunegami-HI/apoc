package dev.apoc.medical;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.client.BodyHud;
import dev.apoc.medical.client.DrugHands;
import dev.apoc.medical.client.GeigerDial;
import dev.apoc.medical.compat.tacz.TaczCompat;
import dev.apoc.medical.drug.DrugSounds;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.UseClock;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.miasma.LampFuel;
import dev.apoc.medical.miasma.MiasmaProtection;
import dev.apoc.medical.temperature.Temperature;
import dev.apoc.medical.infection.Biting;
import dev.apoc.medical.injury.InjuryConditions;
import dev.apoc.medical.injury.Limbs;
import dev.apoc.medical.injury.Repair;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.radiation.Geiger;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * apoc-medical (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocMedical.MODID)
public final class ApocMedical {
    public static final String MODID = "apoc_medical";

    public ApocMedical(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, MedicalConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, MedicalClientConfig.SPEC);
        Bodies.register(modBus);
        MedicalItems.register(modBus);
        Repair.register(modBus);
        DrugSounds.register(modBus);
        Suffering.register(modBus);
        Limbs.register(modBus);
        Severed.register(modBus);
        InjuryConditions.register(modBus);
        Biting.register(modBus);
        UseClock.register(modBus);
        Geiger.register(modBus);
        modBus.addListener(BodySync::register);
        modBus.addListener(Temperature::register);
        modBus.addListener(MiasmaProtection::register);
        modBus.addListener(LampFuel::register);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            modBus.addListener(BodyHud::register);
            modBus.addListener(BodyHud::registerReload);
            modBus.addListener(DrugHands::registerExtensions);
            modBus.addListener(GeigerDial::register);
            modBus.addListener(GeigerDial::setup);
        }
        if (ModList.get().isLoaded("tacz")) {
            TaczCompat.register();
            if (FMLEnvironment.dist == Dist.CLIENT) dev.apoc.medical.compat.tacz.TaczClientCompat.register();
        }
        ApocServices.provide(MedicalApi.KEY, new MedicalService(), MODID);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
