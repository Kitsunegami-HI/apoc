package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.miasma.MiasmaProtection;
import dev.apoc.medical.miasma.PurifyingLampBlock;
import dev.apoc.medical.miasma.PurifyingLampBlockEntity;
import dev.apoc.medical.net.BodySync;
import dev.apoc.medical.scan.Scan;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Miasma (M3b): the air, the dose and what it comes to, masks and their filters, the suit and the medicine. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class MiasmaGameTests {
    private static final String EMPTY = "gametest/empty";

    /** The region's miasma is the air; outdoors in a surge's waves 50 more, and in no other phase. Without apoc-raid it is clean. */
    @GameTest(template = EMPTY)
    public static void theAir(GameTestHelper h) {
        float waveOut = Miasma.air(region(30, SurgePhase.WAVE), true), waveIn = Miasma.air(region(30, SurgePhase.WAVE), false);
        float warningOut = Miasma.air(region(30, SurgePhase.WARNING), true), calmOut = Miasma.air(region(30, SurgePhase.CALM), true);
        float ebbOut = Miasma.air(region(30, SurgePhase.EBB), true);
        h.assertTrue(waveOut == 80 && waveIn == 30 && warningOut == 30 && calmOut == 30 && ebbOut == 30,
                "the air: wave " + waveOut + " / " + waveIn + ", warning " + warningOut + ", calm " + calmOut + ", ebb " + ebbOut);
        ServerPlayer player = survivor(h);
        h.assertTrue(Miasma.air(player) == 0, "the air without apoc-raid: " + Miasma.air(player));
        h.assertTrue(Miasma.rate(40) == 0 && Miasma.rate(20) == 0 && Math.abs(Miasma.rate(90) - 0.5f) < 1e-6,
                "breathed: " + Miasma.rate(40) + ", " + Miasma.rate(20) + ", " + Miasma.rate(90));
        leave(player);
        h.succeed();
    }

    /**
     * Air above 40 is breathed in, a hundredth for each point above, and stays; clean air lets it go down a little each
     * second. Past each mark there is more to feel; past the last it kills. A scan shows it all along.
     */
    @GameTest(template = EMPTY)
    public static void theDose(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Miasma.second(player, body, 40);
        has(h, body, 0);
        for (int i = 0; i < 99; i++) Miasma.second(player, body, 90);
        has(h, body, 49.5f);
        feels(h, player, Map.of());
        h.assertTrue(Scan.of(7, body).miasma() == 50 && !Scan.of(7, body).clear(), "scanned as " + Scan.of(7, body));
        Miasma.second(player, body, 90);
        has(h, body, 50);
        feels(h, player, Map.of(Symptom.COUGH, 1));
        Miasma.second(player, body, 30);
        has(h, body, 49.95f);
        feels(h, player, Map.of());
        Miasma.breathe(player, 100.05f);
        feels(h, player, Map.of(Symptom.COUGH, 2, Symptom.DIZZINESS, 1, Symptom.WEAKNESS, 1));
        Miasma.breathe(player, 100);
        feels(h, player, Map.of(Symptom.COUGH, 2, Symptom.DIZZINESS, 2, Symptom.WEAKNESS, 2, Symptom.PALPITATIONS, 1,
                Symptom.CRYSTALS, 1, Symptom.FRAILTY, 1));
        Miasma.breathe(player, 99);
        Miasma.second(player, body, 40);
        h.assertFalse(player.isDeadOrDying(), "dead of " + Miasma.dose(body));
        // At the mark it kills, even in clean air (which would have let it go down first).
        body.setDose(Miasma.MIASMA, 350);
        Miasma.second(player, body, 0);
        TestEvents.Death death = TestEvents.death(player);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.miasma"), "died of " + death);
        leave(player);
        h.succeed();
    }

    /**
     * Of the head and the face, the piece that keeps out the most does, and spends its filter by as much, never more than
     * is left of it; spent, it keeps out nothing. A filter on what has no durability is none; an unbreakable one lasts.
     * The suit keeps out its share of what gets past. Kept out, nothing is breathed, and the dose goes down.
     */
    @GameTest(template = EMPTY)
    public static void theMask(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        ItemStack shell = new ItemStack(Items.TURTLE_HELMET);
        player.setItemSlot(EquipmentSlot.HEAD, shell);
        Miasma.breathe(player, 100);
        has(h, body, 50);
        h.assertTrue(shell.getDamageValue() == 50, "the filter spent by " + shell.getDamageValue());
        shell.setDamageValue(shell.getMaxDamage() - 10);
        Miasma.breathe(player, 100);
        has(h, body, 140);
        h.assertTrue(MiasmaProtection.spent(shell) && shell.getDamageValue() == shell.getMaxDamage() && player.getItemBySlot(EquipmentSlot.HEAD) == shell,
                "spent: " + shell.getDamageValue() + " of " + shell.getMaxDamage());
        Miasma.breathe(player, 100);
        has(h, body, 240);

        ItemStack fresh = new ItemStack(Items.TURTLE_HELMET), stone = new ItemStack(Items.STONE), worn = new ItemStack(Items.TURTLE_HELMET);
        worn.setDamageValue(worn.getMaxDamage() - 3);
        h.assertTrue(Miasma.mask(shell, fresh, 1) == fresh && Miasma.mask(fresh, ItemStack.EMPTY, 1) == fresh && Miasma.mask(ItemStack.EMPTY, fresh, 1) == fresh
                && Miasma.mask(stone, ItemStack.EMPTY, 1).isEmpty() && Miasma.mask(shell, ItemStack.EMPTY, 1).isEmpty()
                && Miasma.mask(worn, fresh, 100) == fresh && Miasma.mask(worn, fresh, 1) == worn, "the wrong mask");
        ItemStack bare = new ItemStack(Items.TURTLE_HELMET), unbreakable = new ItemStack(Items.TURTLE_HELMET);
        bare.remove(DataComponents.MAX_DAMAGE);
        unbreakable.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        h.assertTrue(MiasmaProtection.keeps(bare, 100) == 0 && MiasmaProtection.keeps(unbreakable, 100) == 50, "kept by one without durability "
                + MiasmaProtection.keeps(bare, 100) + ", by an unbreakable one " + MiasmaProtection.keeps(unbreakable, 100));
        MiasmaProtection.spend(unbreakable, 50, RandomSource.create(1));
        h.assertTrue(unbreakable.getDamageValue() == 0, "an unbreakable one spent");

        int points = 0;
        RandomSource random = RandomSource.create(7);
        for (int i = 0; i < 1000; i++) {
            fresh.setDamageValue(0);
            MiasmaProtection.spend(fresh, 0.3f, random);
            points += fresh.getDamageValue();
        }
        h.assertTrue(points > 240 && points < 360, "0.3 a time, a thousand times, spent " + points);
        MiasmaProtection.spend(stone, 5, random);
        h.assertTrue(stone.getDamageValue() == 0, "spent what has no filter");

        for (var piece : MedicalItems.HAZMAT) player.setItemSlot(((ArmorItem) piece.get()).getEquipmentSlot(), new ItemStack(piece.get()));
        Miasma.second(player, body, 140);
        has(h, body, 239.95f);
        player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        Miasma.breathe(player, 100);
        has(h, body, 264.95f);
        player.setGameMode(GameType.CREATIVE);
        Miasma.breathe(player, 100);
        has(h, body, 264.95f);
        leave(player);
        h.succeed();
    }

    /** The medicine takes 150 out at full strength, and no more than there is. */
    @GameTest(template = EMPTY)
    public static void theMedicine(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.setDose(Miasma.MIASMA, 200);
        ItemStack pills = new ItemStack(MedicalItems.MIASMA_MEDICINE.get());
        pills.finishUsingItem(h.getLevel(), player);
        h.assertTrue(pills.isEmpty(), "not taken");
        has(h, body, 50);
        body.drugs().clear();
        new ItemStack(MedicalItems.MIASMA_MEDICINE.get()).finishUsingItem(h.getLevel(), player);
        has(h, body, 0);
        leave(player);
        h.succeed();
    }

    private static final BlockPos LAMP = new BlockPos(1, 1, 1);

    private static PurifyingLampBlockEntity lamp(GameTestHelper h, int left) {
        ServerPlayer player = survivor(h);
        // Out of its way.
        player.setPos(player.position().add(0, 3, 0));
        ItemStack stack = new ItemStack(MedicalItems.PURIFYING_LAMP_ITEM.get());
        stack.setDamageValue(PurifyingLampBlock.FULL - left);
        BlockPos under = h.absolutePos(LAMP.below());
        h.getLevel().setBlockAndUpdate(under, Blocks.STONE.defaultBlockState());
        ((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, new BlockHitResult(under.getCenter().add(0, 0.5, 0), Direction.UP, under, false)));
        leave(player);
        h.assertTrue(stack.isEmpty(), "the lamp was not set down");
        return (PurifyingLampBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(LAMP));
    }

    private static boolean lit(GameTestHelper h) {
        return h.getBlockState(LAMP).getValue(PurifyingLampBlock.LIT);
    }

    private static void click(GameTestHelper h, ServerPlayer player, ItemStack with) {
        BlockPos at = h.absolutePos(LAMP);
        player.setItemInHand(InteractionHand.MAIN_HAND, with);
        player.gameMode.useItemOn(player, h.getLevel(), with, InteractionHand.MAIN_HAND, new BlockHitResult(at.getCenter(), Direction.UP, at, false));
    }

    /** Set down it is lit, and the air within six blocks a tenth as foul; put out or gone, it does nothing. */
    @GameTest(template = EMPTY)
    public static void theLamp(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        lamp(h, 600);
        Vec3 at = h.absolutePos(LAMP).getCenter(), near = at.add(0, 5.9, 0), far = at.add(0, 6.1, 0);
        RegionQuery.Info foul = region(60, SurgePhase.EBB);
        // The game lets it know that it is there a tick later.
        h.runAfterDelay(2, () -> {
            h.assertTrue(lit(h) && Math.abs(Miasma.air(level, near, foul) - 6) < 1e-4 && Miasma.air(level, far, foul) == 60,
                    "lit " + lit(h) + ", near it " + Miasma.air(level, near, foul) + ", further off " + Miasma.air(level, far, foul));
            ServerPlayer player = survivor(h);
            click(h, player, ItemStack.EMPTY);
            h.assertTrue(!lit(h) && Miasma.air(level, near, foul) == 60, "put out, the air is " + Miasma.air(level, near, foul));
            click(h, player, ItemStack.EMPTY);
            h.assertTrue(lit(h) && Miasma.air(level, near, foul) < 10, "not lit again");
            level.removeBlock(h.absolutePos(LAMP), false);
            h.assertTrue(Miasma.air(level, near, foul) == 60, "gone, it still clears the air");
            leave(player);
            h.succeed();
        });
    }

    /** It burns a second each second and goes out with the last; charcoal gives it a minute, and it holds ten at most. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void theLampBurnsDown(GameTestHelper h) {
        PurifyingLampBlockEntity lamp = lamp(h, 2);
        ServerPlayer player = survivor(h);
        h.startSequence().thenIdle(15).thenExecute(() -> h.assertTrue(lit(h) && lamp.left() >= 1, "out after 15 ticks, with " + lamp.left())).thenIdle(26).thenExecute(() -> {
            h.assertTrue(!lit(h) && lamp.left() == 0, "lit still, with " + lamp.left());
            click(h, player, ItemStack.EMPTY);
            h.assertFalse(lit(h), "lit with nothing in it");
            ItemStack coal = new ItemStack(Items.CHARCOAL, 20);
            click(h, player, coal);
            h.assertTrue(lit(h) && lamp.left() == 60 && coal.getCount() == 19, "with charcoal: " + lit(h) + ", " + lamp.left() + ", " + coal.getCount() + " left over");
            for (int i = 0; i < 15; i++) click(h, player, coal);
            h.assertTrue(lamp.left() == 600 && coal.getCount() == 10, "full: " + lamp.left() + ", " + coal.getCount() + " left over");
            leave(player);
        }).thenSucceed();
    }

    /** Taken up it has what it had left, and set down again as well. */
    @GameTest(template = EMPTY)
    public static void theLampTakenUp(GameTestHelper h) {
        lamp(h, 123);
        ServerPlayer player = survivor(h);
        player.setPos(player.position().add(0, 3, 0));
        player.gameMode.destroyBlock(h.absolutePos(LAMP));
        ItemStack drop = h.getEntities(EntityType.ITEM).stream().map(ItemEntity::getItem).filter(s -> s.is(MedicalItems.PURIFYING_LAMP_ITEM.get())).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(!drop.isEmpty() && drop.getDamageValue() == 600 - 123, "it dropped " + drop + ", " + drop.getDamageValue() + " burnt");
        h.assertTrue(lamp(h, 600 - drop.getDamageValue()).left() == 123, "set down again it has another amount left");
        leave(player);
        h.succeed();
    }

    /** Switched off, nobody breathes any, and whoever had some has none. */
    @GameTest(template = EMPTY)
    public static void withoutMiasma(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        Miasma.breathe(player, 400);
        MedicalConfig.without(Subsystem.MIASMA, () -> {
            Miasma.breathe(player, 400);
            Miasma.second(player, body, 100);
        });
        h.assertTrue(player.isAlive(), "dead of it");
        has(h, body, 0);
        leave(player);
        h.succeed();
    }

    private static RegionQuery.Info region(float miasma, SurgePhase surge) {
        return new RegionQuery.Info(miasma, 0, 1, Optional.empty(), surge, false, 0);
    }

    private static void has(GameTestHelper h, Body body, float dose) {
        h.assertTrue(Math.abs(Miasma.dose(body) - dose) < 1e-3, "a dose of " + Miasma.dose(body) + ", expected " + dose);
    }

    private static void feels(GameTestHelper h, ServerPlayer player, Map<Symptom, Integer> symptoms) {
        Map<Symptom, Integer> felt = BodySync.state(player, Bodies.of(player)).feel().symptoms().felt();
        h.assertTrue(felt.equals(symptoms), "feels " + felt + ", expected " + symptoms);
    }
}
