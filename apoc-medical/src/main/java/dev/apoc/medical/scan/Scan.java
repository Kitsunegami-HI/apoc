package dev.apoc.medical.scan;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.client.MedicalKeys;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.infection.Infection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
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
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public record Scan(int patient, int load, int overdose, int stage, int seconds, boolean carrier) implements CustomPacketPayload {
    public static final Type<Scan> TYPE = new Type<>(ApocMedical.id("scan"));
    /** {@link #stage} for not infected. */
    public static final int NOT_INFECTED = -1;

    static final StreamCodec<RegistryFriendlyByteBuf, Scan> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Scan::patient,
            ByteBufCodecs.VAR_INT, Scan::load,
            ByteBufCodecs.VAR_INT, Scan::overdose,
            ByteBufCodecs.VAR_INT, Scan::stage,
            ByteBufCodecs.VAR_INT, Scan::seconds,
            ByteBufCodecs.BOOL, Scan::carrier,
            Scan::new);

    /** What is in {@code body} now, of the player with entity id {@code patient}. */
    public static Scan of(int patient, Body body) {
        int stage = body.infected() ? Infection.stageOf(body) : NOT_INFECTED;
        int ticks = !body.infected() ? 0 : (stage == 0 ? Infection.onset() : Infection.end()) - body.infection();
        return new Scan(patient, Math.round(body.drugLoad()), Overdose.stage(body.drugLoad()), stage, (ticks + 19) / 20, body.carrier());
    }

    /** Whether it found nothing at all. */
    public boolean clear() {
        return load == 0 && stage == NOT_INFECTED && !carrier;
    }

    @Override
    public Type<Scan> type() {
        return TYPE;
    }

    /** On its own channel version; the older packets are in {@code net.BodySync}. */
    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned("1").playToClient(TYPE, STREAM_CODEC, (scan, context) -> MedicalKeys.scanned(scan));
    }
}
