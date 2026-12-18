package dev.apoc.companion.command;

import com.mojang.brigadier.CommandDispatcher;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /apoc_companion shopkeeper}: 千两 opens shop where the one who runs it stands (operators; to try her out). */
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
                })));
    }
}
