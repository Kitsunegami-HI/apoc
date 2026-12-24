package dev.apoc.mobs.command;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.apoc.mobs.crow.CrowFlock;
import dev.apoc.mobs.crow.CrowSpawner;
import dev.apoc.mobs.crow.Crows;
import java.util.Comparator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /apoc_mobs crows flock <pos> [height] [radius] [count]} puts a flock of crows over a place; {@code /apoc_mobs crows
 * remove} takes the nearest away again; {@code /apoc_mobs crows} tells how many are about and why no more came.
 */
final class CrowCommands {
    /** How far off a flock may be to be the nearest, in blocks. */
    private static final double NEAREST = 256;

    private CrowCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> tree() {
        CrowFlock.Settings usual = CrowFlock.Settings.USUAL;
        return Commands.literal("crows").executes(CrowCommands::about)
                .then(Commands.literal("flock").then(Commands.argument("pos", Vec3Argument.vec3())
                        .executes(c -> flock(c, usual))
                        .then(Commands.argument("height", FloatArgumentType.floatArg(-64, 256))
                                .executes(c -> flock(c, usual.with(height(c), usual.radius(), usual.count())))
                                .then(Commands.argument("radius", FloatArgumentType.floatArg(4, 128))
                                        .executes(c -> flock(c, usual.with(height(c), radius(c), usual.count())))
                                        .then(Commands.argument("count", IntegerArgumentType.integer(1, CrowFlock.MOST))
                                                .executes(c -> flock(c, usual.with(height(c), radius(c), IntegerArgumentType.getInteger(c, "count")))))))))
                .then(Commands.literal("remove").executes(CrowCommands::remove));
    }

    /** How many are about, and why no more came at the last try. */
    private static int about(CommandContext<CommandSourceStack> c) {
        Vec3 at = c.getSource().getPosition();
        int crows = c.getSource().getLevel().getEntities(Crows.CROW.get(), crow -> crow.distanceToSqr(at) < 80 * 80).size();
        int flocks = c.getSource().getLevel().getEntities(Crows.FLOCK.get(), f -> f.distanceToSqr(at) < NEAREST * NEAREST).size();
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.crows.about", crows, flocks, CrowSpawner.why().text()), false);
        return crows;
    }

    private static float height(CommandContext<CommandSourceStack> c) {
        return FloatArgumentType.getFloat(c, "height");
    }

    private static float radius(CommandContext<CommandSourceStack> c) {
        return FloatArgumentType.getFloat(c, "radius");
    }

    private static int flock(CommandContext<CommandSourceStack> c, CrowFlock.Settings settings) {
        Vec3 at = Vec3Argument.getVec3(c, "pos");
        if (CrowFlock.place(c.getSource().getLevel(), at, settings, c.getSource().getLevel().random.nextInt(), false) == null) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_mobs.crows.failed"));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.crows.flock", settings.count(), String.valueOf(settings.height()), String.valueOf(settings.radius())), true);
        return settings.count();
    }

    private static int remove(CommandContext<CommandSourceStack> c) {
        Vec3 at = c.getSource().getPosition();
        CrowFlock nearest = c.getSource().getLevel().getEntities(Crows.FLOCK.get(), f -> f.distanceToSqr(at) < NEAREST * NEAREST).stream()
                .min(Comparator.comparingDouble(f -> f.distanceToSqr(at))).orElse(null);
        if (nearest == null) {
            c.getSource().sendFailure(Component.translatable("commands.apoc_mobs.crows.none"));
            return 0;
        }
        nearest.discard();
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_mobs.crows.removed", nearest.blockPosition().toShortString()), true);
        return 1;
    }
}
