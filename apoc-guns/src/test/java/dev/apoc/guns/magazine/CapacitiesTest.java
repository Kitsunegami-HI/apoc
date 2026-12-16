package dev.apoc.guns.magazine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.guns.magazine.Capacities.Gun;
import dev.apoc.guns.magazine.Magazine.Family;
import dev.apoc.guns.magazine.Magazine.Size;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class CapacitiesTest {
    private static final Family RIFLE = new Family(id("5mm"), "rifle");

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("test", name);
    }

    private static Gun gun(String name, int rounds, Integer... extended) {
        return new Gun(id(name), RIFLE, rounds, List.of(extended), false, true);
    }

    private static Capacities of(Gun... guns) {
        return new Capacities(List.of(guns), List.of(), List.of());
    }

    private static List<Integer> holds(Capacities capacities, Family family) {
        return List.of(Size.values()).stream().map(size -> capacities.holds(new Magazine(family, size))).toList();
    }

    /** What most of a family hold; of two, the bigger. */
    @Test
    void aFamilyHoldsWhatItsMiddleOneDoes() {
        assertEquals(List.of(30, 40, 60), holds(of(gun("a", 20, 30, 35, 100), gun("b", 30, 40, 50, 60), gun("c", 30, 45, 50, 55)), RIFLE));
        assertEquals(List.of(30, 40, 60), holds(of(gun("a", 20, 25, 28, 30), gun("b", 30, 40, 50, 60)), RIFLE));
    }

    /** A size that would hold no more than the last there is not. */
    @Test
    void noSizeIsNoBigger() {
        assertEquals(List.of(10, 0, 0), holds(new Capacities(List.of(gun("a", 10, 10, 10, 10)), List.of(new FeedData.Guns(List.of(id("a")), true, Optional.empty())), List.of()), RIFLE));
        assertEquals(List.of(10, 0, 15), holds(of(gun("a", 10, 10, 12, 15)), RIFLE));
        assertEquals(List.of(10, 15, 0), holds(of(gun("a", 10, 15, 15, 15)), RIFLE));
        assertEquals(List.of(0, 0, 0), holds(of(), RIFLE));
    }

    /** One that is loaded round by round, or holds no more with a bigger magazine, takes none, if nobody says. */
    @Test
    void whatItMostLikelyIs() {
        Capacities capacities = of(gun("rifle", 30, 40, 50, 60), gun("revolver", 6), gun("another", 6, 6, 6, 6),
                new Gun(id("pump"), RIFLE, 5, List.of(6, 7, 8), true, true), new Gun(id("minigun"), RIFLE, 1, List.of(2, 3, 4), false, false));
        assertEquals(Optional.of(RIFLE), capacities.of(id("rifle")));
        for (String none : List.of("revolver", "another", "pump", "minigun", "nothing")) assertEquals(Optional.empty(), capacities.of(id(none)), none);
        assertEquals(List.of(30, 40, 60), holds(capacities, RIFLE), "those that take none have no say in it");
    }

    @Test
    void unlessDataSaysOtherwise() {
        Family carbine = new Family(id("5mm"), "carbine");
        Capacities capacities = new Capacities(List.of(gun("a", 30, 40, 50, 60), gun("b", 6), gun("c", 15, 20, 25, 30), new Gun(id("minigun"), RIFLE, 1, List.of(), false, false)),
                List.of(new FeedData.Guns(List.of(id("a")), false, Optional.empty()), new FeedData.Guns(List.of(id("b"), id("minigun")), true, Optional.empty()),
                        new FeedData.Guns(List.of(id("c")), true, Optional.of("carbine"))),
                List.of(new FeedData.Sizes(id("5mm"), "carbine", Optional.of(16), Optional.of(0), Optional.empty()), new FeedData.Sizes(id("5mm"), "none", Optional.of(1), Optional.empty(), Optional.empty())));
        assertEquals(Optional.empty(), capacities.of(id("a")));
        assertEquals(Optional.of(RIFLE), capacities.of(id("b")));
        assertEquals(Optional.of(carbine), capacities.of(id("c")));
        assertEquals(Optional.empty(), capacities.of(id("minigun")), "there is nothing in it to take out");
        assertEquals(List.of(6, 0, 0), holds(capacities, RIFLE));
        assertEquals(List.of(16, 0, 30), holds(capacities, carbine));
        assertEquals(3, capacities.all().size());
    }

    @Test
    void theSmallestThatHoldsThem() {
        Capacities capacities = of(gun("a", 30, 40, 50, 60));
        assertEquals(Size.STANDARD, capacities.sizeFor(RIFLE, 0));
        assertEquals(Size.STANDARD, capacities.sizeFor(RIFLE, 30));
        assertEquals(Size.EXTENDED, capacities.sizeFor(RIFLE, 31));
        assertEquals(Size.DRUM, capacities.sizeFor(RIFLE, 45));
        assertEquals(Size.DRUM, capacities.sizeFor(RIFLE, 100));
    }

    /** One that was of another family stays as big if that size of this one holds what is in it; else as above. */
    @Test
    void anotherFamilysKeepsItsSizeIfItCan() {
        Capacities capacities = of(gun("a", 30, 40, 50, 60));
        assertEquals(Size.EXTENDED, capacities.sizeFor(RIFLE, Size.EXTENDED, 0));
        assertEquals(Size.EXTENDED, capacities.sizeFor(RIFLE, Size.EXTENDED, 40));
        assertEquals(Size.DRUM, capacities.sizeFor(RIFLE, Size.EXTENDED, 45));
        assertEquals(Size.EXTENDED, capacities.sizeFor(RIFLE, Size.STANDARD, 31));
        assertEquals(Size.DRUM, capacities.sizeFor(RIFLE, Size.DRUM, 100));
        Capacities one = new Capacities(List.of(gun("b", 10, 10, 10, 10)), List.of(new FeedData.Guns(List.of(id("b")), true, Optional.empty())), List.of());
        assertEquals(Size.STANDARD, one.sizeFor(RIFLE, Size.EXTENDED, 0), "a size there is not");
        assertEquals(Size.STANDARD, one.sizeFor(RIFLE, Size.DRUM, 20));
    }

    /** Which families there are magazines of: none of a kind no gun takes, nor of any before there are guns. */
    @Test
    void whichThereAre() {
        Capacities capacities = of(gun("a", 30, 40, 50, 60));
        assertTrue(capacities.has(RIFLE));
        assertFalse(capacities.has(new Family(id("5mm"), "pistol")));
        assertFalse(Capacities.NONE.has(RIFLE));
    }
}
