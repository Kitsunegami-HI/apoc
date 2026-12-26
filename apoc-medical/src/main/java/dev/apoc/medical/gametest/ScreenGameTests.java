package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Surgery;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.net.BodyWatch;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.registries.DeferredItem;

/** The medical screen's server side (#135): who is sent whose body, and what a client is told of where a drug goes. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ScreenGameTests {
    private static final String EMPTY = "gametest/empty";

    private ScreenGameTests() {}

    /**
     * A player with the screen open on another is sent that one's body at once and again as it changes; shut, no more.
     * One who has not opened it is sent nothing, nor is one whose connection did not take the packet bothered.
     */
    @GameTest(template = EMPTY)
    public static void lookingShowsTheBody(GameTestHelper h) {
        ServerPlayer viewer = listening(h), bystander = listening(h), deaf = survivor(h);
        ServerPlayer patient = near(h);
        Bodies.of(patient).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        BodyWatch.look(viewer, patient.getId());
        BodyWatch.look(deaf, patient.getId());
        List<BodyWatch.Seen> seen = seen(viewer);
        h.assertTrue(seen.size() == 1 && seen.getFirst().patient() == patient.getId() && wounds(seen.getFirst(), Part.LEFT_LEG) == 1,
                "looking should show the patient's bleeding leg at once, showed " + seen);
        Bodies.of(patient).addWound(Part.HEAD, Injuries.BURN, 1);
        h.runAtTickTime(12, () -> {
            List<BodyWatch.Seen> later = seen(viewer);
            h.assertTrue(!later.isEmpty() && wounds(later.getLast(), Part.HEAD) == 1, "the patient's new burn did not show: " + later);
            h.assertTrue(seen(bystander).isEmpty(), "someone not looking was sent the patient's body");
            BodyWatch.look(viewer, BodyWatch.NOBODY);
            seen(viewer);
        });
        h.runAtTickTime(25, () -> {
            h.assertTrue(seen(viewer).isEmpty(), "the body was still sent after the screen was shut");
            for (ServerPlayer p : List.of(viewer, bystander, deaf, patient)) leave(p);
            h.succeed();
        });
    }

    /** Nothing is shown of someone out of reach, nor any more once they walk off; nor to a downed player. */
    @GameTest(template = EMPTY)
    public static void onlyNearAndUp(GameTestHelper h) {
        ServerPlayer viewer = listening(h), downed = listening(h);
        ServerPlayer patient = near(h), far = near(h);
        far.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        BodyWatch.look(viewer, far.getId());
        h.assertTrue(seen(viewer).isEmpty(), "someone six blocks off was shown");
        Downed.enter(downed, Bodies.of(downed), downed.damageSources().generic());
        BodyWatch.look(downed, patient.getId());
        h.assertTrue(seen(downed).isEmpty(), "a downed player was shown someone else's body");
        BodyWatch.look(viewer, patient.getId());
        h.assertTrue(seen(viewer).size() == 1, "someone near was not shown");
        patient.moveTo(h.absoluteVec(new Vec3(1.5, 1, 7.5)));
        h.runAtTickTime(25, () -> {
            h.assertTrue(seen(viewer).isEmpty(), "the patient was still shown six blocks off");
            for (ServerPlayer p : List.of(viewer, downed, patient, far)) leave(p);
            h.succeed();
        });
    }

    /** What a client is sent of every drug comes out as it went in, where it goes included. */
    @GameTest(template = EMPTY)
    public static void drugsSurviveTheWire(GameTestHelper h) {
        Map<ResourceLocation, DrugSync.Info> drugs = new java.util.HashMap<>();
        // Every one there is, another item's than medical's too: what a use takes, needs and costs goes along.
        Drugs.all().values().forEach(d -> d.item().items().forEach(item -> drugs.put(BuiltInRegistries.ITEM.getKey(item), DrugSync.info(item))));
        h.assertTrue(drugs.size() > MedicalItems.ALL.size() && drugs.get(BuiltInRegistries.ITEM.getKey(Items.GUNPOWDER)).note().isPresent(), "drugs: " + drugs.keySet());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        DrugSync.Payload.STREAM_CODEC.encode(buf, new DrugSync.Payload(drugs));
        Map<ResourceLocation, DrugSync.Info> back = DrugSync.Payload.STREAM_CODEC.decode(buf).drugs();
        h.assertTrue(back.equals(drugs) && !buf.isReadable(), "the drugs came out as " + back + ", went in as " + drugs);
        h.succeed();
    }

    /** Where a client marks a drug as going, for the player it sees: the same answers the server gives. */
    @GameTest(template = EMPTY)
    public static void whereDrugsGo(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        body.addWound(Part.RIGHT_ARM, Injuries.FRACTURE, 1);
        body.wound(Part.RIGHT_ARM, Injuries.FRACTURE).setTreated(true);
        body.set(Part.ABDOMEN, 3);
        body.set(Part.LEFT_LEG, 0);
        BodyState state = BodySync.state(player, body);
        goes(h, state, MedicalItems.BANDAGE, Part.LEFT_ARM, null);
        goes(h, state, MedicalItems.BANDAGE, Part.HEAD, "apoc_medical.drug.nothing_here");
        goes(h, state, MedicalItems.SPLINT, Part.RIGHT_ARM, "apoc_medical.drug.nothing_here");
        goes(h, state, MedicalItems.TOURNIQUET, Part.CHEST, "apoc_medical.drug.wrong_part");
        goes(h, state, MedicalItems.FIELD_KIT, Part.ABDOMEN, null);
        goes(h, state, MedicalItems.FIELD_KIT, Part.HEAD, "apoc_medical.drug.part_full");
        goes(h, state, MedicalItems.FIELD_KIT, Part.LEFT_LEG, "apoc_medical.drug.part_disabled");
        goes(h, state, MedicalItems.PAINKILLER, Part.HEAD, null);
        goes(h, state, MedicalItems.SURGERY_KIT, Part.RIGHT_ARM, null);
        goes(h, state, MedicalItems.SURGERY_KIT, Part.CHEST, "apoc_medical.drug.nothing_here");
        body.setLethal(true);
        goes(h, BodySync.state(player, body), MedicalItems.SURGERY_KIT, Part.CHEST, null);
        body.setStabilized(true);
        goes(h, BodySync.state(player, body), MedicalItems.SURGERY_KIT, Part.CHEST, "apoc_medical.drug.needs_bed");
        goes(h, BodySync.state(player, body), MedicalItems.SURGERY_KIT, Part.CHEST, true, null);
        // A leg at zero: a surgery kit brings it back off a bed too, short of some of its maximum (the lead, 2026-12-19).
        goes(h, state, MedicalItems.SURGERY_KIT, Part.LEFT_LEG, null);
        goes(h, state, MedicalItems.SURGERY_KIT, Part.LEFT_LEG, true, null);
        goes(h, state, MedicalItems.FIELD_KIT, Part.LEFT_LEG, true, "apoc_medical.drug.part_disabled");
        goes(h, state, MedicalItems.SURGERY_KIT, Part.ABDOMEN, true, "apoc_medical.drug.nothing_here");
        // A leg short of some of its maximum: only a bed's surgery gives it back.
        body.set(Part.LEFT_LEG, 10);
        body.reduce(Part.LEFT_LEG, 0.35f);
        goes(h, BodySync.state(player, body), MedicalItems.SURGERY_KIT, Part.LEFT_LEG, "apoc_medical.drug.needs_bed");
        goes(h, BodySync.state(player, body), MedicalItems.SURGERY_KIT, Part.LEFT_LEG, true, null);
        leave(player);
        h.succeed();
    }

    private static void goes(GameTestHelper h, BodyState body, DeferredItem<?> item, Part part, @Nullable String why) {
        goes(h, body, item, part, false, why);
    }

    /** As the client marks it, with the patient on a surgery bed or not. */
    private static void goes(GameTestHelper h, BodyState body, DeferredItem<?> item, Part part, boolean bed, @Nullable String why) {
        Component reason = DrugSync.info(item.get()).rule().whyNot(part, body.parts().get(part.ordinal()), body.down().lethal(), body.down().stabilized(),
                Surgery.kit(item.get()), bed);
        Component expected = why == null ? null : Component.translatable(why);
        h.assertTrue(java.util.Objects.equals(reason, expected), item.getId() + " on " + part.id() + (bed ? " on a bed" : "") + ": expected " + why + ", got " + reason);
    }

    private static int wounds(BodyWatch.Seen seen, Part part) {
        return seen.body().parts().get(part.ordinal()).wounds().size();
    }

    /** A second player a block and a half off the first, inside the test's three-block structure. */
    private static ServerPlayer near(GameTestHelper h) {
        ServerPlayer p = survivor(h);
        p.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        return p;
    }

    /** A player whose connection takes the packet, as a real client's does. */
    static ServerPlayer listening(GameTestHelper h) {
        ServerPlayer p = survivor(h);
        ChannelAttributes.getOrCreateAdHocChannels(p.connection.getConnection()).add(BodyWatch.Seen.TYPE.id());
        return p;
    }

    /** The bodies {@code player}'s client was sent since the last call. */
    static List<BodyWatch.Seen> seen(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<BodyWatch.Seen> out = new ArrayList<>();
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof BodyWatch.Seen seen) out.add(seen);
        }
        return out;
    }
}
