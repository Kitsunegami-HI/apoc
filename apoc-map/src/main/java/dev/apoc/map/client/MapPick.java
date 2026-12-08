package dev.apoc.map.client;

import dev.apoc.map.TerrainSample;
import java.util.Optional;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A point the player picked on a map (a click that did not pan it). What the client knows here is only a guide: a mod
 * acting on the pick (a landing) checks again on the server ({@code TerrainSummary}).
 *
 * @param surveyed whether its chunk has been surveyed, as far as the client knows
 * @param sample   the terrain there, if the client has it
 */
public record MapPick(ResourceKey<Level> dimension, int blockX, int blockZ, int button, boolean surveyed,
                      Optional<TerrainSample> sample) {}
