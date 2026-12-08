package dev.apoc.medical.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import java.util.Collection;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_medical body|down|revive}, for operators: show a player's body, down them, get them up. M0 has no rescue
 * yet, so this is how a downed player gets up outside of tests.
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
                                .executes(c -> revive(c.getSource(), EntityArgument.getPlayers(c, "targets"))))));
    }

    private static int show(CommandSourceStack source, ServerPlayer player) throws CommandSyntaxException {
        Body body = Reconciler.settle(player);
        Component downed = body.downed() ? Component.translatable("commands.apoc_medical.body.downed") : Component.empty();
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body", player.getDisplayName(),
                number(body.health()), number(body.maxHealth()), downed), false);
        for (Part part : Part.ALL) {
            source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.part",
                    Component.translatable("apoc_medical.part." + part.id()), number(body.hp(part)), number(body.max(part))), false);
        }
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
