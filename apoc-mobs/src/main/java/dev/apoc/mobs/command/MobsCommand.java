package dev.apoc.mobs.command;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.threat.Peril;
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
import org.jetbrains.annotations.Nullable;

/**
 * {@code /apoc_mobs threat}: the threat level where the caller stands and where it comes from, the cap the players'
 * difficulty puts on it, and so the level an infected spawning here takes. {@code /apoc_mobs horde <size> [profile]}: a horde
 * after the caller, as a surge would bring one. {@code /apoc_mobs tier [<1 to 5>|auto]}: how far out it is where the caller
 * stands ({@link Peril}), or has all that spawns from now on go by that tier wherever it is, until the server stops.
 * {@code /apoc_mobs sea [<number> [<seconds>]]}: how many there are of the sea of them round the caller, or are to be from now
 * on ({@link Hordes#number}), 0 for all to go. {@code /apoc_mobs crows}: {@link CrowCommands}. Operators only.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class MobsCommand {
    private MobsCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMobs.MODID)
                .requires(s -> s.hasPermission(2))
                .then(CrowCommands.tree())
                .then(Commands.literal("sea").executes(ctx -> {
                            int there = Hordes.number(ctx.getSource().getLevel(), ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.sea", there), false);
                            return there;
                        })
                        .then(Commands.argument("number", IntegerArgumentType.integer(0, HordeSea.MOST)).executes(ctx -> sea(ctx, MobsConfig.ebbSeconds()))
                                .then(Commands.argument("seconds", FloatArgumentType.floatArg(1, 3600)).executes(ctx -> sea(ctx, FloatArgumentType.getFloat(ctx, "seconds"))))))
                .then(Commands.literal("tier").executes(MobsCommand::tier)
                        .then(Commands.literal("auto").executes(ctx -> tier(ctx, null)))
                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, Peril.TIERS))
                                .executes(ctx -> tier(ctx, IntegerArgumentType.getInteger(ctx, "tier")))))
                .then(Commands.literal("horde").then(Commands.argument("size", IntegerArgumentType.integer(1, 10000))
                        .executes(ctx -> horde(ctx, Optional.empty()))
                        .then(Commands.argument("profile", ResourceLocationArgument.id())
                                .executes(ctx -> horde(ctx, Optional.of(ResourceLocationArgument.getId(ctx, "profile")))))))
                .then(Commands.literal("threat").executes(ctx -> {
                    BlockPos pos = BlockPos.containing(ctx.getSource().getPosition());
                    float t = Threat.at(ctx.getSource().getLevel(), pos);
                    float cap = Threat.cap(ctx.getSource().getLevel(), pos);
                    float spawns = Threat.forSpawn(ctx.getSource().getLevel(), pos);
                    String source = Threat.source().name().toLowerCase(java.util.Locale.ROOT);
                    ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.threat",
                            String.format(java.util.Locale.ROOT, "%.1f", t),
                            Component.translatable("commands.apoc_mobs.threat." + source),
                            String.format(java.util.Locale.ROOT, "%.1f", cap),
                            String.format(java.util.Locale.ROOT, "%.1f", spawns)), false);
                    return Math.round(spawns);
                })));
    }

    private static int sea(CommandContext<CommandSourceStack> ctx, float seconds) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        int number = IntegerArgumentType.getInteger(ctx, "number"), there = Hordes.number(player.serverLevel(), player);
        if (Hordes.number(player.serverLevel(), player, number, seconds).isEmpty()) {
            ctx.getSource().sendFailure(Component.translatable("commands.apoc_mobs.horde.none"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.sea.number", there, number, Math.round(seconds)), true);
        return 1;
    }

    private static int tier(CommandContext<CommandSourceStack> ctx) {
        int tier = Peril.tier(ctx.getSource().getLevel(), BlockPos.containing(ctx.getSource().getPosition()));
        ctx.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.tier", tier), false);
        return tier;
    }

    private static int tier(CommandContext<CommandSourceStack> ctx, @Nullable Integer tier) {
        Peril.everywhere(tier);
        ctx.getSource().sendSuccess(() -> tier == null ? Component.translatable("commands.apoc_mobs.tier.auto")
                : Component.translatable("commands.apoc_mobs.tier.everywhere", tier), true);
        return 1;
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
