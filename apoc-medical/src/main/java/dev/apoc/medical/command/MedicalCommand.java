package dev.apoc.medical.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.apoc.medical.injury.Injuries;
import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_medical body|down|revive|injure|cure}, for operators: show a player's body (parts, their state, wounds,
 * pain), down them, get them up, give a part an injury, take every wound off.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class MedicalCommand {
    private MedicalCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMedical.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("body")
                        .executes(c -> show(c.getSource(), c.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(c -> show(c.getSource(), EntityArgument.getPlayer(c, "target")))))
                .then(Commands.literal("down")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> down(c.getSource(), EntityArgument.getPlayers(c, "targets")))))
                .then(Commands.literal("revive")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> revive(c.getSource(), EntityArgument.getPlayers(c, "targets")))))
                .then(Commands.literal("injure")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("part", StringArgumentType.word()).suggests(PARTS)
                                        .then(Commands.argument("injury", ResourceLocationArgument.id()).suggests(INJURIES)
                                                .executes(c -> injure(c, 1))
                                                .then(Commands.argument("severity", FloatArgumentType.floatArg(0, 1))
                                                        .executes(c -> injure(c, FloatArgumentType.getFloat(c, "severity"))))))))
                .then(Commands.literal("cure")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> cure(c.getSource(), EntityArgument.getPlayers(c, "targets"))))));
    }

    private static final SuggestionProvider<CommandSourceStack> PARTS =
            (c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Part.ALL).map(Part::id), b);
    private static final SuggestionProvider<CommandSourceStack> INJURIES =
            (c, b) -> SharedSuggestionProvider.suggestResource(Injuries.all().keySet(), b);
    private static final DynamicCommandExceptionType NO_PART =
            new DynamicCommandExceptionType(id -> Component.translatable("commands.apoc_medical.no_part", id));

    private static int injure(CommandContext<CommandSourceStack> c, float severity) throws CommandSyntaxException {
        String partId = StringArgumentType.getString(c, "part");
        Part part = Part.byId(partId);
        if (part == null) throw NO_PART.create(partId);
        ResourceLocation injury = ResourceLocationArgument.getId(c, "injury");
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(c, "targets");
        for (ServerPlayer player : targets) Bodies.of(player).addWound(part, injury, severity);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical.injure", injury.toString(), targets.size()), true);
        return targets.size();
    }

    private static int cure(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) Bodies.of(player).removeWoundsIf((id, wound) -> true);
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.cure", targets.size()), true);
        return targets.size();
    }

    private static int show(CommandSourceStack source, ServerPlayer player) throws CommandSyntaxException {
        Body body = Reconciler.settle(player);
        Component downed = body.downed() ? Component.translatable("commands.apoc_medical.body.downed") : Component.empty();
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body", player.getDisplayName(),
                number(body.health()), number(body.maxHealth()), downed), false);
        for (Part part : Part.ALL) {
            MutableComponent line = Component.translatable("commands.apoc_medical.body.part",
                    Component.translatable("apoc_medical.part." + part.id()), number(body.hp(part)), number(body.max(part)));
            if (body.disabled(part)) line.append(Component.translatable("commands.apoc_medical.body.disabled"));
            else if (body.heavy(part)) line.append(Component.translatable("commands.apoc_medical.body.heavy"));
            body.wounds(part).forEach((id, wound) -> line.append(" ").append(Component.translatable(
                    wound.treated() ? "commands.apoc_medical.body.wound.treated" : "commands.apoc_medical.body.wound",
                    Component.translatable(Injuries.nameKey(id)), number(wound.severity()))));
            source.sendSuccess(() -> line, false);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.pain", number(Injuries.pain(body))), false);
        return 1;
    }

    private static int down(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) {
            Body body = Reconciler.settle(player);
            Downed.enter(player, body, player.damageSources().generic());
            Bodies.apply(player, body);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.down", targets.size()), true);
        return targets.size();
    }

    private static int revive(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) Downed.revive(player, null);
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.revive", targets.size()), true);
        return targets.size();
    }

    private static String number(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
