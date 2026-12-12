package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.surge.SurgeDrops;
import dev.apoc.raid.surge.Surges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What only a surge has to give: its monsters a player kills drop from {@link SurgeDrops#TABLE} too. */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SurgeDropGameTests {
    private static final String EMPTY = "gametest/empty";
    /** Drops an amethyst shard every time a player kills: so the test need not wait for luck. */
    private static final ResourceKey<LootTable> SURE = ResourceKey.create(Registries.LOOT_TABLE, ApocRaid.id("gametest/surge_drops"));

    private SurgeDropGameTests() {}

    private static Mob zombie(GameTestHelper h, double x, double z, boolean surge) {
        Mob mob = EntityType.ZOMBIE.create(h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(x + 0.5, 1, z + 0.5));
        mob.moveTo(at.x, at.y, at.z, 0, 0);
        if (surge) mob.setData(Surges.SURGE, 1);
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    /**
     * A surge monster a player kills drops from the surge's table; one killed some other way, and a monster not of a surge,
     * do not. raid's own table is there, rolling the tag {@code #apoc_raid:surge_drops}.
     */
    @GameTest(template = EMPTY, batch = "apoc_raid_surge_drops")
    public static void surgeMonstersAPlayerKillsDropTheSurgesLoot(GameTestHelper h) {
        h.assertFalse(h.getLevel().getServer().reloadableRegistries().getLootTable(SurgeDrops.TABLE) == LootTable.EMPTY, "raid's surge drop table is missing");
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        SurgeDrops.tableForTests(SURE);
        try {
            Mob killed = zombie(h, 1, 1, true), other = zombie(h, 3, 1, false), unclaimed = zombie(h, 1, 3, true);
            killed.hurt(player.damageSources().playerAttack(player), 1000);
            other.hurt(player.damageSources().playerAttack(player), 1000);
            unclaimed.hurt(h.getLevel().damageSources().generic(), 1000);
            h.assertTrue(killed.isDeadOrDying() && other.isDeadOrDying() && unclaimed.isDeadOrDying(), "the zombies did not die");
            h.assertItemEntityCountIs(Items.AMETHYST_SHARD, new BlockPos(1, 1, 1), 0.5, 1);
            h.assertItemEntityCountIs(Items.AMETHYST_SHARD, new BlockPos(3, 1, 1), 0.5, 0);
            h.assertItemEntityCountIs(Items.AMETHYST_SHARD, new BlockPos(1, 1, 3), 0.5, 0);
        } finally {
            SurgeDrops.tableForTests(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** With {@code doMobLoot} off nothing drops, the surge's loot no more than any other. A batch of its own: the rule is the server's. */
    @GameTest(template = EMPTY, batch = "apoc_raid_surge_drops_off")
    public static void noSurgeLootWithoutMobLoot(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        GameRules.BooleanValue loot = h.getLevel().getGameRules().getRule(GameRules.RULE_DOMOBLOOT);
        boolean was = loot.get();
        SurgeDrops.tableForTests(SURE);
        try {
            loot.set(false, h.getLevel().getServer());
            Mob killed = zombie(h, 1, 1, true);
            killed.hurt(player.damageSources().playerAttack(player), 1000);
            h.assertTrue(killed.isDeadOrDying(), "the zombie did not die");
            h.assertItemEntityCountIs(Items.AMETHYST_SHARD, new BlockPos(1, 1, 1), 0.5, 0);
        } finally {
            loot.set(was, h.getLevel().getServer());
            SurgeDrops.tableForTests(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
