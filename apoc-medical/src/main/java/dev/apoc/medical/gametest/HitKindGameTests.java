package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.injury.HitKinds;
import dev.apoc.medical.injury.HitKinds.Kind;
import dev.apoc.medical.injury.Injuries;
import java.util.Set;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The kind of a hit (#7): for melee the weapon first (the lib's item tags), then the attacker, then the damage type,
 * and blunt when nothing says otherwise, since all melee is vanilla's {@code player_attack} or {@code mob_attack}
 * whatever struck.
 */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
public final class HitKindGameTests {
    private static final String EMPTY = "gametest/empty";

    /** A player's melee goes by what is in their hand; a bare hand or a stick is blunt. */
    @GameTest(template = EMPTY)
    public static void weaponDecides(GameTestHelper h) {
        ServerPlayer target = survivor(h), attacker = survivor(h);
        expect(h, target, attacker, Items.DIAMOND_SWORD, Set.of(Kind.SLASHING));
        expect(h, target, attacker, Items.IRON_AXE, Set.of(Kind.SLASHING));
        expect(h, target, attacker, Items.MACE, Set.of(Kind.BLUNT));
        expect(h, target, attacker, Items.TRIDENT, Set.of(Kind.PIERCING));
        expect(h, target, attacker, Items.STICK, Set.of(Kind.BLUNT));
        expect(h, target, attacker, Items.AIR, Set.of(Kind.BLUNT));
        leave(target);
        leave(attacker);
        h.succeed();
    }

    /** A mob's melee goes by its weapon, then by what it is: zombies bite, golems strike blunt, the rest blunt by default. */
    @GameTest(template = EMPTY)
    public static void attackerDecides(GameTestHelper h) {
        ServerPlayer target = survivor(h);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, 1, 1, 1);
        Pig pig = h.spawn(EntityType.PIG, 1, 1, 1);
        h.assertTrue(HitKinds.of(target.damageSources().mobAttack(zombie)).equals(Set.of(Kind.BITE)), "an unarmed zombie does not bite");
        h.assertTrue(HitKinds.of(target.damageSources().mobAttack(golem)).equals(Set.of(Kind.BLUNT)), "an iron golem does not strike blunt");
        h.assertTrue(HitKinds.of(target.damageSources().mobAttack(pig)).equals(Set.of(Kind.BLUNT)), "an untagged mob's melee is not blunt");
        zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        h.assertTrue(HitKinds.of(target.damageSources().mobAttack(zombie)).equals(Set.of(Kind.SLASHING)), "a zombie with a sword does not cut");
        leave(target);
        h.succeed();
    }

    /** A projectile goes by its damage type, whoever shot it. */
    @GameTest(template = EMPTY)
    public static void projectilesGoByDamageType(GameTestHelper h) {
        ServerPlayer target = survivor(h);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        Arrow arrow = new Arrow(EntityType.ARROW, h.getLevel());
        h.assertTrue(HitKinds.of(target.damageSources().arrow(arrow, zombie)).equals(Set.of(Kind.PIERCING)), "an arrow a zombie shot is not piercing");
        leave(target);
        h.succeed();
    }

    /** End to end: a zombie's bite bleeds; a bare fist breaks bones rather than cutting (hits big enough to be certain). */
    @GameTest(template = EMPTY)
    public static void kindsGiveTheirInjuries(GameTestHelper h) {
        ServerPlayer bitten = survivor(h), punched = survivor(h), attacker = survivor(h);
        Zombie zombie = h.spawn(EntityType.ZOMBIE, 1, 1, 1);
        float[] onTheArm = new float[Part.COUNT];
        onTheArm[Part.LEFT_ARM.ordinal()] = 40;
        Body body = Bodies.of(bitten);
        Injuries.inflict(body, bitten.damageSources().mobAttack(zombie), onTheArm, bitten.getRandom());
        h.assertTrue(body.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) != null && body.wound(Part.LEFT_ARM, Injuries.HEAVY_BLEED) != null,
                "a zombie's bite did not bleed: " + body);
        attacker.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        Body other = Bodies.of(punched);
        Injuries.inflict(other, punched.damageSources().playerAttack(attacker), onTheArm, punched.getRandom());
        h.assertTrue(other.wound(Part.LEFT_ARM, Injuries.FRACTURE) != null, "a hard punch did not break the arm: " + other);
        h.assertTrue(other.wound(Part.LEFT_ARM, Injuries.LIGHT_BLEED) == null, "a bare fist cut: " + other);
        leave(bitten);
        leave(punched);
        leave(attacker);
        h.succeed();
    }

    private static void expect(GameTestHelper h, ServerPlayer target, ServerPlayer attacker, net.minecraft.world.item.Item item, Set<Kind> kinds) {
        attacker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        DamageSource source = target.damageSources().playerAttack(attacker);
        Set<Kind> got = HitKinds.of(source);
        h.assertTrue(got.equals(kinds), "a hit with " + item + " should be " + kinds + ", is " + got);
    }
}
