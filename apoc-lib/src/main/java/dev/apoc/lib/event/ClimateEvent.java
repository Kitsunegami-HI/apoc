package dev.apoc.lib.event;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/**
 * Asks what around an entity warms or chills it, beyond the biome and weather. apoc-medical posts it when it works out
 * body temperature; others add terms: apoc-ark the cold of an open deck, apoc-raid a cold surge, apoc-anomaly an
 * anomaly's chill. A term's id is shared by whoever means the same thing (apoc-trade raises prices on the same cold
 * surge id). Server side, on the game bus.
 */
public class ClimateEvent extends Event {
    private final LivingEntity entity;
    private final BlockPos pos;
    private final List<Term> terms = new ArrayList<>();

    /** @param celsius how much warmer (positive) or colder (negative) it makes the surroundings, in degrees Celsius */
    public record Term(ResourceLocation id, float celsius) {}

    public ClimateEvent(LivingEntity entity, BlockPos pos) {
        this.entity = entity;
        this.pos = pos;
    }

    public LivingEntity entity() {
        return entity;
    }

    public BlockPos pos() {
        return pos;
    }

    public void add(ResourceLocation id, float celsius) {
        terms.add(new Term(id, celsius));
    }

    public List<Term> terms() {
        return Collections.unmodifiableList(terms);
    }

    public float total() {
        float sum = 0;
        for (Term t : terms) sum += t.celsius();
        return sum;
    }
}
