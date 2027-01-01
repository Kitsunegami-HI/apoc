package dev.apoc.mobs;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-mobs' sound events. Each is its own event, so a resource pack can give it its own sounds (design doc, art: ash
 * cracking, hollow whispers, the core's hum); until then {@code sounds.json} points them at vanilla ones.
 */
public final class MobsSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMobs.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> RAY_FLAP = sound("entity.ray.flap");
    public static final DeferredHolder<SoundEvent, SoundEvent> RAY_MOAN = sound("entity.ray.moan");
    public static final DeferredHolder<SoundEvent, SoundEvent> RAY_DEATH = sound("entity.ray.death");

    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_AMBIENT = sound("entity.infected.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_HURT = sound("entity.infected.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_DEATH = sound("entity.infected.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_STEP = sound("entity.infected.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_ATTACK = sound("entity.infected.attack");
    /** A hit on the core: it rings. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CORE_HIT = sound("entity.infected.core_hit");
    /** The core breaking. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CORE_SHATTER = sound("entity.infected.core_shatter");
    /** A limb cut off: crystal snapping. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SEVER = sound("entity.infected.sever");
    /** A head, a limb or the whole body blown to ash and splinters. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BURST = sound("entity.infected.burst");
    /** A fuse burning in one that is about to go off, and it going off. */
    public static final DeferredHolder<SoundEvent, SoundEvent> FUSE = sound("entity.infected.fuse");
    public static final DeferredHolder<SoundEvent, SoundEvent> BLAST = sound("entity.infected.blast");
    /** A throat filling with acid, the spit, and it coming down. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GURGLE = sound("entity.infected.gurgle");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPIT = sound("entity.infected.spit");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPLASH = sound("entity.infected.splash");
    /** A breath drawn before the fire, and the fire. */
    public static final DeferredHolder<SoundEvent, SoundEvent> INHALE = sound("entity.infected.inhale");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH = sound("entity.infected.breath");
    /** A screamer drawing breath, its scream, and the blow in one that strikes. */
    public static final DeferredHolder<SoundEvent, SoundEvent> DRAW_BREATH = sound("entity.infected.draw_breath");
    public static final DeferredHolder<SoundEvent, SoundEvent> SCREAM = sound("entity.infected.scream");
    public static final DeferredHolder<SoundEvent, SoundEvent> STRIKE = sound("entity.infected.strike");
    /** A breaker raising its arm, and bringing it down. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HEAVE = sound("entity.infected.heave");
    public static final DeferredHolder<SoundEvent, SoundEvent> SMASH = sound("entity.infected.smash");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUNNER_RAISE = sound("entity.gunner.raise");
    public static final DeferredHolder<SoundEvent, SoundEvent> GUNNER_DRY = sound("entity.gunner.dry");
    public static final DeferredHolder<SoundEvent, SoundEvent> BULWARK_STEP = sound("entity.bulwark.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> BULWARK_ROAR = sound("entity.bulwark.roar");
    public static final DeferredHolder<SoundEvent, SoundEvent> BULWARK_PLATE = sound("entity.bulwark.plate");
    public static final DeferredHolder<SoundEvent, SoundEvent> BULWARK_BLOW = sound("entity.bulwark.blow");
    public static final DeferredHolder<SoundEvent, SoundEvent> BULWARK_KNEE = sound("entity.bulwark.knee");
    // Those of the water, while they are in it: duller than on land.
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_AMBIENT = sound("entity.infected_water.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_HURT = sound("entity.infected_water.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_DEATH = sound("entity.infected_water.death");
    /** The water boiling where one is about to come up. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_RISE = sound("entity.infected_water.rise");
    /** The rubber of a floater's jacket, filling; a lurer's lamp going out, and its call under water; a hauler's chain, swung, thrown and pulled taut. */
    public static final DeferredHolder<SoundEvent, SoundEvent> JACKET_FILLS = sound("entity.infected_water.jacket_fills");
    public static final DeferredHolder<SoundEvent, SoundEvent> LAMP_OUT = sound("entity.infected_water.lamp_out");
    public static final DeferredHolder<SoundEvent, SoundEvent> WATER_CALL = sound("entity.infected_water.call");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_RATTLE = sound("entity.infected_water.chain_rattle");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_THROW = sound("entity.infected_water.chain_throw");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_TAUT = sound("entity.infected_water.chain_taut");
    /** What can be broken of them, struck and breaking: a lamp, a helmet's window, a chain. Borrowed from vanilla. */
    public static final DeferredHolder<SoundEvent, SoundEvent> GLASS_HIT = sound("entity.infected_water.glass_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> GLASS_BREAK = sound("entity.infected_water.glass_break");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_HIT = sound("entity.infected_water.chain_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> CHAIN_BREAK = sound("entity.infected_water.chain_break");
    /** An elite arriving: apoc-raid's director plays it where one spawns (its spawn pool entry's {@code sound}). */
    public static final DeferredHolder<SoundEvent, SoundEvent> ELITE_ARRIVE = sound("entity.infected_elite.arrive");
    /** An elite calling for help. */
    public static final DeferredHolder<SoundEvent, SoundEvent> ELITE_CALL = sound("entity.infected_elite.call");

    public static final DeferredHolder<SoundEvent, SoundEvent> BANDIT_HURT = sound("entity.bandit.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> BANDIT_DEATH = sound("entity.bandit.death");
    /** A bandit reloading: the time to go for it. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BANDIT_RELOAD = sound("entity.bandit.reload");
    /** A bandit calls out, having spotted someone. Borrowed from vanilla until there is a voice of its own. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BANDIT_SPOT = sound("entity.bandit.spot");
    /** A bandit calls out, throwing a grenade or a flashbang. Borrowed from vanilla until there is a voice of its own. */
    public static final DeferredHolder<SoundEvent, SoundEvent> BANDIT_THROW = sound("entity.bandit.throw");

    // The crow's voice is its own, made by tools/audio (crow.py).
    /** A crow calls once, and three to five times in a row, as they do. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_CAW = sound("entity.crow.caw", 48);
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_SERIES = sound("entity.crow.series", 56);
    /** The low rattle in the throat, close by. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_RATTLE = sound("entity.crow.rattle", 12);
    /** Fast and harsh, flying off. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_ALARM = sound("entity.crow.alarm", 40);
    /** The flaps of a take-off. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_WINGS = sound("entity.crow.wings", 16);
    /** The bill on something hard. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_PECK = sound("entity.crow.peck", 12);
    /** Many of them, far off, with the echo of an empty valley. Files of 7 to 12 seconds that may overlap. */
    public static final DeferredHolder<SoundEvent, SoundEvent> HORDE_SEA = sound("ambient.horde_sea");
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW_FLOCK = sound("ambient.crow.flock", 128);

    private MobsSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(ApocMobs.id(path)));
    }

    /** One that is heard {@code blocks} far at volume 1: the same distance as its {@code attenuation_distance} in sounds.json. */
    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path, float blocks) {
        return SOUNDS.register(path, () -> SoundEvent.createFixedRangeEvent(ApocMobs.id(path), blocks));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
