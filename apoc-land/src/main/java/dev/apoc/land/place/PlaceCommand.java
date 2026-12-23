package dev.apoc.land.place;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import dev.apoc.land.ApocLand;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** {@code /apoc_land places [large|middle|small]}: what the plan has round one, the nearest first, without making a chunk. {@code /apoc_land goto <place>}: to the nearest of a kind. */
public final class PlaceCommand {
    /** How far round one it looks, and how far for one of a kind; and how many it lists. */
    private static final int ROUND = 1024, FAR = 8192, MOST = 24;
    private static final DynamicCommandExceptionType NONE = new DynamicCommandExceptionType(id -> Component.translatable("commands.apoc_land.goto.none", String.valueOf(id), FAR));

    private PlaceCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> places = Commands.literal("places").executes(c -> list(c.getSource(), Set.of(Place.Size.values())));
        for (Place.Size size : Place.Size.values()) places.then(Commands.literal(size.getSerializedName()).executes(c -> list(c.getSource(), Set.of(size))));
        dispatcher.register(Commands.literal(ApocLand.MODID).requires(s -> s.hasPermission(2)).then(places)
                .then(Commands.literal("goto").then(Commands.argument("place", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(c.getSource().registryAccess().registryOrThrow(Place.KEY).keySet(), b))
                        .executes(c -> go(c.getSource(), ResourceLocationArgument.getId(c, "place"))))));
    }

    /** Those within {@code far} blocks each way, the nearest first. */
    static List<Plan.Placed> round(ServerLevel level, Vec3 at, int far) {
        BlockPos here = BlockPos.containing(at);
        return Plan.of(level).near(new BoundingBox(here), far).stream().sorted(Comparator.comparingDouble(p -> away(p, at))).toList();
    }

    private static double away(Plan.Placed placed, Vec3 at) {
        BlockPos middle = placed.box().getCenter();
        return Math.hypot(middle.getX() - at.x, middle.getZ() - at.z);
    }

    private static int list(CommandSourceStack source, Set<Place.Size> sizes) {
        List<Plan.Placed> all = round(source.getLevel(), source.getPosition(), ROUND).stream().filter(p -> sizes.contains(p.place().size())).toList();
        source.sendSuccess(() -> Component.translatable("commands.apoc_land.places", all.size(), ROUND), false);
        all.stream().limit(MOST).forEach(p -> source.sendSuccess(() -> Component.translatable("commands.apoc_land.places.one", p.id().toString(), p.box().getCenter().getX(), p.site().y() + 1, p.box().getCenter().getZ(), (int) away(p, source.getPosition())), false));
        return all.size();
    }

    private static int go(CommandSourceStack source, ResourceLocation id) throws CommandSyntaxException {
        ServerLevel level = source.getLevel();
        Optional<Plan.Placed> nearest = Optional.empty();
        for (int far = ROUND; far <= FAR && nearest.isEmpty(); far *= 2) nearest = round(level, source.getPosition(), far).stream().filter(p -> p.id().equals(id)).findFirst();
        Plan.Placed there = nearest.orElseThrow(() -> NONE.create(id));
        // Before its front, not in it.
        Vec3 front = there.site().frame().at(new Vec3(there.place().wide() / 2.0, 0, there.place().deep() + 6), there.site().y());
        level.getChunk(BlockPos.containing(front));
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(front.x), (int) Math.floor(front.z));
        source.getPlayerOrException().teleportTo(level, front.x, y, front.z, there.site().frame().turn().rotate(Direction.NORTH).toYRot(), 0);
        source.sendSuccess(() -> Component.translatable("commands.apoc_land.places.one", id.toString(), (int) front.x, y, (int) front.z, (int) away(there, source.getPosition())), true);
        return 1;
    }
}
