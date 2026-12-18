package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyWatch;
import dev.apoc.medical.radiation.Radiation;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A non-player with a body ({@code #apoc_medical:has_body}): here the sheep, which the GameTests' own tag
 * ({@code #apoc_medical:gametest/has_body}, left out of the jar) puts in it, as a companion's mod puts its companion. It
 * has the player's part health: hit by part through the armour on it, bleeding, recovering, drugs, treated from the
 * medical screen's handler and watched like another player, downed instead of dying and holding still, got up by a
 * player, bleeding out when nobody comes, its health writes settled, its body saved with it. A mob outside the tag (a
 * zombie) stays vanilla. Sheep, not a villager or a wandering trader: the zombies and husks other tests leave behind hunt
 * villagers, and leave sheep alone.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class MobBodyGameTests {
    private static final String EMPTY = "gametest/empty";
    /** A bandage's use time, and a little more for the last tick to land. */
    private static final int BANDAGE = 60, DONE = BANDAGE + 3;

    private MobBodyGameTests() {}

    /** A sheep with no free will (it stays where it lands), facing south, at {@code x, z} of the test. */
    private static Sheep sheep(GameTestHelper h, double x, double z) {
        Sheep sheep = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(x, 1, z));
        face(sheep);
        return sheep;
    }

    /** A sheep with its own will, to walk when told. */
    private static Sheep walking(GameTestHelper h, double x, double z) {
        Sheep sheep = h.spawn(EntityType.SHEEP, new Vec3(x, 1, z));
        face(sheep);
        return sheep;
    }

    private static void face(Sheep sheep) {
        sheep.setYRot(0);
        sheep.yBodyRot = 0;
        sheep.yHeadRot = 0;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.01f;
    }

    /** How far {@code to} is from {@code from} along the ground. */
    private static double across(Vec3 from, Vec3 to) {
        return Math.hypot(to.x - from.x, to.z - from.z);
    }

    private static void starts(GameTestHelper h, @Nullable Component refusal, String what) {
        h.assertTrue(refusal == null, what + " should start, was refused: " + refusal);
    }

    private static void refused(GameTestHelper h, @Nullable Component refusal, String key, String what) {
        h.assertTrue(refusal != null && refusal.getContents() instanceof TranslatableContents t && t.getKey().equals(key),
                what + " should be refused with " + key + ", got " + refusal);
    }

    /** A sheep in the tag gets a whole body sized for its health as it is spawned; a zombie outside it gets none. */
    @GameTest(template = EMPTY)
    public static void aBodyByTheTag(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(1.5, 1, 1.5));
        Body body = Bodies.peek(sheep);
        h.assertTrue(body != null && body.maxHealth() == sheep.getMaxHealth(), "a sheep in the tag has no body sized for it: " + body);
        h.assertTrue(near(body.total(), body.totalMax()) && sheep.getHealth() == sheep.getMaxHealth(), "a new sheep's body is not whole: " + body);
        h.assertTrue(Bodies.has(sheep) && !Bodies.has(zombie), "the tag does not decide who has a body");
        h.assertTrue(Bodies.peek(zombie) == null, "a zombie outside the tag got a body");
        sheep.discard();
        zombie.discard();
        h.succeed();
    }

    /**
     * An arrow lands where it strikes, as on a player: on the head, on a leg; vanilla health is the body's (the head's
     * share). A helmet on the sheep takes most of a hit on the head and none of one on a leg.
     */
    @GameTest(template = EMPTY)
    public static void hitWhereStruckThroughArmour(GameTestHelper h) {
        Sheep bare = sheep(h, 0.5, 1.5), helmeted = sheep(h, 2.5, 1.5);
        helmeted.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        float top = bare.getBbHeight() * 0.9f, low = bare.getBbHeight() * 0.15f;
        Body body = Bodies.of(bare);
        hurt(bare, arrowAt(bare, top, 0, null), 1);
        h.assertTrue(near(body.hp(Part.HEAD), body.max(Part.HEAD) - 1) && near(body.hp(Part.CHEST), body.max(Part.CHEST)),
                "an arrow at the top of the sheep did not land on its head: " + body);
        hurt(bare, arrowAt(bare, low, 0.2, null), 1);
        float legs = body.max(Part.LEFT_LEG) + body.max(Part.RIGHT_LEG) - body.hp(Part.LEFT_LEG) - body.hp(Part.RIGHT_LEG);
        h.assertTrue(near(legs, 1), "an arrow at the bottom of the sheep did not land on a leg: " + body);
        float health = bare.getMaxHealth() * body.hp(Part.HEAD) / body.max(Part.HEAD);
        h.assertTrue(near(bare.getHealth(), health), "vanilla health " + bare.getHealth() + " is not the body's " + health);
        Body armoured = Bodies.of(helmeted);
        hurt(helmeted, arrowAt(helmeted, top, 0, null), 1);
        float head = armoured.max(Part.HEAD) - armoured.hp(Part.HEAD);
        h.assertTrue(head > 0 && head < 0.5f, "a helmet should take most of a hit on the head, it let " + head + " of 1 through");
        hurt(helmeted, arrowAt(helmeted, low, 0.2, null), 1);
        float leg = armoured.max(Part.LEFT_LEG) + armoured.max(Part.RIGHT_LEG) - armoured.hp(Part.LEFT_LEG) - armoured.hp(Part.RIGHT_LEG);
        h.assertTrue(near(leg, 1), "a helmet protected a leg: " + leg + " of 1 got through");
        bare.discard();
        helmeted.discard();
        h.succeed();
    }

    /**
     * A non-player uses a medical item on itself ({@code MedicalApi#plan}, {@code #use}): bleeding, a bandage is for it,
     * wrapped, for as long as its use takes, and stops the bleed; with nothing to treat, nothing; a player is not served.
     */
    @GameTest(template = EMPTY)
    public static void itTreatsItself(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        Body body = Bodies.of(sheep);
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        net.minecraft.world.item.ItemStack bandage = new net.minecraft.world.item.ItemStack(dev.apoc.medical.drug.MedicalItems.BANDAGE.get());
        h.assertTrue(api.plan(sheep, bandage) == null, "unhurt, it would bandage itself");
        h.assertFalse(api.use(sheep, bandage), "unhurt, it used a bandage");
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        dev.apoc.lib.service.MedicalApi.Use use = api.plan(sheep, bandage);
        h.assertTrue(use != null && use.motion().equals("wrap") && use.ticks() > 0, "bleeding, the plan is " + use);
        h.assertTrue(api.use(sheep, bandage), "bleeding, it did not use the bandage");
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "bandaged, it still bleeds: " + body);
        h.assertTrue(bandage.getCount() == 1, "the stack was shrunk for the caller");
        sheep.discard();
        h.succeed();
    }

    /**
     * A non-player uses a medical item on another (lib 1.26.0, {@code MedicalApi#plan} and {@code #use} with a patient): a
     * bleeding player and a bleeding sheep near it are bandaged, as long as a bandage takes; one with nothing to treat, one
     * out of reach ({@code treatRange}), one it cannot see are not; a player is not served as the user; on itself it is the
     * use on itself.
     */
    @GameTest(template = EMPTY)
    public static void itTreatsAnother(GameTestHelper h) {
        // Within the 3 × 3 template, where nothing but the wall put up stands between them.
        Sheep medic = sheep(h, 0.5, 0.5), patient = sheep(h, 2.5, 0.5), far = sheep(h, 1.5, 9.5);
        ServerPlayer player = survivor(h);
        try {
            Vec3 by = h.absoluteVec(new Vec3(2.5, 1, 2.5));
            player.teleportTo(by.x, by.y, by.z);
            MedicalApi api = MedicalApi.get();
            ItemStack bandage = new ItemStack(MedicalItems.BANDAGE.get());
            h.assertTrue(api.plan(medic, patient, bandage) == null, "unhurt, the sheep would be bandaged");
            h.assertFalse(api.use(medic, patient, bandage), "unhurt, the sheep was bandaged");
            Bodies.of(patient).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
            Bodies.of(player).addWound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED, 1);
            Bodies.of(far).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
            MedicalApi.Use use = api.plan(medic, patient, bandage);
            h.assertTrue(use != null && use.motion().equals("wrap") && use.ticks() == BANDAGE, "the sheep bleeding, the plan is " + use);
            h.assertTrue(api.plan(player, patient, bandage) == null, "a player was given a plan for a use on another");
            h.assertTrue(api.use(medic, patient, bandage), "the sheep bleeding, it was not bandaged");
            h.assertTrue(Bodies.of(patient).wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "bandaged, the sheep still bleeds: " + Bodies.of(patient));
            h.assertTrue(bandage.getCount() == 1, "the stack was shrunk for the caller");
            h.assertTrue(api.plan(medic, player, bandage) != null && api.use(medic, player, bandage), "the player bleeding, he was not bandaged");
            h.assertTrue(Bodies.of(player).wound(Part.RIGHT_LEG, Injuries.LIGHT_BLEED) == null, "bandaged, the player still bleeds: " + Bodies.of(player));
            h.assertTrue(api.plan(medic, far, bandage) != null, "bleeding eight blocks off, there is no plan for the sheep");
            h.assertFalse(api.use(medic, far, bandage), "a sheep eight blocks off was bandaged");
            // Out of reach in plain sight: the sheep two blocks off, the reach made shorter.
            Bodies.of(patient).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
            MedicalConfig.with(MedicalConfig.TREAT_RANGE, 1.5, () -> h.assertFalse(api.use(medic, patient, bandage), "with a reach of 1.5, a sheep two blocks off was bandaged"));
            h.assertTrue(api.use(medic, patient, bandage), "back in reach, the sheep was not bandaged");
            h.setBlock(new net.minecraft.core.BlockPos(0, 1, 1), net.minecraft.world.level.block.Blocks.STONE);
            h.setBlock(new net.minecraft.core.BlockPos(0, 2, 1), net.minecraft.world.level.block.Blocks.STONE);
            Vec3 behind = h.absoluteVec(new Vec3(0.5, 1, 2.5));
            far.teleportTo(behind.x, behind.y, behind.z);
            h.assertFalse(api.use(medic, far, bandage), "a sheep behind a wall was bandaged");
            Bodies.of(medic).addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
            h.assertTrue(api.plan(medic, medic, bandage) != null && api.use(medic, medic, bandage), "on itself, it was not the use on itself");
            h.succeed();
        } finally {
            leave(player);
            medic.discard();
            patient.discard();
            far.discard();
        }
    }

    /**
     * A heavy bleed on the arm bleeds it once a second; a vanilla heal goes into the hurt part; once the bleeding is
     * stopped the sheep, which has no food, recovers on the slow clock, the arm back to whole.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void bleedsAndRecovers(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        Body body = Bodies.of(sheep);
        float arm = body.max(Part.LEFT_ARM);
        body.addWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED, 1);
        h.runAtTickTime(45, () -> {
            float lost = arm - body.hp(Part.LEFT_ARM);
            h.assertTrue(lost >= 0.25f && lost <= 0.5f, "two or three seconds of a heavy bleed should take 0.3 or 0.45 off the arm, took " + lost);
            body.removeWound(Part.LEFT_ARM, Injuries.HEAVY_BLEED);
            float before = body.hp(Part.LEFT_ARM);
            sheep.heal(0.1f);
            h.assertTrue(body.hp(Part.LEFT_ARM) > before, "a heal did not go into the hurt arm: " + body);
        });
        h.runAtTickTime(140, () -> {
            h.assertTrue(near(body.hp(Part.LEFT_ARM), arm), "the arm did not recover on its own: " + body);
            sheep.discard();
            h.succeed();
        });
    }

    /** A drug put on the sheep works over time: a field kit on a hurt leg heals it, and adds to the drug load. */
    @GameTest(template = EMPTY)
    public static void drugsWorkOnIt(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        Sheep sheep = sheep(h, 2.5, 1.5);
        Body body = Bodies.of(sheep);
        body.set(Part.LEFT_LEG, body.max(Part.LEFT_LEG) * 0.25f);
        float before = body.hp(Part.LEFT_LEG);
        h.assertTrue(Drugs.administer(medic, sheep, ApocMedical.id("field_kit"), Part.LEFT_LEG) == Drugs.Result.USED,
                "a field kit could not go on the sheep's leg");
        h.assertTrue(body.drugLoad() > 0, "the field kit added no load");
        h.runAtTickTime(60, () -> {
            h.assertTrue(body.hp(Part.LEFT_LEG) > before + 1, "the field kit did not heal the leg over time: " + before + " to " + body.hp(Part.LEFT_LEG));
            leave(medic);
            sheep.discard();
            h.succeed();
        });
    }

    /**
     * Damage that would kill downs the sheep instead, as a player: alive at the downed health, the chest at zero, a lethal
     * wound, the downed event posted, the lib's medical service saying so. Down, it holds still: steered the same way
     * every tick (its move control, which only its AI step runs), a sheep that is up walks off, the downed one does not
     * move.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void downedInsteadOfDying(GameTestHelper h) {
        Sheep walker = sheep(h, 0.5, 1.5), downed = sheep(h, 2.5, 1.5);
        hurt(downed, downed.damageSources().magic(), 30);
        Body body = Bodies.of(downed);
        h.assertTrue(downed.isAlive() && downed.getHealth() == Body.DOWNED_HEALTH, "the sheep died, health " + downed.getHealth());
        h.assertTrue(body.downed() && !body.unconscious() && body.lethal() && body.hp(Part.CHEST) == 0, "the sheep is not down: " + body);
        h.assertTrue(TestEvents.seen(downed).equals(List.of("down")), "expected the downed event, saw " + TestEvents.seen(downed));
        h.assertTrue(MedicalApi.get().isDowned(downed) && !MedicalApi.get().isDowned(walker), "the medical service does not see who is down");
        h.assertTrue(Downed.holdsStill(downed) && !Downed.holdsStill(walker), "the downed sheep is not held still");
        // Once both have landed: where each is, and steered four blocks on from there, every tick.
        Vec3[] from = new Vec3[2];
        h.onEachTick(() -> {
            if (h.getTick() < 10) return;
            if (from[0] == null) {
                from[0] = walker.position();
                from[1] = downed.position();
            }
            walker.getMoveControl().setWantedPosition(from[0].x, from[0].y, from[0].z + 4, 1);
            downed.getMoveControl().setWantedPosition(from[1].x, from[1].y, from[1].z + 4, 1);
        });
        h.runAtTickTime(60, () -> {
            double walked = across(from[0], walker.position()), crept = across(from[1], downed.position());
            h.assertTrue(walked > 1, "a sheep that is up did not walk when told, so the downed one's standing proves nothing: " + walked);
            h.assertTrue(crept < 0.05, "the downed sheep moved " + crept + " blocks");
            h.assertTrue(downed.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "the downed sheep can still walk");
            walker.discard();
            downed.discard();
            h.succeed();
        });
    }

    /**
     * A player holding the use key on the downed sheep gets it up in the rescue time, as they would a player: up, the
     * lethal wound kept, the chest at a tenth, the revive event posted, free to move again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void gotUpByAPlayer(GameTestHelper h) {
        Sheep sheep = walking(h, 2.5, 1.5);
        hurt(sheep, sheep.damageSources().magic(), 30);
        ServerPlayer rescuer = survivor(h);
        long start = h.getTick();
        h.onEachTick(() -> {
            if (h.getTick() % 4 == 0 && Downed.is(sheep)) rescuer.interactOn(sheep, InteractionHand.MAIN_HAND);
        });
        h.succeedWhen(() -> {
            Body body = Bodies.of(sheep);
            h.assertFalse(body.downed(), "not up yet");
            long took = h.getTick() - start;
            h.assertTrue(took >= MedicalConfig.rescueTicks() - 2 && took <= MedicalConfig.rescueTicks() + 8, "the rescue took " + took + " ticks");
            h.assertTrue(body.lethal(), "getting up ended the lethal wound");
            h.assertTrue(near(body.hp(Part.CHEST), body.max(Part.CHEST) * Downed.REVIVED_CHEST), "the chest should be at a tenth: " + body);
            h.assertTrue(TestEvents.seen(sheep).equals(List.of("down", "revive")), "expected Down then Revive, saw " + TestEvents.seen(sheep));
            h.assertTrue(!Downed.holdsStill(sheep) && sheep.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0, "the sheep is up and still held");
            leave(rescuer);
            sheep.discard();
        });
    }

    /** Nobody comes: when the downed clock runs out the sheep bleeds out, and the final death is posted. */
    @GameTest(template = EMPTY)
    public static void bleedsOutWhenNobodyComes(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        hurt(sheep, sheep.damageSources().magic(), 30);
        Bodies.of(sheep).setDownedTicks(3);
        h.succeedWhen(() -> {
            h.assertTrue(sheep.isDeadOrDying(), "the downed sheep did not die when its time ran out");
            TestEvents.Death death = TestEvents.death(sheep);
            h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.bleed_out"), "expected to bleed out, died of " + death);
            h.assertTrue(TestEvents.seen(sheep).equals(List.of("down", "die")), "expected Down then Die, saw " + TestEvents.seen(sheep));
        });
    }

    /**
     * From the medical screen's handler, a bandage from the medic's inventory goes on the sheep's bleeding arm after its
     * use time, as on another player, and one is spent. A zombie near by is no patient.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void treatedFromTheScreen(GameTestHelper h) {
        ServerPlayer medic = survivor(h);
        Sheep sheep = sheep(h, 2.5, 1.5);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(1.5, 1, 2.5));
        Body body = Bodies.of(sheep);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(3, new ItemStack(MedicalItems.BANDAGE.get(), 4));
        refused(h, Treatments.request(medic, zombie.getId(), 3, Part.LEFT_ARM), "apoc_medical.treat.out_of_reach", "a bandage on a zombie");
        zombie.discard();
        starts(h, Treatments.request(medic, sheep.getId(), 3, Part.LEFT_ARM), "a bandage on the sheep's bleeding arm");
        h.runAtTickTime(BANDAGE - 5, () -> h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null, "the bandage went on early"));
        h.runAtTickTime(DONE, () -> {
            h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "the bandage did not stop the sheep's bleed");
            h.assertTrue(medic.getInventory().getItem(3).getCount() == 3, "the bandage was not spent");
            h.assertFalse(Treatments.underWay(medic), "the use did not end");
            leave(medic);
            sheep.discard();
            h.succeed();
        });
    }

    /** Looking at the sheep with the screen open sends its whole body, as for another player; looking at a zombie, nothing. */
    @GameTest(template = EMPTY)
    public static void watchedFromTheScreen(GameTestHelper h) {
        ServerPlayer viewer = ScreenGameTests.listening(h);
        Sheep sheep = sheep(h, 2.5, 1.5);
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(1.5, 1, 2.5));
        Bodies.of(sheep).addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        BodyWatch.look(viewer, sheep.getId());
        List<BodyWatch.Seen> seen = ScreenGameTests.seen(viewer);
        h.assertTrue(seen.size() == 1 && seen.getFirst().patient() == sheep.getId()
                        && seen.getFirst().body().parts().get(Part.LEFT_LEG.ordinal()).wounds().size() == 1,
                "looking should show the sheep's bleeding leg at once, showed " + seen);
        BodyWatch.look(viewer, zombie.getId());
        h.assertTrue(ScreenGameTests.seen(viewer).isEmpty(), "a zombie's body was shown");
        BodyWatch.look(viewer, BodyWatch.NOBODY);
        leave(viewer);
        sheep.discard();
        zombie.discard();
        h.succeed();
    }

    /** The lib's medical service puts injuries and doses on the sheep's body, with no fallback effect. */
    @GameTest(template = EMPTY)
    public static void medicalServiceReachesIt(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        MedicalApi api = MedicalApi.get();
        MobEffectInstance fallback = new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100);
        api.injure(sheep, Injuries.LIGHT_BLEED, 0.4f, fallback);
        api.addDose(sheep, Radiation.RADIATION, 10, fallback);
        Body body = Bodies.of(sheep);
        h.assertTrue(body.wound(Part.CHEST, Injuries.LIGHT_BLEED) != null, "the injury did not go on the sheep's body: " + body);
        h.assertTrue(near(body.doses().getOrDefault(Radiation.RADIATION, 0f), 10), "the dose did not go on the sheep's body: " + body.doses());
        h.assertFalse(sheep.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "a sheep with a body got the fallback");
        sheep.discard();
        h.succeed();
    }

    /**
     * Health written past the damage events is settled into the body, as for a player: a write to half takes every part
     * to half; a write that would kill is refused, and the sheep goes down instead.
     */
    @GameTest(template = EMPTY)
    public static void healthWritesSettle(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        Body body = Bodies.of(sheep);
        float half = sheep.getMaxHealth() / 2;
        sheep.setHealth(half);
        h.assertTrue(sheep.getHealth() == half, "a write to half was refused");
        h.runAtTickTime(2, () -> {
            h.assertTrue(near(body.health(), half) && near(body.hp(Part.LEFT_LEG), body.max(Part.LEFT_LEG) / 2), "the write was not booked evenly: " + body);
            sheep.setHealth(0);
            h.assertTrue(sheep.getHealth() > 0, "a write that would kill the sheep landed");
        });
        h.runAtTickTime(4, () -> {
            h.assertTrue(sheep.isAlive() && body.downed(), "a refused killing write did not down the sheep: " + body);
            sheep.discard();
            h.succeed();
        });
    }

    /** The body is saved with the sheep: loaded again, it is still down, on the same clock, with the same wounds. */
    @GameTest(template = EMPTY)
    public static void savedWithIt(GameTestHelper h) {
        Sheep sheep = sheep(h, 1.5, 1.5);
        Body body = Bodies.of(sheep);
        body.addWound(Part.RIGHT_LEG, Injuries.FRACTURE, 1);
        hurt(sheep, sheep.damageSources().magic(), 30);
        Sheep copy = EntityType.SHEEP.create(h.getLevel());
        copy.load(sheep.saveWithoutId(new CompoundTag()));
        Body loaded = Bodies.peek(copy);
        h.assertTrue(loaded != null && loaded.downed() && loaded.downedTicks() == body.downedTicks() && loaded.hp(Part.CHEST) == 0
                && loaded.wound(Part.RIGHT_LEG, Injuries.FRACTURE) != null, "the body was not saved with the sheep: " + loaded);
        h.assertTrue(copy.getHealth() == Body.DOWNED_HEALTH, "the loaded sheep's health is " + copy.getHealth());
        sheep.discard();
        h.succeed();
    }

    /** A zombie, outside the tag, is vanilla: no body, hurt by the hit as it comes, dead when it runs out, nobody downed. */
    @GameTest(template = EMPTY)
    public static void aZombieStaysVanilla(GameTestHelper h) {
        Zombie zombie = h.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(1.5, 1, 1.5));
        hurt(zombie, zombie.damageSources().magic(), 5);
        h.assertTrue(zombie.getHealth() < zombie.getMaxHealth() && Bodies.peek(zombie) == null, "the zombie got a body, or was not hurt");
        hurt(zombie, zombie.damageSources().magic(), 30);
        h.assertTrue(zombie.isDeadOrDying(), "the zombie did not die");
        h.assertTrue(TestEvents.seen(zombie).isEmpty() && !MedicalApi.get().isDowned(zombie), "the zombie went down");
        h.assertTrue(Bodies.peek(zombie) == null, "the zombie got a body");
        zombie.discard();
        h.succeed();
    }
}
