package dev.apoc.companion.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * For operators, to try her out:
 *
 * <ul>
 *   <li>{@code /apoc_companion shopkeeper}: 千两 opens shop where the one who runs it stands;</li>
 *   <li>{@code /apoc_companion recruit <companion> <player> [bare]}: she becomes that player's companion as if he had paid her
 *   price, without taking a public post or another player's companion; {@code bare}, for one who is nobody's: with what she
 *   has on her, and no kit;</li>
 *   <li>{@code /apoc_companion hires}: who has taken on whom, and how each is (well, waiting to be rescued, in the infirmary, resting).</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class CompanionCommands {
    private CompanionCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal(ApocCompanion.MODID).requires(s -> s.hasPermission(2))
                .then(Commands.literal("shopkeeper").executes(c -> {
                    CommandSourceStack source = c.getSource();
                    CompanionEntity her = ApocCompanion.COMPANION.get().create(source.getLevel());
                    if (her == null) return 0;
                    BlockPos at = BlockPos.containing(source.getPosition());
                    her.moveTo(source.getPosition().x, source.getPosition().y, source.getPosition().z, source.getRotation().y, 0);
                    her.openShop(at);
                    source.getLevel().addFreshEntity(her);
                    source.sendSuccess(() -> Component.translatable("commands.apoc_companion.shopkeeper"), true);
                    return 1;
                }))
                .then(Commands.literal("recruit").then(Commands.argument("companion", EntityArgument.entity())
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> recruit(c, false))
                                .then(Commands.literal("bare").executes(c -> recruit(c, true))))))
                .then(Commands.literal("candidates").executes(c -> {
                    // The characters who join when asked, stood about the operator as they would stand about the ark's arrivals.
                    var stood = dev.apoc.companion.recruit.Candidates.stand(c.getSource().getLevel(), BlockPos.containing(c.getSource().getPosition()));
                    c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_companion.candidates", stood.size()), true);
                    return stood.size();
                }))
                .then(Commands.literal("hires").executes(c -> {
                    var server = c.getSource().getServer();
                    var hires = Hires.of(server).all();
                    c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_companion.hires", hires.size()), false);
                    for (Hires.Hire h : hires) {
                        String owner = server.getProfileCache() == null ? h.owner().toString()
                                : server.getProfileCache().get(h.owner()).map(p -> p.getName()).orElse(h.owner().toString());
                        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_companion.hires.entry", h.who(), h.companion().toString(), owner,
                                Component.translatable("apoc_companion.hub.state." + (h.plight() == dev.apoc.companion.rescue.Plight.FINE ? "fine" : h.plight().getSerializedName()))), false);
                    }
                    return hires.size();
                })));
    }

    private static int recruit(CommandContext<CommandSourceStack> c, boolean bare) throws CommandSyntaxException {
        Entity target = EntityArgument.getEntity(c, "companion");
        ServerPlayer player = EntityArgument.getPlayer(c, "player");
        if (!(target instanceof CompanionEntity her)) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_companion.recruit.not_companion", target.getDisplayName()));
            return 0;
        }
        Recruiting.Outcome result = Recruiting.grant(player, her, bare);
        if (!result.ok()) {
            c.getSource().sendFailure(Recruiting.told(result, player));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_companion.recruit", her.getDisplayName(), player.getDisplayName()), true);
        return 1;
    }
}
