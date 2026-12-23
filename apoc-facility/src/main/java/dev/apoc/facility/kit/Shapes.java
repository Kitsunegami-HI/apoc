package dev.apoc.facility.kit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.VoxelShapes;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

/**
 * What one bumps into and aims at of a block, as its painter gave it: a few boxes in {@code
 * /assets/apoc_facility/shapes/<id>.json}, in the drawing's sixteenths, front to the north, over all the cells of a big
 * thing. Read once from the mod's own files, not from resource packs, which a server has none of.
 *
 * <p>{@code {"": [[x0, y0, z0, x1, y1, z1], ...], "state=open": [...]}}: by state where they differ; of the keys that fit a
 * state, the one that says most of it is taken. No boxes: it is walked through, and aimed at as a whole. A key that names
 * the facing (or axis) has its boxes as they stand, any other as they are drawn, to be turned.
 *
 * <p>Of a hollow big thing the file also says which of its cells there are, by their numbers in the whole box: {@code
 * "size": [width, height, depth], "cells": [n, ...]}.
 */
public final class Shapes {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, Shapes> READ = new ConcurrentHashMap<>();
    private static final Set<String> MISSING = new ConcurrentSkipListSet<>();

    // Minecraft's own Shapes goes by its full name here, so only here.
    private static final VoxelShape NONE = net.minecraft.world.phys.shapes.Shapes.empty(), FULL = net.minecraft.world.phys.shapes.Shapes.block();

    private static VoxelShape join(VoxelShape a, VoxelShape b) {
        return net.minecraft.world.phys.shapes.Shapes.or(a, b);
    }

    private record Entry(Map<String, String> when, List<AABB> boxes) {
        boolean fits(BlockState state) {
            for (Map.Entry<String, String> e : when.entrySet()) {
                Property<?> property = state.getBlock().getStateDefinition().getProperty(e.getKey());
                if (property == null || !name(state, property).equals(e.getValue())) return false;
            }
            return true;
        }

        private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
            return property.getName(state.getValue(property));
        }

