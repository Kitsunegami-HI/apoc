package dev.apoc.medical.gametest;

import dev.apoc.medical.ApocMedical;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.Skills;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-skills' part, as far as apoc-medical says what was done and asks what it is good for (lib's {@code Skills}), for the
 * GameTests (which run without it): {@link #done} is what was said of someone, and {@link #give} and {@link #level} what is answered. Only
 * without apoc-skills; not in the jar.
 */
@EventBusSubscriber(modid = ApocMedical.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSkills implements Skills {
    private static final Map<LivingEntity, Map<ResourceLocation, Double>> DONE = new WeakHashMap<>();
    private static final Map<LivingEntity, Map<String, Double>> GIVEN = new WeakHashMap<>();
    private static final Map<LivingEntity, Map<ResourceLocation, Integer>> LEVELS = new WeakHashMap<>();

    private TestSkills() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // Of the mods with a stand-in of their own in one run, the first of these has it.
        if (Stream.of("apoc_skills", "apoc_companion", "apoc_raid").noneMatch(ModList.get()::isLoaded)) ApocServices.provide(Skills.KEY, new TestSkills(), ApocMedical.MODID);
    }

    static double done(LivingEntity who, ResourceLocation skill) {
        return DONE.getOrDefault(who, Map.of()).getOrDefault(skill, 0.0);
    }

    static void give(LivingEntity who, ResourceLocation skill, ResourceLocation what, double times) {
        GIVEN.computeIfAbsent(who, w -> new HashMap<>()).put(skill + " " + what, times);
    }

    static void level(LivingEntity who, ResourceLocation skill, int level) {
        LEVELS.computeIfAbsent(who, w -> new HashMap<>()).put(skill, level);
    }

    @Override
    public void did(LivingEntity who, ResourceLocation skill, double amount) {
        DONE.computeIfAbsent(who, w -> new HashMap<>()).merge(skill, amount, Double::sum);
    }

    @Override
    public double times(LivingEntity who, ResourceLocation skill, ResourceLocation what) {
        return GIVEN.getOrDefault(who, Map.of()).getOrDefault(skill + " " + what, 1.0);
    }

    @Override
    public int level(LivingEntity who, ResourceLocation skill) {
        return LEVELS.getOrDefault(who, Map.of()).getOrDefault(skill, 0);
    }

    @Override
    public void endow(LivingEntity who, Map<ResourceLocation, Grade> grades) {}
}
