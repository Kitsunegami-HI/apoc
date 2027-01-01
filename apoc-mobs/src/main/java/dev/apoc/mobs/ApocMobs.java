package dev.apoc.mobs;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.anatomy.Weapon;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Throwing;
import dev.apoc.mobs.compat.GunMods;
import dev.apoc.mobs.crow.Crows;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.LureLight;
import dev.apoc.mobs.horde.HordeMix;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.kind.Blast;
import dev.apoc.mobs.kind.Breath;
import dev.apoc.mobs.kind.Instead;
import dev.apoc.mobs.kind.Scream;
import dev.apoc.mobs.kind.Smash;
import dev.apoc.mobs.kind.Spit;
import dev.apoc.mobs.kind.Strain;
import dev.apoc.mobs.kind.Tangled;
import dev.apoc.mobs.threat.AbilityLadder;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

/**
 * apoc-mobs (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocMobs.MODID)
public final class ApocMobs {
    public static final String MODID = "apoc_mobs";
    public static final Logger LOG = LogUtils.getLogger();

    public ApocMobs(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, MobsConfig.SPEC);
        InfectedTypes.register(modBus);
        LureLight.register(modBus);
        AshClot.register(modBus);
        Bandits.register(modBus);
        Crows.register(modBus);
        modBus.addListener(Throwing::register);
        MobsSounds.register(modBus);
        Tangled.register(modBus);
        Anatomies.register(modBus);
        modBus.addListener(Weapon::register);
        AbilityLadder.register();
        Blast.ALL.register();
        Spit.ALL.register();
        Breath.ALL.register();
        Scream.ALL.register();
        Smash.ALL.register();
        Strain.register();
        Instead.ALL.register();
        HordeMix.register();
        ApocServices.provide(HordeService.KEY, Hordes.SERVICE, MODID);
        GunMods.init();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
