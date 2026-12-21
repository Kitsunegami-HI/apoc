package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.CasualtyGameTests.events;
import static dev.apoc.companion.gametest.CasualtyGameTests.said;
import static dev.apoc.companion.gametest.CasualtyGameTests.what;
import static dev.apoc.companion.gametest.CombatGameTests.clean;
import static dev.apoc.companion.gametest.CombatGameTests.shooter;
import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.ArmourRepair;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.GunWear;
import dev.apoc.mobs.bandit.Bandit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A companion mending her own armour (design doc: companions, squad AI, 修护甲; the lead, 2026-12-19): a piece below half
 * of a new one's, with something she carries that would lose nothing on it, mended at a quiet moment, crouched, for a
 * player's time (or {@link ArmourRepair#TICKS}), the worst first, one at a time; not in a fight, kept down, held by an
 * order or lying in a bed; cut short, nothing spent; her last such thing used, she says so. In the 40 × 8 × 40 field;
 * apoc-guns stood in for by {@link TestGunWear} (leather a quarter at once, a brush the kit).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class ArmourRepairGameTests {
    private ArmourRepairGameTests() {}

    /** A piece of {@code item} that wears, with {@code left} of a new one's and {@code most} it can have again. */
    static ItemStack piece(Item item, double left, double most) {
        return TestGunWear.worn(new ItemStack(item), left, most);
    }

    static double left(CompanionEntity her, EquipmentSlot slot) {
        return GunWear.get().left(her.getItemBySlot(slot));
    }

    static int count(CompanionEntity her, Item item) {
        return Carried.count(her, new ItemStack(item));
    }

    /** The first brush she carries; empty for none. */
    static ItemStack brush(CompanionEntity her) {
        var carried = Carried.of(her);
        for (int i = 0; i < carried.getSlots(); i++) if (carried.getStackInSlot(i).is(Items.BRUSH)) return carried.getStackInSlot(i);
        return ItemStack.EMPTY;
    }

    static boolean mending(CompanionEntity her) {
        return SquadBrains.job(her).kind() == Job.Kind.REPAIR;
    }

    static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-6, what + " " + is + ", not " + should);
    }

    /**
     * Following her player, calm, her vest at a tenth, two pieces of leather: she takes it up of her own accord, crouches,
     * works at it with her hands, and mends it with the first after the 3 s a repair that takes a player none takes her,
     * then with the second (still below half, room for all of it); then it is past half and she goes back to her place.
     * Her last piece of leather used, and only then, she says she has nothing left to mend armour with, once.
     */
    @GameTest(template = FIELD, batch = "mend_quiet", timeoutTicks = 600)
    public static void sheMendsHerArmourAtAQuietMoment(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        her.setItemSlot(EquipmentSlot.CHEST, piece(Items.IRON_CHESTPLATE, 0.1, 1));
        Carried.put(her, new ItemStack(Items.LEATHER, 2));
        long[] began = {-1};
        double[] was = {0.1};
        boolean[] standing = {false}, clip = {false};
        List<Long> mended = new ArrayList<>();
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (began[0] < 0 && mending(her)) began[0] = now;
            if (mending(her) && her.action().equals(ArmourRepair.CLIP)) {
                clip[0] = true;
                if (her.stance() != Doing.Stance.CROUCH) standing[0] = true;
            }
            double l = left(her, EquipmentSlot.CHEST);
            if (Math.abs(l - was[0]) > 1e-9) {
                mended.add(now);
                was[0] = l;
            }
            said.addAll(SpeechLog.take(her));
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mended.size() >= 2, "she did not mend her vest twice: " + mended + "; " + what(her)))
                .thenExecute(() -> {
                    h.assertTrue(began[0] >= 0 && mended.getFirst() - began[0] >= ArmourRepair.TICKS,
                            "mended " + (mended.getFirst() - began[0]) + " ticks after she took it up, not " + ArmourRepair.TICKS);
                    near(h, "her vest has", left(her, EquipmentSlot.CHEST), 0.1 + 2 * TestGunWear.LEATHER);
                    h.assertTrue(count(her, Items.LEATHER) == 0, "leather left: " + count(her, Items.LEATHER));
                    // Written back into her backpack itself, not only taken out of what she has open of it.
                    h.assertTrue(CarrierInventory.contents(Gear.of(her).get(GearSlot.BACKPACK)).stream().noneMatch(s -> s.is(Items.LEATHER)),
                            "the leather is still in her backpack as it is kept");
                    h.assertTrue(clip[0], "she did not work at it with her hands: " + her.action());
                    h.assertFalse(standing[0], "she mended it standing");
                })
                .thenWaitUntil(() -> h.assertTrue(said(said, her, Lines.OUT_OF_REPAIRS) != null, "her last leather used, she did not say so: " + events(said)))
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.job(her).kind() == Job.Kind.FORMATION, "she did not go back to her place: " + what(her)))
                .thenExecute(() -> {
                    try {
                        LineSpoken line = said(said, her, Lines.OUT_OF_REPAIRS);
                        h.assertTrue(line.at() >= mended.get(1), "she said it at " + line.at() + ", before her last leather was used: " + mended);
                        h.assertTrue(said.stream().filter(l -> l.event().equals(Lines.OUT_OF_REPAIRS)).count() == 1, "said more than once: " + events(said));
                        h.assertTrue(mended.size() == 2, "mended past half: " + mended);
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * Never while it may not be: an enemy known to the squad (a bandit before her player); kept down by fire; regrouping;
     * lying in a bed. Each time, once that is over (or she holds where she stands), she mends it.
     */
    @GameTest(template = FIELD, batch = "mend_held", timeoutTicks = 2000)
    public static void notInAFightNorKeptDownNorHeldByAnOrderNorInABed(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        her.setItemSlot(EquipmentSlot.CHEST, piece(Items.IRON_CHESTPLATE, 0.2, 1));
        Bandit bandit = shooter(h, 20.5, 24.5);
        BlockPos bed = new BlockPos(22, 0, 9);
        String[] watching = {null};
        boolean[] pinned = {false};
        List<String> wrong = new ArrayList<>();
        h.onEachTick(() -> {
            if (pinned[0]) her.awareness().setSuppression(1);
            if (watching[0] != null && mending(her)) wrong.add(watching[0]);
        });
        Runnable worn = () -> TestGunWear.worn(her.getItemBySlot(EquipmentSlot.CHEST), 0.2, 1);
        h.startSequence()
                // In a fight: given leather only once the bandit is known, so she cannot have begun before.
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(her) != null && SquadBrains.of(her).fighting(), "the bandit is not known"))
                .thenExecute(() -> {
                    Carried.put(her, new ItemStack(Items.LEATHER, 6));
                    watching[0] = "in a fight";
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    watching[0] = null;
                    bandit.discard();
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.2 + 1e-6, "the fight over, she did not mend it: " + what(her)))
                // Kept down.
                .thenExecute(() -> {
                    worn.run();
                    pinned[0] = true;
                })
                .thenWaitUntil(() -> h.assertFalse(mending(her), "kept down, she went on mending: " + what(her)))
                .thenExecute(() -> watching[0] = "kept down")
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(left(her, EquipmentSlot.CHEST) < 0.2 + 1e-6, "kept down, she mended it");
                    watching[0] = null;
                    pinned[0] = false;
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.2 + 1e-6, "let up, she did not mend it: " + what(her)))
                // Regrouping; then holding where she stands, she may.
                .thenExecute(() -> {
                    worn.run();
                    Squads.wheel(owner, sky(), WheelEntry.REGROUP);
                })
                .thenWaitUntil(() -> h.assertFalse(mending(her), "regrouping, she went on mending: " + what(her)))
                .thenExecute(() -> watching[0] = "regrouping")
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(left(her, EquipmentSlot.CHEST) < 0.2 + 1e-6, "regrouping, she mended it");
                    watching[0] = null;
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_HERE);
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.2 + 1e-6, "holding where she stood, she did not mend it: " + what(her)))
                // In a bed.
                .thenExecute(() -> {
                    worn.run();
                    h.setBlock(bed, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH));
                    her.startSleeping(h.absolutePos(bed));
                })
                .thenWaitUntil(() -> h.assertFalse(mending(her), "in a bed, she went on mending: " + what(her)))
                .thenExecute(() -> {
                    h.assertTrue(her.bed() != null, "she is not in the bed");
                    watching[0] = "in a bed";
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(her.bed() != null, "she left the bed");
                    h.assertTrue(left(her, EquipmentSlot.CHEST) < 0.2 + 1e-6, "in a bed, she mended it");
                    watching[0] = null;
                    her.stopSleeping();
                    h.setBlock(bed, Blocks.AIR);
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.2 + 1e-6, "out of the bed, she did not mend it: " + what(her)))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(wrong.isEmpty(), "she was mending: " + wrong.stream().distinct().toList());
                    } finally {
                        leave(owner);
                        discard(her, bandit);
                    }
                })
                .thenSucceed();
    }

    /**
     * Above half, she lets it be; below half with less room than a piece of leather gives, she lets it be too (some would
     * be lost). Given a brush (the kit, which spends only what it mends), she mends it with that, for the kit's time.
     */
    @GameTest(template = FIELD, batch = "mend_little", timeoutTicks = 800)
    public static void notWhenItHasLessRoomThanWhatSheHasGives(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        her.setItemSlot(EquipmentSlot.CHEST, piece(Items.IRON_CHESTPLATE, 0.6, 1));
        Carried.put(her, new ItemStack(Items.LEATHER, 1));
        boolean[] watching = {true}, wrong = {false};
        int[] ticks = {-1}, actions = {her.actions()};
        h.onEachTick(() -> {
            if (watching[0] && mending(her)) wrong[0] = true;
            if (her.actions() != actions[0]) {
                actions[0] = her.actions();
                if (her.action().equals(ArmourRepair.CLIP)) ticks[0] = her.actionTicks();
            }
        });
        h.startSequence()
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(wrong[0], "above half, she mended it: " + what(her));
                    TestGunWear.worn(her.getItemBySlot(EquipmentSlot.CHEST), 0.45, 0.6);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertFalse(wrong[0], "with less room than leather gives, she mended it: " + what(her));
                    near(h, "her vest has", left(her, EquipmentSlot.CHEST), 0.45);
                    watching[0] = false;
                    Carried.put(her, new ItemStack(Items.BRUSH));
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.45 + 1e-6, "given a kit, she did not mend it: " + what(her)))
                .thenExecute(() -> {
                    try {
                        int bits = (int) Math.round(0.15 / (1 + TestGunWear.LOSS) / TestGunWear.BIT);
                        near(h, "her vest has", left(her, EquipmentSlot.CHEST), 0.45 + bits * TestGunWear.BIT);
                        h.assertTrue(brush(her).getDamageValue() == bits, "the kit spent " + brush(her).getDamageValue() + ", not " + bits);
                        h.assertTrue(count(her, Items.LEATHER) == 1, "the leather was used");
                        h.assertTrue(ticks[0] == bits * TestGunWear.EVERY, "she worked at it for " + ticks[0] + " ticks, not the kit's " + bits * TestGunWear.EVERY);
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * Her helmet at 0.4, her vest at 0.2, her trousers at 0.3, and two pieces of leather: the vest first (the worst), then
     * the trousers (the worst then); one at a time, never two at once; the helmet as it was.
     */
    @GameTest(template = FIELD, batch = "mend_worst", timeoutTicks = 600)
    public static void theWorstPieceFirst(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 9.5, owner, null, WeaponClass.RIFLE);
        her.setItemSlot(EquipmentSlot.HEAD, piece(Items.IRON_HELMET, 0.4, 1));
        her.setItemSlot(EquipmentSlot.CHEST, piece(Items.IRON_CHESTPLATE, 0.2, 1));
        her.setItemSlot(EquipmentSlot.LEGS, piece(Items.IRON_LEGGINGS, 0.3, 1));
        Carried.put(her, new ItemStack(Items.LEATHER, 2));
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS};
        double[] was = {0.4, 0.2, 0.3};
        List<EquipmentSlot> order = new ArrayList<>();
        boolean[] two = {false};
        h.onEachTick(() -> {
            int changed = 0;
            for (int i = 0; i < slots.length; i++) {
                double l = left(her, slots[i]);
                if (Math.abs(l - was[i]) > 1e-9) {
                    order.add(slots[i]);
                    was[i] = l;
                    changed++;
                }
            }
            if (changed > 1) two[0] = true;
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(order.size() >= 2, "she did not mend two pieces: " + order + "; " + what(her)))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(order.equals(List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS)), "not the worst first: " + order);
                        h.assertFalse(two[0], "two pieces mended at once");
                        near(h, "her helmet has", left(her, EquipmentSlot.HEAD), 0.4);
                        h.assertTrue(count(her, Items.LEATHER) == 0, "leather left: " + count(her, Items.LEATHER));
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }

    /**
     * Cut short, nothing is spent: mending her vest with the kit (a long repair), she is ordered to regroup; later a bandit
     * comes into her player's sight; later still the kit is taken out of her pack: each time the vest is as it was and the
     * kit unspent. Given the kit back, she begins anew and mends it whole only the kit's whole time later; the kit not used
     * up, she says nothing of it.
     */
    @GameTest(template = FIELD, batch = "mend_cut", timeoutTicks = 1600)
    public static void cutShortNothingIsSpent(GameTestHelper h) {
        clean(h);
        // The support may move to an open firing position. Keep her entire leash inside the active field.
        ServerPlayer owner = player(h, 20.5, 18.5, 0);
        CompanionEntity her = companion(h, 20.5, 21.5, owner, null, WeaponClass.RIFLE);
        her.setItemSlot(EquipmentSlot.CHEST, piece(Items.IRON_CHESTPLATE, 0.3, 1));
        Carried.put(her, new ItemStack(Items.BRUSH));
        int bits = (int) Math.round(0.7 / (1 + TestGunWear.LOSS) / TestGunWear.BIT);
        int[] actions = {her.actions()};
        long[] back = {-1};
        ItemStack[] taken = {ItemStack.EMPTY};
        Bandit[] bandit = {null};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> said.addAll(SpeechLog.take(her)));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mending(her) && her.actions() != actions[0] && her.action().equals(ArmourRepair.CLIP), "she did not begin: " + what(her)))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(her.actionTicks() == bits * TestGunWear.EVERY, "the kit's time: " + her.actionTicks());
                    Squads.wheel(owner, sky(), WheelEntry.REGROUP);
                })
                .thenWaitUntil(() -> h.assertFalse(mending(her), "ordered to regroup, she went on: " + what(her)))
                .thenIdle(bits * TestGunWear.EVERY)
                .thenExecute(() -> {
                    near(h, "regrouping, her vest has", left(her, EquipmentSlot.CHEST), 0.3);
                    h.assertTrue(brush(her).getDamageValue() == 0, "regrouping, the kit spent " + brush(her).getDamageValue());
                    actions[0] = her.actions();
                    Squads.wheel(owner, sky(), WheelEntry.FOLLOW);
                })
                .thenWaitUntil(() -> h.assertTrue(mending(her) && her.actions() != actions[0] && her.action().equals(ArmourRepair.CLIP), "following, she did not begin again: " + what(her)))
                .thenExecute(() -> bandit[0] = shooter(h, 20.5, 34.5))
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(her) != null && SquadBrains.of(her).fighting(), "the bandit is not known"))
                .thenIdle(bits * TestGunWear.EVERY)
                .thenExecute(() -> {
                    near(h, "in a fight, her vest has", left(her, EquipmentSlot.CHEST), 0.3);
                    h.assertTrue(brush(her).getDamageValue() == 0, "in a fight, the kit spent " + brush(her).getDamageValue());
                    actions[0] = her.actions();
                    bandit[0].discard();
                })
                .thenWaitUntil(() -> h.assertTrue(mending(her) && her.actions() != actions[0] && her.action().equals(ArmourRepair.CLIP), "the bandit gone, she did not begin again: " + what(her)))
                .thenIdle(20)
                .thenExecute(() -> {
                    var carried = Carried.of(her);
                    for (int i = 0; i < carried.getSlots(); i++) if (carried.getStackInSlot(i).is(Items.BRUSH)) taken[0] = carried.extractItem(i, 1, false);
                    h.assertFalse(taken[0].isEmpty(), "no kit to take");
                })
                .thenWaitUntil(() -> h.assertFalse(mending(her), "her kit taken, she went on: " + what(her)))
                .thenIdle(bits * TestGunWear.EVERY)
                .thenExecute(() -> {
                    near(h, "her kit taken, her vest has", left(her, EquipmentSlot.CHEST), 0.3);
                    h.assertTrue(taken[0].getDamageValue() == 0, "taken, the kit had spent " + taken[0].getDamageValue());
                    Carried.put(her, taken[0]);
                    back[0] = h.getTick();
                })
                .thenWaitUntil(() -> h.assertTrue(left(her, EquipmentSlot.CHEST) > 0.3 + 1e-6, "given the kit back, she did not mend it: " + what(her)))
                .thenExecute(() -> h.assertTrue(h.getTick() - back[0] >= bits * TestGunWear.EVERY,
                        "given the kit back, she mended it " + (h.getTick() - back[0]) + " ticks later, not the kit's " + bits * TestGunWear.EVERY))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        near(h, "her vest has", left(her, EquipmentSlot.CHEST), 0.3 + bits * TestGunWear.BIT);
                        h.assertTrue(brush(her).getDamageValue() == bits, "the kit spent " + brush(her).getDamageValue() + ", not " + bits);
                        h.assertTrue(said(said, her, Lines.OUT_OF_REPAIRS) == null, "with the kit left, she said she had nothing: " + events(said));
                    } finally {
                        leave(owner);
                        discard(her);
                    }
                })
                .thenSucceed();
    }
}
