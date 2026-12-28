package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Melee;
import dev.apoc.lib.service.Skills;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What melee is practised by, and what it is good for (lib's {@code Skills}; {@link TestSkills}). */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private static final String EMPTY = "gametest/empty";

    private SkillGameTests() {}

    private static FakePlayer player(GameTestHelper h) {
        FakePlayer player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "striker"));
        player.setGameMode(GameType.SURVIVAL);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        return player;
    }

    /** What a blow with a weapon does to an enemy is practice; one with a bare hand or a stick, or at a pig, is not. */
    @GameTest(template = EMPTY)
    public static void aBlowIsPractice(GameTestHelper h) {
        FakePlayer player = player(h);
        float took = strike(h, player, EntityType.HUSK, Items.IRON_SWORD, 100);
        h.assertTrue(took > 0, "a sword does a husk nothing");
        near(h, "practice", TestSkills.done(player, Skills.MELEE), took);
        strike(h, player, EntityType.HUSK, Items.AIR, 100);
        strike(h, player, EntityType.HUSK, Items.STICK, 100);
        strike(h, player, EntityType.PIG, Items.IRON_SWORD, 100);
        near(h, "with a hand, a stick and a pig", TestSkills.done(player, Skills.MELEE), took);
        strike(h, player, EntityType.HUSK, Items.IRON_SWORD, 1);
        near(h, "one with 1 left in it counts", TestSkills.done(player, Skills.MELEE), took + 1);
        h.succeed();
    }

    private static float strike(GameTestHelper h, FakePlayer player, EntityType<? extends Mob> type, Item with, float health) {
        LivingEntity target = h.spawnWithNoFreeWill(type, 1, 1, 2);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        target.setHealth(health);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(with));
        target.hurt(player.damageSources().playerAttack(player), 4);
        float took = health - target.getHealth();
        target.discard();
        return took;
    }

    /** One good at it charges a blow in as much less time; it is taken off again with the skill. */
    @GameTest(template = EMPTY)
    public static void aBlowIsReadySooner(GameTestHelper h) {
        FakePlayer player = player(h);
        float plain = player.getCurrentItemAttackStrengthDelay();
        Melee.ready(player);
        near(h, "without the skill a blow takes", player.getCurrentItemAttackStrengthDelay(), plain);
        TestSkills.give(player, Skills.MELEE, Skills.CHARGE_TIME, 0.85);
        Melee.ready(player);
        near(h, "with it", player.getCurrentItemAttackStrengthDelay(), plain * 0.85);
        TestSkills.give(player, Skills.MELEE, Skills.CHARGE_TIME, 1);
        Melee.ready(player);
        near(h, "without it again", player.getCurrentItemAttackStrengthDelay(), plain);
        h.succeed();
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-3, what + " " + is + ", not " + should);
    }
}
