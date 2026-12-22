package dev.apoc.medical.radiation;

import com.mojang.serialization.Codec;
import dev.apoc.lib.service.Belongings;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Subsystem;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * What Geiger counters read ({@link GeigerCounterItem}). Twice a second each player and companion with one switched on
 * anywhere on them is read the radiation where they are: what someone there takes in each second, before any suit. Clients
 * are told the reading of whom they see, and make its clicks themselves ({@code client.GeigerClicks}), so those near hear
 * it too. The infected do not.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Geiger {
    private static final int LOOK = 10;

    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, ApocMedical.MODID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, ApocMedical.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMedical.MODID);

    /** On a counter that is switched on. */
    public static final Supplier<DataComponentType<Boolean>> ON = COMPONENTS.register("geiger_on",
            () -> DataComponentType.<Boolean>builder().persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL).build());
    /** What the counter somebody has reads; there only while it reads anything. Sent to whoever sees them, not saved. */
    private static final Supplier<AttachmentType<Float>> READING = ATTACHMENTS.register("geiger_reading",
            () -> AttachmentType.builder(() -> 0f).sync(ByteBufCodecs.FLOAT).build());

    /** One click, a few, and a great many, each in one tick. */
    public static final Supplier<SoundEvent> CLICK = sound("geiger.click"), CRACKLE = sound("geiger.crackle"), ROAR = sound("geiger.roar"),
            SWITCH_ON = sound("geiger.switch_on"), SWITCH_OFF = sound("geiger.switch_off");

    private Geiger() {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocMedical.id(name)));
    }

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        SOUNDS.register(modBus);
    }

    /** What the counter {@code who} has reads: 0 for nothing, and without one switched on. Either side. */
    public static float reading(LivingEntity who) {
        Float reading = who.getExistingDataOrNull(READING);
        return reading == null ? 0 : reading;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % LOOK == 0) look(event.getServer());
    }

    /** Reads them all. Public for GameTests. */
    public static void look(MinecraftServer server) {
        for (LivingEntity who : Belongings.people(server)) {
            float reading = Subsystem.RADIATION.on() && Belongings.of(who).stream().anyMatch(thing -> GeigerCounterItem.on(thing.stack()))
                    ? shown(RadiationQuery.get().at((ServerLevel) who.level(), who.position())) : 0;
            if (reading == reading(who)) continue;
            if (reading > 0) who.setData(READING, reading);
            else who.removeData(READING);
        }
    }

    /** As the dial has it, to a hundredth; the least there is of it is one. */
    static float shown(double around) {
        return around > 0 ? Math.max(1, Math.round(around * 100)) / 100f : 0;
    }
}
