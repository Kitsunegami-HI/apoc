package dev.apoc.medical.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Preset;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.infection.Infection;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.injury.Severed;
import dev.apoc.medical.miasma.Miasma;
import dev.apoc.medical.radiation.Radiation;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.Locale;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_medical body|down|faint|revive|stabilize|operate|injure|sever|fit|infect|addiction|cure|preset}, for operators: show a player's body (parts,
 * their state, wounds, pain, the lethal wound, the infection), down them, have them (or whoever else has a body: a companion)
 * out cold for so many seconds or until they are woken, get them up, leave a part at so much of its maximum, do a surgery kit's work (stop the
 * lethal wound's drain) or a surgery bed's (end it), give a part an injury ({@code lasting}: one that does not go by itself), take off an arm or a leg, fit a prosthetic in the place of one, infect them (or put the infection so many
 * seconds along), take every wound and the infection off (and give lost limbs back), change the difficulty preset.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class MedicalCommand {
    private MedicalCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(ApocMedical.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("body")
                        .executes(c -> show(c.getSource(), c.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(c -> show(c.getSource(), EntityArgument.getPlayer(c, "target")))))
                .then(Commands.literal("down")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> down(c.getSource(), EntityArgument.getPlayers(c, "targets")))))
                .then(Commands.literal("faint")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 1_000_000)).executes(MedicalCommand::faint))))
                .then(Commands.literal("revive")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .executes(c -> revive(c.getSource(), bodies(c)))))
                .then(Commands.literal("set")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("part", StringArgumentType.word()).suggests(PARTS_OR_ALL)
                                        .then(Commands.argument("share", FloatArgumentType.floatArg(0, 1)).executes(MedicalCommand::set)))))
                .then(Commands.literal("injure")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .then(Commands.argument("part", StringArgumentType.word()).suggests(PARTS)
                                        .then(Commands.argument("injury", ResourceLocationArgument.id()).suggests(INJURIES)
                                                .executes(c -> injure(c, 1, false))
                                                .then(Commands.argument("severity", FloatArgumentType.floatArg(0, 1))
                                                        .executes(c -> injure(c, FloatArgumentType.getFloat(c, "severity"), false))
                                                        .then(Commands.literal("lasting").executes(c -> injure(c, FloatArgumentType.getFloat(c, "severity"), true))))))))
                .then(Commands.literal("sever")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("part", StringArgumentType.word()).suggests(LIMBS)
                                        .executes(c -> limb(c, "sever", (player, part) -> Severed.sever(player, Bodies.of(player), part))))))
                .then(Commands.literal("fit")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("part", StringArgumentType.word()).suggests(LIMBS)
                                        .executes(c -> limb(c, "fit", (player, part) -> Bodies.of(player).fit(part))))))
                .then(Commands.literal("stabilize")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> each(c.getSource(), EntityArgument.getPlayers(c, "targets"), Downed::stabilize, "commands.apoc_medical.stabilize"))))
                .then(Commands.literal("operate")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .executes(c -> each(c.getSource(), bodies(c), Downed::operate, "commands.apoc_medical.operate"))))
                .then(Commands.literal("preset")
                        .executes(c -> preset(c.getSource(), null))
                        .then(Commands.literal("casual").executes(c -> preset(c.getSource(), Preset.CASUAL)))
                        .then(Commands.literal("survival").executes(c -> preset(c.getSource(), Preset.SURVIVAL)))
                        .then(Commands.literal("hardcore").executes(c -> preset(c.getSource(), Preset.HARDCORE))))
                .then(Commands.literal("infect")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(c -> infect(c.getSource(), EntityArgument.getPlayers(c, "targets"), 0))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 36000))
                                        .executes(c -> infect(c.getSource(), EntityArgument.getPlayers(c, "targets"), IntegerArgumentType.getInteger(c, "seconds"))))))
                .then(Commands.literal("ill")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("illness", ResourceLocationArgument.id()).suggests(ILLNESSES)
                                        .executes(c -> ill(c, 0))
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 36000))
                                                .executes(c -> ill(c, IntegerArgumentType.getInteger(c, "seconds")))))))
                .then(Commands.literal("irradiate")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("dose", FloatArgumentType.floatArg(0))
                                        .executes(c -> each(c.getSource(), EntityArgument.getPlayers(c, "targets"),
                                                player -> Radiation.expose(player, FloatArgumentType.getFloat(c, "dose")), "commands.apoc_medical.irradiate")))))
                .then(Commands.literal("miasma")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("dose", FloatArgumentType.floatArg(0))
                                        .executes(c -> each(c.getSource(), EntityArgument.getPlayers(c, "targets"),
                                                player -> Miasma.breathe(player, FloatArgumentType.getFloat(c, "dose")), "commands.apoc_medical.miasma")))))
                .then(Commands.literal("addiction")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("class", StringArgumentType.string()).suggests((c, b) ->
                                        SharedSuggestionProvider.suggest(Drugs.all().values().stream().flatMap(d -> d.classes().stream()).distinct(), b))
                                        .then(Commands.argument("level", FloatArgumentType.floatArg(0, 100))
                                                .executes(c -> each(c.getSource(), EntityArgument.getPlayers(c, "targets"),
                                                        player -> Bodies.of(player).dependence().set(StringArgumentType.getString(c, "class"),
                                                                FloatArgumentType.getFloat(c, "level")), "commands.apoc_medical.addiction"))))))
                .then(Commands.literal("cure")
                        .then(Commands.argument("targets", EntityArgument.entities())
                                .executes(c -> cure(c.getSource(), bodies(c))))));
    }

    private static final SuggestionProvider<CommandSourceStack> PARTS =
            (c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Part.ALL).map(Part::id), b);
    private static final String ALL_PARTS = "all";
    private static final SuggestionProvider<CommandSourceStack> PARTS_OR_ALL =
            (c, b) -> SharedSuggestionProvider.suggest(Stream.concat(Arrays.stream(Part.ALL).map(Part::id), Stream.of(ALL_PARTS)), b);
    private static final SuggestionProvider<CommandSourceStack> LIMBS =
            (c, b) -> SharedSuggestionProvider.suggest(Arrays.stream(Part.ALL).filter(Part::limb).map(Part::id), b);
    private static final SuggestionProvider<CommandSourceStack> INJURIES =
            (c, b) -> SharedSuggestionProvider.suggestResource(Injuries.all().keySet(), b);
    private static final SuggestionProvider<CommandSourceStack> ILLNESSES =
            (c, b) -> SharedSuggestionProvider.suggestResource(Illnesses.catchable(), b);
    private static final DynamicCommandExceptionType NO_ILLNESS =
            new DynamicCommandExceptionType(id -> Component.translatable("commands.apoc_medical.no_illness", id));
    private static final SimpleCommandExceptionType NOT_TO_ZERO = new SimpleCommandExceptionType(Component.translatable("commands.apoc_medical.set.vital"));
    private static final DynamicCommandExceptionType NO_PART =
            new DynamicCommandExceptionType(id -> Component.translatable("commands.apoc_medical.no_part", id));

    /** The command's targets who have a body: players, and whoever else has one (a companion). */
    private static List<LivingEntity> bodies(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return EntityArgument.getEntities(c, "targets").stream().filter(Bodies::has).map(LivingEntity.class::cast).toList();
    }

    /** Leaves a part of the targets ({@code all}: each) at that share of its maximum, whatever it had; an arm, a leg or the abdomen at zero is disabled. */
    private static int set(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        String partId = StringArgumentType.getString(c, "part");
        List<Part> parts = partId.equals(ALL_PARTS) ? List.of(Part.ALL) : Stream.ofNullable(Part.byId(partId)).toList();
        if (parts.isEmpty()) throw NO_PART.create(partId);
        float share = FloatArgumentType.getFloat(c, "share");
        // Those are what one goes down or dies by: there is `down` for that.
        if (share <= 0 && (parts.contains(Part.HEAD) || parts.contains(Part.CHEST))) throw NOT_TO_ZERO.create();
        List<LivingEntity> targets = bodies(c);
        for (LivingEntity one : targets) {
            Body body = Reconciler.settle(one);
            for (Part part : parts) body.set(part, body.max(part) * share);
            Bodies.apply(one, body);
            Bodies.sync(one);
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical.set", ComponentUtils.formatList(parts, part -> Component.translatable("apoc_medical.part." + part.id())), number(100 * share), targets.size()), true);
        return targets.size();
    }

    private static int injure(CommandContext<CommandSourceStack> c, float severity, boolean lasting) throws CommandSyntaxException {
        String partId = StringArgumentType.getString(c, "part");
        Part part = Part.byId(partId);
        if (part == null) throw NO_PART.create(partId);
        ResourceLocation injury = ResourceLocationArgument.getId(c, "injury");
        List<LivingEntity> targets = bodies(c);
        for (LivingEntity one : targets) {
            Wound wound = Bodies.of(one).addWound(part, injury, severity);
            if (lasting) wound.last();
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical.injure", injury.toString(), targets.size()), true);
        return targets.size();
    }

    /** Does {@code what} to a limb of the targets. */
    private static int limb(CommandContext<CommandSourceStack> c, String name, BiConsumer<ServerPlayer, Part> what) throws CommandSyntaxException {
        String partId = StringArgumentType.getString(c, "part");
        Part part = Part.byId(partId);
        if (part == null || !part.limb()) throw NO_PART.create(partId);
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(c, "targets");
        for (ServerPlayer player : targets) {
            Body body = Reconciler.settle(player);
            what.accept(player, part);
            Bodies.apply(player, body);
            Bodies.sync(player);
        }
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical." + name, Component.translatable("apoc_medical.part." + part.id()), targets.size()), true);
        return targets.size();
    }

    private static <T extends LivingEntity> int each(CommandSourceStack source, Collection<T> targets, Consumer<? super T> action, String message) {
        targets.forEach(action);
        source.sendSuccess(() -> Component.translatable(message, targets.size()), true);
        return targets.size();
    }

    private static int cure(CommandSourceStack source, Collection<LivingEntity> targets) {
        for (LivingEntity player : targets) {
            Body body = Bodies.of(player);
            body.removeWoundsIf((id, wound) -> true);
            for (Part part : Part.ALL) {
                if (!body.severed(part) && !body.prosthetic(part)) continue;
                body.regrow(part);
                body.set(part, body.max(part));
            }
            Bodies.sync(player);
            Infection.cure(body);
            body.dependence().clear();
            List.copyOf(body.illnesses().keySet()).forEach(id -> body.setIllness(id, -1));
            body.setDose(Radiation.RADIATION, 0);
            body.setDose(Miasma.MIASMA, 0);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.cure", targets.size()), true);
        return targets.size();
    }

    /** Says which difficulty preset it is, or changes it, in the config as well. */
    private static int preset(CommandSourceStack source, @Nullable Preset to) {
        if (to != null) {
            MedicalConfig.PRESET.set(to);
            MedicalConfig.PRESET.save();
        }
        Component name = Component.translatable("apoc_medical.preset." + MedicalConfig.PRESET.get().name().toLowerCase(Locale.ROOT));
        source.sendSuccess(() -> Component.translatable(to == null ? "commands.apoc_medical.preset" : "commands.apoc_medical.preset.set", name), to != null);
        return 1;
    }

    private static int infect(CommandSourceStack source, Collection<ServerPlayer> targets, int seconds) {
        for (ServerPlayer player : targets) Bodies.of(player).setInfection(20 * seconds);
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.infect", targets.size()), true);
        return targets.size();
    }

    /** Has the targets ill of something, so many seconds after they caught it. */
    private static int ill(CommandContext<CommandSourceStack> c, int seconds) throws CommandSyntaxException {
        ResourceLocation illness = ResourceLocationArgument.getId(c, "illness");
        if (!Illnesses.catchable().contains(illness)) throw NO_ILLNESS.create(illness.toString());
        Collection<ServerPlayer> targets = EntityArgument.getPlayers(c, "targets");
        for (ServerPlayer player : targets) Bodies.of(player).setIllness(illness, 20 * seconds);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical.ill", Component.translatable(Illnesses.nameKey(illness)), targets.size()), true);
        return targets.size();
    }

    private static int show(CommandSourceStack source, ServerPlayer player) throws CommandSyntaxException {
        Body body = Reconciler.settle(player);
        MutableComponent downed = body.downed() ? Component.translatable("commands.apoc_medical.body.downed") : Component.empty();
        if (body.lethal()) {
            downed.append(Component.translatable(body.stabilized() ? "commands.apoc_medical.body.lethal.stabilized" : "commands.apoc_medical.body.lethal",
                    (body.downed() ? body.downedTicks() : body.lethalTicks()) / 20));
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body", player.getDisplayName(),
                number(body.health()), number(body.maxHealth()), downed), false);
        for (Part part : Part.ALL) {
            MutableComponent line = Component.translatable("commands.apoc_medical.body.part",
                    Component.translatable("apoc_medical.part." + part.id()), number(body.hp(part)), number(body.max(part)));
            if (body.prosthetic(part)) line.append(Component.translatable("commands.apoc_medical.body.prosthetic"));
            if (body.severed(part)) line.append(Component.translatable("commands.apoc_medical.body.severed"));
            else if (body.disabled(part)) line.append(Component.translatable("commands.apoc_medical.body.disabled"));
            else if (body.heavy(part)) line.append(Component.translatable("commands.apoc_medical.body.heavy"));
            body.wounds(part).forEach((id, wound) -> line.append(" ").append(Component.translatable(
                    wound.treated() ? "commands.apoc_medical.body.wound.treated" : "commands.apoc_medical.body.wound",
                    Component.translatable(Injuries.nameKey(id)), number(wound.severity()))));
            source.sendSuccess(() -> line, false);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.pain", number(Conditions.pain(body))), false);
        if (body.infected()) {
            source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.infection", body.infection() / 20, Infection.stageOf(body)), false);
        }
        if (body.carrier()) source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.carrier"), false);
        if (Radiation.dose(body) > 0) source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.radiation", number(Radiation.dose(body))), false);
        if (Miasma.dose(body) > 0) source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.miasma", number(Miasma.dose(body))), false);
        body.dependence().all().forEach((kind, habit) -> source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.addiction",
                kind, number((float) habit.level()), habit.dependent()), false));
        body.illnesses().forEach((id, ticks) -> source.sendSuccess(() -> Component.translatable("commands.apoc_medical.body.illness",
                Component.translatable(Illnesses.nameKey(id)), ticks / 20, Illnesses.stage(body, id)), false));
        return 1;
    }

    private static int down(CommandSourceStack source, Collection<ServerPlayer> targets) {
        for (ServerPlayer player : targets) {
            Body body = Reconciler.settle(player);
            Downed.enter(player, body, player.damageSources().generic());
            Bodies.apply(player, body);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.down", targets.size()), true);
        return targets.size();
    }

    private static int faint(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        int ticks = 20 * IntegerArgumentType.getInteger(c, "seconds");
        List<LivingEntity> targets = bodies(c);
        for (LivingEntity one : targets) Downed.faint(one, Bodies.of(one), ticks);
        c.getSource().sendSuccess(() -> Component.translatable("commands.apoc_medical.faint", targets.size()), true);
        return targets.size();
    }

    private static int revive(CommandSourceStack source, Collection<LivingEntity> targets) {
        for (LivingEntity one : targets) {
            if (Downed.fainted(one)) Downed.wake(one, Bodies.of(one));
            else Downed.revive(one, null);
        }
        source.sendSuccess(() -> Component.translatable("commands.apoc_medical.revive", targets.size()), true);
        return targets.size();
    }

    private static String number(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
