package dev.apoc.mobs.gametest;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.init.ModDamageTypes;
import com.tacz.guns.util.ExplodeUtil;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.entity.Infected;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * With Touhou Little Maid and TaCZ installed ({@link CompatTests}): a maid someone owns is a foe of bandits and bosses, as
 * a player is, and their gunfire hurts her, a bullet and the blast of one. Gunfire from the players' side TLM still spares
 * her: here a player's. Coming near, she wakes the dormant infected as a player does.
 */
@PrefixGameTestTemplate(false)
public final class MaidGameTests {
    private static final String ARENA = "gametest/arena";

    private MaidGameTests() {}

    /** A boss takes her for a foe; a bandit who sees her goes for her. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, timeoutTicks = 400)
    public static void aMaidIsAFoe(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        EntityMaid maid = maid(h, new Vec3(8.5, 0, 3.5));
        Bandit boss = BossGameTests.boss(h, new Vec3(14.5, 0, 14.5), ApocMobs.id("kirara"));
        boss.setNoAi(true);
        h.assertTrue(boss.isFoe(maid), "a boss takes a maid for none of its foes");
        Bandit b = SquadGameTests.armed(h, new Vec3(8.5, 0, 12.5), ApocMobs.id("gametest/drill"), true);
        h.succeedWhen(() -> h.assertTrue(b.getTarget() == maid, "it is after " + b.getTarget()));
    }

    /** A bandit's bullet hurts her; a player's does not. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA)
    public static void aBanditsBulletHurtsAMaid(GameTestHelper h) {
        Bandit b = still(h);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        EntityMaid shot = maid(h, new Vec3(4.5, 0, 4.5)), spared = maid(h, new Vec3(12.5, 0, 4.5));
        float full = shot.getHealth();
        shot.hurt(bullet(h, b), 4);
        h.assertTrue(shot.getHealth() < full, "a bandit's bullet left her at " + shot.getHealth() + " of " + full);
        spared.hurt(bullet(h, player), 4);
        h.assertTrue(spared.getHealth() == full, "a player's bullet left her at " + spared.getHealth() + " of " + full);
        h.succeed();
    }

    /** The blast of a bandit's grenade, as TaCZ sets it off, catches her; of a player's, it does not. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA)
    public static void aBanditsGrenadeCatchesAMaid(GameTestHelper h) {
        Bandit b = still(h);
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        EntityMaid caught = maid(h, new Vec3(4.5, 0, 4.5)), spared = maid(h, new Vec3(12.5, 0, 4.5));
        float full = caught.getHealth();
        blast(h, b, caught);
        h.assertTrue(caught.getHealth() < full, "a bandit's grenade left her at " + caught.getHealth() + " of " + full);
        blast(h, player, spared);
        h.assertTrue(spared.getHealth() == full, "a player's grenade left her at " + spared.getHealth() + " of " + full);
        h.succeed();
    }

    /** A maid six blocks off wakes a dormant infected. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = ARENA, timeoutTicks = 100)
    public static void aMaidNearWakesTheDormant(GameTestHelper h) {
        Infected s = DormancyGameTests.spawned(h, new Vec3(2.5, 0, 8.5), MobSpawnType.NATURAL);
        h.assertTrue(s.isDormant(), "it was born awake");
        maid(h, new Vec3(8.5, 0, 8.5));
        h.succeedWhen(() -> h.assertFalse(s.isDormant(), "a maid six blocks off did not wake it"));
    }

    // --- helpers

    /** A maid someone owns, who stays where she is. */
    private static EntityMaid maid(GameTestHelper h, Vec3 at) {
        EntityMaid maid = EntityMaid.TYPE.create(h.getLevel());
        maid.setTame(true, false);
        maid.setOwnerUUID(UUID.randomUUID());
        maid.setNoAi(true);
        Vec3 where = h.absoluteVec(at);
        maid.moveTo(where.x, where.y, where.z, 0, 0);
        h.getLevel().addFreshEntity(maid);
        return maid;
    }

    /** A thug who does nothing, away from the maids. */
    private static Bandit still(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 14.5), BanditTier.THUG);
        b.setNoAi(true);
        return b;
    }

    /** A round of {@code shooter}'s, not in the world. */
    private static EntityKineticBullet round(GameTestHelper h, LivingEntity shooter) {
        EntityKineticBullet round = new EntityKineticBullet(EntityKineticBullet.TYPE, h.getLevel());
        round.setOwner(shooter);
        return round;
    }

    /** What a round of {@code shooter}'s deals, as TaCZ makes it. */
    private static DamageSource bullet(GameTestHelper h, LivingEntity shooter) {
        return ModDamageTypes.Sources.bullet(h.getLevel().registryAccess(), round(h, shooter), shooter, false);
    }

    /** An explosive round of {@code shooter}'s going off a block from {@code near}, as TaCZ sets one off. */
    private static void blast(GameTestHelper h, LivingEntity shooter, LivingEntity near) {
        EntityKineticBullet round = round(h, shooter);
        Vec3 at = near.position().add(1, 0.5, 0);
        round.setPos(at);
        ExplodeUtil.createExplosion(shooter, round, 10, 2, false, false, at);
    }
}
