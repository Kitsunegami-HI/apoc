package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.lib.service.FerryDestinations;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/** Somewhere else for the ferry to fly to, as another mod would add it: whatever a test or a scene says; else nowhere. */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class StandInDestinations implements FerryDestinations {
    /** What it lists, for anyone. */
    public static final List<Destination> LISTED = new CopyOnWriteArrayList<>();
    /** The last choice it was told of; null before the first. */
    static @Nullable Choice choice;

    record Choice(ServerPlayer player, ResourceLocation id, Ferry ferry) {}

    private StandInDestinations() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        FerryDestinations.add(new StandInDestinations());
    }

    @Override
    public List<Destination> list(ServerPlayer player) {
        return LISTED;
    }

    @Override
    public void chosen(ServerPlayer player, ResourceLocation id, Ferry ferry) {
        choice = new Choice(player, id, ferry);
    }
}
