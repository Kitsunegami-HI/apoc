package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.difficulty.DifficultyRules;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.difficulty.RegionalDifficulty;
import dev.apoc.raid.difficulty.StayRules;
import dev.apoc.raid.director.Pressure;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.Sorties;
import java.util.Locale;
import java.util.OptionalDouble;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid difficulty}, for admins (permission level 2):
 * <ul>
 * <li>{@code difficulty [player]}: a player's difficulty D and what it is made of, how long they have stayed out, and
 *     what that comes to where they stand (with the world's setting and the regional difficulty);
 * <li>{@code difficulty set <player> <0-100>}: fixes their D (for tests and special cases), kept through death;
 * <li>{@code difficulty set <player> auto}: works it out again.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class DifficultyCommands {
    private DifficultyCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocRaid.MODID)
                .then(Commands.literal("difficulty").requires(s -> s.hasPermission(2))
                        .executes(c -> show(c, c.getSource().getPlayerOrException()))
                        .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.literal("auto").executes(c -> set(c, OptionalDouble.empty())))
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0, 100))
                                        .executes(c -> set(c, OptionalDouble.of(DoubleArgumentType.getDouble(c, "value")))))))
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> show(c, EntityArgument.getPlayer(c, "player"))))));
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String percent(double share) {
        return String.format(Locale.ROOT, "%.0f", share * 100);
    }

    private static int show(CommandContext<CommandSourceStack> c, ServerPlayer player) {
        DifficultyRules rules = RaidConfig.difficulty();
        StayRules stay = RaidConfig.stay();
        PlayerDifficulty.Breakdown b = PlayerDifficulty.breakdown(player, rules);
        CommandSourceStack source = c.getSource();
        source.sendSuccess(() -> Component.translatable("commands.apoc_raid.difficulty.show", player.getDisplayName(), number(b.d())), false);
        Component gearFrom = Component.translatable(b.fromSortie() ? "commands.apoc_raid.difficulty.gear_sortie" : "commands.apoc_raid.difficulty.gear_live");
        source.sendSuccess(() -> Component.translatable("commands.apoc_raid.difficulty.parts", number(b.days()), percent(rules.daysPart(b.days())),
                b.extractions(), percent(rules.extractionsPart(b.extractions())), percent(b.gear()), gearFrom), false);
        if (b.fixed().isPresent()) {
            source.sendSuccess(() -> Component.translatable("commands.apoc_raid.difficulty.fixed", number(b.worked())), false);
        }
        Sortie sortie = Sorties.current(player);
        if (sortie.active()) {
            source.sendSuccess(() -> Component.translatable("commands.apoc_raid.difficulty.stay",
                    number(sortie.online() / (double) StayRules.TICKS_PER_MINUTE), number(stay.factor(sortie.online()))), false);
        }
        ServerLevel level = player.serverLevel();
        float miasma = RegionQuery.get().at(level, player.blockPosition()).miasma();
        double special = RegionalDifficulty.special(level, player.blockPosition(), rules, miasma);
        source.sendSuccess(() -> Component.translatable("commands.apoc_raid.difficulty.here", number(Pressure.factor(player, rules, stay)),
                level.getDifficulty().getDisplayName(), number(rules.settingFactor(level.getDifficulty())), String.format(Locale.ROOT, "%.2f", special)),
                false);
        return (int) Math.round(b.d());
    }

    private static int set(CommandContext<CommandSourceStack> c, OptionalDouble d) throws CommandSyntaxException {
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        PlayerDifficulty.fix(player, d);
        double now = PlayerDifficulty.breakdown(player, RaidConfig.difficulty()).d();
        c.getSource().sendSuccess(() -> d.isPresent()
                ? Component.translatable("commands.apoc_raid.difficulty.set", player.getDisplayName(), number(now))
                : Component.translatable("commands.apoc_raid.difficulty.auto", player.getDisplayName(), number(now)), true);
        return (int) Math.round(now);
    }
}
