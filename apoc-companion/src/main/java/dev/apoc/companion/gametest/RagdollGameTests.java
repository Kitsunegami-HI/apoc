package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3f;

/**
 * Her ragdoll's server side (the companion spec, section 12): the server decides only that she lies limp and how she was
 * last hit; her clients do the rest. Being out cold (apoc-medical's word, here {@link TestMedical}'s) and the last hit
 * reach the data synced to her clients; waiting to be rescued (待救, not built) has its hook there too.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private static final String EMPTY = "gametest/empty";

    private RagdollGameTests() {}

    private static CompanionEntity companion(GameTestHelper h) {
        return h.spawn(ApocCompanion.COMPANION.get(), new Vec3(2.5, 1, 2.5));
    }

    /** Whether a client tracking her now would be sent {@code value} for {@code key}: her data as a new client gets it. */
    private static boolean synced(CompanionEntity her, EntityDataAccessor<?> key, Object value) {
        List<SynchedEntityData.DataValue<?>> all = her.getEntityData().getNonDefaultValues();
        if (all == null) return false;
        for (SynchedEntityData.DataValue<?> v : all) if (v.id() == key.id()) return v.value().equals(value);
        return false;
    }

    private static DamageSource from(GameTestHelper h, Vec3 where) {
        return new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DamageTypes.GENERIC), where);
    }

    /**
     * A hit from the north pushes her south as hard as its damage, counted, in her synced data; then knocked out cold, her
     * clients are told that too, and that she came to.
     */
    @GameTest(template = EMPTY)
    public static void outColdAndTheLastHitReachHerClients(GameTestHelper h) {
        CompanionEntity her = companion(h);
        int hits = her.hits();
        h.assertTrue(her.hurt(from(h, her.position().add(0, 0, -2)), 3), "the hit did not hurt her");
        Vector3f hit = her.lastHit();
        h.assertTrue(Math.abs(hit.x()) < 1e-4 && Math.abs(hit.y()) < 1e-4 && Math.abs(hit.z() - 3) < 1e-4, "a hit of 3 from the north is told as " + hit);
        h.assertTrue(her.hits() == hits + 1, "the hit was counted as " + (her.hits() - hits));
        h.assertTrue(synced(her, CompanionEntity.LAST_HIT, hit) && synced(her, CompanionEntity.HITS, hits + 1), "the hit is not in her synced data");
        h.assertFalse(her.limp() || synced(her, CompanionEntity.OUT_COLD, true), "hit, but not out, she is limp");
        TestMedical.OUT.add(her);
        h.runAfterDelay(2, () -> {
            h.assertTrue(her.outCold() && her.limp() && synced(her, CompanionEntity.OUT_COLD, true), "out cold, her clients are not told");
            TestMedical.OUT.remove(her);
            h.runAfterDelay(2, () -> {
                h.assertFalse(her.outCold() || her.limp(), "come to, her clients still have her out cold");
                h.succeed();
            });
        });
    }

    /** A hit from nowhere (no place, nothing flying) is counted but pushes her nowhere. */
    @GameTest(template = EMPTY)
    public static void aHitFromNowherePushesNowhere(GameTestHelper h) {
        CompanionEntity her = companion(h);
        int hits = her.hits();
        h.assertTrue(her.hurt(her.damageSources().generic(), 2), "the hit did not hurt her");
        h.assertTrue(her.hits() == hits + 1 && her.lastHit().lengthSquared() == 0, "a hit from nowhere is told as " + her.lastHit());
        h.succeed();
    }

    /** A hit that knocks her out tells her clients of both at once, before the tick is out. */
    @GameTest(template = EMPTY)
    public static void theHitThatKnocksHerOutIsToldWithIt(GameTestHelper h) {
        CompanionEntity her = companion(h);
        TestMedical.OUT.add(her);
        try {
            h.assertTrue(her.hurt(from(h, her.position().add(2, 0, 0)), 4), "the hit did not hurt her");
            h.assertTrue(synced(her, CompanionEntity.OUT_COLD, true) && her.lastHit().x() < -3.9F, "out cold and the hit are not told together: " + her.lastHit());
        } finally {
            TestMedical.OUT.remove(her);
        }
        h.succeed();
    }

    /** The hook for 待救 (waiting to be rescued, not built): set, she lies limp on her clients as when out cold. */
    @GameTest(template = EMPTY)
    public static void waitingToBeRescuedLaysHerOut(GameTestHelper h) {
        CompanionEntity her = companion(h);
        h.assertFalse(her.awaitingRescue() || her.limp(), "she begins limp");
        her.setAwaitingRescue(true);
        h.assertTrue(her.awaitingRescue() && her.limp() && !her.outCold() && synced(her, CompanionEntity.AWAITING_RESCUE, true),
                "waiting to be rescued, she is not limp on her clients");
        her.setAwaitingRescue(false);
        h.assertFalse(her.limp(), "rescued, she is still limp");
        h.succeed();
    }
}
