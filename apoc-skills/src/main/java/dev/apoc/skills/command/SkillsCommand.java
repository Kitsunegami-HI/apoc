package dev.apoc.skills.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.apoc.lib.service.Skills;
import dev.apoc.skills.ApocSkills;
import dev.apoc.skills.Learning;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * For operators, to try a level out: {@code /apoc_skills <who> <skill> <level>} makes it theirs, a player's or a companion's
 * (hers no less than she was born with, and no more than she can come to).
 */
@EventBusSubscriber(modid = ApocSkills.MODID)
public final class SkillsCommand {
    private SkillsCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocSkills.MODID).requires(s -> s.hasPermission(2))
                .then(Commands.argument("who", EntityArgument.entities()).then(Commands.argument("skill", ResourceLocationArgument.id())
                        .suggests((c, builder) -> SharedSuggestionProvider.suggestResource(Skills.ALL, builder))
                        .then(Commands.argument("level", IntegerArgumentType.integer(0)).executes(c -> {
                            ResourceLocation skill = ResourceLocationArgument.getId(c, "skill");
                            int set = 0;
                            for (Entity who : EntityArgument.getEntities(c, "who")) {
                                if (!(who instanceof LivingEntity living) || !Learning.set(living, skill, IntegerArgumentType.getInteger(c, "level"))) continue;
                                set++;
                                c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_skills.set", living.getDisplayName(),
                                        Component.translatable(Skills.name(skill)), Skills.get().level(living, skill)), true);
                            }
                            if (set == 0) c.getSource().sendFailure(Component.translatable("commands.apoc_skills.nobody"));
                            return set;
                        })))));
    }
}
