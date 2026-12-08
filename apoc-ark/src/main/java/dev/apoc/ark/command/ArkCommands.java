package dev.apoc.ark.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.apoc.ark.ApocArk;
import dev.apoc.lib.attach.TravelPermit;
import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_ark}, for operators (permission level 2).
 *
 * <ul>
 *   <li>{@code permit <targets> <dimension> [seconds]}: grants a travel permit, as a landing pod would. The way for an
 *   operator to cross the gate on purpose, then {@code /execute in <dimension> run tp ...}.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkCommands {
    static final int DEFAULT_PERMIT_SECONDS = 60;

    private ArkCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocArk.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("permit")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("dimension", DimensionArgument.dimension())
                                        .executes(c -> permit(c.getSource(), EntityArgument.getEntities(c, "targets"),
                                                DimensionArgument.getDimension(c, "dimension"), DEFAULT_PERMIT_SECONDS))
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                                .executes(c -> permit(c.getSource(), EntityArgument.getEntities(c, "targets"),
                                                        DimensionArgument.getDimension(c, "dimension"),
                                                        IntegerArgumentType.getInteger(c, "seconds"))))))));
    }

    private static int permit(CommandSourceStack source, Collection<? extends Entity> targets, ServerLevel dimension, int seconds) {
        for (Entity target : targets) {
            TravelPermit.grant(target, dimension.dimension(), seconds * 20, ApocArk.id("command"));
        }
        String where = dimension.dimension().location().toString();
        Component who = targets.size() == 1 ? targets.iterator().next().getDisplayName() : Component.literal(String.valueOf(targets.size()));
        source.sendSuccess(() -> Component.translatable("apoc_ark.command.permit.granted", who, where, seconds), true);
        return targets.size();
    }
}
