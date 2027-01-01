package dev.apoc.fx.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.fx.ApocFx;
import dev.apoc.fx.Atmosphere;
import dev.apoc.fx.AtmosphereOptions;
import dev.apoc.fx.ScreenFx;
import java.util.Collection;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_fx title <players> <card>} shows a title card ({@link ScreenFx#title}), and {@code /apoc_fx atmosphere} is for
 * trying atmosphere profiles (both permission level 2):
 * <ul>
 * <li>{@code set <players> <source> <profile> <strength> <ticks> [<priority>]}: as {@link Atmosphere#set};</li>
 * <li>{@code strength <players> <source> <strength> <ticks>}: as {@link Atmosphere#strength};</li>
 * <li>{@code clear <players> [<source>] [<ticks>]}: as {@link Atmosphere#clear} (every source if none is named).</li>
 * </ul>
 * Each says how many of the players were reached (a client without apoc-fx is not).
 */
@EventBusSubscriber(modid = ApocFx.MODID)
public final class FxCommands {
    private static final int CLEAR_TICKS = 40;

    private FxCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocFx.MODID).then(Commands.literal("title").requires(s -> s.hasPermission(2))
                .then(players(Commands.argument("card", ResourceLocationArgument.id()).executes(c -> {
                    ResourceLocation card = ResourceLocationArgument.getId(c, "card");
                    return report(c, "title", p -> ScreenFx.title(p, card), card);
                })))));
        dispatcher.register(Commands.literal(ApocFx.MODID).then(Commands.literal("atmosphere").requires(s -> s.hasPermission(2))
                .then(Commands.literal("set").then(players(Commands.argument("source", ResourceLocationArgument.id())
                        .then(Commands.argument("profile", ResourceLocationArgument.id())
                                .then(Commands.argument("strength", FloatArgumentType.floatArg(0, 1))
                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                                .executes(c -> set(c, 0))
                                                .then(Commands.argument("priority", IntegerArgumentType.integer())
                                                        .executes(c -> set(c, IntegerArgumentType.getInteger(c, "priority"))))))))))
                .then(Commands.literal("strength").then(players(Commands.argument("source", ResourceLocationArgument.id())
                        .then(Commands.argument("strength", FloatArgumentType.floatArg(0, 1))
                                .then(Commands.argument("ticks", IntegerArgumentType.integer(0)).executes(FxCommands::strength))))))
                .then(Commands.literal("clear").then(Commands.argument("players", EntityArgument.players())
                        .executes(c -> clear(c, null, CLEAR_TICKS))
                        .then(Commands.argument("source", ResourceLocationArgument.id())
                                .executes(c -> clear(c, ResourceLocationArgument.getId(c, "source"), CLEAR_TICKS))
                                .then(Commands.argument("ticks", IntegerArgumentType.integer(0))
                                        .executes(c -> clear(c, ResourceLocationArgument.getId(c, "source"), IntegerArgumentType.getInteger(c, "ticks")))))))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> players(ArgumentBuilder<CommandSourceStack, ?> then) {
        return Commands.argument("players", EntityArgument.players()).then(then);
    }

    private static int set(CommandContext<CommandSourceStack> c, int priority) throws CommandSyntaxException {
        ResourceLocation source = ResourceLocationArgument.getId(c, "source"), profile = ResourceLocationArgument.getId(c, "profile");
        float strength = FloatArgumentType.getFloat(c, "strength");
        int ticks = IntegerArgumentType.getInteger(c, "ticks");
        return report(c, "atmosphere.set", p -> Atmosphere.set(p, source, profile, strength, ticks, priority, AtmosphereOptions.NONE), profile);
    }

    private static int strength(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ResourceLocation source = ResourceLocationArgument.getId(c, "source");
        float strength = FloatArgumentType.getFloat(c, "strength");
        int ticks = IntegerArgumentType.getInteger(c, "ticks");
        return report(c, "atmosphere.strength", p -> Atmosphere.strength(p, source, strength, ticks), source);
    }

    private static int clear(CommandContext<CommandSourceStack> c, ResourceLocation source, int ticks) throws CommandSyntaxException {
        if (source == null) return report(c, "atmosphere.clear_all", p -> Atmosphere.clearAll(p, ticks), "");
        return report(c, "atmosphere.clear", p -> Atmosphere.clear(p, source, ticks), source);
    }

    private static int report(CommandContext<CommandSourceStack> c, String what, Predicate<ServerPlayer> send, Object subject)
            throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
        int reached = 0;
        for (ServerPlayer p : players) if (send.test(p)) reached++;
        int n = reached;
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_fx." + what, String.valueOf(subject), n, players.size()), true);
        return reached;
    }
}
