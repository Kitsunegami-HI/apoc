package dev.apoc.mobs.command;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.threat.Threat;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_mobs threat}: the threat level where the caller stands and where it comes from, the cap the players'
 * difficulty puts on it, and so the level an infected spawning here takes. {@code /apoc_mobs crows}: {@link CrowCommands}.
 * Operators only.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class MobsCommand {
    private MobsCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMobs.MODID)
                .requires(s -> s.hasPermission(2))
                .then(CrowCommands.tree())
                .then(Commands.literal("threat").executes(ctx -> {
                    BlockPos pos = BlockPos.containing(ctx.getSource().getPosition());
                    float t = Threat.at(ctx.getSource().getLevel(), pos);
                    float cap = Threat.cap(ctx.getSource().getLevel(), pos);
                    float spawns = Math.min(t, cap);
                    String source = Threat.source().name().toLowerCase(java.util.Locale.ROOT);
                    ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.threat",
                            String.format(java.util.Locale.ROOT, "%.1f", t),
                            Component.translatable("commands.apoc_mobs.threat." + source),
                            String.format(java.util.Locale.ROOT, "%.1f", cap),
                            String.format(java.util.Locale.ROOT, "%.1f", spawns)), false);
                    return Math.round(spawns);
                })));
    }
}
