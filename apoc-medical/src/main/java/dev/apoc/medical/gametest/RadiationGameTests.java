package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.SurgeryBedBlock;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.radiation.HazmatItem;
import dev.apoc.medical.radiation.Radiation;
import dev.apoc.medical.scan.Scan;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Radiation (M2.5): the dose, what it comes to, the suit and the drugs. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class RadiationGameTests {
    private static final String EMPTY = "gametest/empty";

    /** The dose adds up and stays; past each mark there is more to feel, past the last it kills. A scan shows it all along. */
    @GameTest(template = EMPTY)
    public static void theDose(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Radiation.expose(player, 60);
        Radiation.expose(player, 39);
        for (int i = 0; i < 60; i++) Radiation.second(player, body, 0);
        has(h, body, 99);
        feels(h, player, Map.of());
        h.assertTrue(Scan.of(7, body).dose() == 99 && !Scan.of(7, body).clear(), "scanned as " + Scan.of(7, body));
        Radiation.expose(player, 1);
        feels(h, player, Map.of(Symptom.NAUSEA, 1, Symptom.WEAKNESS, 1));
        Radiation.expose(player, 200);
        feels(h, player, Map.of(Symptom.NAUSEA, 1, Symptom.WEAKNESS, 1, Symptom.DIZZINESS, 1, Symptom.LIGHTS, 1));
        Radiation.expose(player, 150);
        feels(h, player, Map.of(Symptom.NAUSEA, 2, Symptom.WEAKNESS, 1, Symptom.DIZZINESS, 1, Symptom.LIGHTS, 2, Symptom.BURNING_SKIN, 1,
                Symptom.BLEEDING, 1, Symptom.FRAILTY, 1));
        h.assertTrue(BodySync.state(player, body).feel().pain() == 3, "in pain " + BodySync.state(player, body).feel().pain());
        Radiation.expose(player, 149);
        Radiation.second(player, body, 0);
        h.assertFalse(player.isDeadOrDying(), "dead of " + Radiation.dose(body));
        Radiation.expose(player, 1);
        Radiation.second(player, body, 0);
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.radiation"), "died of " + death);
        leave(player);
        h.succeed();
    }

    /** In the end there is less health to have, which comes back with the dose out, and wounds open by themselves. */
    @GameTest(template = EMPTY)
    public static void theEnd(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        float whole = body.max(Part.CHEST);
        Radiation.expose(player, 450);
        Suffering.tick(player, body);
        Bodies.of(player);
        h.assertTrue(Math.abs(player.getMaxHealth() - 14) < 1e-3 && Math.abs(body.max(Part.CHEST) - whole * 0.7f) < 1e-3, "max health " + player.getMaxHealth() + ", " + body);
        int bled = 0;
        for (int i = 0; i < 8000; i++) {
            for (Part part : Part.ALL) body.set(part, body.max(part));
            player.getFoodData().setFoodLevel(17);
            Suffering.tick(player, body);
            for (Part part : Part.ALL) bled += body.wounds(part).size();
            body.removeWoundsIf((id, wound) -> true);
        }
        // Once in twenty seconds, so about twenty times.
        h.assertTrue(bled > 5 && bled < 50, "bled " + bled + " times in 400 s");
        h.assertTrue(!player.isDeadOrDying() && !body.downed(), "down: " + body);
        Radiation.purge(body, 1);
        Suffering.tick(player, body);
        Bodies.of(player);
        h.assertTrue(player.getMaxHealth() == 20 && body.max(Part.CHEST) == whole, "max health again " + player.getMaxHealth());
        leave(player);
        h.succeed();
    }

    /** The whole suit keeps it all out; each piece missing or worn through lets a quarter in. It wears through, and stays. */
    @GameTest(template = EMPTY)
    public static void theSuit(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        for (var piece : MedicalItems.HAZMAT) wear(player, new ItemStack(piece.get()));
        Radiation.expose(player, 100);
        has(h, body, 0);
        ItemStack hood = player.getItemBySlot(EquipmentSlot.HEAD);
        hood.setDamageValue(hood.getMaxDamage() - 2);
        for (int i = 0; i < 3; i++) hurt(player, player.damageSources().cactus(), 4);
        h.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD) == hood && !hood.isEmpty() && !HazmatItem.sound(hood), "the hood: " + hood + ", " + hood.getDamageValue() + " of " + hood.getMaxDamage());
        Radiation.expose(player, 100);
        has(h, body, 25);
        hood.setDamageValue(0);
        player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(net.minecraft.world.item.Items.DIAMOND_LEGGINGS));
        Radiation.expose(player, 100);
        has(h, body, 75);
        leave(player);
        h.succeed();
    }

    /** Iodine keeps half out for five minutes; the medicine takes 150 out; a drip 400, only on a surgery bed. */
    @GameTest(template = EMPTY)
    public static void theDrugs(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        use(h, player, MedicalItems.IODINE.get(), true);
        Radiation.expose(player, 100);
        has(h, body, 50);
        body.drugs().getFirst().setAge(6000);
        Radiation.expose(player, 100);
        has(h, body, 150);
        body.setDose(Radiation.RADIATION, 590);
        body.drugs().clear();
        use(h, player, MedicalItems.RADIATION_MEDICINE.get(), true);
        has(h, body, 440);
        use(h, player, MedicalItems.IV_BAG.get(), false);
        has(h, body, 440);
        BlockPos foot = new BlockPos(1, 1, 1);
        BlockState bed = MedicalItems.SURGERY_BED.get().defaultBlockState().setValue(SurgeryBedBlock.FACING, Direction.SOUTH);
        h.setBlock(foot, bed.setValue(SurgeryBedBlock.PART, BedPart.FOOT));
        h.setBlock(foot.south(), bed.setValue(SurgeryBedBlock.PART, BedPart.HEAD));
        BlockPos at = h.absolutePos(foot);
        h.getLevel().getBlockState(at).useWithoutItem(h.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
        use(h, player, MedicalItems.IV_BAG.get(), true);
        has(h, body, 40);
        use(h, player, MedicalItems.RADIATION_MEDICINE.get(), true);
        has(h, body, 0);
        player.stopRiding();
        leave(player);
        h.succeed();
    }

    /** Each second, the dose of where they are, the suit keeping it out; none for someone in creative. */
    @GameTest(template = EMPTY)
    public static void whereThereIsSome(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Radiation.second(player, body, 10);
        Radiation.second(player, body, 10);
        has(h, body, 20);
        for (var piece : MedicalItems.HAZMAT) wear(player, new ItemStack(piece.get()));
        Radiation.second(player, body, 10);
        has(h, body, 20);
        player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        Radiation.second(player, body, 10);
        has(h, body, 22.5f);
        player.setGameMode(GameType.CREATIVE);
        Radiation.second(player, body, 10);
        has(h, body, 22.5f);
        leave(player);
        h.succeed();
    }

    /** Switched off, there is none. */
    @GameTest(template = EMPTY)
    public static void withoutRadiation(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Radiation.expose(player, 700);
        MedicalConfig.without(Subsystem.RADIATION, () -> {
            Radiation.expose(player, 700);
            Radiation.second(player, body, 0);
        });
        h.assertTrue(player.isAlive(), "dead of it");
        has(h, body, 0);
        leave(player);
        h.succeed();
    }

    /**
     * Type-2 Rad Kit purges 80, suppresses radiation stage/death while active, and causes nausea in aftermath;
     * Chelating Injector purges 300 and faints 10s.
     */
    @GameTest(template = EMPTY)
    public static void radKitAndChelatingInjector(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setDose(Radiation.RADIATION, 680);
        ItemStack radKit = new ItemStack(MedicalItems.RAD_KIT.get());
        radKit.finishUsingItem(h.getLevel(), player);
        h.assertTrue(radKit.getDamageValue() == 1 && radKit.getMaxDamage() == 2, "rad_kit durability off");
        has(h, body, 600);
        Radiation.second(player, body, 0);
        h.assertFalse(player.isDeadOrDying(), "rad_kit should suppress lethal radiation while active");
        feels(h, player, Map.of());
        Radiation.expose(player, 100);
        has(h, body, 630);

        body.setDose(Radiation.RADIATION, 50);
        Dose radDose = body.drugs().getFirst();
        radDose.setAge(3800);
        feels(h, player, Map.of(Symptom.NAUSEA, 1));

        body.setDose(Radiation.RADIATION, 630);
        ItemStack injector = new ItemStack(MedicalItems.CHELATING_INJECTOR.get());
        injector.finishUsingItem(h.getLevel(), player);
        has(h, body, 330);
        h.assertTrue(Downed.fainted(player) && !Downed.is(player) && body.faintTicks() == 200, "chelating injector did not trigger 10s faint");
        leave(player);
        h.succeed();
    }

    /**
     * A rad kit used again while the last one works only refreshes it; once its main effect is over (in the nausea that
     * follows), the new dose replaces the old and purges again, the nausea gone until it ends in its turn.
     */
    @GameTest(template = EMPTY)
    public static void radKitAgainAfterItsEffect(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setDose(Radiation.RADIATION, 300);
        new ItemStack(MedicalItems.RAD_KIT.get()).finishUsingItem(h.getLevel(), player);
        has(h, body, 220);
        new ItemStack(MedicalItems.RAD_KIT.get()).finishUsingItem(h.getLevel(), player);
        has(h, body, 220);
        h.assertTrue(body.drugs().size() == 1, "two rad kits at work at once: " + body.drugs());
        body.drugs().getFirst().setAge(3900);
        body.setDose(Radiation.RADIATION, 50);
        // Two kits' load is a mild overdose, with nausea of its own.
        body.setDrugLoad(0);
        feels(h, player, Map.of(Symptom.NAUSEA, 1));
        new ItemStack(MedicalItems.RAD_KIT.get()).finishUsingItem(h.getLevel(), player);
        has(h, body, 0);
        h.assertTrue(body.drugs().size() == 1 && body.drugs().getFirst().age() < 10, "the new dose did not replace the old one: " + body.drugs());
        body.setDrugLoad(0);
        feels(h, player, Map.of());
        leave(player);
        h.succeed();
    }

    private static void wear(ServerPlayer player, ItemStack piece) {
        player.setItemSlot(((ArmorItem) piece.getItem()).getEquipmentSlot(), piece);
    }

    private static void use(GameTestHelper h, ServerPlayer player, Item drug, boolean used) {
        ItemStack stack = new ItemStack(drug);
        stack.finishUsingItem(h.getLevel(), player);
        h.assertTrue(stack.isEmpty() == used, drug + (used ? " was not used" : " was used"));
    }

    private static void has(GameTestHelper h, Body body, float dose) {
        h.assertTrue(Math.abs(Radiation.dose(body) - dose) < 1e-3, "a dose of " + Radiation.dose(body) + ", expected " + dose);
    }

    private static void feels(GameTestHelper h, ServerPlayer player, Map<Symptom, Integer> symptoms) {
        Map<Symptom, Integer> felt = BodySync.state(player, Bodies.of(player)).feel().symptoms().felt();
        h.assertTrue(felt.equals(symptoms), "feels " + felt + ", expected " + symptoms);
    }
}
