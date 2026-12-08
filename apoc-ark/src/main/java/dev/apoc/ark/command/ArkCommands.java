package dev.apoc.ark.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.protect.ArkBuilders;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_ark}, for operators (permission level 2).
 *
 * <ul>
 *   <li>{@code builder add|remove <players>}: who may build on the ark; works for players who are offline.</li>
 *   <li>{@code builder list}</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkCommands {
    private ArkCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocArk.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("builder")
                        .then(Commands.literal("add")
                                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                        .executes(c -> add(c.getSource(), GameProfileArgument.getGameProfiles(c, "players")))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("players", GameProfileArgument.gameProfile())
                                        .executes(c -> remove(c.getSource(), GameProfileArgument.getGameProfiles(c, "players")))))
                        .then(Commands.literal("list")
                                .executes(c -> list(c.getSource())))));
    }

    private static int add(CommandSourceStack source, Collection<GameProfile> players) {
        ArkBuilders builders = ArkBuilders.get(source.getServer());
        int changed = 0;
        for (GameProfile profile : players) {
            if (builders.add(profile)) changed++;
        }
        String names = players.stream().map(GameProfile::getName).collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.added", names), true);
        return changed;
    }

    private static int remove(CommandSourceStack source, Collection<GameProfile> players) {
        ArkBuilders builders = ArkBuilders.get(source.getServer());
        int changed = 0;
        for (GameProfile profile : players) {
            if (builders.remove(profile.getId())) changed++;
        }
        String names = players.stream().map(GameProfile::getName).collect(Collectors.joining(", "));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.removed", names), true);
        return changed;
    }

    private static int list(CommandSourceStack source) {
        Map<UUID, String> all = ArkBuilders.get(source.getServer()).all();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.none"), false);
        } else {
            String names = String.join(", ", all.values());
            source.sendSuccess(() -> Component.translatable("apoc_ark.command.builder.list", all.size(), names), false);
        }
        return all.size();
    }
}
