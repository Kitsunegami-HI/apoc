package dev.apoc.medical.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The body's bookkeeping, without a world. */
class BodyTest {
    private static final float EPS = 1e-4f;
    private static final float RATIO = 0.7f;
    /** What an empty abdomen passes on to the chest is multiplied by this (decision 15). */
    private static final float BELLY = 1.5f;
    /** The abdomen's share of what an empty limb passes on: its size against the chest's. */
    private static final float ABDOMEN = 12f / 26f;

    @Test
    void fullBodyShowsFullHealth() {
        Body body = new Body();
        assertEquals(Part.BASE_TOTAL, body.total());
        assertEquals(Body.BASE_HEALTH, body.health());
    }

    @Test
    void emptyLimbPassesAShareOnToTheTrunk() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_ARM), 12, RATIO, BELLY);
        assertEquals(0, body.hp(Part.LEFT_ARM));
        assertEquals(12 - 3 * RATIO * ABDOMEN, body.hp(Part.ABDOMEN), EPS);
        assertEquals(14 - 3 * RATIO * (1 - ABDOMEN), body.hp(Part.CHEST), EPS);
        // Later hits on the empty arm go the same way.
        body.hit(HitLocation.only(Part.LEFT_ARM), 2, RATIO, BELLY);
        assertEquals(12 - 5 * RATIO * ABDOMEN, body.hp(Part.ABDOMEN), EPS);
    }

    @Test
    void abdomenOverflowGrowsOnTheWayToTheChestAndChestOverflowIsLost() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.ABDOMEN), 15, RATIO, BELLY);
        assertEquals(0, body.hp(Part.ABDOMEN));
        assertEquals(14 - 3 * BELLY, body.hp(Part.CHEST), EPS);
        float toChest = body.hit(HitLocation.only(Part.CHEST), 50, RATIO, BELLY);
        assertEquals(50, toChest, EPS);
        assertEquals(0, body.hp(Part.CHEST));
        assertEquals(Part.BASE_TOTAL - 12 - 14, body.total(), EPS);
    }

    @Test
    void theAbdomensShareOfALimbsOverflowGrowsTooOnceTheAbdomenIsEmpty() {
        Body body = new Body();
        body.set(Part.ABDOMEN, 0);
        body.set(Part.LEFT_LEG, 0);
        float toChest = body.hit(HitLocation.only(Part.LEFT_LEG), 4, RATIO, BELLY);
        float passed = 4 * RATIO;
        assertEquals(passed * (1 - ABDOMEN) + passed * ABDOMEN * BELLY, toChest, EPS);
        assertEquals(14 - toChest, body.hp(Part.CHEST), EPS);
        // The head's overflow is still lost, whatever the abdomen does.
        body.hit(HitLocation.only(Part.HEAD), 20, RATIO, BELLY);
        assertEquals(14 - toChest, body.hp(Part.CHEST), EPS);
    }

    @Test
    void headAtZeroIsDeadWhateverIsLeft() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.HEAD), 7, RATIO, BELLY);
        assertTrue(body.dead());
        assertEquals(0, body.health());
    }

    @Test
    void healthFollowsTheEmptierOfHeadAndChest() {
        Body body = new Body();
        body.hit(HitLocation.LEGS, 4, RATIO, BELLY);
        assertEquals(20, body.health(), EPS);
        body.hit(HitLocation.only(Part.HEAD), 3.5f, RATIO, BELLY);
        assertEquals(10, body.health(), EPS);
        body.hit(HitLocation.only(Part.CHEST), 10.5f, RATIO, BELLY);
        assertEquals(5, body.health(), EPS);
    }

    @Test
    void downedShowsTheDownedHealthAndFatalShowsNone() {
        Body body = new Body();
        body.setDowned(true);
        assertEquals(Body.DOWNED_HEALTH, body.health());
        body.setFatal(true);
        assertTrue(body.dead());
        assertEquals(0, body.health());
        body.fitTo(1);
        assertFalse(body.dead());
    }

    @Test
    void aDropScalesEveryPartAlike() {
        Body body = new Body();
        body.fitTo(10);
        for (Part p : Part.ALL) assertEquals(p.baseMax() / 2, body.hp(p), EPS);
        body.fitTo(0);
        assertEquals(0, body.total());
    }

    @Test
    void aRiseBringsEmptierPartsUpToIt() {
        Body body = new Body();
        body.fitTo(10);
        body.hit(HitLocation.only(Part.LEFT_LEG), 4, RATIO, BELLY);
        body.fitTo(14);
        assertEquals(14, body.health(), EPS);
        assertEquals(7, body.hp(Part.LEFT_LEG), EPS);
        assertEquals(4.9f, body.hp(Part.HEAD), EPS);
    }

    @Test
    void healFillsWhatIsMissing() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_LEG), 4, RATIO, BELLY);
        body.hit(HitLocation.only(Part.RIGHT_ARM), 2, RATIO, BELLY);
        body.heal(3);
        assertEquals(8, body.hp(Part.LEFT_LEG), EPS);
        assertEquals(8, body.hp(Part.RIGHT_ARM), EPS);
        body.heal(100);
        assertEquals(Part.BASE_TOTAL, body.total(), EPS);
    }

    @Test
    void fitToLandsOnTheHealthAsked() {
        Body body = new Body();
        body.hit(HitLocation.TORSO, 10, RATIO, BELLY);
        body.fitTo(7.5f);
        assertEquals(7.5f, body.health(), EPS);
        body.fitTo(19);
        assertEquals(19, body.health(), EPS);
        body.hit(HitLocation.only(Part.HEAD), 50, RATIO, BELLY);
        body.fitTo(1);
        assertFalse(body.dead());
        assertEquals(1, body.health(), EPS);
    }

    @Test
    void partsGrowWithMaxHealthAndKeepTheirHealth() {
        Body body = new Body();
        body.sizeFor(40);
        assertEquals(14, body.max(Part.HEAD), EPS);
        assertEquals(7, body.hp(Part.HEAD), EPS);
        assertEquals(20, body.health(), EPS);
        body.heal(1000);
        body.sizeFor(20);
        assertEquals(7, body.hp(Part.HEAD), EPS);
        assertEquals(20, body.health(), EPS);
    }

    @Test
    void savesAndLoads() {
        ResourceLocation bleed = ResourceLocation.fromNamespaceAndPath("apoc_medical", "bleed");
        Body body = new Body();
        body.hit(HitLocation.only(Part.RIGHT_LEG), 6, RATIO, BELLY);
        body.setDowned(true);
        body.setFatal(true);
        body.addWound(Part.RIGHT_LEG, bleed, 0.5f);
        body.wound(Part.RIGHT_LEG, bleed).setTreated(true);
        body.addDose(ResourceLocation.fromNamespaceAndPath("apoc_medical", "miasma"), 2);
        body.setInfection(0);
        body.setCarrier(true);
        Body copy = new Body();
        assertFalse(copy.infected());
        copy.deserializeNBT(null, body.serializeNBT(null));
        assertEquals(4, copy.hp(Part.RIGHT_LEG), EPS);
        assertTrue(copy.heavy(Part.RIGHT_LEG));
        assertTrue(copy.downed());
        assertTrue(copy.dead());
        Wound wound = copy.wound(Part.RIGHT_LEG, bleed);
        assertEquals(0.5f, wound.severity(), EPS);
        assertTrue(wound.treated());
        assertEquals(body.doses(), copy.doses());
        assertEquals(0, copy.infection());
        assertTrue(copy.carrier());
        copy.deserializeNBT(null, new Body().serializeNBT(null));
        assertFalse(copy.infected() || copy.carrier());
    }

    /** A faint and the pain shock's cooldown after one are saved, so leaving and coming back does not knock anyone out at once. */
    @Test
    void savesTheFaintAndTheShockCooldown() {
        Body body = new Body();
        body.setFaintTicks(120);
        body.setShockCooldown(400);
        Body copy = new Body();
        copy.deserializeNBT(null, body.serializeNBT(null));
        assertEquals(120, copy.faintTicks());
        assertEquals(400, copy.shockCooldown());
        copy.deserializeNBT(null, new Body().serializeNBT(null));
        assertEquals(0, copy.shockCooldown());
    }

    @Test
    void injuriesSavedBeforeM1GoOnTheChest() {
        CompoundTag tag = new Body().serializeNBT(null);
        CompoundTag old = new CompoundTag();
        old.putFloat("apoc_medical:bleed", 0.4f);
        tag.put("injuries", old);
        Body body = new Body();
        body.deserializeNBT(null, tag);
        assertEquals(0.4f, body.wound(Part.CHEST, ResourceLocation.fromNamespaceAndPath("apoc_medical", "bleed")).severity(), EPS);
    }

    @Test
    void savesFromBeforeM1MarkHeavyParts() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_LEG), 7, RATIO, BELLY);
        CompoundTag tag = body.serializeNBT(null);
        tag.remove("heavy");
        Body loaded = new Body();
        loaded.deserializeNBT(null, tag);
        assertTrue(loaded.heavy(Part.LEFT_LEG));
        assertFalse(loaded.heavy(Part.RIGHT_LEG));
    }

    @Test
    void fitWithinKeepsTheCaps() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.RIGHT_ARM), 9, RATIO, BELLY);
        body.hit(HitLocation.only(Part.HEAD), 5, RATIO, BELLY);
        body.fitWithin(20);
        assertEquals(0, body.hp(Part.RIGHT_ARM), EPS);
        assertEquals(3.5f, body.hp(Part.HEAD), EPS);
        assertEquals(10, body.health(), EPS);
        body.setFatal(true);
        body.fitWithin(5);
        assertFalse(body.dead());
    }

    @Test
    void belowHalfIsHeavyUntilAboveHalfAgain() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_ARM), 4, RATIO, BELLY);
        assertFalse(body.heavy(Part.LEFT_ARM));
        body.hit(HitLocation.only(Part.LEFT_ARM), 1, RATIO, BELLY);
        assertTrue(body.heavy(Part.LEFT_ARM));
        assertEquals(4.5f, body.cap(Part.LEFT_ARM), EPS);
        // General healing and natural recovery stop at half, and at half it is still heavily hurt.
        body.heal(100);
        body.regen(100, 1);
        assertEquals(4.5f, body.hp(Part.LEFT_ARM), EPS);
        assertTrue(body.heavy(Part.LEFT_ARM));
        // Treatment past half makes it lightly hurt; from there it recovers fully on its own.
        body.treat(Part.LEFT_ARM, 0.5f, true);
        assertFalse(body.heavy(Part.LEFT_ARM));
        body.regen(100, 1);
        assertEquals(9, body.hp(Part.LEFT_ARM), EPS);
    }

    @Test
    void aLightPartHurtToExactlyHalfIsNotHeavy() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_LEG), 5, RATIO, BELLY);
        assertFalse(body.heavy(Part.LEFT_LEG));
    }

    @Test
    void maxHealthGrowingDoesNotMakePartsHeavy() {
        Body body = new Body();
        body.sizeFor(60);
        assertFalse(body.heavy(Part.HEAD));
        body.heal(1000);
        assertEquals(21, body.hp(Part.HEAD), EPS);
    }

    @Test
    void disabledPartsHealByNothingButSurgery() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.RIGHT_LEG), 10, RATIO, BELLY);
        assertTrue(body.disabled(Part.RIGHT_LEG));
        assertEquals(0, body.cap(Part.RIGHT_LEG));
        body.heal(100);
        assertEquals(0, body.regen(100, 1), EPS);
        assertEquals(0, body.treat(Part.RIGHT_LEG, 5, true), EPS);
        assertEquals(0, body.hp(Part.RIGHT_LEG));
        // A dead head is not "disabled": it is dead.
        assertFalse(body.disabled(Part.HEAD));
    }

    @Test
    void regenFillsLightPartsAndCreepsHeavyOnesToHalf() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_LEG), 2, RATIO, BELLY);
        body.hit(HitLocation.only(Part.RIGHT_ARM), 7, RATIO, BELLY);
        float gained = body.regen(1, 0.25f);
        assertEquals(9, body.hp(Part.LEFT_LEG), EPS);
        assertEquals(2.25f, body.hp(Part.RIGHT_ARM), EPS);
        assertEquals(1.25f, gained, EPS);
        for (int i = 0; i < 100; i++) body.regen(1, 0.25f);
        assertEquals(10, body.hp(Part.LEFT_LEG), EPS);
        assertEquals(4.5f, body.hp(Part.RIGHT_ARM), EPS);
        assertFalse(body.canRegen());
    }

    @Test
    void woundsWorsenAndComeOff() {
        ResourceLocation fracture = ResourceLocation.fromNamespaceAndPath("apoc_medical", "fracture");
        Body body = new Body();
        body.addWound(Part.LEFT_LEG, fracture, 0.5f);
        body.wound(Part.LEFT_LEG, fracture).setTreated(true);
        body.addWound(Part.LEFT_LEG, fracture, 0.3f);
        Wound wound = body.wound(Part.LEFT_LEG, fracture);
        assertEquals(0.5f, wound.severity(), EPS);
        assertFalse(wound.treated());
        assertTrue(body.removeWound(Part.LEFT_LEG, fracture));
        assertFalse(body.wounded());
    }

    @Test
    void deepenedWoundsAddUpToOne() {
        ResourceLocation pain = ResourceLocation.fromNamespaceAndPath("apoc_medical", "pain");
        Body body = new Body();
        body.deepenWound(Part.RIGHT_LEG, pain, 0.25f);
        body.deepenWound(Part.RIGHT_LEG, pain, 0.25f);
        assertEquals(0.5f, body.wound(Part.RIGHT_LEG, pain).severity(), EPS);
        for (int i = 0; i < 10; i++) body.deepenWound(Part.RIGHT_LEG, pain, 0.25f);
        assertEquals(1, body.wound(Part.RIGHT_LEG, pain).severity(), EPS);
    }
}
