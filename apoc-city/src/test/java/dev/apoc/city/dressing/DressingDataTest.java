package dev.apoc.city.dressing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class DressingDataTest {
    private static final Path DATA = Path.of(System.getProperty("apoc.resources", "src/main/resources")).resolve("data");

    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static Dressing parse(String json) {
        return Dressing.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void whatWeShipHasARuleForEveryKindOfPlace() throws IOException {
        var file = JsonParser.parseString(Files.readString(DATA.resolve("apoc_city/worldgen/configured_feature/town_dressing.json"))).getAsJsonObject();
        assertEquals("apoc_city:town_dressing", file.get("type").getAsString());
        Dressing dressing = Dressing.CODEC.parse(JsonOps.INSTANCE, file.get("config")).getOrThrow();
        Set<Rule.Where> places = EnumSet.noneOf(Rule.Where.class);
        for (Rule rule : dressing.rules()) places.add(rule.where());
        assertEquals(EnumSet.allOf(Rule.Where.class), places);
    }

    @Test
    void aBlockThatIsNotThereIsPassedOver() {
        Rule rule = parse("""
                {"rules": [{"where": "open", "chance": 1, "things": [{"block": "no_such_mod:weeds", "weight": 99}, {"block": "minecraft:short_grass"}]}]}""").rules().getFirst();
        for (long dice = 0; dice < 200; dice++) assertEquals(ResourceLocation.withDefaultNamespace("short_grass"), rule.pick(dice).orElseThrow().block());
        Rule none = parse("""
                {"rules": [{"where": "open", "chance": 1, "things": [{"block": "no_such_mod:weeds"}]}]}""").rules().getFirst();
        assertEquals(Optional.empty(), none.pick(5));
    }

    @Test
    void theHeavierIsPickedMoreOften() {
        Rule rule = parse("""
                {"rules": [{"where": "open", "chance": 1, "things": [{"block": "minecraft:short_grass", "weight": 3}, {"block": "minecraft:fern"}]}]}""").rules().getFirst();
        int grass = 0;
        for (long dice = -200; dice < 200; dice++) if (rule.pick(dice).orElseThrow().known().orElseThrow() == Blocks.SHORT_GRASS) grass++;
        assertEquals(300, grass);
    }

    @Test
    void moreGrowsOnTheNorthSideAndByCornersAndLessTowardAPatchsEdge() {
        Rule rule = parse("""
                {"rules": [{"where": "wall_up", "chance": 0.2, "north": 2, "corner": 1.5, "length": [2, 12], "things": [{"block": "minecraft:vine"}]}]}""").rules().getFirst();
        assertEquals(0.2f, rule.chance(Direction.NORTH, false), 1e-6, "looking north at it, it is a south side");
        assertEquals(0.4f, rule.chance(Direction.SOUTH, false), 1e-6);
        assertEquals(0.6f, rule.chance(Direction.SOUTH, true), 1e-6);
        assertEquals(12, rule.length(1, 1));
        assertTrue(rule.length(0.01f, 0.5f) <= 3);
        assertTrue(rule.length(0.5f, 0.5f) < rule.length(0.9f, 0.5f));
    }

    @Test
    void ofSeveralBlocksEachHasItsOwnProperties() {
        Growth tall = parse("""
                {"rules": [{"where": "open", "chance": 1, "things": [{"block": "minecraft:tall_grass", "cells": [{"half": "lower"}, {"half": "upper"}]}]}]}""").rules().getFirst().things().getFirst();
        assertEquals(List.of(Map.of("half", "lower"), Map.of("half", "upper")), tall.cells());
    }
}
