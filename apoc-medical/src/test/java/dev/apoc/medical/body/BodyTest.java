package dev.apoc.medical.body;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** The body's bookkeeping, without a world. */
class BodyTest {
    private static final float EPS = 1e-4f;

    @Test
    void fullBodyShowsFullHealth() {
        Body body = new Body();
        assertEquals(Part.BASE_TOTAL, body.total());
        assertEquals(Body.BASE_HEALTH, body.health());
    }

    @Test
    void limbOverflowGoesToTheChestAndChestOverflowIsLost() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_ARM), 12);
        assertEquals(0, body.hp(Part.LEFT_ARM));
        assertEquals(11, body.hp(Part.CHEST), EPS);
        body.hit(HitLocation.only(Part.CHEST), 50);
        assertEquals(0, body.hp(Part.CHEST));
        assertEquals(Part.BASE_TOTAL - 9 - 14, body.total(), EPS);
    }

    @Test
    void headAtZeroIsDeadWhateverIsLeft() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.HEAD), 7);
        assertTrue(body.dead());
        assertEquals(0, body.health());
    }

    @Test
    void healthIsTheShareOfPartHealthLeft() {
        Body body = new Body();
        body.hit(HitLocation.LEGS, 4);
        assertEquals(20 * (Part.BASE_TOTAL - 4) / Part.BASE_TOTAL, body.health(), EPS);
    }

    @Test
    void drainKeepsEveryPartAboveZeroUntilAllOfIt() {
        Body body = new Body();
        body.drain(Part.BASE_TOTAL / 2);
        for (Part p : Part.ALL) assertEquals(p.baseMax() / 2, body.hp(p), EPS);
        body.drain(1000);
        assertEquals(0, body.total());
    }

    @Test
    void healFillsWhatIsMissing() {
        Body body = new Body();
        body.hit(HitLocation.only(Part.LEFT_LEG), 4);
        body.hit(HitLocation.only(Part.RIGHT_ARM), 2);
        body.heal(3);
        assertEquals(8, body.hp(Part.LEFT_LEG), EPS);
        assertEquals(8, body.hp(Part.RIGHT_ARM), EPS);
        body.heal(100);
        assertEquals(Part.BASE_TOTAL, body.total(), EPS);
    }

    @Test
    void fitToLandsOnTheHealthAsked() {
        Body body = new Body();
        body.hit(HitLocation.TORSO, 10);
        body.fitTo(7.5f);
        assertEquals(7.5f, body.health(), EPS);
        body.fitTo(19);
        assertEquals(19, body.health(), EPS);
        body.hit(HitLocation.only(Part.HEAD), 50);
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
        Body body = new Body();
        body.hit(HitLocation.only(Part.RIGHT_LEG), 3);
        body.setDowned(true);
        body.addInjury(ResourceLocation.fromNamespaceAndPath("apoc_medical", "bleed"), 0.5f);
        body.addDose(ResourceLocation.fromNamespaceAndPath("apoc_medical", "miasma"), 2);
        Body copy = new Body();
        copy.deserializeNBT(null, body.serializeNBT(null));
        assertEquals(7, copy.hp(Part.RIGHT_LEG), EPS);
        assertTrue(copy.downed());
        assertEquals(body.injuries(), copy.injuries());
        assertEquals(body.doses(), copy.doses());
    }
}
