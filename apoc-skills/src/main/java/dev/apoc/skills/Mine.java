package dev.apoc.skills;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/** On a client: what its player has practised, and how players learn, as the server last said. */
public final class Mine {
    private static volatile Map<ResourceLocation, Course> courses = Map.of();
    private static volatile Map<ResourceLocation, Double> done = Map.of();

    private Mine() {}

    static void courses(Map<ResourceLocation, Course> said) {
        courses = Map.copyOf(said);
    }

    static void done(Map<ResourceLocation, Double> said) {
        done = Map.copyOf(said);
    }

    /** Forgets the server left. */
    public static void clear() {
        courses = Map.of();
        done = Map.of();
    }

    static boolean is(LivingEntity who) {
        return who instanceof Player player && player.isLocalPlayer();
    }

    /** How each skill is learned that players learn. */
    public static Map<ResourceLocation, Course> courses() {
        return courses;
    }

    static double times(ResourceLocation skill, ResourceLocation what) {
        Course course = courses.get(skill);
        return course == null ? 1 : course.times(level(skill), what);
    }

    public static int level(ResourceLocation skill) {
        Course course = courses.get(skill);
        return course == null ? 0 : course.level(Course.PLAIN, done.getOrDefault(skill, 0.0));
    }

    /** How much more practice it is to the next level; 0 at the highest. */
    public static double left(ResourceLocation skill) {
        Course course = courses.get(skill);
        return course == null ? 0 : course.left(Course.PLAIN, done.getOrDefault(skill, 0.0));
    }
}
