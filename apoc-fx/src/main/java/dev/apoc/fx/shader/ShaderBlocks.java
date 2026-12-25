package dev.apoc.fx.shader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.slf4j.Logger;

/**
 * As which of vanilla's blocks a shader pack is to take ours: {@code assets/<namespace>/apoc_fx/shader_blocks/<path>.json}, for each
 * block, or some of its states, one of vanilla's, {@code {"mod:reeds": "minecraft:tall_grass", "mod:weeds[variant=3]": "minecraft:oak_leaves"}}.
 * A pack knows what sways, and what light shines through, by a list of block names, and few of them look at tags; ours are in no list,
 * so they stood stock-still among vanilla's. The first line that fits a state decides. Of what both blocks have, as the half of a tall
 * plant, the state told is that of ours.
 */
public final class ShaderBlocks {
    private static final Logger LOG = LogUtils.getLogger();
    private static final FileToIdConverter FILES = FileToIdConverter.json("apoc_fx/shader_blocks");

    private record Line(BlockStateParser.BlockResult ours, BlockStateParser.BlockResult as) {
        boolean fits(BlockState state) {
            return state.is(ours.blockState().getBlock()) && ours.properties().entrySet().stream().allMatch(e -> state.getValue(e.getKey()).equals(e.getValue()));
        }

        BlockState of(BlockState state) {
            BlockState told = as.blockState();
            for (Property<?> its : told.getProperties()) {
                Property<?> same = state.getBlock().getStateDefinition().getProperty(its.getName());
                if (same != null && !as.properties().containsKey(its)) told = with(told, its, name(state, same));
            }
            return told;
        }

        private static <T extends Comparable<T>> String name(BlockState state, Property<T> property) {
            return property.getName(state.getValue(property));
        }

        private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
            return property.getValue(value).map(v -> state.setValue(property, v)).orElse(state);
        }
    }

    private final List<Line> lines = new ArrayList<>();

    /** The files of all resource packs in the order of their names. A line that names no block is logged and left out. */
    public static ShaderBlocks read(ResourceManager resources) {
        ShaderBlocks all = new ShaderBlocks();
        new TreeMap<>(FILES.listMatchingResources(resources)).forEach((file, resource) -> {
            try (Reader reader = resource.openAsReader()) {
                all.add(GsonHelper.parse(reader)).forEach(error -> LOG.error("{}: {}", file, error));
            } catch (IOException | JsonParseException e) {
                LOG.error("{} cannot be read", file, e);
            }
        });
        return all;
    }

    /** Takes in the lines of a file; returns what is wrong with those it leaves out. */
    public List<String> add(JsonObject file) {
        List<String> wrong = new ArrayList<>();
        file.entrySet().forEach(e -> {
            try {
                lines.add(new Line(block(e.getKey()), block(GsonHelper.convertToString(e.getValue(), e.getKey()))));
            } catch (CommandSyntaxException | JsonParseException error) {
                wrong.add(e.getKey() + ": " + error.getMessage());
            }
        });
        return wrong;
    }

    private static BlockStateParser.BlockResult block(String said) throws CommandSyntaxException {
        return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), said, false);
    }

    /** As what a shader pack is to take this state, or null if no line is about it. */
    public @Nullable BlockState as(BlockState ours) {
        for (Line line : lines) if (line.fits(ours)) return line.of(ours);
        return null;
    }

    /** Gives ours the numbers of those they are taken as; a state the pack itself has a number for keeps that. Returns how many it gave. */
    public int number(Object2IntMap<BlockState> numbers) {
        Set<Block> blocks = new HashSet<>();
        lines.forEach(line -> blocks.add(line.ours().blockState().getBlock()));
        int before = numbers.size();
        for (Block block : blocks) for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            BlockState as = numbers.containsKey(state) ? null : as(state);
            if (as != null && numbers.containsKey(as)) numbers.put(state, numbers.getInt(as));
        }
        return numbers.size() - before;
    }
}
