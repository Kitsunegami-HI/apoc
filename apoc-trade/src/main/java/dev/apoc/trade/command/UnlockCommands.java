package dev.apoc.trade.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.apoc.trade.research.Unlock;
import dev.apoc.trade.research.Unlocks;
import java.util.Collection;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * What players have unlocked, for {@code /apoc_trade}. Of players who are on.
 *
 * <ul>
 *   <li>{@code unlock give <players> <unlock>|all}: as if they had researched it; a research under way is done at once.</li>
 *   <li>{@code unlock take <players> <unlock>|all}: they have it no more, nor pieces of it, nor is it being researched.</li>
 *   <li>{@code unlock list <player>}: what they have, and their research notes.</li>
 *   <li>{@code notes set <players> <count>}: their research notes.</li>
 * </ul>
 */
final class UnlockCommands {
    private UnlockCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> unlock() {
        return Commands.literal("unlock")
                .then(Commands.literal("give").then(each("apoc_trade.command.unlock.given", Unlocks::give)))
                .then(Commands.literal("take").then(each("apoc_trade.command.unlock.taken", Unlocks::take)))
                .then(Commands.literal("list")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(c -> list(c.getSource(), EntityArgument.getPlayer(c, "player")))));
    }

    static LiteralArgumentBuilder<CommandSourceStack> notes() {
        return Commands.literal("notes")
                .then(Commands.literal("set")
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(Commands.argument("count", IntegerArgumentType.integer(0))
                                        .executes(c -> notes(c.getSource(), EntityArgument.getPlayers(c, "players"), IntegerArgumentType.getInteger(c, "count"))))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> each(String done, BiConsumer<ServerPlayer, ResourceLocation> act) {
        return Commands.argument("players", EntityArgument.players())
                .then(Commands.literal("all")
                        .executes(c -> all(c.getSource(), EntityArgument.getPlayers(c, "players"), Unlock.LOADER.entries().keySet(), done, act)))
                .then(Commands.argument("unlock", ResourceLocationArgument.id())
                        .suggests(PointCommands.suggest(Unlock.LOADER))
                        .executes(c -> all(c.getSource(), EntityArgument.getPlayers(c, "players"), Set.of(ResourceLocationArgument.getId(c, "unlock")), done, act)));
    }

    private static int all(CommandSourceStack source, Collection<ServerPlayer> players, Set<ResourceLocation> unlocks, String done,
                           BiConsumer<ServerPlayer, ResourceLocation> act) {
        for (ServerPlayer player : players) {
            unlocks.forEach(id -> act.accept(player, id));
            source.sendSuccess(() -> Component.translatable(done, player.getDisplayName(), names(unlocks)), true);
        }
        return players.size();
    }

    private static int list(CommandSourceStack source, ServerPlayer player) {
        Set<ResourceLocation> has = Unlocks.unlocked(player);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.unlock.list", player.getDisplayName(), names(has), Unlocks.notes(player)), false);
        return has.size();
    }

    private static int notes(CommandSourceStack source, Collection<ServerPlayer> players, int count) {
        for (ServerPlayer player : players) {
            Unlocks.setNotes(player, count);
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.notes.set", player.getDisplayName(), count), true);
        }
        return players.size();
    }

    private static String names(Set<ResourceLocation> ids) {
        return ids.isEmpty() ? "-" : ids.stream().map(ResourceLocation::toString).sorted().collect(Collectors.joining(", "));
    }
}
