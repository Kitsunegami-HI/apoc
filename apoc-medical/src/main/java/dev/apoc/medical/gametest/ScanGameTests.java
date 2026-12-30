package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.scan.Scan;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/** The health scanner (#158). */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class ScanGameTests {
    private static final String EMPTY = "gametest/empty";

    /** What a scan finds in a body, by what is in it. */
    @GameTest(template = EMPTY)
    public static void whatAScanFinds(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        finds(h, body, new Scan(7, 0, 0, Scan.NOT_INFECTED, 0, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "nothing");
        h.assertTrue(Scan.of(7, body).clear(), "a sound body was not clear");
        body.setDrugLoad(15.4f);
        finds(h, body, new Scan(7, 15, 0, Scan.NOT_INFECTED, 0, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "some drug load");
        body.setDrugLoad(75);
        finds(h, body, new Scan(7, 75, 2, Scan.NOT_INFECTED, 0, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "an overdose");
        body.setDrugLoad(0);
        body.setCarrier(true);
        finds(h, body, new Scan(7, 0, 0, Scan.NOT_INFECTED, 0, true, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "a carrier");
        h.assertFalse(Scan.of(7, body).clear(), "a carrier was clear");
        body.setCarrier(false);
        // Five minutes to the first stage, eight more to the end.
        body.setInfection(0);
        finds(h, body, new Scan(7, 0, 0, 0, 300, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "infected just now");
        body.setInfection(Infection.onset() - 1);
        finds(h, body, new Scan(7, 0, 0, 0, 1, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "about to break out");
        body.setInfection(Infection.onset());
        finds(h, body, new Scan(7, 0, 0, 1, 480, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "in the first stage");
        body.setInfection(Infection.end() - 30);
        finds(h, body, new Scan(7, 0, 0, 5, 2, false, 0, List.of(), Body.NORMAL_CORE, Float.NaN, 0, 0, List.of()), "nearly dead of it");
        leave(player);
        h.succeed();
    }

    /** Used on the player looked at, or on oneself; three seconds each, and the scanner is kept. */
    @GameTest(template = EMPTY)
    public static void scansWhoeverIsLookedAt(GameTestHelper h) {
        ServerPlayer user = listening(h), patient = survivor(h);
        patient.moveTo(h.absoluteVec(new Vec3(2.5, 1, 2.5)));
        Bodies.of(patient).setInfection(Infection.onset());
        ItemStack scanner = new ItemStack(MedicalItems.HEALTH_SCANNER.get());
        user.setItemInHand(InteractionHand.MAIN_HAND, scanner);
        start(user, -45);
        run(user, 59);
        h.assertTrue(scans(user).isEmpty() && user.isUsingItem(), "the scan was over before its time");
        run(user, 1);
        List<Scan> found = scans(user);
        h.assertTrue(found.size() == 1 && found.getFirst().patient() == patient.getId() && found.getFirst().stage() == 1,
                "expected one scan of the other player, in the first stage; got " + found);
        h.assertTrue(user.getMainHandItem() == scanner && scanner.getCount() == 1, "the scanner was used up");
        start(user, 135);
        run(user, 60);
        found = scans(user);
        h.assertTrue(found.size() == 1 && found.getFirst().patient() == user.getId() && found.getFirst().clear(),
                "expected one clear scan of oneself; got " + found);
        leave(user);
        leave(patient);
        h.succeed();
    }

    /** Whoever walks off is not scanned, and looking away once it has begun does not matter. */
    @GameTest(template = EMPTY)
    public static void stopsWhenTheyWalkOff(GameTestHelper h) {
        ServerPlayer user = listening(h), patient = survivor(h);
        Vec3 near = h.absoluteVec(new Vec3(2.5, 1, 2.5));
        patient.moveTo(near);
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.HEALTH_SCANNER.get()));
        start(user, -45);
        run(user, 30);
        user.setYRot(135);
        run(user, 30);
        List<Scan> found = scans(user);
        h.assertTrue(found.size() == 1 && found.getFirst().patient() == patient.getId(), "looking away during it: " + found);
        start(user, -45);
        run(user, 30);
        patient.moveTo(near.add(MedicalConfig.value(MedicalConfig.TREAT_RANGE), 0, 0));
        run(user, 1);
        h.assertFalse(user.isUsingItem(), "the scan went on with the patient out of reach");
        run(user, 60);
        h.assertTrue(scans(user).isEmpty(), "a patient out of reach was scanned");
        leave(user);
        leave(patient);
        h.succeed();
    }

    private static void start(ServerPlayer user, float yaw) {
        user.setYRot(yaw);
        user.setXRot(0);
        user.yHeadRot = yaw;
        user.getMainHandItem().use(user.level(), user, InteractionHand.MAIN_HAND);
    }

    /** Ticks the player by hand, as nothing else does in a test. */
    private static void run(ServerPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            player.tickCount++;
            player.doTick();
        }
    }

    private static void finds(GameTestHelper h, Body body, Scan expected, String what) {
        Scan found = Scan.of(expected.patient(), body);
        h.assertTrue(found.equals(expected), what + ": found " + found + ", expected " + expected);
    }

    /** A player whose connection takes the packet, as a real client's does. */
    private static ServerPlayer listening(GameTestHelper h) {
        ServerPlayer p = survivor(h);
        ChannelAttributes.getOrCreateAdHocChannels(p.connection.getConnection()).add(Scan.TYPE.id());
        return p;
    }

    /** The scans {@code player}'s client was sent since the last call. */
    private static List<Scan> scans(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        List<Scan> out = new ArrayList<>();
        for (Object m; (m = channel.readOutbound()) != null; ) {
            if (m instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof Scan scan) out.add(scan);
        }
        return out;
    }
}
