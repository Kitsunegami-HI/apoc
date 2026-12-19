package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.arrowAt;
import static dev.apoc.medical.gametest.TestPlayers.hurt;
import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.log.ViolationLog;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.downed.Rescue;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.drug.Treatments;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.net.BodyState;
import dev.apoc.medical.net.BodySync;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Downed, rescue and the lethal wound (design doc, medical: downed and lethal wounds; decision 22), the direct deaths,
 * and deaths another mod overturns (#7). A rescuer "holds the use key" by interacting every four ticks, as a client
 * does while the key is held on an entity.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class RescueGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A survivor downed by damage that is not a direct death. */
    private static ServerPlayer downed(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        hurt(player, player.damageSources().magic(), 30);
        return player;
    }

    /** Has {@code rescuer} hold the use key on {@code downed} for as long as the test runs, or until they are up. */
    private static void holdUse(GameTestHelper h, ServerPlayer rescuer, ServerPlayer downed) {
        h.onEachTick(() -> {
            if (h.getTick() % 4 == 0 && Downed.is(downed)) rescuer.interactOn(downed, InteractionHand.MAIN_HAND);
        });
    }

    /**
     * A non-player (a companion: a sheep here) helps a downed player up through {@code MedicalApi#help}, each tick, as a
     * player's use key does: as long, with the same lethal wound after. Too far off, it does not count; a player is told to
     * use the key.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void aMobHelpsSomeoneUp(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer other = survivor(h);
        net.minecraft.world.entity.animal.Sheep near = net.minecraft.world.entity.EntityType.SHEEP.create(h.getLevel());
        net.minecraft.world.entity.animal.Sheep far = net.minecraft.world.entity.EntityType.SHEEP.create(h.getLevel());
        near.moveTo(player.getX() + 1.5, player.getY(), player.getZ(), 0, 0);
        far.moveTo(player.getX() + 8, player.getY(), player.getZ(), 0, 0);
        near.setNoAi(true);
        far.setNoAi(true);
        h.getLevel().addFreshEntity(near);
        h.getLevel().addFreshEntity(far);
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        h.assertFalse(api.help(far, player), "a sheep eight blocks off helped");
        h.assertFalse(api.help(other, player), "a player helped without the use key");
        long start = h.getTick();
        h.onEachTick(() -> {
            if (Downed.is(player)) api.help(near, player);
        });
        h.succeedWhen(() -> {
            Body body = Bodies.of(player);
            h.assertFalse(body.downed(), "not up yet");
            long took = h.getTick() - start;
            h.assertTrue(took >= MedicalConfig.rescueTicks() - 2 && took <= MedicalConfig.rescueTicks() + 8, "the help took " + took + " ticks");
            h.assertTrue(body.lethal(), "getting up ended the lethal wound");
            near.discard();
            far.discard();
            leave(player);
            leave(other);
        });
    }

    /** Going down is taking the lethal wound (decision 22). */
    @GameTest(template = EMPTY)
    public static void downingIsALethalWound(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Body body = Bodies.of(player);
        h.assertTrue(body.downed() && body.lethal() && !body.stabilized(), "going down did not give a lethal wound: " + body);
        leave(player);
        h.succeed();
    }

    /**
     * Holding the use key on a downed player for five seconds gets them up; getting up only stands them up: the lethal
     * wound stays, the chest at a tenth, its clock started afresh.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void rescueTakesFiveSeconds(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer rescuer = survivor(h);
        long start = h.getTick();
        holdUse(h, rescuer, player);
        h.succeedWhen(() -> {
            Body body = Bodies.of(player);
            h.assertFalse(body.downed(), "not up yet");
            long took = h.getTick() - start;
            h.assertTrue(took >= MedicalConfig.rescueTicks() - 2 && took <= MedicalConfig.rescueTicks() + 8, "the rescue took " + took + " ticks");
            h.assertTrue(body.lethal(), "getting up ended the lethal wound");
            h.assertTrue(Math.abs(body.hp(Part.CHEST) - 1.4f) < 0.01f, "the chest should be at a tenth, is " + body.hp(Part.CHEST));
            h.assertTrue(body.lethalTicks() >= MedicalConfig.lethalWoundTicks() - 10, "the lethal clock did not start afresh: " + body.lethalTicks());
            h.assertTrue(TestEvents.seen(player).equals(List.of("down", "revive")), "expected Down then Revive, saw " + TestEvents.seen(player));
            leave(player);
            leave(rescuer);
        });
    }

    /** Two rescuers get a player up twice as fast. */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void rescuersAddUp(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer one = survivor(h), two = survivor(h);
        long start = h.getTick();
        holdUse(h, one, player);
        holdUse(h, two, player);
        h.succeedWhen(() -> {
            h.assertFalse(Bodies.of(player).downed(), "not up yet");
            long took = h.getTick() - start;
            h.assertTrue(took <= MedicalConfig.rescueTicks() / 2 + 8, "two rescuers took " + took + " ticks");
            FirstsGameTests.has(h, one, "getting someone up with another", Firsts.HELP_UP);
            FirstsGameTests.has(h, two, "getting someone up with another", Firsts.HELP_UP);
            leave(player);
            leave(one);
            leave(two);
        });
    }

    /**
     * The downed clock stands still while someone is at it. Letting go does not throw the progress away at once: past a
     * short grace (a lag spike, a jittery connection) it wears off a tick a tick, and the clock runs again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void rescuePausesTheClock(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer rescuer = survivor(h);
        Body body = Bodies.of(player);
        h.onEachTick(() -> {
            if (h.getTick() <= 40 && h.getTick() % 4 == 0) rescuer.interactOn(player, InteractionHand.MAIN_HAND);
        });
        float[] atLetGo = new float[1];
        h.runAtTickTime(42, () -> {
            h.assertTrue(body.downedTicks() >= MedicalConfig.downedTicks() - 3, "the clock ran during the rescue: " + body.downedTicks());
            h.assertTrue(Rescue.progress(player) > 0.3f, "the rescue made no progress: " + Rescue.progress(player));
            BodyState state = BodySync.state(player, body);
            h.assertTrue(state.down().downed() && state.down().rescue() > 0.3f, "the downed player is not told about the rescue: " + state.down());
            h.assertTrue(BodySync.state(rescuer, Bodies.of(rescuer)).rescuing() > 0.3f, "the rescuer is not told how far along they are");
        });
        h.runAtTickTime(50, () -> {
            // Ten ticks without an interaction: still within the grace, nothing lost.
            atLetGo[0] = Rescue.progress(player);
            h.assertTrue(atLetGo[0] > 0.45f, "a short gap lost the progress: " + atLetGo[0]);
        });
        h.runAtTickTime(80, () -> {
            h.assertTrue(Rescue.progress(player) > 0 && Rescue.progress(player) < atLetGo[0], "the progress did not wear off slowly: " + Rescue.progress(player));
            h.assertTrue(body.downedTicks() < MedicalConfig.downedTicks() - 10, "the clock did not run again after letting go");
            h.assertTrue(BodySync.state(rescuer, Bodies.of(rescuer)).rescuing() == 0, "the rescuer still shows a rescue after letting go");
        });
        h.runAtTickTime(150, () -> {
            h.assertTrue(Rescue.progress(player) == 0, "the progress never wore off");
            h.assertTrue(body.downed(), "a half-done rescue got the player up");
            leave(player);
            leave(rescuer);
            h.succeed();
        });
    }

    /**
     * The downed clock stands still while anyone else treats them (the lead, 2026-12-19), as while they are helped up: a
     * player's bandage from the medical screen on one down, a non-player's use on one out cold (lib 1.37.0
     * {@code MedicalApi#tend}, each tick); either counts as {@code tended}. Once it is done, or the non-player stops, the
     * clock runs again. One down using something in hand on himself is not treated by anyone: his clock runs.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void treatingPausesTheClock(GameTestHelper h) {
        ServerPlayer down = downed(h), out = survivor(h), self = downed(h), medic = survivor(h);
        Body downBody = Bodies.of(down), outBody = Bodies.of(out), selfBody = Bodies.of(self);
        Downed.enter(out, outBody, out.damageSources().generic(), true);
        h.assertTrue(outBody.unconscious(), "the second is not out cold");
        downBody.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        selfBody.addWound(Part.LEFT_LEG, Injuries.LIGHT_BLEED, 1);
        medic.getInventory().setItem(0, new ItemStack(MedicalItems.BANDAGE.get()));
        h.assertTrue(Treatments.request(medic, down.getId(), 0, Part.LEFT_LEG) == null, "the medic's bandage did not start");
        ItemStack own = new ItemStack(MedicalItems.BANDAGE.get());
        self.setItemInHand(InteractionHand.MAIN_HAND, own);
        own.use(h.getLevel(), self, InteractionHand.MAIN_HAND);
        h.assertTrue(self.isUsingItem(), "one down could not use a bandage in hand on himself");
        net.minecraft.world.entity.animal.Sheep sheep = EntityType.SHEEP.create(h.getLevel());
        sheep.moveTo(out.getX() + 1, out.getY(), out.getZ(), 0, 0);
        sheep.setNoAi(true);
        h.getLevel().addFreshEntity(sheep);
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        h.assertFalse(api.tend(down, down), "one tended himself");
        h.onEachTick(() -> {
            if (h.getTick() <= 100) api.tend(sheep, out);
        });
        int[] was = {downBody.downedTicks(), outBody.downedTicks(), selfBody.downedTicks()};
        h.runAtTickTime(50, () -> {
            h.assertTrue(api.tended(down) && api.tended(out) && !api.tended(self) && !api.tended(medic), "who is tended is wrong");
            h.assertTrue(downBody.downedTicks() == was[0], "the clock ran while a medic bandaged him: " + was[0] + " to " + downBody.downedTicks());
            h.assertTrue(outBody.downedTicks() == was[1], "the clock ran while one not a player tended him: " + was[1] + " to " + outBody.downedTicks());
            h.assertTrue(selfBody.downedTicks() <= was[2] - 45, "the clock stood still for one bandaging himself: " + was[2] + " to " + selfBody.downedTicks());
        });
        h.runAtTickTime(150, () -> {
            h.assertTrue(downBody.wound(Part.LEFT_LEG, Injuries.LIGHT_BLEED) == null, "the medic's bandage did not go on");
            h.assertFalse(api.tended(down) || api.tended(out), "still tended once it was over");
            int ranDown = was[0] - downBody.downedTicks(), ranOut = was[1] - outBody.downedTicks();
            h.assertTrue(ranDown >= 80 && ranDown <= 95, "once the bandage was on, the clock should have run some 87 ticks, ran " + ranDown);
            h.assertTrue(ranOut >= 40 && ranOut <= 55, "once she stopped, the clock should have run some 50 ticks, ran " + ranOut);
            self.stopUsingItem();
            sheep.discard();
            for (ServerPlayer p : List.of(down, out, self, medic)) leave(p);
            h.succeed();
        });
    }

    /** A rescue ends with the downed player: dying or leaving clears it, and the rescuer's progress goes with it. */
    @GameTest(template = EMPTY)
    public static void rescueEndsWithTheDowned(GameTestHelper h) {
        ServerPlayer dies = downed(h), leaves = downed(h), rescuer = survivor(h);
        rescuer.interactOn(dies, InteractionHand.MAIN_HAND);
        h.assertTrue(Rescue.helping(rescuer) == dies, "the rescue did not start");
        dies.kill();
        h.assertTrue(Rescue.helping(rescuer) == null, "the rescuer is still helping a dead player");
        rescuer.interactOn(leaves, InteractionHand.MAIN_HAND);
        h.assertTrue(Rescue.helping(rescuer) == leaves, "the second rescue did not start");
        leave(leaves);
        h.assertTrue(Rescue.helping(rescuer) == null, "the rescuer is still helping a player who left");
        leave(dies);
        leave(rescuer);
        h.succeed();
    }

    /** No rescue through a wall: a rescuer who cannot see the downed player is not at it. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void rescueNeedsSight(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer rescuer = survivor(h);
        for (int x = 0; x <= 2; x++) for (int y = 1; y <= 3; y++) h.setBlock(new BlockPos(x, y, 3), Blocks.STONE);
        Vec3 behind = h.absoluteVec(new Vec3(1.5, 1, 4.5));
        rescuer.moveTo(behind.x, behind.y, behind.z, 180, 0);
        holdUse(h, rescuer, player);
        h.runAtTickTime(20, () -> {
            h.assertTrue(Rescue.progress(player) == 0, "a rescuer behind a wall made progress: " + Rescue.progress(player));
            leave(player);
            leave(rescuer);
            h.succeed();
        });
    }

    /** Who may help: not a downed player; with rescueSquadOnly, only a squad mate (here: a scoreboard team). */
    @GameTest(template = EMPTY)
    public static void whoMayRescue(GameTestHelper h) {
        ServerPlayer player = downed(h);
        ServerPlayer alsoDown = downed(h), stranger = survivor(h), mate = survivor(h);
        alsoDown.interactOn(player, InteractionHand.MAIN_HAND);
        h.assertTrue(Rescue.helping(alsoDown) == null, "a downed player started a rescue");
        // The whitelist refuses the click first; Rescue's own rule says no as well.
        h.assertFalse(Rescue.canRescue(alsoDown, player), "a downed player may help another up");
        h.assertFalse(Rescue.canRescue(FakePlayerFactory.getMinecraft(h.getLevel()), player), "a fake player (a machine) may help a player up");
        h.assertTrue(Rescue.canRescue(stranger, player), "anyone who is up should be able to help by default");
        Scoreboard scoreboard = h.getLevel().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("apoc_medical_gt_" + player.getScoreboardName());
        try {
            scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mate.getScoreboardName(), team);
            MedicalConfig.with(MedicalConfig.RESCUE_SQUAD_ONLY, true, () -> {
                h.assertFalse(Rescue.canRescue(stranger, player), "a stranger could help with rescueSquadOnly");
                h.assertTrue(Rescue.canRescue(mate, player), "a team mate could not help with rescueSquadOnly");
            });
        } finally {
            scoreboard.removePlayerTeam(team);
        }
        leave(player);
        leave(alsoDown);
        leave(stranger);
        leave(mate);
        h.succeed();
    }

    /**
     * With rescueSquadOnly a companion is of her owner's squad (lib 1.24.0; a sheep {@link TestCompanions} says is his
     * stands in for her): she may help him and his team mate up, not a stranger; down herself, his team mate may help her
     * up, a stranger may not. One nobody owns may help no player up under that rule, and anyone may help her. Without the
     * rule, anyone may help anyone.
     */
    @GameTest(template = EMPTY)
    public static void companionsAreOfTheirOwnersSquad(GameTestHelper h) {
        ServerPlayer owner = downed(h), mate = downed(h), stranger = downed(h);
        ServerPlayer mateUp = survivor(h), strangerUp = survivor(h);
        // Inside the 3 × 3 room (its barrier walls block sight), within reach of the players at its middle.
        net.minecraft.world.entity.animal.Sheep hers = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(2.5, 1, 0.5));
        net.minecraft.world.entity.animal.Sheep nobodys = h.spawnWithNoFreeWill(EntityType.SHEEP, new Vec3(0.5, 1, 2.5));
        TestCompanions.own(hers, owner.getUUID());
        Scoreboard scoreboard = h.getLevel().getScoreboard();
        PlayerTeam team = scoreboard.addPlayerTeam("apoc_medical_gt_" + owner.getScoreboardName());
        dev.apoc.lib.service.MedicalApi api = dev.apoc.lib.service.MedicalApi.get();
        try {
            scoreboard.addPlayerToTeam(owner.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mate.getScoreboardName(), team);
            scoreboard.addPlayerToTeam(mateUp.getScoreboardName(), team);
            h.assertTrue(owner.getUUID().equals(dev.apoc.lib.service.CompanionQuery.get().ownerOf(hers)), "the stand-in does not say she is his: "
                    + dev.apoc.lib.service.CompanionQuery.get());
            h.assertTrue(dev.apoc.lib.service.SquadView.get().sameSquad(hers, owner), "she is not of her owner's squad");
            h.assertTrue(hers.distanceTo(owner) < 4.5 && hers.hasLineOfSight(owner), "she is " + hers.distanceTo(owner) + " blocks from him, or cannot see him");
            MedicalConfig.with(MedicalConfig.RESCUE_SQUAD_ONLY, true, () -> {
                h.assertTrue(api.help(hers, owner), "with rescueSquadOnly she may not help her owner up");
                h.assertTrue(api.help(hers, mate), "with rescueSquadOnly she may not help his team mate up");
                h.assertFalse(api.help(hers, stranger), "with rescueSquadOnly she helped a stranger up");
                h.assertFalse(api.help(nobodys, owner), "with rescueSquadOnly one nobody owns helped a player up");
                hurt(hers, hers.damageSources().magic(), 30);
                hurt(nobodys, nobodys.damageSources().magic(), 30);
                h.assertTrue(Downed.is(hers) && Downed.is(nobodys), "the sheep are not down");
                h.assertTrue(Rescue.canRescue(mateUp, hers), "with rescueSquadOnly her owner's team mate may not help her up");
                h.assertFalse(Rescue.canRescue(strangerUp, hers), "with rescueSquadOnly a stranger may help her up");
                h.assertTrue(Rescue.canRescue(strangerUp, nobodys), "one nobody owns is helped by anyone");
            });
            h.assertTrue(Rescue.canRescue(strangerUp, hers), "without rescueSquadOnly a stranger may not help her up");
        } finally {
            scoreboard.removePlayerTeam(team);
            TestCompanions.own(hers, null);
            hers.discard();
            nobodys.discard();
            for (ServerPlayer p : List.of(owner, mate, stranger, mateUp, strangerUp)) leave(p);
        }
        h.succeed();
    }

    /** Once up, the lethal wound drains the chest a step a second and the player bleeds out when it runs out. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void lethalWoundDrains(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        body.setLethalTicks(41);
        h.runAtTickTime(25, () -> h.assertTrue(body.hp(Part.CHEST) < 1.4f * 0.6f, "the chest did not drain: " + body.hp(Part.CHEST)));
        h.succeedWhen(() -> {
            h.assertTrue(player.isDeadOrDying(), "the lethal wound ran out and the player lives");
            TestEvents.Death death = TestEvents.death(player);
            h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.bleed_out"), "expected to bleed out, died of " + death);
            leave(player);
        });
    }

    /** Lethally wounded and up: new damage that reaches the chest kills; damage a limb takes does not. */
    @GameTest(template = EMPTY)
    public static void hurtAgainDies(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        hurt(player, arrowAt(player, 1.2, -0.5, null), 1);
        h.assertFalse(player.isDeadOrDying(), "a hit the arm took killed a lethally wounded player");
        hurt(player, arrowAt(player, 1.2, 0, null), 0.5f);
        h.assertTrue(player.isDeadOrDying(), "a hit to the chest did not kill a lethally wounded player");
        h.assertFalse(Bodies.of(player).downed(), "a lethally wounded player went down a second time");
        leave(player);
        h.succeed();
    }

    /** Bleeding from wounds is not new damage: it drains the lethal chest until it runs out. */
    @GameTest(template = EMPTY)
    public static void bleedingDrainsTheLethalChest(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        body.addWound(Part.CHEST, Injuries.LIGHT_BLEED, 1);
        Conditions.bleed(player);
        h.assertFalse(player.isDeadOrDying(), "a light bleed killed a lethally wounded player outright");
        h.assertTrue(Math.abs(body.hp(Part.CHEST) - (1.4f - 0.03f)) < 1e-3, "the bleed did not drain the chest: " + body.hp(Part.CHEST));
        body.set(Part.CHEST, 0.01f);
        Bodies.apply(player, body);
        Conditions.bleed(player);
        h.assertTrue(player.isDeadOrDying(), "a chest bled empty did not kill");
        h.assertFalse(body.downed(), "a lethally wounded player went down a second time");
        leave(player);
        h.succeed();
    }

    /** The lethal chest is the wound: healing leaves it as it is. The rest heals as usual. */
    @GameTest(template = EMPTY)
    public static void lethalChestDoesNotHeal(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().fall(), 4);
        h.assertFalse(player.isDeadOrDying(), "a fall the legs took killed a lethally wounded player");
        player.heal(100);
        h.assertTrue(Math.abs(body.hp(Part.CHEST) - 1.4f) < 1e-3, "healing filled a lethal chest: " + body.hp(Part.CHEST));
        h.assertTrue(Math.abs(body.hp(Part.LEFT_LEG) - 10) < 1e-3, "the legs did not heal: " + body);
        leave(player);
        h.succeed();
    }

    /** A surgery kit stops the drain (the clock stands still); a surgery bed ends the wound, and the chest heals again. */
    @GameTest(template = EMPTY, timeoutTicks = 40)
    public static void stabilizeAndOperate(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical stabilize " + player.getScoreboardName());
        int ticks = body.lethalTicks();
        h.runAtTickTime(10, () -> {
            h.assertTrue(body.stabilized() && body.lethalTicks() == ticks, "a stabilized lethal wound kept draining: " + body.lethalTicks());
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "apoc_medical operate " + player.getScoreboardName());
            h.assertFalse(body.lethal() || body.stabilized(), "the operation did not end the lethal wound: " + body);
            player.heal(100);
            h.assertTrue(Math.abs(body.hp(Part.CHEST) - 7) < 1e-3, "after the operation the chest should heal to half, is " + body.hp(Part.CHEST));
            leave(player);
            h.succeed();
        });
    }

    /**
     * Direct deaths (design doc): lava that empties the chest kills where fire downs; lava or a fall while down kills
     * outright.
     */
    @GameTest(template = EMPTY)
    public static void directDeaths(GameTestHelper h) {
        ServerPlayer burnt = survivor(h), molten = survivor(h);
        for (ServerPlayer p : new ServerPlayer[] {burnt, molten}) {
            Body body = Bodies.of(p);
            body.set(Part.CHEST, 0.5f);
            Bodies.apply(p, body);
        }
        // 4 over the whole body: the chest takes 0.79, the head 0.39.
        hurt(burnt, burnt.damageSources().inFire(), 4);
        h.assertTrue(Bodies.of(burnt).downed() && !burnt.isDeadOrDying(), "fire that emptied the chest should down");
        hurt(molten, molten.damageSources().lava(), 4);
        h.assertTrue(molten.isDeadOrDying() && !Bodies.of(molten).downed(), "lava that emptied the chest should kill");
        ServerPlayer inLava = downed(h), fell = downed(h);
        hurt(inLava, inLava.damageSources().lava(), 0.5f);
        h.assertTrue(inLava.isDeadOrDying(), "lava did not kill a downed player");
        hurt(fell, fell.damageSources().fall(), 1);
        h.assertTrue(fell.isDeadOrDying(), "a fall did not kill a downed player");
        for (ServerPlayer p : new ServerPlayer[] {burnt, molten, inLava, fell}) leave(p);
        h.succeed();
    }

    /** Going down gets the player off their mount, and they cannot mount while down (#8). */
    @GameTest(template = EMPTY)
    public static void downedLeaveMounts(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Boat boat = h.spawn(EntityType.BOAT, 1, 1, 1);
        h.assertTrue(player.startRiding(boat, true), "the player could not get in the boat");
        hurt(player, player.damageSources().magic(), 30);
        h.assertFalse(player.isPassenger(), "a downed player is still in the boat");
        h.assertFalse(player.startRiding(boat), "a downed player got in the boat");
        leave(player);
        h.succeed();
    }

    /**
     * The downed may sit in what carries the downed, and in nothing else. Sat there they do not crawl, but their clock
     * runs, and stands still while someone is at it, who gets them up as anywhere; off it, they crawl again.
     */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void downedSitInWhatCarriesThem(GameTestHelper h) {
        ServerPlayer player = downed(h), rescuer = survivor(h);
        Body body = Bodies.of(player);
        Minecart cart = h.spawn(EntityType.MINECART, 1, 1, 1);
        Boat boat = h.spawn(EntityType.BOAT, 1, 1, 1);
        int[] clock = new int[2];
        h.startSequence()
                .thenExecute(() -> {
                    h.assertFalse(player.startRiding(boat, true), "a downed player got in the boat");
                    h.assertTrue(player.startRiding(cart, true), "a downed player could not get in what carries them");
                    clock[0] = body.downedTicks();
                })
                .thenExecuteAfter(20, () -> {
                    NeoForge.EVENT_BUS.post(new PlayerTickEvent.Pre(player));
                    NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
                    h.assertTrue(player.getVehicle() == cart && body.downed(), "they are off it, or up");
                    h.assertTrue(player.getForcedPose() == null, "they crawl as they sit: " + player.getForcedPose());
                    h.assertTrue(clock[0] - body.downedTicks() >= 18, "their clock does not run: " + clock[0] + " to " + body.downedTicks());
                    h.assertFalse(player.startRiding(boat, true), "from it, they got in the boat");
                    clock[0] = body.downedTicks();
                    player.stopRiding();
                })
                .thenExecuteAfter(2, () -> {
                    h.assertTrue(!player.isPassenger() && player.getForcedPose() == Pose.SWIMMING, "off it, they do not crawl");
                    player.startRiding(cart, true);
                    clock[1] = body.downedTicks();
                    holdUse(h, rescuer, player);
                })
                .thenWaitUntil(() -> h.assertFalse(body.downed(), "not up yet"))
                .thenExecute(() -> {
                    h.assertTrue(player.getVehicle() == cart, "got up, they are off it");
                    leave(player);
                    leave(rescuer);
                })
                .thenSucceed();
    }

    /**
     * A crawl another mod lets go of during the player's own tick (TaCZ's crawl clears the forced pose, #8) is forced
     * again at the end of that tick, before anything else runs.
     */
    @GameTest(template = EMPTY)
    public static void crawlForcedAgain(GameTestHelper h) {
        ServerPlayer player = downed(h);
        player.setForcedPose(null);
        player.setPose(Pose.STANDING);
        NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player));
        h.assertTrue(player.getForcedPose() == Pose.SWIMMING && player.getPose() == Pose.SWIMMING, "the crawl was not forced again: " + player.getPose());
        leave(player);
        h.succeed();
    }

    /**
     * While down, damage is booked as ever (decision 30: only after getting up does new damage to the chest kill): a hit
     * to the empty chest does not kill; the head giving out does.
     */
    @GameTest(template = EMPTY)
    public static void downedHitsAreBooked(GameTestHelper h) {
        ServerPlayer player = downed(h);
        // Crawling, the player is 0.6 tall: the chest band is at about two thirds of that.
        double chest = player.getBbHeight() * 0.65;
        hurt(player, arrowAt(player, chest, 0, null), 3);
        h.assertTrue(Math.abs(Bodies.of(player).hp(Part.HEAD) - 7) < 1e-3, "the arrow missed the chest: " + Bodies.of(player));
        hurt(player, player.damageSources().inFire(), 2);
        h.assertFalse(player.isDeadOrDying(), "a hit to a downed player's chest killed");
        h.assertTrue(Bodies.of(player).downed(), "the player is no longer down");
        hurt(player, arrowAt(player, player.getBbHeight() * 0.9, 0, null), 10);
        h.assertTrue(player.isDeadOrDying(), "the head giving out did not kill a downed player");
        leave(player);
        h.succeed();
    }

    /** Lingering conditions (starving here) drain a lethal chest rather than kill outright, like bleeding. */
    @GameTest(template = EMPTY)
    public static void lingeringConditionsDrain(GameTestHelper h) {
        ServerPlayer player = downed(h);
        Downed.revive(player, null);
        Body body = Bodies.of(player);
        hurt(player, player.damageSources().starve(), 0.5f);
        h.assertFalse(player.isDeadOrDying(), "starving killed a lethally wounded player outright");
        h.assertTrue(body.hp(Part.CHEST) < 1.4f, "starving did not drain the chest: " + body.hp(Part.CHEST));
        hurt(player, player.damageSources().starve(), 5);
        h.assertTrue(player.isDeadOrDying(), "a chest starved empty did not kill");
        leave(player);
        h.succeed();
    }

    /**
     * A death apoc-medical decided that another mod cancels and writes health back to (a mod's own totem): logged, and
     * taken as a totem's save; the body comes back with the health given.
     */
    @GameTest(template = EMPTY)
    public static void overturnedDeathStands(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.addTag(TestEvents.OVERTURN);
        Bodies.of(player).setLethal(true);
        long logged = count();
        hurt(player, arrowAt(player, 1.6, 0, null), 10);
        h.assertFalse(player.isDeadOrDying(), "the stand-in totem did not keep the player alive");
        Body body = Reconciler.settle(player);
        h.assertFalse(body.dead(), "the body stayed dead after the save: " + body);
        h.assertTrue(Math.abs(player.getHealth() - 3) < 1e-3 && Math.abs(body.health() - 3) < 1e-3, "expected 3 health after the save, have " + player.getHealth() + " for " + body);
        h.assertTrue(count() > logged, "the overturned death was not logged");
        leave(player);
        h.succeed();
    }

    /** With disableTotems the overturned death goes ahead anyway. */
    @GameTest(template = EMPTY)
    public static void overturnedDeathRefused(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        player.addTag(TestEvents.OVERTURN);
        Bodies.of(player).setLethal(true);
        MedicalConfig.withPackRules(true, false, () -> hurt(player, arrowAt(player, 1.6, 0, null), 10));
        h.assertTrue(player.isDeadOrDying(), "with disableTotems a cancelled death still did not go ahead");
        leave(player);
        h.succeed();
    }

    /**
     * Kept alive past the death without the death event (a mod that changes vanilla's totem check): the reconciliation
     * finds a dead body with health left, logs it, and with disableTotems kills.
     */
    @GameTest(template = EMPTY)
    public static void savedPastTheDeathEvent(GameTestHelper h) {
        ServerPlayer saved = survivor(h), refused = survivor(h);
        Bodies.of(saved).setFatal(true);
        long logged = count();
        Reconciler.settle(saved);
        h.assertFalse(saved.isDeadOrDying() || Bodies.of(saved).dead(), "a save past the death event was not taken");
        h.assertTrue(count() > logged, "the save was not logged");
        Bodies.of(refused).setFatal(true);
        MedicalConfig.withPackRules(true, false, () -> Reconciler.settle(refused));
        h.assertTrue(refused.isDeadOrDying(), "with disableTotems a save past the death event stood");
        leave(saved);
        leave(refused);
        h.succeed();
    }

    /**
     * Head at zero puts the player into a 30s unconscious coma (lying flat, immobilized, no whitelisted items); a hit on
     * the legs does not kill, a second head hit does; rescue revives head and chest to 10% with a lethal wound, and another
     * hit to the head kills.
     */
    @GameTest(template = EMPTY, timeoutTicks = 160)
    public static void headZeroEntersUnconsciousComa(GameTestHelper h) {
        ServerPlayer execTarget = survivor(h), revived = survivor(h), rescuer = survivor(h);
        hurt(execTarget, arrowAt(execTarget, 1.6, 0, null), 10);
        Body execBody = Bodies.of(execTarget);
        h.assertTrue(execBody.downed() && execBody.unconscious() && Downed.out(execTarget), "head=0 did not enter coma: " + execBody);
        h.assertFalse(execTarget.isDeadOrDying(), "head=0 killed instead of entering coma");
        h.assertTrue(execBody.downedTicks() == MedicalConfig.unconsciousTicks(), "coma clock wrong: " + execBody.downedTicks());
        h.assertTrue(execTarget.getPose() == Pose.SLEEPING, "coma pose is not SLEEPING: " + execTarget.getPose());
        h.assertTrue(execTarget.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0, "coma did not immobilize");
        execTarget.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MedicalItems.BANDAGE.get()));
        h.assertTrue(NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(execTarget, InteractionHand.MAIN_HAND)).isCanceled(),
                "coma did not block usable_while_downed item");
        h.assertTrue(PlayerActionEvent.check(execTarget, ResourceLocation.fromNamespaceAndPath("apoc_raid", "fire_signal")).isCanceled(),
                "coma did not block downed action");
        // Lying flat the box is half a block high: its lowest fifth is the legs, its top quarter the head.
        hurt(execTarget, arrowAt(execTarget, 0.05, 0, null), 5);
        h.assertFalse(execTarget.isDeadOrDying() || execBody.hp(Part.HEAD) > 0, "a hit on the legs in coma killed, or the head came back: " + execBody);
        hurt(execTarget, arrowAt(execTarget, 0.45, 0, null), 5);
        h.assertTrue(execTarget.isDeadOrDying(), "second head hit in coma did not kill");

        hurt(revived, arrowAt(revived, 1.6, 0, null), 10);
        // An arrow that hard to the head bleeds more often than not (by the player's own random). Up again, a bleed drains
        // the head on the server's 20-tick clock, which can fall between getting up and the check below: what getting up
        // leaves is what this is about, so the arrow's wounds go.
        Bodies.of(revived).removeWoundsIf((id, wound) -> true);
        holdUse(h, rescuer, revived);
        h.succeedWhen(() -> {
            Body body = Bodies.of(revived);
            h.assertFalse(body.downed() || body.unconscious(), "coma player was not rescued");
            h.assertTrue(body.lethal(), "revived coma player lacks lethal wound");
            h.assertTrue(Math.abs(body.hp(Part.HEAD) - 0.7f) < 0.01f && Math.abs(body.hp(Part.CHEST) - 1.4f) < 0.01f,
                    "revived coma head/chest not at 10%: " + body);
            hurt(revived, arrowAt(revived, 1.6, 0, null), 1);
            h.assertTrue(revived.isDeadOrDying(), "hitting revived lethal head did not kill outright");
            leave(execTarget);
            leave(revived);
            leave(rescuer);
        });
    }

    /** Give-up kills downed/coma players with bleed_out, and does nothing to a merely fainted player. */
    @GameTest(template = EMPTY)
    public static void giveUpKillsDownedOnly(GameTestHelper h) {
        ServerPlayer fainted = survivor(h), coma = survivor(h);
        Downed.faint(fainted, Bodies.of(fainted), 200);
        h.assertTrue(Downed.fainted(fainted) && !Downed.is(fainted), "player did not faint");
        if (Downed.is(fainted)) Downed.bleedOut(fainted);
        h.assertFalse(fainted.isDeadOrDying(), "fainted player should not be downed for give-up");

        hurt(coma, arrowAt(coma, 1.6, 0, null), 10);
        h.assertTrue(Downed.is(coma) && Downed.unconscious(coma), "coma did not start");
        Downed.bleedOut(coma);
        h.assertTrue(coma.isDeadOrDying(), "bleedOut did not kill coma player");
        TestEvents.Death death = TestEvents.death(coma);
        h.assertTrue(death != null && death.message().equals("death.attack.apoc_medical.bleed_out"), "wrong death message: " + death);
        leave(fainted);
        leave(coma);
        h.succeed();
    }

    /**
     * Pain above the shock threshold puts the player in a 10s blackout (lying flat, no lethal wound) that wakes on its
     * own with a cooldown, or wakes early when a teammate holds Use.
     */
    @GameTest(template = EMPTY, timeoutTicks = 120)
    public static void painShockFaintsAndWakes(GameTestHelper h) {
        ServerPlayer shocked = survivor(h), helped = survivor(h), helper = survivor(h);
        Body sb = Bodies.of(shocked);
        for (Part p : new Part[] {Part.LEFT_LEG, Part.RIGHT_LEG, Part.LEFT_ARM, Part.RIGHT_ARM}) sb.addWound(p, Injuries.FRACTURE, 1);
        h.runAtTickTime(3, () -> {
            h.assertTrue(sb.fainted() && !sb.downed() && !sb.lethal(), "severe pain did not trigger temporary faint: " + sb);
            h.assertTrue(shocked.getPose() == Pose.SLEEPING, "fainted player not lying flat: " + shocked.getPose());
            sb.removeWoundsIf((id, w) -> true);
            sb.setFaintTicks(2);
        });
        h.runAtTickTime(7, () -> {
            h.assertFalse(sb.fainted(), "fainted player did not wake up when timer ended");
            h.assertTrue(sb.shockCooldown() > 0 && shocked.getPose() == Pose.STANDING, "waking did not set cooldown or stand up: " + shocked.getPose());
        });

        Downed.faint(helped, Bodies.of(helped), 200);
        h.onEachTick(() -> {
            if (h.getTick() % 4 == 0 && Downed.fainted(helped)) helper.interactOn(helped, InteractionHand.MAIN_HAND);
        });
        h.succeedWhen(() -> {
            h.assertFalse(Downed.fainted(helped) || Bodies.of(helped).lethal(), "helper did not wake fainted player cleanly");
            leave(shocked);
            leave(helped);
            leave(helper);
        });
    }

    /** A faint stops neither the lethal wound's clock nor its own while someone is waking the player: whichever ends it first. */
    @GameTest(template = EMPTY, timeoutTicks = 100)
    public static void faintClocksRunOn(GameTestHelper h) {
        ServerPlayer lethal = survivor(h), helped = survivor(h), helper = survivor(h);
        Body lb = Bodies.of(lethal);
        Downed.enter(lethal, lb, lethal.damageSources().generic());
        Downed.revive(lethal, null);
        int before = lb.lethalTicks();
        Downed.faint(lethal, lb, 200);
        int faint = Rescue.wakeTicks() / 2;
        Downed.faint(helped, Bodies.of(helped), faint);
        h.onEachTick(() -> {
            if (h.getTick() % 4 == 0 && Downed.fainted(helped)) helper.interactOn(helped, InteractionHand.MAIN_HAND);
        });
        h.runAtTickTime(20, () -> h.assertTrue(lb.fainted() && before - lb.lethalTicks() >= 19,
                "the lethal wound's clock stood still in a faint: " + before + " then " + lb.lethalTicks()));
        h.runAtTickTime(faint + 6, () -> {
            h.assertFalse(Downed.fainted(helped), "being woken held up the faint's own clock");
            leave(lethal);
            leave(helped);
            leave(helper);
            h.succeed();
        });
    }

    /** Fainting stops a use from the medical screen, as going down does. */
    @GameTest(template = EMPTY)
    public static void faintingStopsATreatment(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        Body body = Bodies.of(player);
        body.addWound(Part.LEFT_ARM, Injuries.LIGHT_BLEED, 1);
        player.getInventory().setItem(3, new ItemStack(MedicalItems.BANDAGE.get()));
        h.assertTrue(Treatments.request(player, player.getId(), 3, Part.LEFT_ARM) == null && Treatments.underWay(player), "the bandage did not start");
        Downed.faint(player, body, 100);
        h.assertFalse(Treatments.underWay(player), "fainting did not stop the bandage");
        leave(player);
        h.succeed();
    }

    /**
     * A surgery bed lets go only of the pose it forced: someone who faints on one lies flat on the ground until they wake;
     * someone in the coma stays flat tick after tick; someone asleep in a vanilla bed who faints is woken from the sleep.
     */
    @GameTest(template = EMPTY)
    public static void lyingFlatHolds(GameTestHelper h) {
        ServerPlayer onBed = SurgeryGameTests.lying(h), coma = survivor(h), sleeper = survivor(h);
        tick(onBed);
        h.assertTrue(Lying.is(onBed) && onBed.getForcedPose() == Pose.SLEEPING, "not lying on the bed");
        Downed.faint(onBed, Bodies.of(onBed), 100);
        for (int i = 0; i < 3; i++) {
            tick(onBed);
            h.assertTrue(!Lying.is(onBed) && onBed.getForcedPose() == Pose.SLEEPING && onBed.getPose() == Pose.SLEEPING,
                    "fainted off a bed, and not lying flat: " + onBed.getPose() + ", forced " + onBed.getForcedPose());
        }
        Downed.wake(onBed, Bodies.of(onBed));
        tick(onBed);
        h.assertTrue(onBed.getForcedPose() == null && onBed.getPose() == Pose.STANDING, "woken, and still lying: " + onBed.getPose());

        hurt(coma, arrowAt(coma, 1.6, 0, null), 10);
        for (int i = 0; i < 3; i++) {
            tick(coma);
            h.assertTrue(Downed.unconscious(coma) && coma.getForcedPose() == Pose.SLEEPING && coma.getPose() == Pose.SLEEPING,
                    "in the coma, and not lying flat: " + coma.getPose() + ", forced " + coma.getForcedPose());
        }

        sleeper.startSleeping(sleeper.blockPosition());
        h.assertTrue(sleeper.isSleeping(), "the sleeper did not go to sleep");
        Downed.faint(sleeper, Bodies.of(sleeper), 100);
        h.assertTrue(!sleeper.isSleeping() && sleeper.getForcedPose() == Pose.SLEEPING, "fainted asleep in a bed, and the sleep went on");
        for (ServerPlayer p : List.of(onBed, coma, sleeper)) leave(p);
        h.succeed();
    }

    private static void tick(ServerPlayer player) {
        player.tickCount++;
        player.doTick();
    }

    private static long count() {
        return ViolationLog.counts().getOrDefault(DamagePipeline.OVERTURNED, 0L);
    }
}
