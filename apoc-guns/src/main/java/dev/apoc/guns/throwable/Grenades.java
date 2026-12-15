package dev.apoc.guns.throwable;

import dev.apoc.guns.ApocGuns;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The flashbang (design doc, mobs: the first block of the creature AI, "七"), thrown by players with a use and by anyone
 * else as vanilla throws what it can ({@link net.minecraft.world.item.ProjectileItem}): the entity {@link ThrownGrenade}.
 * Hand grenades that burst are apoc-gear's (its ordnance); this one is here until apoc-gear has its own.
 */
public final class Grenades {
    /** How long after it is thrown it goes off (ticks). */
    public static final int FUSE = 30;
    /** How far the flash dazzles; whom it dazzles, for how long (seconds) by how they face it; what else is blinded (ticks). */
    public static final double FLASH_REACH = 12;
    public static final float FLASH_FACING = 5, FLASH_SIDE = 2.5F, FLASH_AWAY = 1;
    public static final int FLASH_BLIND = 80, RING = 60;
    /** How loud it is, for those that hear (lib's NoiseEvent): in blocks it carries. */
    public static final float FLASH_LOUDNESS = 48;
    /** How fast a player throws one (blocks a tick), and how long until they can throw another (ticks). */
    public static final float THROW_SPEED = 1.0F;
    public static final int THROW_COOLDOWN = 20;

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocGuns.MODID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocGuns.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocGuns.MODID);

    public static final DeferredItem<GrenadeItem> FLASHBANG = ITEMS.registerItem("flashbang", p -> new GrenadeItem(p.stacksTo(4)));
    public static final Supplier<EntityType<ThrownGrenade>> THROWN = ENTITIES.register("grenade", () -> EntityType.Builder
            .<ThrownGrenade>of(ThrownGrenade::new, MobCategory.MISC).sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10)
            .build(ApocGuns.MODID + ":grenade"));

    public static final DeferredHolder<SoundEvent, SoundEvent> THROW = sound("grenade.throw");
    public static final DeferredHolder<SoundEvent, SoundEvent> BOUNCE = sound("grenade.bounce");
    public static final DeferredHolder<SoundEvent, SoundEvent> BANG = sound("grenade.flash");
    public static final DeferredHolder<SoundEvent, SoundEvent> RINGING = sound("grenade.ringing");

    private Grenades() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocGuns.id(name)));
    }

    public static void register(IEventBus modBus) {
        // The frag grenade that was here is apoc-gear's M67 now: one saved in a world comes back as that (as air without gear).
        ITEMS.addAlias(ApocGuns.id("frag_grenade"), ResourceLocation.fromNamespaceAndPath("apoc_gear", "m67_grenade"));
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
    }
}
