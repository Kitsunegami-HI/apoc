package dev.apoc.mobs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.threat.Threat;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_mobs threat}: the threat level where the caller stands and where it comes from, the cap the players'
 * difficulty puts on it, and so the level an infected spawning here takes. {@code /apoc_mobs horde <size> [profile]}: a horde
 * after the caller, as a surge would bring one. {@code /apoc_mobs crows}: {@link CrowCommands}. Operators only.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class MobsCommand {
    private MobsCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMobs.MODID)
                .requires(s -> s.hasPermission(2))
                .then(CrowCommands.tree())
                .then(Commands.literal("horde").then(Commands.argument("size", IntegerArgumentType.integer(1, 500))
                        .executes(ctx -> horde(ctx, Optional.empty()))
                        .then(Commands.argument("profile", ResourceLocationArgument.id())
                                .executes(ctx -> horde(ctx, Optional.of(ResourceLocationArgument.getId(ctx, "profile")))))))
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

    private static int horde(CommandContext<CommandSourceStack> ctx, Optional<ResourceLocation> profile) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int size = IntegerArgumentType.getInteger(ctx, "size");
        HordeService.Request request = new HordeService.Request(player.blockPosition(), size, 1, profile, ApocMobs.id("command"));
        if (HordeService.get().request(player.serverLevel(), request, List.of(player.getUUID())).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("commands.apoc_mobs.horde.none"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.horde", size), true);
        return size;
    }
}
