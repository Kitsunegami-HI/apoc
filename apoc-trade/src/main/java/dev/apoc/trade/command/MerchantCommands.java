package dev.apoc.trade.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.merchant.MerchantProfile;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The branch of {@code /apoc_trade} that places merchants.
 *
 * <ul>
 *   <li>{@code merchant place <pos> <merchant>}: that merchant stands at {@code pos}, facing the other way from the operator.</li>
 *   <li>{@code merchant remove <entities>}: the merchants among them are gone.</li>
 *   <li>{@code merchant list}: every merchant in the loaded chunks.</li>
 * </ul>
 */
final class MerchantCommands {
    private MerchantCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> merchant() {
        return Commands.literal("merchant")
                .then(Commands.literal("place")
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .then(Commands.argument("merchant", ResourceLocationArgument.id())
                                        .suggests(PointCommands.suggest(MerchantProfile.LOADER))
                                        .executes(c -> place(c.getSource(), Vec3Argument.getVec3(c, "pos"), ResourceLocationArgument.getId(c, "merchant"))))))
                .then(Commands.literal("remove")
                        .then(Commands.argument("entities", EntityArgument.entities())
                                .executes(c -> remove(c.getSource(), EntityArgument.getEntities(c, "entities")))))
                .then(Commands.literal("list")
                        .executes(c -> list(c.getSource())));
    }

    private static int place(CommandSourceStack source, Vec3 pos, ResourceLocation id) {
        if (MerchantProfile.LOADER.get(id).isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.points.unknown", "merchant", id.toString()));
            return 0;
        }
        Merchant merchant = new Merchant(Merchant.TYPE.get(), source.getLevel());
        merchant.setMerchant(id);
        float yaw = source.getRotation().y + 180;
        merchant.moveTo(pos.x, pos.y, pos.z, yaw, 0);
        merchant.setYHeadRot(yaw);
        merchant.setYBodyRot(yaw);
        source.getLevel().addFreshEntity(merchant);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.placed", "merchant", id.toString(), describe(merchant)), true);
        return 1;
    }

    private static int remove(CommandSourceStack source, Collection<? extends Entity> entities) {
        List<Merchant> merchants = entities.stream().filter(Merchant.class::isInstance).map(Merchant.class::cast).toList();
        if (merchants.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.merchant.none"));
            return 0;
        }
        merchants.forEach(Entity::discard);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.merchant.removed", merchants.size()), true);
        return merchants.size();
    }

    private static int list(CommandSourceStack source) {
        List<Merchant> merchants = new ArrayList<>();
        for (ServerLevel level : source.getServer().getAllLevels()) merchants.addAll(level.getEntities(Merchant.TYPE.get(), m -> true));
        if (merchants.isEmpty()) source.sendSuccess(() -> Component.translatable("apoc_trade.command.merchant.none"), false);
        for (Merchant m : merchants) {
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.points.entry", describe(m), "merchant", String.valueOf(m.merchant())), false);
        }
        return merchants.size();
    }

    private static String describe(Merchant m) {
        return PointCommands.describe(GlobalPos.of(m.level().dimension(), m.blockPosition()));
    }
}
