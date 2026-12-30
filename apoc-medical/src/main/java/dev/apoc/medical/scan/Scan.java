package dev.apoc.medical.scan;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.client.MedicalKeys;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.temperature.Temperature;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * What the health scanner ({@link ScannerItem}) finds (#158): what the medical screen otherwise shows as symptoms only
 * (decision 47). As it was at that moment; sent once, to whoever scanned, and shown until they shut the screen.
 *
 * @param patient  the entity id of the player scanned
 * @param load     the drug load, to a whole number
 * @param overdose the load's stage ({@link Overdose})
 * @param stage    the infection's: 1–4, 0 for none yet, -1 for not infected
 * @param seconds  to the first stage, or from then on to death; 0 when not infected
 * @param carrier  carries the infection
 * @param dose     of radiation, to a whole number
 * @param others   the other illnesses, whether they show yet or not
 * @param core     the core temperature, in degrees Celsius
 * @param felt     how warm it felt to them, in degrees Celsius; NaN if not measured
 * @param cold     how far into hypothermia: its stage, 0 for not
 * @param miasma   the dose of miasma, to a whole number
 * @param addictions the drug classes the patient depends on
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public record Scan(int patient, int load, int overdose, int stage, int seconds, boolean carrier, int dose,
        List<ResourceLocation> others, float core, float felt, int cold, int miasma, List<String> addictions) implements CustomPacketPayload {
    public static final Type<Scan> TYPE = new Type<>(ApocMedical.id("scan"));
    /** {@link #stage} for not infected. */
    public static final int NOT_INFECTED = -1;

    static final StreamCodec<RegistryFriendlyByteBuf, Scan> STREAM_CODEC = StreamCodec.ofMember(Scan::write, Scan::new);

    private Scan(RegistryFriendlyByteBuf buf) {
        this(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                buf.readVarInt(), buf.readList(FriendlyByteBuf::readResourceLocation), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(),
                buf.readList(b -> b.readUtf()));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(patient).writeVarInt(load).writeVarInt(overdose).writeVarInt(stage).writeVarInt(seconds).writeBoolean(carrier);
        buf.writeVarInt(dose);
        buf.writeCollection(others, FriendlyByteBuf::writeResourceLocation);
        buf.writeFloat(core).writeFloat(felt);
        buf.writeVarInt(cold).writeVarInt(miasma);
        buf.writeCollection(addictions, (b, kind) -> b.writeUtf(kind));
    }

    /** What is in {@code body} now, of the player with entity id {@code patient}, with how warm it feels to them. */
    public static Scan of(int patient, Body body, float felt) {
        int stage = body.infected() ? Infection.stageOf(body) : NOT_INFECTED;
        int ticks = !body.infected() ? 0 : (stage == 0 ? Infection.onset() : Infection.end(body)) - body.infection();
        return new Scan(patient, Math.round(body.drugLoad()), Overdose.stage(body.drugLoad()), stage, (ticks + 19) / 20, body.carrier(),
                Math.round(Radiation.dose(body)), List.copyOf(body.illnesses().keySet()), body.core(), felt,
                Temperature.stage(body), Math.round(Miasma.dose(body)), MedicalConfig.value(MedicalConfig.ADDICTION)
                        ? body.dependence().all().entrySet().stream().filter(e -> e.getValue().dependent()).map(e -> e.getKey()).sorted().toList()
                        : List.of());
    }

    public static Component addiction(String kind) {
        return Component.translatable("apoc_medical.scan.addiction", Component.translatableWithFallback("apoc_medical.class." + kind, kind));
    }

    /** As {@link #of(int, Body, float)}, without how warm it feels. */
    public static Scan of(int patient, Body body) {
        return of(patient, body, Float.NaN);
    }

    /** Whether it found nothing at all: nothing taken, no illness, not chilled, no miasma breathed. */
    public boolean clear() {
        return load == 0 && stage == NOT_INFECTED && !carrier && dose == 0 && others.isEmpty() && cold == 0 && miasma == 0 && addictions.isEmpty();
    }

    @Override
    public Type<Scan> type() {
        return TYPE;
    }

    /** On its own channel version; the older packets are in {@code net.BodySync}. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned("7").playToClient(TYPE, STREAM_CODEC, (scan, context) -> MedicalKeys.scanned(scan));
    }
}
