package dev.apoc.land.place;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import dev.apoc.land.ApocLand;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

/** The structure sets whose buildings the places of the wild keep off: {@code data/apoc_land/apoc_land/keep_off.json}, a list of ids; those of all packs together. */
public final class KeepOff extends SimplePreparableReloadListener<List<ResourceLocation>> {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FILE = ApocLand.id("apoc_land/keep_off.json");
    private static volatile List<ResourceLocation> sets = List.of();

    static List<ResourceLocation> sets() {
        return sets;
    }

    @Override
    protected List<ResourceLocation> prepare(ResourceManager resources, ProfilerFiller profiler) {
        List<ResourceLocation> all = new ArrayList<>();
        for (Resource file : resources.getResourceStack(FILE)) {
            try (Reader in = file.openAsReader()) {
                all.addAll(ResourceLocation.CODEC.listOf().parse(JsonOps.INSTANCE, JsonParser.parseReader(in)).getOrThrow(JsonParseException::new));
            } catch (IOException | JsonParseException e) {
                LOG.error("Skipping {} of {}", FILE, file.sourcePackId(), e);
            }
        }
        return all.stream().distinct().toList();
    }

    @Override
    protected void apply(List<ResourceLocation> read, ResourceManager resources, ProfilerFiller profiler) {
        sets = read;
    }
}
