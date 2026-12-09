package dev.apoc.lib.hook;

import dev.apoc.lib.ApocLib;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.event.SurgeEvent;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Runs function tags when things happen, so a data pack can hang story beats on them without code: on each event the
 * functions in {@code #apoc:hooks/<hook>} run (an empty or missing tag does nothing). Permission level 2, output
 * hidden; with the entity concerned as {@code @s} and its position as {@code ~ ~ ~}, or at the world spawn when no
 * entity is concerned.
 *
 * <p>The lib's own events run these hooks: {@code surge/<phase>} and {@code surge/wave}; {@code disaster/<phase>},
 * then {@code disaster/<namespace>/<path>/<phase>} for that disaster alone; {@code landing}; {@code sortie/start},
 * {@code sortie/extract}, {@code sortie/fail}; {@code downed/down}, {@code downed/revive}, {@code downed/die};
 * {@code area_strike}. Other mods run their own through {@link #run}, under their own names (apoc-anomaly's
 * {@code echo_tide/start}, apoc-ark's {@code air_raid/start}…).
 */
public final class FunctionHooks {
    private FunctionHooks() {}

    /** Runs {@code #apoc:hooks/<hook>} with {@code source}; returns how many functions ran. */
    public static int run(MinecraftServer server, String hook, CommandSourceStack source) {
        Collection<CommandFunction<CommandSourceStack>> functions = server.getFunctions().getTag(tag(hook));
        for (CommandFunction<CommandSourceStack> f : functions) server.getFunctions().execute(f, source);
        return functions.size();
    }

    /** Runs {@code #apoc:hooks/<hook>} as {@code entity}, at its position. */
    public static int run(String hook, Entity entity) {
        MinecraftServer server = entity.getServer();
        if (server == null) return 0;
        return run(server, hook, source(server).withEntity(entity).withLevel((ServerLevel) entity.level())
                .withPosition(entity.position()).withRotation(entity.getRotationVector()));
    }

    /** Runs {@code #apoc:hooks/<hook>} with no entity, at the world spawn. */
    public static int run(MinecraftServer server, String hook) {
        return run(server, hook, source(server));
    }

    public static ResourceLocation tag(String hook) {
        return ApocLib.id("hooks/" + hook);
    }

    private static CommandSourceStack source(MinecraftServer server) {
        return server.createCommandSourceStack().withPermission(2).withSuppressedOutput();
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener((SurgeEvent.PhaseChanged e) -> run(e.server(), "surge/" + e.to().getSerializedName()));
        NeoForge.EVENT_BUS.addListener((SurgeEvent.Wave e) -> run(e.server(), "surge/wave"));
        NeoForge.EVENT_BUS.addListener((DisasterEvent.PhaseChanged e) -> {
            String phase = e.to().getSerializedName();
            run(e.server(), "disaster/" + phase);
            run(e.server(), "disaster/" + e.disaster().getNamespace() + "/" + e.disaster().getPath() + "/" + phase);
        });
        NeoForge.EVENT_BUS.addListener((LandingEvent e) -> run("landing", e.player()));
        NeoForge.EVENT_BUS.addListener((SortieEvent.Start e) -> run("sortie/start", e.player()));
        NeoForge.EVENT_BUS.addListener((SortieEvent.Extract e) -> run("sortie/extract", e.player()));
        NeoForge.EVENT_BUS.addListener((SortieEvent.Fail e) -> run("sortie/fail", e.player()));
        NeoForge.EVENT_BUS.addListener((DownedEvent.Down e) -> run("downed/down", e.entity()));
        NeoForge.EVENT_BUS.addListener((DownedEvent.Revive e) -> run("downed/revive", e.entity()));
        NeoForge.EVENT_BUS.addListener((DownedEvent.Die e) -> run("downed/die", e.entity()));
        NeoForge.EVENT_BUS.addListener((AreaStrikeEvent e) -> run(e.level().getServer(), "area_strike",
                source(e.level().getServer()).withLevel(e.level()).withPosition(e.center())));
    }
}
