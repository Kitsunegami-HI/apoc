package dev.apoc.trade.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.JsonOps;
import dev.apoc.lib.data.Condition;
import dev.apoc.trade.commission.Commission;
import dev.apoc.trade.commission.CommissionCheck;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.commission.Goal;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Places;
import dev.apoc.trade.place.Site;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * The branch of {@code /apoc_trade} for commissions, for whoever writes them.
 *
 * <ul>
 *   <li>{@code commission place}: every place, and how many commissions are bound to it;</li>
 *   <li>{@code commission place <place or structure>}: which commissions are bound to it, and what they do where;</li>
 *   <li>{@code commission info <commission>}: all of one: how it comes up, where it goes, what it asks, what waits for it;</li>
 *   <li>{@code commission where <place>}: those in the ark's landing area, and where the nearest's spots are; a click goes there;</li>
 *   <li>{@code commission check}: what is wrong with them ({@link CommissionCheck});</li>
 *   <li>{@code commission take|complete|give_up <player> <commission>}, {@code commission reset <player>}: to try one out:
 *   take it on whatever it requires, have all of it done, give it up; forget all commissions of a player.</li>
 * </ul>
 */
final class CommissionCommands {
    private CommissionCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> commission() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("commission")
                .then(Commands.literal("place").executes(c -> places(c.getSource()))
                        .then(Commands.argument("place", ResourceLocationArgument.id())
                                .suggests(PointCommands.suggest(Place.LOADER))
                                .executes(c -> place(c.getSource(), ResourceLocationArgument.getId(c, "place")))))
                .then(Commands.literal("info")
                        .then(Commands.argument("commission", ResourceLocationArgument.id()).suggests(PointCommands.suggest(Commission.LOADER))
                                .executes(c -> info(c.getSource(), ResourceLocationArgument.getId(c, "commission")))))
                .then(Commands.literal("where")
                        .then(Commands.argument("place", ResourceLocationArgument.id()).suggests(PointCommands.suggest(Place.LOADER))
                                .executes(c -> where(c.getSource(), ResourceLocationArgument.getId(c, "place")))))
                .then(Commands.literal("check").executes(c -> check(c.getSource())))
                .then(Commands.literal("reset")
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            Commissions.reset(EntityArgument.getPlayer(c, "player"));
                            c.getSource().sendSuccess(() -> Component.translatable("apoc_trade.command.commission.reset"), true);
                            return 1;
                        })));
        for (String what : List.of("take", "complete", "give_up")) {
            root.then(Commands.literal(what)
                    .then(Commands.argument("player", EntityArgument.player())
                            .then(Commands.argument("commission", ResourceLocationArgument.id()).suggests(PointCommands.suggest(Commission.LOADER))
                                    .executes(c -> tryOut(c.getSource(), what, EntityArgument.getPlayer(c, "player"), ResourceLocationArgument.getId(c, "commission"))))));
        }
        return root;
    }

    private static Map<ResourceLocation, Commission> all() {
        return new TreeMap<>(Commission.LOADER.entries());
    }

    private static int places(CommandSourceStack source) {
        Map<ResourceLocation, Place> places = new TreeMap<>(Place.LOADER.entries());
        places.forEach((id, place) -> {
            long bound = all().values().stream().filter(c -> c.place().filter(id::equals).isPresent()).count();
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.place", link(id, "/apoc_trade commission place " + id), place.name(), bound), false);
        });
        return places.size();
    }

    /** By the place's own id, or that of any structure or building it is. */
    private static int place(CommandSourceStack source, ResourceLocation asked) {
        Map<ResourceLocation, Place> found = new TreeMap<>();
        Place.LOADER.entries().forEach((id, p) -> {
            boolean is = id.equals(asked) || p.moving().contains(asked) || p.isBuilding(asked)
                    || source.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ResourceKey.create(Registries.STRUCTURE, asked)).filter(p::is).isPresent();
            if (is) found.put(id, p);
        });
        if (found.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.commission.no_place", asked.toString()));
            return 0;
        }
        int bound = 0;
        for (Map.Entry<ResourceLocation, Place> e : found.entrySet()) {
            Map<ResourceLocation, Commission> its = all();
            its.values().removeIf(c -> c.place().filter(e.getKey()::equals).isEmpty());
            bound += its.size();
            source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.place", e.getKey().toString(), e.getValue().name(), its.size()), false);
            its.forEach((id, c) -> source.sendSuccess(() -> {
                MutableComponent line = Component.literal("  ").append(link(id, "/apoc_trade commission info " + id)).append(" ").append(c.title());
                for (Goal g : c.goals()) line.append(Component.literal(" [" + g.type() + g.common().at().map(at -> " " + at).orElse("") + "]").withStyle(ChatFormatting.GRAY));
                return line;
            }, false));
        }
        return bound;
    }

    private static int info(CommandSourceStack source, ResourceLocation id) {
        Commission c = Commission.LOADER.get(id).orElse(null);
        if (c == null) return unknown(source, id);
        String offer = c.offer().pool().map(p -> p + " x" + c.offer().weight() + (c.offer().repeat() ? "" : " once")).orElse("always");
        source.sendSuccess(() -> Component.literal(id + " ").append(c.title()), false);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.info", c.faction().toString(), offer, c.trust()), false);
        // As its file has it: conditions of any type have words there.
        c.requires().forEach(r -> source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.requires",
                Condition.CODEC.encodeStart(source.registryAccess().createSerializationContext(JsonOps.INSTANCE), r)
                        .result().map(Object::toString).orElse(r.toString())), false));
        c.place().ifPresent(p -> source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.bound", link(p, "/apoc_trade commission place " + p)), false));
        ServerPlayer player = source.getPlayer();
        for (Goal g : c.goals()) {
            source.sendSuccess(() -> Component.literal("  " + g.type() + ": ").append(player == null ? Component.empty() : g.describe(player, c.where())), false);
        }
        all().forEach((other, o) -> {
            if (o.requires().stream().anyMatch(r -> CommissionCheck.names(r).contains(id.toString()))) {
                source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.opens", link(other, "/apoc_trade commission info " + other)), false);
            }
        });
        return 1;
    }

    private static int where(CommandSourceStack source, ResourceLocation id) {
        Place place = Place.LOADER.get(id).orElse(null);
        if (place == null) return unknown(source, id);
        List<Site> sites = Places.all(source.getServer(), place);
        if (sites.isEmpty()) {
            source.sendFailure(Component.translatable("apoc_trade.command.commission.none_near", place.name()));
            return 0;
        }
        for (Site site : sites) source.sendSuccess(() -> Component.literal(site.what() + " ").append(at(site, site.middle())), false);
        Site nearest = sites.getFirst();
        new TreeMap<>(place.spots()).forEach((name, spot) -> source.sendSuccess(
                () -> Component.literal("  " + name + " ").append(spot.name()).append(" ").append(at(nearest, nearest.at(place, spot.middle()))), false));
        return sites.size();
    }

    private static Component at(Site site, BlockPos pos) {
        String where = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        return click(ClickEvent.Action.RUN_COMMAND, Component.literal("[" + where + "]"), "/execute in " + site.dimension().location() + " run tp @s " + where);
    }

    private static Component link(ResourceLocation id, String command) {
        return click(ClickEvent.Action.SUGGEST_COMMAND, Component.literal(id.toString()), command);
    }

    private static Component click(ClickEvent.Action does, MutableComponent text, String command) {
        return text.withStyle(s -> s.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent(does, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    private static int check(CommandSourceStack source) {
        List<String> problems = CommissionCheck.of(source.getServer());
        for (String problem : problems) source.sendSuccess(() -> Component.literal(problem).withStyle(ChatFormatting.RED), false);
        source.sendSuccess(() -> Component.translatable("apoc_trade.command.commission.checked", Commission.LOADER.entries().size(), problems.size()), false);
        return problems.size();
    }

    private static int tryOut(CommandSourceStack source, String what, ServerPlayer player, ResourceLocation id) {
        Commission c = Commission.LOADER.get(id).orElse(null);
        if (c == null) return unknown(source, id);
        Commissions.Result result = switch (what) {
            case "take" -> Commissions.take(player, id, c);
            case "give_up" -> Commissions.giveUp(player, id);
            default -> {
                if (!Commissions.accepted(player, id)) yield new Commissions.Result(false, Component.translatable("apoc_trade.commission.gone"));
                Commissions.complete(player, id, c);
                yield new Commissions.Result(true, Component.translatable("apoc_trade.commission.ready", c.title(), Commissions.takenBy(c)));
            }
        };
        if (result.success()) source.sendSuccess(result::text, true);
        else source.sendFailure(result.text());
        return result.success() ? 1 : 0;
    }

    private static int unknown(CommandSourceStack source, ResourceLocation id) {
        source.sendFailure(Component.translatable("apoc_trade.command.commission.unknown", id.toString()));
        return 0;
    }
}
