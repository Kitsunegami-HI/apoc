package dev.apoc.guns.gametest;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.ArmourKitItem;
import dev.apoc.guns.skill.GunSkills;
import dev.apoc.guns.wear.Repairs;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.Skills;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What skill with guns and at repairs is practised by, and what it is good for (lib's {@code Skills}; {@link TestSkills}). */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class SkillGameTests {
    private SkillGameTests() {}

    /** Each kind of gun is a skill by itself; a marksman's rifle is a sniper's, and a launcher none. */
    @GameTest(template = "gametest/empty", batch = "skill")
    public static void eachKindOfGunIsItsOwn(GameTestHelper h) {
        Map<String, ResourceLocation> kinds = Map.of("pistol", Skills.PISTOL, "smg", Skills.SMG, "rifle", Skills.RIFLE, "dmr", Skills.SNIPER, "sniper", Skills.SNIPER,
                "shotgun", Skills.SHOTGUN, "mg", Skills.MACHINE_GUN);
        TimelessAPI.getAllCommonGunIndex().forEach(entry -> {
            if (!entry.getKey().getNamespace().equals("tacz")) return;
            ResourceLocation skill = GunSkills.of(entry.getKey());
            h.assertTrue(java.util.Objects.equals(skill, kinds.get(entry.getValue().getType())), entry.getKey() + ", a " + entry.getValue().getType() + ", is " + skill);
        });
        h.assertTrue(GunSkills.of(new ItemStack(Items.STICK)) == null, "a stick is a gun");
        h.succeed();
    }

    /** What a round does to an enemy is practice with that gun, no more than all it has in it; what it does to anything else is not. */
    @GameTest(template = "gametest/empty", batch = "skill")
    public static void hurtingAnEnemyIsPractice(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        float did = hit(h, s, EntityType.HUSK, 1000);
        h.assertTrue(did > 2, "a husk was hurt " + did);
        near(h, "practice with a rifle", TestSkills.done(s.player, Skills.RIFLE), did);
        near(h, "practice with a sniper's rifle", TestSkills.done(s.player, Skills.SNIPER), 0);
        hit(h, s, EntityType.PIG, 1000);
        hit(h, s, EntityType.ARMOR_STAND, 20);
        near(h, "with a pig and a dummy", TestSkills.done(s.player, Skills.RIFLE), did);
        hit(h, s, EntityType.HUSK, 1);
        double last = TestSkills.done(s.player, Skills.RIFLE) - did;
        h.assertTrue(last > 0 && last <= 2 + 1e-4, "one with 1 in it counted " + last);
        s.leave();
    }

    /** A round of {@code s}'s at one of {@code type} with {@code health}, a pace ahead of it; what it took off that. */
    private static float hit(GameTestHelper h, Shooter s, EntityType<? extends LivingEntity> type, float health) {
        LivingEntity target = type.create(h.getLevel());
        if (target instanceof Mob mob) mob.setNoAi(true);
        if (target.getAttribute(Attributes.MAX_HEALTH) != null) target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        target.setHealth(health);
        s.fire(1);
        EntityKineticBullet bullet = s.bullets.getLast();
        Vec3 ahead = bullet.position().add(bullet.getDeltaMovement().normalize().scale(1.5));
        target.moveTo(ahead.x, ahead.y - 1, ahead.z);
        h.getLevel().addFreshEntity(target);
        bullet.tick();
        float took = health - target.getHealth();
        target.discard();
        bullet.discard();
        return took;
    }

    /** One who knows how reloads in as much less time, every step of it as much sooner; one who does not, as TaCZ has it. */
    @GameTest(template = "gametest/empty", batch = "skill")
    public static void aReloadIsQuicker(GameTestHelper h) {
        near(h, "without the skill a second of it comes to", second(h, 1), 1000);
        near(h, "with it", second(h, 0.8), 1250);
        h.succeed();
    }

    /** What TaCZ takes a second of reloading for, an uneven twenty ticks of it. */
    private static long second(GameTestHelper h, double times) {
        Shooter s = new Shooter(h, "m4a1", 5, true);
        TestSkills.give(s.player, Skills.RIFLE, Skills.RELOAD_TIME, times);
        ShooterDataHolder data = IGunOperator.fromLivingEntity(s.player).getDataHolder();
        long from = 50_000;
        data.reloadTimestamp = from;
        data.reloadStateType = ReloadState.StateType.TACTICAL_RELOAD_FEEDING;
        for (int t = 0; t < 20; t++) GunSkills.reload(s.player, from + t * 50 + (t % 2 == 0 ? 0 : 20));
        GunSkills.reload(s.player, from + 1000);
        long came = from + 1000 - data.reloadTimestamp;
        data.reloadTimestamp = -1;
        data.reloadStateType = ReloadState.StateType.NOT_RELOADING;
        GunSkills.reload(s.player, from + 2000);
        h.assertTrue(data.reloadTimestamp == -1, "it reloads though it does not");
        return came;
    }

    /** One who has repaired much takes less off what a piece can have again; what each repair gives back is practice. */
    @GameTest(template = "gametest/empty", batch = "skill")
    public static void aRepairCostsLess(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        near(h, "without the skill a repair takes", Repairs.loss(s.player), 0.25);
        TestSkills.give(s.player, Skills.REPAIRING, Skills.REPAIR_LOSS, 0.6);
        near(h, "with it", Repairs.loss(s.player), 0.15);

        ItemStack helmet = new ItemStack(ApocGuns.ARMOUR_KIT.get());
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        TestSkills.give(her, Skills.REPAIRING, Skills.REPAIR_LOSS, 0.6);
        Wears.wearDown(s.gun, 0.5);
        double given = GunWear.get().repairWith(her, new ItemStack(Items.FLINT), s.gun);
        h.assertTrue(given > 0, "a companion's flint gave nothing back to a gun");
        near(h, "it can have again", Wears.of(s.gun).most(), 1 - 0.15 * given);
        near(h, "her practice", TestSkills.done(her, Skills.REPAIRING), given * 100);
        h.assertTrue(!ArmourKitItem.mend(s.player, helmet) && TestSkills.done(s.player, Skills.REPAIRING) == 0, "mending nothing was practice");
        s.leave();
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < Math.max(1e-3, should * 1e-3), what + " " + is + ", not " + should);
    }
}
