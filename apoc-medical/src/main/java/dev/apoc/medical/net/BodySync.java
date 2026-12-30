package dev.apoc.medical.net;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.downed.Rescue;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Overdose;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Limbs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * apoc-medical's packets, and sending each player their own {@link BodyState}: every few ticks, when it differs from
 * what they were last sent. Only to connections that took the channel (every client with apoc-medical; not GameTest
 * players, which never negotiated it).
 */
public final class BodySync {
    /** How often a player's state is compared with what they were last sent, in ticks. */
    public static final int INTERVAL = 5;

    private static final Map<ServerPlayer, BodyState> SENT = Collections.synchronizedMap(new WeakHashMap<>());

    private BodySync() {}

    /**
     * The channel's version: raise it whenever a packet's layout changes, so a client and server that differ are told so
     * when joining instead of failing on a packet later. 2: the drug use motions (#132) added animations, which
     * {@link DrugSync} sends by position. 3: it sends which parts a drug goes on as well (#135).
     * 4: the infection's symptoms (#187). 5: where a drug goes has what it cures as well (the surgery kit, #135).
     * 6: symptoms by name (M2.5). 7: two more of them. 8: three more. 9: unconscious coma and temporary faint.
     * 10: two more symptoms, chills and drowsiness (body temperature, M3b). 12: a part's maximum with nothing taken off
     * it (surgery off a surgery bed), and no more whether a drug's use is interrupted by being hurt. 13: whether a limb is
     * off, and the motion of a cautery iron. 14: whether a limb is a prosthetic, and which drugs are.
     * 15: how many of a drug a use takes, what it needs besides, and what is said of it (desperate measures).
     * 16: whether an overdose is near (skills). 17: calming and blurred sight. 18: limp or tremor actually felt.
     */
    static final String VERSION = "18";

    /** On the mod bus. */
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(ApocMedical.MODID).versioned(VERSION)
                .playToClient(BodyState.TYPE, BodyState.STREAM_CODEC, (state, context) -> ClientBody.set(state))
                .playToClient(DrugSync.Payload.TYPE, DrugSync.Payload.STREAM_CODEC, (payload, context) -> DrugSync.received(payload))
                .playToClient(DownedAllies.TYPE, DownedAllies.STREAM_CODEC, (payload, context) -> ClientBody.setAllies(payload));
    }

    /** Sends the player their state now if it changed (or always, if {@code force}); returns what it is. */
    public static @Nullable BodyState send(ServerPlayer player, boolean force) {
        Body body = Bodies.peek(player);
        if (body == null) return null;
        BodyState state = state(player, body);
        if ((force || !state.equals(SENT.get(player))) && sendTo(player, state)) SENT.put(player, state);
        return state;
    }

    /**
     * The state of {@code player}'s body as their client would see it (or a viewer's, for anyone else with a body).
     * Numbers rounded to a hundredth.
     */
    public static BodyState state(LivingEntity player, Body body) {
        List<BodyState.PartState> parts = new ArrayList<>(Part.COUNT);
        for (Part p : Part.ALL) parts.add(part(body, p));
        BodyState.DownState down = new BodyState.DownState(body.downed(), body.unconscious(),
                seconds(body.downed() ? body.downedTicks() : 0), seconds(body.fainted() ? body.faintTicks() : 0),
                body.lethal(), seconds(body.lethal() && !body.downed() ? body.lethalTicks() : 0),
                body.stabilized(), round(Rescue.progress(player)));
        LivingEntity helping = player instanceof ServerPlayer rescuer ? Rescue.helping(rescuer) : null;
        BodyState.Feel feel = new BodyState.Feel(round(Conditions.pain(body)), !body.downed() && !body.fainted() && Conditions.canSprint(player),
                Conditions.breathless(player), helping == null ? 0 : round(Rescue.progress(helping)),
                new BodyState.Symptoms(felt(body), round(Drugs.level(body, Drug.EffectTypes.DROWSY, null)),
                        round(Drugs.level(body, Drug.EffectTypes.CALM, null)), round(Drugs.level(body, Drug.EffectTypes.BLUR, null))),
                Overdose.near(body.drugLoad()));
        return new BodyState(List.copyOf(parts), feel, down);
    }

    /** What the player is told they feel: not the aches, which would tell them from a wound's pain. */
    private static Map<Symptom, Integer> felt(Body body) {
        Map<Symptom, Integer> felt = Illnesses.symptoms(body);
        felt.remove(Symptom.ACHES);
        return felt;
    }

    /** One part of the body as a client would see it: with {@link Subsystem#PARTS} off, as full as the rest. */
    public static BodyState.PartState part(Body body, Part part) {
        List<BodyState.WoundState> wounds = new ArrayList<>();
        for (Map.Entry<ResourceLocation, Wound> e : body.wounds(part).entrySet()) {
            wounds.add(new BodyState.WoundState(e.getKey(), round(e.getValue().severity()), e.getValue().treated()));
        }
        float hp = Subsystem.PARTS.on() ? body.hp(part) : body.max(part) * body.health() / body.maxHealth();
        boolean penalty = body.disabled(part) && !body.severed(part) && switch (part) {
            case LEFT_LEG, RIGHT_LEG -> Limbs.limp(body) > 0;
            case LEFT_ARM, RIGHT_ARM -> Limbs.tremor(body) > 0;
            default -> false;
        };
        return new BodyState.PartState(round(hp), round(body.max(part)), round(body.fullMax(part)), body.heavy(part),
                body.severed(part), body.prosthetic(part), penalty, List.copyOf(wounds));
    }

    private static int seconds(int ticks) {
        return (ticks + 19) / 20;
    }

    /** Sends {@code payload} if the player's connection took its channel; whether it did. */
    public static boolean sendTo(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection == null || !player.connection.hasChannel(payload.type())) return false;
        PacketDistributor.sendToPlayer(player, payload);
        return true;
    }

    private static float round(float value) {
        return Math.round(value * 100) / 100f;
    }
}
