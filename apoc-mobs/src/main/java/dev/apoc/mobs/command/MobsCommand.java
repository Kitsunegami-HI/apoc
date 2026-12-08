package dev.apoc.mobs.command;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.threat.Threat;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /apoc_mobs threat}: the threat level where the caller stands, and where it comes from. Operators only. */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class MobsCommand {
    private MobsCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMobs.MODID)
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("threat").executes(ctx -> {
                    BlockPos pos = BlockPos.containing(ctx.getSource().getPosition());
                    float t = Threat.at(ctx.getSource().getLevel(), pos);
                    String source = Threat.source().name().toLowerCase(java.util.Locale.ROOT);
                    ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.threat",
                            String.format(java.util.Locale.ROOT, "%.1f", t),
                            Component.translatable("commands.apoc_mobs.threat." + source)), false);
                    return Math.round(t);
                })));
    }
}
