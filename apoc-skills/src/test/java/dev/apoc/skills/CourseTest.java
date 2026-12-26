package dev.apoc.skills;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.lib.service.Skills;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How practice makes levels, and levels numbers. */
class CourseTest {
    private static final Course COURSE = new Course(List.of(10.0, 20.0, 30.0, 40.0, 50.0, 60.0, 70.0, 80.0, 90.0, 100.0, 110.0, 120.0), 100,
            Map.of(Skills.SPREAD, 0.7 / 1.7, Skills.RELOAD_TIME, 0.8, Skills.HEAD_AIM, 3.0));

    @Test
    void levelsComeWithPractice() {
        assertEquals(0, COURSE.level(Course.PLAIN, 0));
        assertEquals(0, COURSE.level(Course.PLAIN, 9.9));
        assertEquals(1, COURSE.level(Course.PLAIN, 10));
        assertEquals(1, COURSE.level(Course.PLAIN, 29));
        assertEquals(2, COURSE.level(Course.PLAIN, 30));
        assertEquals(10, COURSE.level(Course.PLAIN, 550));
        assertEquals(10, COURSE.level(Course.PLAIN, 1e6), "past ten without being born to it");
        assertEquals(10, COURSE.left(Course.PLAIN, 0));
        assertEquals(5, COURSE.left(Course.PLAIN, 25));
        assertEquals(0, COURSE.left(Course.PLAIN, 1e6));
    }

    @Test
    void oneBornToItStartsHigherAndComesFurther() {
        Skills.Grade born = new Skills.Grade(6, 12);
        assertEquals(6, COURSE.level(born, 0));
        assertEquals(70, COURSE.left(born, 0));
        assertEquals(7, COURSE.level(born, 70));
        assertEquals(12, COURSE.level(born, 1e6));
        assertEquals(12, COURSE.cap(new Skills.Grade(0, 99)), "past the last the data has");
    }

    @Test
    void eachLevelGivesAsMuchAsTheOneBefore() {
        assertEquals(1, COURSE.times(0, Skills.SPREAD));
        for (int level = 0; level <= 12; level++) assertEquals(1.7 - 0.1 * level, 1.7 * COURSE.times(level, Skills.SPREAD), 1e-9, "level " + level);
        assertEquals(0.8, COURSE.times(10, Skills.RELOAD_TIME), 1e-9);
        assertEquals(0.9, COURSE.times(5, Skills.RELOAD_TIME), 1e-9);
        assertEquals(2, COURSE.times(5, Skills.HEAD_AIM), 1e-9);
        assertEquals(1, COURSE.times(10, Skills.RECOIL), "a number it does not change");
    }

    @Test
    void theSameOverAndOverCountsForLessAndLess() {
        double first = COURSE.counts(0, 100), second = COURSE.counts(100, 100), tenth = COURSE.counts(900, 100);
        assertTrue(first > 60 && first < 100 && second < first && tenth < second / 2, first + ", " + second + ", " + tenth);
        // However it is cut up, it comes to the same.
        double all = 0;
        for (int i = 0; i < 100; i++) all += COURSE.counts(i, 1);
        assertEquals(first, all, 1e-9);
        assertEquals(100, new Course(List.of(1.0), 0, Map.of()).counts(1e6, 100), "one that never tires");
    }
}
