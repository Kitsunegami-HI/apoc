package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.FIELD;
import static dev.apoc.companion.gametest.Squaddies.at;
import static dev.apoc.companion.gametest.Squaddies.companion;
import static dev.apoc.companion.gametest.Squaddies.discard;
import static dev.apoc.companion.gametest.Squaddies.ground;
import static dev.apoc.companion.gametest.Squaddies.job;
import static dev.apoc.companion.gametest.Squaddies.leave;
import static dev.apoc.companion.gametest.Squaddies.now;
import static dev.apoc.companion.gametest.Squaddies.player;
import static dev.apoc.companion.gametest.Squaddies.sky;
import static dev.apoc.companion.gametest.Squaddies.wall;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.Lines;
import dev.apoc.companion.body.Fight;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.Positions;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.Stances;
import dev.apoc.companion.brain.TacticalDirective;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.speech.LineSpoken;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.gear.ordnance.ThrownOrdnanceEntity;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The squad in a fight (design doc: companions, squad AI, 实际做法：交战; the squad AI plan, 六): the contact called out and
 * answered; on his lead, in cover and holding until he fires; spreading into cover of their own, apart and out of each
 * other's line; the point by weapon and by specialty; lying down only where it is allowed; peeking from cover and dropping
 * back, staying down under fire; no more than half reloading; whom each fires at, a focus mark; grenades and flashbangs
 * only when the rule lets them and never on a friend; a retreat by bounds, with smoke and one dragged. In the 40 × 8 × 40
 * field, the enemies standing (no AI, not to be hurt), guns stood in for by marked crossbows ({@link TestWeapons}).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class CombatGameTests {
    private CombatGameTests() {}

    // --- the enemies

    /** One of the infected, standing (it does not move or go for anyone), unhurt by what they fire. */
    static Infected standing(GameTestHelper h, double x, double z) {
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(x, 0, z));
        shambler.setNoAi(true);
        shambler.setInvulnerable(true);
        shambler.setPersistenceRequired();
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return shambler;
    }

    /** A bandit with a gun (a crossbow), standing (it does not move or shoot), unhurt: one who shoots, to take cover from. */
    static Bandit shooter(GameTestHelper h, double x, double z) {
        Bandit b = h.spawn(Bandits.BANDIT.get(), new Vec3(x, 0, z));
        b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        b.setNoAi(true);
        b.setInvulnerable(true);
        // More than 32 blocks from any player, a monster may despawn.
        b.setPersistenceRequired();
        return b;
    }

    /** He fires an arrow at {@code at}: his lead. */
    static void fire(GameTestHelper h, ServerPlayer owner, LivingEntity at) {
        Squaddies.face(owner, at.getBoundingBox().getCenter());
        Arrow arrow = new Arrow(h.getLevel(), owner, new ItemStack(Items.ARROW), null);
        arrow.moveTo(owner.getEyePosition());
        arrow.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0, 3, 0);
        h.getLevel().addFreshEntity(arrow);
    }

    /**
     * Clears what earlier tests may have left in and about the field (the field's template is all air, so placing it clears
     * nothing, and a test that failed leaves what it spawned): blocks in it and within 24 of it above its floor, mobs and
     * thrown things and test players as far as a marksman sees. Before anything of this test's own.
     */
    static void clean(GameTestHelper h) {
        for (int x = -24; x < 64; x++) {
            for (int z = -24; z < 64; z++) {
                for (int y = 0; y < 8; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    net.minecraft.world.level.block.state.BlockState state = h.getBlockState(p);
                    if (!state.isAir() && !state.is(Blocks.STRUCTURE_BLOCK)) h.setBlock(p, Blocks.AIR);
                }
            }
        }
        // Mobs as far as a marksman sees, past the cleared blocks.
        AABB about = new AABB(h.absoluteVec(new Vec3(-100, -4, -100)), h.absoluteVec(new Vec3(140, 12, 140)));
        for (net.minecraft.world.entity.Entity e : h.getLevel().getEntities((net.minecraft.world.entity.Entity) null, about,
                e -> !(e instanceof net.minecraft.world.entity.player.Player))) {
            e.discard();
        }
        for (ServerPlayer p : List.copyOf(h.getLevel().getServer().getPlayerList().getPlayers())) {
            if (p.getGameProfile().getName().startsWith("br-") && about.contains(p.position())) leave(p);
        }
    }

    /** Arms her with a gun with a full magazine ({@link TestMagazine}): she does not begin the fight reloading. */
    static CompanionEntity loaded(CompanionEntity her, WeaponClass kind) {
        her.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.loaded(kind));
        return her;
    }

    static Fight fight(CompanionEntity her) {
        return her.body().fight();
    }

    /** Whether she is at her point to fight from, there and still. */
    static boolean settled(CompanionEntity her) {
        Positions.Pick p = fight(her).pick();
        return p != null && job(her) != null && job(her).kind().fighting() && Math.hypot(her.getX() - p.spot().getX() - 0.5, her.getZ() - p.spot().getZ() - 0.5) <= 0.7
                && her.getNavigation().isDone();
    }

    /** Whether nothing solid is between {@code from}'s eyes and {@code point}. */
    static boolean sees(GameTestHelper h, LivingEntity from, Vec3 point) {
        return h.getLevel().clip(new ClipContext(from.getEyePosition(), point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getType() == HitResult.Type.MISS;
    }

    static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    static Vec3 spot(CompanionEntity her) {
        return Vec3.atBottomCenterOf(fight(her).pick().spot());
    }

    /** What {@code her} threw that is in the world now. */
    static List<ThrownOrdnanceEntity> thrown(GameTestHelper h, CompanionEntity her) {
        AABB all = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(64);
        return h.getLevel().getEntitiesOfClass(ThrownOrdnanceEntity.class, all, t -> t.getOwner() == her);
    }

    static int carried(CompanionEntity her, Item item) {
        return Carried.count(her, new ItemStack(item));
    }

    static String key(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
    }

    // --- the contact

    /**
     * One of the infected comes into sight 20 blocks off at his eleven o'clock: one of the two calls it out (the clock from
     * where he faces, how far from him, what it is, on the level), once; the other answers.
     */
    @GameTest(template = FIELD, batch = "combat_contact", timeoutTicks = 400)
    public static void theContactIsCalledOutAndAnswered(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 8.5, 0);
        CompanionEntity a = loaded(companion(h, 18.5, 7.5, owner, "gametest/marksman", WeaponClass.RIFLE), WeaponClass.RIFLE);
        CompanionEntity b = loaded(companion(h, 22.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE), WeaponClass.RIFLE);
        Infected[] it = {null};
        List<LineSpoken> said = new ArrayList<>();
        h.startSequence()
                .thenIdle(20)
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    double r = Math.toRadians(30);
                    it[0] = standing(h, 20.5 + Math.sin(r) * 20, 8.5 + Math.cos(r) * 20);
                })
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(a, b));
                    h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.CONTACT_REPLY)), "no answer to a contact yet: "
                            + said.stream().map(LineSpoken::event).toList());
                })
                .thenExecute(() -> {
                    try {
                        List<LineSpoken> contacts = said.stream().filter(l -> l.event().equals(Lines.CONTACT)).toList();
                        h.assertTrue(contacts.size() == 1, "not called out once: " + said.stream().map(l -> l.event() + "@" + l.at() + " by " + (l.her() == a ? "a" : "b")
                                + " " + l.fills().values().stream().map(Component::getString).toList()).toList());
                        LineSpoken c = contacts.getFirst();
                        h.assertTrue(key(c.fills().get("clock")).equals("apoc_companion.squad.clock.11"), "the clock is " + key(c.fills().get("clock")));
                        Component d = c.fills().get("distance");
                        h.assertTrue(d.getContents() instanceof TranslatableContents t && t.getKey().equals("apoc_companion.squad.distance")
                                && String.valueOf(t.getArgs()[0]).equals("20"), "the distance is " + d.getString());
                        h.assertTrue(key(c.fills().get("kind")).equals("apoc_companion.squad.kind.infected"), "the kind is " + key(c.fills().get("kind")));
                        h.assertTrue(c.fills().get("height").getString().isEmpty(), "on the level, called " + c.fills().get("height").getString());
                        LineSpoken reply = said.stream().filter(l -> l.event().equals(Lines.CONTACT_REPLY)).findFirst().orElseThrow();
                        h.assertTrue(reply.her() != c.her(), "she answered her own call");
                        h.assertTrue(reply.at() > c.at(), "the answer came before the call");
                    } finally {
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- on his lead

    /**
     * On his lead (the default), a bandit with a gun 24 blocks off and low walls between: each of the two goes into cover of
     * her own (hidden from it crouching, three or more apart), and holds her fire; he fires, and they do.
     */
    @GameTest(template = FIELD, batch = "combat_lead", timeoutTicks = 700)
    public static void onHisLeadTheyTakeCoverAndHoldUntilHeFires(GameTestHelper h) {
        clean(h);
        wall(h, 11, 12, 13, 12, 1);
        wall(h, 18, 12, 22, 12, 1);
        wall(h, 27, 12, 29, 12, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = companion(h, 18.5, 5.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        long[] fired = {Long.MAX_VALUE};
        List<long[]> shots = new ArrayList<>();
        int[] seen = {a.shots(), b.shots()};
        h.onEachTick(() -> {
            if (a.shots() != seen[0] || b.shots() != seen[1]) shots.add(new long[] {now(h)});
            seen[0] = a.shots();
            seen[1] = b.shots();
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = shooter(h, 20.5, 30.5))
                .thenWaitUntil(() -> h.assertTrue(settled(a) && settled(b), "not both in cover yet: " + fight(a).describe() + " / " + fight(b).describe()))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(shots.isEmpty(), "on his lead, she fired first");
                    h.assertTrue(flat(spot(a), spot(b)) >= 3, "not three apart: " + flat(spot(a), spot(b)));
                    for (CompanionEntity c : List.of(a, b)) {
                        Vec3 head = spot(c).add(0, Positions.HEAD_CROUCH, 0);
                        h.assertTrue(!sees(h, it[0], head), "her point is not in cover: " + fight(c).describe());
                        h.assertTrue(fight(c).pick().cover() != Stances.Cover.NONE, "her point has no cover: " + fight(c).describe());
                        h.assertTrue(c.gun() != Doing.Gun.LOWERED, "her gun is down");
                    }
                    fired[0] = now(h);
                    fire(h, owner, it[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(a.shots() > 0 && b.shots() > 0, "he fired and they have not both: " + a.shots() + ", " + b.shots()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(shots.stream().allMatch(t -> t[0] >= fired[0]), "a round before his");
                    } finally {
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    /**
     * Falling back as she fires, over a step up: her body and her head stay turned at it, round after round, and she backs
     * away as fast as she runs; sideways of it, the same. Where she goes and how fast are not what turns her.
     */
    @GameTest(template = FIELD, batch = "combat_facing", timeoutTicks = 300)
    public static void sheFacesWhatSheFiresAtAsSheFallsBack(GameTestHelper h) {
        clean(h);
        // A step up, a block high, across her way back and on to the spot.
        for (int x = 5; x <= 24; x++) for (int z = 3; z <= 9; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        ServerPlayer owner = player(h, 16.5, 16.5, 0);
        CompanionEntity her = loaded(companion(h, 20.5, 18.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        Bandit enemy = shooter(h, 20.5, 32.5);
        Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
        Squaddies.face(owner, enemy.getEyePosition());
        BlockPos[] legs = {new BlockPos(20, 1, 5), new BlockPos(8, 1, 5)};
        int[] fired = {0, 0}, leg = {0};
        double[] fastest = {0, 0};
        Vec3[] was = {her.position()};
        List<String> off = new ArrayList<>();
        h.onEachTick(() -> {
            if (her.isRemoved() || leg[0] >= legs.length) return;
            // Told to track first, then where to go, firing all the way.
            boolean aimed = fight(her).aimed(h.getLevel().getGameTime()) || leg[0] > 0 || fired[0] > 0;
            Positions.Pick to = new Positions.Pick(h.absolutePos(legs[leg[0]]), Stances.Cover.NONE, Doing.Lean.NONE, null, true, 0);
            TacticalDirective.put(her.getUUID(), new TacticalDirective(TacticalDirective.MacroAction.NONE, aimed ? to : null, enemy.getUUID(),
                    Doing.Stance.STAND, aimed ? TacticalDirective.Move.RETREAT : TacticalDirective.Move.HOLD, aimed, true, true, h.getLevel().getGameTime() + 2));
            if (!her.firearm().loaded(her)) loaded(her, WeaponClass.RIFLE);
            Vec3 step = her.position().subtract(was[0]);
            was[0] = her.position();
            if (her.shots() > fired[0] + fired[1] && step.horizontalDistance() > 0.05) {
                Vec3 d = enemy.position().subtract(her.position());
                float want = Formation.yaw(d);
                float body = net.minecraft.util.Mth.degreesDifferenceAbs(her.yBodyRot, want), head = net.minecraft.util.Mth.degreesDifferenceAbs(her.getYHeadRot(), want);
                if (body > 30 || head > 30) off.add("leg " + leg[0] + " round " + her.shots() + " body " + Math.round(body) + " head " + Math.round(head));
                fastest[leg[0]] = Math.max(fastest[leg[0]], step.horizontalDistance());
                fired[leg[0]] = her.shots() - (leg[0] == 0 ? 0 : fired[0]);
            }
            if (her.position().distanceTo(h.absoluteVec(Vec3.atBottomCenterOf(legs[leg[0]]))) < 1) leg[0]++;
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(leg[0] >= legs.length, "she is still on leg " + leg[0] + ": " + fight(her).describe()))
                .thenExecute(() -> {
                    TacticalDirective.clear(her.getUUID());
                    try {
                        h.assertTrue(fired[0] >= 5 && fired[1] >= 5, "too few rounds on the move: " + fired[0] + " back, " + fired[1] + " across");
                        h.assertTrue(off.isEmpty(), "turned from what she fired at: " + off);
                        h.assertTrue(fastest[0] > 0.24 && fastest[1] > 0.24, "slower than she runs: " + fastest[0] + " back, " + fastest[1] + " across");
                    } finally {
                        leave(owner);
                        discard(her, enemy);
                    }
                })
                .thenSucceed();
    }

    /**
     * Hemmed in, her player pressed against her back and the infected on her: he is within the room she keeps about her
     * squad whichever way she fires, and she fires all the same, away from him.
     */
    @GameTest(template = FIELD, batch = "combat_back_to_back", timeoutTicks = 200)
    public static void hemmedInWithHimAtHerBackSheStillFires(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 19.8, 180);
        CompanionEntity her = loaded(companion(h, 20.5, 20.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        her.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Infected[] it = {null};
        int[] before = {0};
        Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
        h.onEachTick(() -> {
            if (it[0] == null || her.isRemoved()) return;
            Vec3 away = her.position().subtract(it[0].position()).multiply(1, 0, 1).normalize().scale(0.7);
            owner.teleportTo(her.getX() + away.x, her.getY(), her.getZ() + away.z);
        });
        h.startSequence()
                .thenIdle(5)
                .thenExecute(() -> it[0] = standing(h, 20.5, 23.5))
                // What she fires before the fight is her job goes by FireGoal's check, not this one.
                .thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind().fighting(), "she does not take up the fight"))
                .thenExecute(() -> before[0] = her.shots())
                .thenWaitUntil(() -> h.assertTrue(her.shots() >= before[0] + 3, "with him at her back she does not fire at what is on her: " + fight(her).describe()))
                .thenExecute(() -> {
                    leave(owner);
                    discard(her, it[0]);
                })
                .thenSucceed();
    }

    @GameTest(template = FIELD, batch = "combat_moving_fire", timeoutTicks = 250)
    public static void sheTracksWithTheTriggerReleasedThenFiresWhileMoving(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 16.5, 10.5, 0);
        CompanionEntity her = loaded(companion(h, 20.5, 13.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        Bandit enemy = shooter(h, 20.5, 28.5);
        Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
        Squaddies.face(owner, enemy.getEyePosition());
        TacticalDirective.put(her.getUUID(), new TacticalDirective(TacticalDirective.MacroAction.NONE, null, enemy.getUUID(),
                Doing.Stance.STAND, TacticalDirective.Move.HOLD, false, true, true, h.getLevel().getGameTime() + 200));
        Positions.Pick back = new Positions.Pick(h.absolutePos(new BlockPos(20, 0, 4)), Stances.Cover.NONE, Doing.Lean.NONE, null, true, 0);
        Vec3[] start = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(fight(her).aimed(h.getLevel().getGameTime()), "not tracking: " + fight(her).describe()))
                .thenIdle(6)
                .thenExecute(() -> {
                    h.assertTrue(her.shots() == 0, "shot with trigger released");
                    start[0] = her.position();
                    TacticalDirective.put(her.getUUID(), new TacticalDirective(TacticalDirective.MacroAction.NONE, back, enemy.getUUID(),
                            Doing.Stance.STAND, TacticalDirective.Move.RETREAT, true, true, true, h.getLevel().getGameTime() + 120));
                })
                .thenWaitUntil(() -> h.assertTrue(her.shots() >= 2 && her.position().distanceTo(start[0]) > 0.5,
                        "no moving shots: " + fight(her).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!her.getNavigation().isDone() && flat(her.position(), Vec3.atBottomCenterOf(back.spot())) > 1,
                                "waited to arrive before firing: " + fight(her).describe());
                    } finally {
                        TacticalDirective.clear(her.getUUID());
                        leave(owner);
                        discard(her, enemy);
                    }
                })
                .thenSucceed();
    }

    // --- spreading out

    /**
     * Free fire, a bandit with a gun 26 blocks off, one long low wall: the two, side by side, spread along it to cover of
     * their own, three or more apart, neither in the other's line of fire to it nor in his (he aims at it); and they fire
     * from there.
     */
    @GameTest(template = FIELD, batch = "combat_spread", timeoutTicks = 600)
    public static void theySpreadIntoCoverOfTheirOwn(GameTestHelper h) {
        clean(h);
        wall(h, 10, 14, 30, 14, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        owner.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        CompanionEntity a = companion(h, 19.5, 7.5, owner, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 21.5, 7.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 32.5);
                    Squaddies.face(owner, it[0].getEyePosition());
                })
                .thenWaitUntil(() -> h.assertTrue(settled(a) && settled(b) && a.shots() > 0 && b.shots() > 0,
                        "not both in cover and firing: " + fight(a).describe() + " / " + fight(b).describe()))
                .thenExecute(() -> {
                    try {
                        Vec3 pa = spot(a), pb = spot(b), target = it[0].getEyePosition();
                        h.assertTrue(flat(pa, pb) >= 3, "not three apart: " + pa + ", " + pb);
                        h.assertTrue(!dev.apoc.companion.brain.PositionScore.onLine(pb, pa.add(0, 1.3, 0), target, 1.0), "b stands in a's line of fire");
                        h.assertTrue(!dev.apoc.companion.brain.PositionScore.onLine(pa, pb.add(0, 1.3, 0), target, 1.0), "a stands in b's line of fire");
                        for (Vec3 p : List.of(pa, pb)) {
                            h.assertTrue(!dev.apoc.companion.brain.LineOfFire.in(owner.getEyePosition(), owner.getLookAngle(), new AABB(p, p.add(0, 1.6, 0)).inflate(0.3, 0, 0.3)),
                                    "one stands in his line of fire: " + p);
                            h.assertTrue(!sees(h, it[0], p.add(0, Positions.HEAD_CROUCH, 0)), "a point in the open: " + p);
                        }
                    } finally {
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    /**
     * Two side by side behind a short low wall, him unarmed (no line of fire of his to keep them apart): three or more
     * apart all the same.
     */
    @GameTest(template = FIELD, batch = "combat_apart", timeoutTicks = 600)
    public static void threeApartBehindOneWall(GameTestHelper h) {
        clean(h);
        wall(h, 16, 14, 24, 14, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity a = companion(h, 19.5, 9.5, owner, "gametest/support", WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 21.5, 9.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Bandit[] it = {null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = shooter(h, 20.5, 32.5))
                .thenWaitUntil(() -> h.assertTrue(settled(a) && settled(b), "not both in cover: " + fight(a).describe() + " / " + fight(b).describe()))
                .thenIdle(40)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(flat(spot(a), spot(b)) >= 3, "not three apart: " + flat(spot(a), spot(b)));
                        for (CompanionEntity c : List.of(a, b)) h.assertTrue(!sees(h, it[0], spot(c).add(0, Positions.HEAD_CROUCH, 0)), "a point in the open");
                    } finally {
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- the point by weapon and specialty

    /** A stepped mound three high behind him, off to his side (so that firing from it past him is no matter). */
    private static void mound(GameTestHelper h) {
        Squaddies.fill(h, 25, 0, 1, 35, 0, 8, Blocks.STONE);
        Squaddies.fill(h, 26, 1, 2, 34, 1, 7, Blocks.STONE);
        Squaddies.fill(h, 27, 2, 3, 33, 2, 6, Blocks.STONE);
    }

    /**
     * One of the infected 24 blocks ahead of him, a mound behind him: the assault with a shotgun goes forward, to its band
     * of it; the marksman with a marksman's rifle up the mound, behind; Kotoba, the medic with a submachine gun, stays
     * near the middle, by him, the nearest of them.
     */
    @GameTest(template = FIELD, batch = "combat_place", timeoutTicks = 700)
    public static void eachTakesAPointByHerWeaponAndWhatSheIsGoodAt(GameTestHelper h) {
        clean(h);
        mound(h);
        ServerPlayer owner = player(h, 20.5, 14.5, 0);
        CompanionEntity assault = companion(h, 17.5, 13.5, owner, "gametest/assault", WeaponClass.SHOTGUN);
        CompanionEntity marksman = companion(h, 23.5, 13.5, owner, "gametest/marksman", WeaponClass.MARKSMAN);
        CompanionEntity medic = companion(h, 20.5, 12.5, owner, "kotoba", WeaponClass.SMG);
        Infected[] it = {null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = standing(h, 20.5, 38.5))
                .thenWaitUntil(() -> h.assertTrue(settled(assault) && settled(marksman) && settled(medic),
                        "not all at their points: " + fight(assault).describe() + " / " + fight(marksman).describe() + " / " + fight(medic).describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        Vec3 enemy = it[0].position(), him = owner.position();
                        double ahead = flat(him, enemy);
                        h.assertTrue(flat(spot(assault), enemy) <= 17 && flat(spot(assault), enemy) < ahead - 4,
                                "the shotgun is not forward, at its band (15): " + flat(spot(assault), enemy));
                        h.assertTrue(spot(marksman).y - h.absoluteVec(Vec3.ZERO).y >= 2 && flat(spot(marksman), enemy) > ahead + 4,
                                "the marksman is not up the mound behind: " + fight(marksman).describe());
                        // By him: the nearest of them (not in the others' lines of fire to it, she may have to stand aside a little).
                        double m = flat(spot(medic), him);
                        h.assertTrue(m <= 9 && m < flat(spot(assault), him) && m < flat(spot(marksman), him), "the medic strayed from the middle: " + m);
                    } finally {
                        leave(owner);
                        discard(assault, marksman, medic, it[0]);
                    }
                })
                .thenSucceed();
    }

    /** The same one, a breacher, with a shotgun goes forward; given a marksman's rifle, she goes back up the mound. */
    @GameTest(template = FIELD, batch = "combat_place_weapon", timeoutTicks = 900)
    public static void anotherGunAnotherPoint(GameTestHelper h) {
        clean(h);
        mound(h);
        ServerPlayer owner = player(h, 20.5, 14.5, 0);
        CompanionEntity her = companion(h, 18.5, 13.5, owner, "gametest/breacher", WeaponClass.SHOTGUN);
        Infected[] it = {null};
        double[] forward = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> it[0] = standing(h, 20.5, 38.5))
                .thenWaitUntil(() -> h.assertTrue(settled(her), "not at her point: " + fight(her).describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    forward[0] = flat(spot(her), it[0].position());
                    h.assertTrue(forward[0] <= 17, "with a shotgun she is not forward, at its band (15): " + forward[0]);
                    her.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.MARKSMAN));
                })
                .thenIdle(40)
                .thenWaitUntil(() -> h.assertTrue(settled(her) && flat(spot(her), it[0].position()) > forward[0] + 10,
                        "with a marksman's rifle she did not go back: " + fight(her).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(spot(her).y - h.absoluteVec(Vec3.ZERO).y >= 1, "with a marksman's rifle she is not up the mound: " + fight(her).describe());
                    } finally {
                        leave(owner);
                        discard(her, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- lying down

    /**
     * In the open, no cover anywhere, a bandit with a gun over 30 blocks off: the marksman lies down (and is that low). One of
     * the infected comes within 15 blocks: she gets up at once.
     */
    @GameTest(template = FIELD, batch = "combat_prone", timeoutTicks = 500)
    public static void proneInTheOpenFarOffButNotWithTheInfectedNear(GameTestHelper h) {
        clean(h);
        // Use the diagonal so her preferred 40-block firing position stays inside the ticking test field.
        ServerPlayer owner = player(h, 10.5, 10.5, -45);
        CompanionEntity her = companion(h, 13.5, 10.5, owner, "gametest/marksman", WeaponClass.MARKSMAN);
        LivingEntity[] it = {null, null};
        List<String> jobs = new ArrayList<>();
        h.onEachTick(() -> {
            Job j = job(her);
            String k = (j == null ? "none" : j.kind().name()) + (SquadBrains.of(her) != null && SquadBrains.of(her).board().anyKnown() ? "+" : "-") + her.goalsRunning();
            if (jobs.isEmpty() || !jobs.getLast().endsWith(k)) jobs.add(now(h) + ":" + k);
            if (jobs.size() > 30) jobs.removeFirst();
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 38.5, 38.5);
                })
                .thenWaitUntil(() -> h.assertTrue(her.stance() == Doing.Stance.PRONE, "not prone: " + fight(her).describe() + " " + her.position().subtract(h.absoluteVec(Vec3.ZERO))
                        + " " + jobs))
                .thenExecute(() -> {
                    h.assertTrue(her.getBbHeight() < 0.7, "prone, she is " + her.getBbHeight() + " high");
                    it[1] = standing(h, her.getX() - h.absoluteVec(Vec3.ZERO).x + 2, her.getZ() - h.absoluteVec(Vec3.ZERO).z + 11);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(her.stance() != Doing.Stance.PRONE, "prone with one of the infected 11 blocks off: " + fight(her).describe());
                    } finally {
                        leave(owner);
                        discard(her, it[0], it[1]);
                    }
                })
                .thenSucceed();
    }

    /** The same, under a roof: never prone indoors. */
    @GameTest(template = FIELD, batch = "combat_prone_roof", timeoutTicks = 400)
    public static void neverProneIndoors(GameTestHelper h) {
        clean(h);
        Squaddies.fill(h, 8, 3, 2, 32, 3, 20, Blocks.STONE);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity her = companion(h, 23.5, 12.5, owner, "gametest/marksman", WeaponClass.MARKSMAN);
        Bandit[] it = {null};
        boolean[] prone = {false};
        h.onEachTick(() -> prone[0] |= her.stance() == Doing.Stance.PRONE);
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 38.5);
                })
                .thenWaitUntil(() -> h.assertTrue(job(her) != null && job(her).kind() == Job.Kind.FIGHT && fight(her).pick() != null, "not fighting"))
                .thenIdle(120)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!prone[0], "she lay down indoors");
                        h.assertTrue(her.stance() == Doing.Stance.CROUCH, "indoors, not crouching: " + fight(her).describe());
                    } finally {
                        leave(owner);
                        discard(her, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- peeking

    /**
     * Behind a low wall, a bandit with a gun beyond it, free fire, a gun with a magazine: down in cover (hidden from it), up
     * over the wall for a full magazine, down to reload, up again. Every round comes from
     * up. With rounds coming close she stays down.
     */
    @GameTest(template = FIELD, batch = "combat_peek", timeoutTicks = 900)
    public static void sheRisesOverLowCoverFiresAndDrops(GameTestHelper h) {
        clean(h);
        wall(h, 16, 12, 24, 12, 1);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity her = companion(h, 20.5, 7.5, owner, null, WeaponClass.RIFLE);
        // A gun with a magazine: she can stay up through all eight rounds.
        her.setItemSlot(EquipmentSlot.MAINHAND, TestMagazine.of(WeaponClass.RIFLE));
        Carried.put(her, new ItemStack(Items.ARROW, 48));
        Bandit[] it = {null};
        List<Integer> bursts = new ArrayList<>();
        List<String> cycle = new ArrayList<>();
        boolean[] watching = {false}, pinnedPhase = {false}, wasUp = {false};
        int[] shots = {0}, downHidden = {0}, downSeen = {0}, shotsUp = {0}, shotsDown = {0}, shotsPinned = {0};
        h.onEachTick(() -> {
            if (!watching[0]) return;
            // Allow one tick for the transition from firing to reloading.
            boolean upNow = fight(her).up() && her.lean() == Doing.Lean.OVER, up = upNow || wasUp[0];
            wasUp[0] = upNow;
            String s = upNow ? "up" : "down";
            if (cycle.isEmpty() || !cycle.getLast().equals(s)) {
                cycle.add(s);
                if (upNow) bursts.add(0);
            }
            if (!up && settled(her)) {
                if (sees(h, it[0], her.getEyePosition())) downSeen[0]++;
                else downHidden[0]++;
            }
            if (her.shots() != shots[0]) {
                shots[0] = her.shots();
                if (pinnedPhase[0]) shotsPinned[0]++;
                else if (up) {
                    shotsUp[0]++;
                    if (!bursts.isEmpty()) bursts.set(bursts.size() - 1, bursts.getLast() + 1);
                } else {
                    shotsDown[0]++;
                }
            }
            if (pinnedPhase[0]) her.awareness().setSuppression(1);
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 26.5);
                })
                .thenWaitUntil(() -> h.assertTrue(settled(her), "not in cover: " + fight(her).describe()))
                .thenExecute(() -> {
                    h.assertTrue(fight(her).pick().cover() == Stances.Cover.LOW && fight(her).pick().peek() == Doing.Lean.OVER,
                            "not low cover to rise over: " + fight(her).describe());
                    shots[0] = her.shots();
                    watching[0] = true;
                })
                .thenWaitUntil(() -> h.assertTrue(shotsUp[0] >= 12 && bursts.stream().filter(n -> n > 0).count() >= 2, "not up and down enough: " + cycle + ", bursts " + bursts))
                .thenExecute(() -> {
                    h.assertTrue(shotsDown[0] == 0, "she fired " + shotsDown[0] + " rounds not up over her cover");
                    h.assertTrue(bursts.stream().anyMatch(n -> n >= TestMagazine.SIZE), "never held fire through a magazine: " + bursts);
                    h.assertTrue(downHidden[0] > 0 && downSeen[0] * 10 <= downHidden[0], "down, the bandit saw her " + downSeen[0] + " ticks of " + (downSeen[0] + downHidden[0]));
                    pinnedPhase[0] = true;
                    her.awareness().setSuppression(1);
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(shotsPinned[0] == 0, "with rounds close she came up and fired " + shotsPinned[0]);
                        h.assertTrue(!fight(her).up() && fight(her).pinned(), "not down and pinned: " + fight(her).describe());
                    } finally {
                        leave(owner);
                        discard(her, it[0]);
                    }
                })
                .thenSucceed();
    }

    /** Behind a pillar three high: she leans out to its side to fire (a step out), and back behind it, hidden. */
    @GameTest(template = FIELD, batch = "combat_lean", timeoutTicks = 800)
    public static void sheLeansOutFromAHighWall(GameTestHelper h) {
        clean(h);
        wall(h, 20, 12, 20, 12, 3);
        ServerPlayer owner = player(h, 24.5, 4.5, 0);
        CompanionEntity her = companion(h, 22.5, 6.5, owner, "kotoba", WeaponClass.RIFLE);
        Bandit[] it = {null};
        int[] shots = {0}, out = {0};
        boolean[] watching = {false};
        double[] behind = {0};
        h.onEachTick(() -> {
            if (!watching[0] || her.shots() == shots[0]) return;
            shots[0] = her.shots();
            Positions.Pick p = fight(her).pick();
            if (p.leanAt() != null && Math.hypot(her.getX() - p.leanAt().getX() - 0.5, her.getZ() - p.leanAt().getZ() - 0.5) <= 0.6
                    && (her.lean() == Doing.Lean.LEFT || her.lean() == Doing.Lean.RIGHT)) out[0]++;
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 30.5);
                })
                .thenWaitUntil(() -> h.assertTrue(settled(her), "not in cover: " + fight(her).describe()))
                .thenExecute(() -> {
                    Positions.Pick p = fight(her).pick();
                    h.assertTrue(p.cover() == Stances.Cover.HIGH && (p.peek() == Doing.Lean.LEFT || p.peek() == Doing.Lean.RIGHT) && p.leanAt() != null,
                            "not behind the pillar to lean out: " + fight(her).describe());
                    shots[0] = her.shots();
                    watching[0] = true;
                })
                .thenWaitUntil(() -> h.assertTrue(out[0] >= 2, "she has not fired twice leaning out: " + out[0] + " " + fight(her).describe()))
                .thenWaitUntil(() -> {
                    h.assertTrue(!fight(her).up() && settled(her), "not back behind the pillar: " + fight(her).describe());
                    behind[0] = 1;
                })
                .thenIdle(6)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(!fight(her).up(), "up again at once");
                        h.assertTrue(!sees(h, it[0], her.getEyePosition()) && !sees(h, it[0], her.position().add(0, 1.0, 0)),
                                "back behind the pillar, she is seen: " + her.position().subtract(h.absoluteVec(Vec3.ZERO)) + " " + fight(her).describe());
                        h.assertTrue(her.stance() == Doing.Stance.STAND, "leaning from a high wall, not standing: " + her.stance());
                    } finally {
                        leave(owner);
                        discard(her, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- reloading

    /**
     * Two with crossbows (a reload after every bolt), free fire, one of the infected: never both reloading at once; she calls
     * it; while she reloads, what she was on is the other's.
     */
    @GameTest(template = FIELD, batch = "combat_reload", timeoutTicks = 900)
    public static void noMoreThanHalfReloadAtOnce(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity a = companion(h, 18.5, 6.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 22.5, 6.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Infected[] it = {null};
        int[] both = {0}, handed = {0}, notHanded = {0}, reloads = {0, 0};
        boolean[] was = {false, false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (it[0] == null) return;
            SquadBrain brain = SquadBrains.of(a);
            boolean ra = fight(a).reloadingNow(), rb = fight(b).reloadingNow();
            if (ra && rb) both[0]++;
            if (ra && !was[0]) reloads[0]++;
            if (rb && !was[1]) reloads[1]++;
            was[0] = ra;
            was[1] = rb;
            if (brain != null && ra != rb) {
                CompanionEntity reloading = ra ? a : b, other = ra ? b : a;
                if (brain.board().target(reloading.getUUID()) == null && it[0].getUUID().equals(brain.board().target(other.getUUID()))) handed[0]++;
                else notHanded[0]++;
            }
            said.addAll(SpeechLog.take(a, b));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    SpeechLog.forget(a, b);
                    it[0] = standing(h, 20.5, 22.5);
                })
                .thenWaitUntil(() -> h.assertTrue(reloads[0] >= 3 && reloads[1] >= 3, "not three reloads each: " + reloads[0] + ", " + reloads[1] + " "
                        + fight(a).describe() + " / " + fight(b).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(both[0] == 0, "both reloading for " + both[0] + " ticks");
                        h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.RELOADING)), "no one called a reload: " + said.stream().map(LineSpoken::event).toList());
                        h.assertTrue(handed[0] > 0 && notHanded[0] <= 10, "what she was on was not the other's while she reloaded: " + handed[0] + " / " + notHanded[0]);
                    } finally {
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- whom each fires at

    /** Two on three of the plain infected: each on another. One more comes close to him: one of them takes it. */
    @GameTest(template = FIELD, batch = "combat_targets", timeoutTicks = 500)
    public static void twoOnThreeSplitAndTheOneOnHimFirst(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity a = loaded(companion(h, 19.5, 5.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        CompanionEntity b = loaded(companion(h, 21.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE), WeaponClass.RIFLE);
        List<Infected> them = new ArrayList<>();
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    // The nearest to both of them straight ahead, the other two off to the sides further on.
                    them.add(standing(h, 20.5, 18.5));
                    them.add(standing(h, 10.5, 26.5));
                    them.add(standing(h, 30.5, 26.5));
                })
                .thenWaitUntil(() -> {
                    SquadBrain brain = SquadBrains.of(a);
                    h.assertTrue(brain != null && brain.board().known().size() == 3, "not all three known");
                    UUID ta = brain.board().target(a.getUUID()), tb = brain.board().target(b.getUUID());
                    h.assertTrue(ta != null && tb != null && !ta.equals(tb), "not each on another: " + ta + ", " + tb);
                })
                .thenExecute(() -> them.add(standing(h, 17.5, 9.5)))
                .thenWaitUntil(() -> {
                    SquadBrain brain = SquadBrains.of(a);
                    UUID close = them.getLast().getUUID();
                    h.assertTrue(close.equals(brain.board().target(a.getUUID())) || close.equals(brain.board().target(b.getUUID())),
                            "neither takes the one on him");
                })
                .thenExecute(() -> {
                    leave(owner);
                    discard(a, b);
                    them.forEach(Squaddies::discard);
                })
                .thenSucceed();
    }

    /** A focus mark on one of two: both on it, and both fire. */
    @GameTest(template = FIELD, batch = "combat_focus", timeoutTicks = 500)
    public static void aFocusMarkPutsEveryoneOnIt(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 4.5, 0);
        CompanionEntity a = loaded(companion(h, 18.5, 5.5, owner, null, WeaponClass.RIFLE), WeaponClass.RIFLE);
        CompanionEntity b = loaded(companion(h, 22.5, 5.5, owner, "gametest/assault", WeaponClass.RIFLE), WeaponClass.RIFLE);
        Infected[] it = {null, null};
        int[] shots = {0, 0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = standing(h, 14.5, 22.5);
                    it[1] = standing(h, 26.5, 24.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).board().known().size() == 2, "not both known"))
                .thenExecute(() -> Squads.ping(owner, at(it[1])))
                .thenWaitUntil(() -> {
                    SquadBrain brain = SquadBrains.of(a);
                    h.assertTrue(it[1].getUUID().equals(brain.board().target(a.getUUID())) && it[1].getUUID().equals(brain.board().target(b.getUUID())),
                            "not both on the marked one");
                })
                .thenExecute(() -> {
                    shots[0] = a.shots();
                    shots[1] = b.shots();
                })
                .thenWaitUntil(() -> h.assertTrue(a.shots() > shots[0] && b.shots() > shots[1], "not both firing on it: " + fight(a).describe() + " / " + fight(b).describe()))
                .thenExecute(() -> {
                    leave(owner);
                    discard(a, b, it[0], it[1]);
                })
                .thenSucceed();
    }

    // --- grenades and flashbangs

    /**
     * Two bandits together behind a low wall 14 blocks off, grenades in her rig. On his lead before the fight began, and
     * holding fire: none thrown. Free fire with him standing by them: none (it would catch him). He comes back: she throws
     * one, says so, and it comes down clear of all of them.
     */
    @GameTest(template = FIELD, batch = "combat_frag", timeoutTicks = 1000)
    public static void grenadesOnlyInFreeFireAndNeverOnAFriend(GameTestHelper h) {
        clean(h);
        wall(h, 16, 21, 25, 21, 1);
        ServerPlayer owner = player(h, 20.5, 6.5, 0);
        CompanionEntity her = companion(h, 20.5, 8.5, owner, "gametest/assault", WeaponClass.RIFLE);
        Carried.put(her, new ItemStack(Ordnance.M67_GRENADE.get(), 2));
        Bandit[] it = {null, null};
        List<LineSpoken> said = new ArrayList<>();
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    it[0] = shooter(h, 19.5, 23.5);
                    it[1] = shooter(h, 21.5, 23.5);
                })
                .thenIdle(120)
                .thenExecute(() -> {
                    h.assertTrue(thrown(h, her).isEmpty() && carried(her, Ordnance.M67_GRENADE.get()) == 2, "on his lead, before the fight, she threw one");
                    Squads.wheel(owner, sky(), WheelEntry.HOLD_FIRE);
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    h.assertTrue(thrown(h, her).isEmpty() && carried(her, Ordnance.M67_GRENADE.get()) == 2, "holding fire, she threw one");
                    Vec3 by = h.absoluteVec(new Vec3(20.5, 0, 24.5));
                    owner.teleportTo(by.x, by.y, by.z);
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                })
                .thenIdle(160)
                .thenExecute(() -> {
                    h.assertTrue(thrown(h, her).isEmpty() && carried(her, Ordnance.M67_GRENADE.get()) == 2, "she threw one with him by them");
                    Vec3 back = h.absoluteVec(new Vec3(20.5, 0, 3.5));
                    owner.teleportTo(back.x, back.y, back.z);
                })
                .thenWaitUntil(() -> h.assertTrue(!thrown(h, her).isEmpty(), "free fire, him clear, she has thrown none: " + fight(her).describe()))
                .thenExecute(() -> said.addAll(SpeechLog.take(her)))
                .thenIdle(30)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(carried(her, Ordnance.M67_GRENADE.get()) == 1, "not one gone from her rig");
                        h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.FRAG_OUT)), "she did not call it: " + said.stream().map(LineSpoken::event).toList());
                        for (ThrownOrdnanceEntity t : thrown(h, her)) {
                            h.assertTrue(t.distanceTo(owner) > 7.5 && t.distanceTo(her) > 7.5, "it came down by one of them");
                            h.assertTrue(t.position().distanceTo(it[0].position()) < 6, "it is not by them: " + t.position().distanceTo(it[0].position()));
                        }
                    } finally {
                        thrown(h, her).forEach(t -> t.discard());
                        leave(owner);
                        discard(her, it[0], it[1]);
                    }
                })
                .thenSucceed();
    }

    /** A shotgun, bandits 21 blocks off, cover nearer them: a flashbang at them first, and she closes in only once it has gone off. */
    @GameTest(template = FIELD, batch = "combat_flash", timeoutTicks = 800)
    public static void aFlashbangBeforeSheClosesIn(GameTestHelper h) {
        clean(h);
        wall(h, 15, 29, 26, 29, 1);
        wall(h, 15, 18, 18, 18, 1);
        wall(h, 22, 18, 25, 18, 1);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        CompanionEntity her = companion(h, 20.5, 11.5, owner, "gametest/assault", WeaponClass.SHOTGUN);
        Carried.put(her, new ItemStack(Ordnance.M84_FLASHBANG.get(), 1));
        Bandit[] it = {null, null};
        double[] when = {-1, 0};
        ThrownOrdnanceEntity[] flash = {null};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (flash[0] == null) {
                List<ThrownOrdnanceEntity> t = thrown(h, her);
                if (!t.isEmpty()) {
                    flash[0] = t.getFirst();
                    when[0] = her.distanceTo(it[0]);
                }
            } else if (flash[0].isAlive()) {
                when[1] = Math.max(when[1], when[0] - her.distanceTo(it[0]));
            }
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    SpeechLog.forget(her);
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 19.5, 31.5);
                    it[1] = shooter(h, 21.5, 31.5);
                })
                .thenWaitUntil(() -> h.assertTrue(flash[0] != null, "no flashbang: " + fight(her).describe()))
                .thenExecute(() -> said.addAll(SpeechLog.take(her)))
                .thenWaitUntil(() -> h.assertTrue(!flash[0].isAlive(), "the flashbang has not gone off"))
                .thenWaitUntil(() -> h.assertTrue(when[0] - her.distanceTo(it[0]) >= 3, "she did not close in after it went off: " + fight(her).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(flash[0].getItem().is(Ordnance.M84_FLASHBANG.get()), "not a flashbang");
                        h.assertTrue(when[1] <= 1.0, "she closed in " + when[1] + " before it went off");
                        h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.FLASH_OUT)), "she did not call it: " + said.stream().map(LineSpoken::event).toList());
                    } finally {
                        leave(owner);
                        discard(her, it[0], it[1]);
                    }
                })
                .thenSucceed();
    }

    /**
     * The same, with another of the squad (a squad mate of his) out in the open by the bandits: no flashbang at all, it
     * would blind him; she closes in all the same.
     */
    @GameTest(template = FIELD, batch = "combat_flash_friend", timeoutTicks = 500)
    public static void noFlashbangThatWouldBlindAFriend(GameTestHelper h) {
        clean(h);
        wall(h, 15, 29, 26, 29, 1);
        wall(h, 15, 18, 18, 18, 1);
        wall(h, 22, 18, 25, 18, 1);
        ServerPlayer owner = player(h, 20.5, 12.5, 0);
        ServerPlayer mate = player(h, 24.5, 26.5, 0);
        net.minecraft.world.scores.PlayerTeam team = Squaddies.squad(h, owner, mate);
        CompanionEntity her = companion(h, 20.5, 11.5, owner, "gametest/assault", WeaponClass.SHOTGUN);
        Carried.put(her, new ItemStack(Ordnance.M84_FLASHBANG.get(), 1));
        Bandit[] it = {null, null};
        double[] start = {0};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 19.5, 31.5);
                    it[1] = shooter(h, 21.5, 31.5);
                    start[0] = her.distanceTo(it[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(start[0] - her.distanceTo(it[0]) >= 3, "she did not close in: " + fight(her).describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(SquadBrains.of(her).players().contains(mate), "he is not of her squad");
                        h.assertTrue(carried(her, Ordnance.M84_FLASHBANG.get()) == 1 && thrown(h, her).isEmpty(), "she threw a flashbang that would blind him");
                    } finally {
                        h.getLevel().getScoreboard().removePlayerTeam(team);
                        leave(owner, mate);
                        discard(her, it[0], it[1]);
                    }
                })
                .thenSucceed();
    }

    // --- a rescue

    /**
     * Free fire, a bandit with a gun 20 blocks off, he goes down: one goes to help him up; the one who carries smoke throws
     * it between him and the bandit, and says so. Pinned by rounds on the way, the one helping stays down and says she cannot
     * get there.
     */
    @GameTest(template = FIELD, batch = "combat_rescue", timeoutTicks = 600)
    public static void smokeCoversARescueAndPinnedSheSaysSo(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 10.5, 0);
        CompanionEntity a = companion(h, 16.5, 6.5, owner, null, WeaponClass.RIFLE);
        CompanionEntity b = companion(h, 24.5, 6.5, owner, "gametest/support", WeaponClass.MG);
        Carried.put(b, new ItemStack(Ordnance.M18_SMOKE.get(), 1));
        Bandit[] it = {null};
        List<LineSpoken> said = new ArrayList<>();
        CompanionEntity[] helper = {null};
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = shooter(h, 20.5, 30.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    TestMedical.DOWN.add(owner);
                })
                .thenWaitUntil(() -> {
                    said.addAll(SpeechLog.take(a, b));
                    h.assertTrue(carried(b, Ordnance.M18_SMOKE.get()) == 0 && said.stream().anyMatch(l -> l.event().equals(Lines.SMOKE_OUT)),
                            "no smoke for the rescue: " + said.stream().map(LineSpoken::event).toList());
                })
                .thenExecute(() -> {
                    Job ja = job(a), jb = job(b);
                    helper[0] = ja != null && ja.kind() == Job.Kind.HELP_UP ? a : jb != null && jb.kind() == Job.Kind.HELP_UP ? b : null;
                    h.assertTrue(helper[0] != null, "no one is going to help him up");
                    // Rounds keep the one helping down on her way.
                    Vec3 away = helper[0].position().add(helper[0].position().subtract(owner.position()).normalize().scale(6));
                    helper[0].teleportTo(away.x, helper[0].getY(), away.z);
                    SpeechLog.forget(a, b);
                })
                .thenExecuteFor(40, () -> helper[0].awareness().setSuppression(1))
                .thenExecute(() -> {
                    try {
                        List<LineSpoken> pinned = SpeechLog.take(a, b);
                        h.assertTrue(pinned.stream().anyMatch(l -> l.event().equals(Lines.CANT_REACH) && l.her() == helper[0]),
                                "pinned, she did not say she cannot get there: " + pinned.stream().map(LineSpoken::event).toList());
                        h.assertTrue(helper[0].distanceTo(owner) > 4, "pinned, she went on to him");
                    } finally {
                        TestMedical.DOWN.remove(owner);
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }

    // --- the retreat

    /**
     * A retreat under fire with two: one keeps them down while the other moves back, by turns, never both moving; smoke
     * first from the one who carries it; both end at the point.
     */
    @GameTest(template = FIELD, batch = "combat_retreat", timeoutTicks = 1400)
    public static void theyFallBackByBounds(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity a = companion(h, 18.5, 23.5, owner, "gametest/support", WeaponClass.MG);
        CompanionEntity b = companion(h, 22.5, 23.5, owner, "gametest/assault", WeaponClass.SMG);
        Carried.put(a, new ItemStack(Ordnance.M18_SMOKE.get(), 1));
        Infected[] it = {null, null};
        Vec3 to = h.absoluteVec(new Vec3(20.5, 0, 2.5));
        int[] together = {0}, bounds = {0, 0};
        boolean[] started = {false}, moving = {false, false};
        List<LineSpoken> said = new ArrayList<>();
        h.onEachTick(() -> {
            if (!started[0]) return;
            Job ja = job(a), jb = job(b);
            boolean ma = ja != null && ja.kind() == Job.Kind.BOUND && ja.urgent(), mb = jb != null && jb.kind() == Job.Kind.BOUND && jb.urgent();
            if (ma && mb) together[0]++;
            if (ma && !moving[0]) bounds[0]++;
            if (mb && !moving[1]) bounds[1]++;
            moving[0] = ma;
            moving[1] = mb;
            said.addAll(SpeechLog.take(a, b));
        });
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = standing(h, 13.5, 38.5);
                    it[1] = standing(h, 27.5, 38.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).board().anyKnown() && job(a).kind() == Job.Kind.FIGHT, "not in a fight"))
                .thenExecute(() -> {
                    SpeechLog.forget(a, b);
                    Squaddies.face(owner, to.add(0, 1.6, 0));
                    Squads.wheel(owner, ground(h, 20, 2), WheelEntry.RETREAT);
                    started[0] = true;
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    Vec3 aside = h.absoluteVec(new Vec3(33.5, 0, 4.5));
                    owner.teleportTo(aside.x, aside.y, aside.z);
                })
                .thenWaitUntil(() -> h.assertTrue(a.position().distanceTo(to) <= 5.5 && b.position().distanceTo(to) <= 5.5,
                        "not both back at the point: " + a.position().distanceTo(to) + ", " + b.position().distanceTo(to) + " " + fight(a).describe() + " / " + fight(b).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(together[0] == 0, "both moving back at once for " + together[0] + " ticks");
                        h.assertTrue(bounds[0] >= 2 && bounds[1] >= 2, "not two bounds each: " + bounds[0] + ", " + bounds[1]);
                        h.assertTrue(carried(a, Ordnance.M18_SMOKE.get()) == 0, "the smoke was not thrown");
                        h.assertTrue(said.stream().anyMatch(l -> l.event().equals(Lines.SMOKE_OUT)), "no one called the smoke: " + said.stream().map(LineSpoken::event).toList());
                    } finally {
                        leave(owner);
                        discard(a, b, it[0], it[1]);
                    }
                })
                .thenSucceed();
    }

    /** In a retreat under fire he goes down: one of them drags him back to the point. */
    @GameTest(template = FIELD, batch = "combat_drag", timeoutTicks = 1200)
    public static void oneDownIsDraggedBack(GameTestHelper h) {
        clean(h);
        ServerPlayer owner = player(h, 20.5, 22.5, 0);
        CompanionEntity a = companion(h, 18.5, 23.5, owner, "gametest/support", WeaponClass.MG);
        CompanionEntity b = companion(h, 22.5, 23.5, owner, "gametest/assault", WeaponClass.SMG);
        Infected[] it = {null};
        Vec3 to = h.absoluteVec(new Vec3(20.5, 0, 2.5));
        boolean[] dragged = {false};
        h.onEachTick(() -> dragged[0] |= fight(a).dragging() || fight(b).dragging());
        h.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    Squads.wheel(owner, sky(), WheelEntry.FREE_FIRE);
                    it[0] = standing(h, 20.5, 38.5);
                })
                .thenWaitUntil(() -> h.assertTrue(SquadBrains.of(a) != null && SquadBrains.of(a).board().anyKnown(), "not in a fight"))
                .thenExecute(() -> {
                    Squaddies.face(owner, to.add(0, 1.6, 0));
                    Squads.wheel(owner, ground(h, 20, 2), WheelEntry.RETREAT);
                })
                .thenIdle(10)
                .thenExecute(() -> TestMedical.DOWN.add(owner))
                .thenWaitUntil(() -> h.assertTrue(flat(owner.position(), to) <= 4, "he was not dragged back: " + flat(owner.position(), to) + " " + fight(a).describe() + " / " + fight(b).describe()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(dragged[0], "no one had hold of him");
                    } finally {
                        TestMedical.DOWN.remove(owner);
                        leave(owner);
                        discard(a, b, it[0]);
                    }
                })
                .thenSucceed();
    }
}
