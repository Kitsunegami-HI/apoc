package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.face.Face;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Her face as her clients are told it (the companion spec, 表情; {@link dev.apoc.companion.face.Mood} on the server, in her
 * synced data): it follows a hit, a flashbang's blindness, being down, out cold, held and waiting to be rescued, and the
 * line she says. apoc-medical's states here are {@link TestMedical}'s.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class FaceGameTests {
    private static final String EMPTY = "gametest/empty";

    private FaceGameTests() {}

    private static CompanionEntity companion(GameTestHelper h) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(2.5, 1, 2.5));
        her.setNoAi(true);
        return her;
    }

    private static void wears(GameTestHelper h, CompanionEntity her, Face face, String when) {
        h.assertTrue(her.face() == face, when + ", her face is " + her.face() + ", not " + face);
    }

    /** Hit by nobody (a fall, say): in pain at once, then as before. Hit by a zombie: in pain, then cross with it, then as before. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void hurtSheWincesThenIsCrossWithWhoDidIt(GameTestHelper h) {
        CompanionEntity her = companion(h);
        h.runAfterDelay(6, () -> {
            wears(h, her, Face.DEFAULT, "left alone");
            h.assertTrue(her.hurt(her.damageSources().generic(), 1), "the hit did not hurt her");
            wears(h, her, Face.PAIN, "just hit");
            h.runAfterDelay(40, () -> {
                wears(h, her, Face.DEFAULT, "a while after a hit from nowhere");
                Zombie zombie = h.spawn(EntityType.ZOMBIE, new Vec3(4.5, 1, 2.5));
                zombie.setNoAi(true);
                h.assertTrue(her.hurt(her.damageSources().mobAttack(zombie), 1), "the zombie did not hurt her");
                wears(h, her, Face.PAIN, "just hit by the zombie");
                h.runAfterDelay(36, () -> {
                    wears(h, her, Face.ANGRY, "a little after the zombie hit her");
                    h.runAfterDelay(40, () -> {
                        wears(h, her, Face.DEFAULT, "a while after the zombie hit her");
                        h.succeed();
                    });
                });
            });
        });
    }

    /** Blinded (as a flashbang blinds mobs): her eyes shut tight, in tears, until she can see again. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void blindedSheSquintsInTears(GameTestHelper h) {
        CompanionEntity her = companion(h);
        her.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 30, 0));
        h.runAfterDelay(6, () -> {
            wears(h, her, Face.FLASHED, "blinded");
            h.runAfterDelay(40, () -> {
                wears(h, her, Face.DEFAULT, "able to see again");
                h.succeed();
            });
        });
    }

    /** Down but awake: in pain. Out cold, held (her death called off) or waiting to be rescued: nobody in her face. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void downOutHeldOrWaitingHerFaceSaysSo(GameTestHelper h) {
        CompanionEntity her = companion(h);
        TestMedical.DOWN.add(her);
        h.runAfterDelay(6, () -> {
            wears(h, her, Face.PAIN, "down but awake");
            TestMedical.OUT.add(her);
            h.runAfterDelay(6, () -> {
                wears(h, her, Face.OUT, "out cold");
                TestMedical.OUT.remove(her);
                TestMedical.HELD.add(her);
                h.runAfterDelay(6, () -> {
                    wears(h, her, Face.OUT, "held");
                    TestMedical.HELD.remove(her);
                    TestMedical.DOWN.remove(her);
                    her.setAwaitingRescue(true);
                    h.runAfterDelay(6, () -> {
                        wears(h, her, Face.OUT, "waiting to be rescued");
                        her.setAwaitingRescue(false);
                        h.runAfterDelay(6, () -> {
                            wears(h, her, Face.DEFAULT, "up again");
                            h.succeed();
                        });
                    });
                });
            });
        });
    }

    /** Calling out a contact: alarmed, and talking, while the line shows; then as before, quiet. */
    @GameTest(template = EMPTY, timeoutTicks = 200)
    public static void aLineBringsItsFace(GameTestHelper h) {
        CompanionEntity her = companion(h);
        h.runAfterDelay(6, () -> {
            wears(h, her, Face.DEFAULT, "before the line");
            her.say(Lines.CONTACT);
            wears(h, her, Face.ALERT, "calling out a contact");
            h.assertTrue(her.talking(), "her clients are not told she is talking");
            h.runAfterDelay(70, () -> {
                wears(h, her, Face.DEFAULT, "after the line");
                h.assertFalse(her.talking(), "her line is over, but her clients have her talking");
                h.succeed();
            });
        });
    }
}
