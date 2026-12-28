package dev.apoc.trade.gametest;

import dev.apoc.trade.wallet.Accounts;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With apoc-mobs (registered by {@link CompatTests}): its bosses are one entity type, told apart by their tier. */
@PrefixGameTestTemplate(false)
public final class BossBountyGameTests {
    private static final ResourceLocation BOSS = ResourceLocation.fromNamespaceAndPath("apoc_mobs", "boss");

    private BossBountyGameTests() {}

    /** The first of each boss pays twice, not only the first of them all. */
    @GameTest(template = "gametest/empty", templateNamespace = CompatTests.NAMESPACE)
    public static void theFirstOfEachBossPaysTwice(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            long money = 0;
            for (String[] kill : new String[][] {{"alpha_wolf", "100"}, {"greg", "100"}, {"alpha_wolf", "50"}, {"kirara", "100"}, {"greg", "50"}}) {
                kill(h, player, kill[0]);
                money += Long.parseLong(kill[1]);
                long has = Accounts.get(player.server).total(player.getUUID());
                h.assertTrue(has == money, "after " + kill[0] + " there should be " + money + ", not " + has);
            }
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static void kill(GameTestHelper h, ServerPlayer player, String tier) {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", BOSS.toString());
        tag.putString("tier", "apoc_mobs:" + tier);
        Entity boss = EntityType.loadEntityRecursive(tag, h.getLevel(), e -> {
            e.moveTo(h.absoluteVec(new Vec3(1.5, 1, 1.5)));
            return e;
        });
        h.assertTrue(boss != null && boss.getType() == BuiltInRegistries.ENTITY_TYPE.get(BOSS), "no boss: " + boss);
        h.getLevel().addFreshEntity(boss);
        boss.hurt(h.getLevel().damageSources().playerAttack(player), 100000);
        h.assertFalse(boss.isAlive(), tier + " did not die");
        boss.discard();
    }
}