        boolean turned() {
            return !when.containsKey("facing") && !when.containsKey("axis");
        }
    }

    private final List<Entry> entries;
    private final List<Integer> size, cells;
    private final Map<BlockState, VoxelShape> outlines = new ConcurrentHashMap<>();

    private Shapes(List<Entry> entries, List<Integer> size, List<Integer> cells) {
        this.entries = entries;
        this.size = size;
        this.cells = cells;
    }

    /** The boxes of the block {@code id}; without a file it is a full cube. */
    public static Shapes of(String id) {
        return READ.computeIfAbsent(id, Shapes::find);
    }

    /** The blocks asked for so far that have no file. */
    public static Set<String> missing() {
        return new TreeSet<>(MISSING);
    }

    private static Shapes find(String id) {
        try (InputStream in = Shapes.class.getResourceAsStream("/assets/apoc_facility/shapes/" + id + ".json")) {
            if (in != null) return read(new InputStreamReader(in, StandardCharsets.UTF_8));
            MISSING.add(id);
            LOGGER.warn("Block {} has no shape file: it is a full cube", id);
        } catch (IOException | RuntimeException e) {
            MISSING.add(id);
            LOGGER.warn("The shape file of block {} cannot be read: it is a full cube", id, e);
        }
        return new Shapes(List.of(), List.of(), List.of());
    }

    static Shapes read(Reader reader) {
        JsonObject file = JsonParser.parseReader(reader).getAsJsonObject();
        List<Integer> size = numbers(file.remove("size")), cells = numbers(file.remove("cells"));
        List<Entry> entries = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : file.entrySet()) {
            Map<String, String> when = new HashMap<>();
            for (String pair : e.getKey().split(",")) {
                if (!pair.isBlank()) when.put(pair.substring(0, pair.indexOf('=')).trim(), pair.substring(pair.indexOf('=') + 1).trim());
            }
            List<AABB> boxes = new ArrayList<>();
            for (JsonElement box : e.getValue().getAsJsonArray()) {
                JsonArray b = box.getAsJsonArray();
                boxes.add(new AABB(b.get(0).getAsDouble(), b.get(1).getAsDouble(), b.get(2).getAsDouble(),
                        b.get(3).getAsDouble(), b.get(4).getAsDouble(), b.get(5).getAsDouble()));
            }
            entries.add(new Entry(Map.copyOf(when), List.copyOf(boxes)));
        }
        return new Shapes(entries, size, cells);
    }

    private static List<Integer> numbers(@Nullable JsonElement list) {
        return list == null ? List.of() : list.getAsJsonArray().asList().stream().map(JsonElement::getAsInt).toList();
    }

    /** How many cells wide, high and deep the hollow thing is that {@link #cells} are of; empty if it is not hollow. */
    public List<Integer> size() {
        return size;
    }

    /** The numbers of the cells a hollow thing has, x + width * (y + height * z) over its whole box; empty if it has them all. */
    public List<Integer> cells() {
        return cells;
    }

    private @Nullable Entry entry(BlockState state) {
        Entry best = null;
        for (Entry e : entries) if (e.fits(state) && (best == null || e.when.size() > best.when.size())) best = e;
        return best;
    }

    /** What is aimed at of a block of one cell: its boxes as {@code state} faces, or all of it. */
    public VoxelShape outline(BlockState state) {
        return outlines.computeIfAbsent(state, s -> {
            Entry e = entry(s);
            if (e == null || e.boxes.isEmpty()) return FULL;
            VoxelShape shape = NONE;
            for (AABB b : e.boxes) shape = join(shape, Block.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ));
            return (e.turned() ? turn(shape, s) : shape).optimize();
        });
    }

    /** What is bumped into of a block of one cell. */
    public VoxelShape collision(BlockState state) {
        Entry e = entry(state);
        return e != null && e.boxes.isEmpty() ? NONE : outline(state);
    }

    /** Whether it is walked through, whatever its state. */
    public boolean through() {
        return !entries.isEmpty() && entries.stream().allMatch(e -> e.boxes.isEmpty());
    }

    /** The boxes of a thing of {@code width x height x depth} cells in the look {@code state} has; all of its room if there are none. */
    public List<AABB> body(BlockState state, int width, int height, int depth) {
        Entry e = entry(state);
        return e != null && !e.boxes.isEmpty() ? e.boxes : List.of(new AABB(0, 0, 0, 16 * width, 16 * height, 16 * depth));
    }

    /**
     * Turned from as it is drawn to as it stands, as the model is: a front to the north to the side it faces (up: laid on
     * its back; down: on its face), an upright pillar to its axis.
     */
    private static VoxelShape turn(VoxelShape drawn, BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return VoxelShapes.rotateHorizontal(drawn, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        if (state.hasProperty(BlockStateProperties.FACING)) {
            Direction facing = state.getValue(BlockStateProperties.FACING);
            return facing.getAxis().isHorizontal() ? VoxelShapes.rotateHorizontal(drawn, facing) : tip(drawn, facing == Direction.UP);
        }
        if (state.hasProperty(BlockStateProperties.AXIS)) {
            return switch (state.getValue(BlockStateProperties.AXIS)) {
                case Y -> drawn;
                case Z -> tip(drawn, false);
                case X -> VoxelShapes.rotateHorizontal(tip(drawn, false), Direction.EAST);
            };
        }
        return drawn;
    }

    /** Its north side turned up (as a model with {@code "x": 270}) or down ({@code "x": 90}). */
    private static VoxelShape tip(VoxelShape north, boolean up) {
        VoxelShape[] out = {NONE};
        north.forAllBoxes((x0, y0, z0, x1, y1, z1) -> out[0] = join(out[0], up
                ? Block.box(16 * x0, 16 - 16 * z1, 16 * y0, 16 * x1, 16 - 16 * z0, 16 * y1)
                : Block.box(16 * x0, 16 * z0, 16 - 16 * y1, 16 * x1, 16 * z1, 16 - 16 * y0)));
        return out[0];
    }
}
