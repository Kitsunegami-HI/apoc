package dev.apoc.facility.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.broadcast.Broadcast;
import dev.apoc.facility.broadcast.Broadcasts;
import dev.apoc.facility.crossing.CrossingSignalBlockEntity;
import dev.apoc.facility.crossing.Crossings;
import dev.apoc.facility.crossing.Ringing;
import dev.apoc.facility.jam.Jams;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.Reactors;
import dev.apoc.facility.security.AccessLock;
import dev.apoc.facility.security.LockMode;
import dev.apoc.facility.security.SecurityDoorBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.lib.service.TownQuery;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * {@code /apoc_facility}, for operators and builders (permission level 2): configures locks on security doors,
 * shutters, and keycard readers, and issues configured keys/keycards.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class FacilityCommands {
    private static final int CROSSING_REACH = 128;
    /** The cards there are, by what {@code givecard} calls them. */
    private static final Map<String, DeferredItem<? extends Item>> CARDS = new LinkedHashMap<>();

    static {
        CARDS.put("white", FacilityItems.UNDERGROUND_WHITE_KEYCARD);
        CARDS.put("green", FacilityItems.MILITARY_GREEN_KEYCARD);
        CARDS.put("yellow", FacilityItems.HOSPITAL_YELLOW_KEYCARD);
        CARDS.put("blue", FacilityItems.BASE_BLUE_KEYCARD);
        CARDS.put("red", FacilityItems.BUNKER_RED_KEYCARD);
        CARDS.put("purple", FacilityItems.CONTAINMENT_PURPLE_KEYCARD);
        CARDS.put("black", FacilityItems.UNDERGROUND_BLACK_KEYCARD);
        CARDS.put("worker", FacilityItems.INDUSTRIAL_WORKER_CARD);
        CARDS.put("customs", FacilityItems.INDUSTRIAL_CUSTOMS_CARD);
        CARDS.put("master", FacilityItems.INDUSTRIAL_MASTER_CARD);
    }

    private FacilityCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(ApocFacility.MODID)
                .requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("lock")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.literal("set")
                                        .then(Commands.argument("mode", StringArgumentType.word())
                                                .then(Commands.argument("facilityId", StringArgumentType.string())
                                                        .executes(c -> setLock(
                                                                c.getSource(),
                                                                BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                StringArgumentType.getString(c, "mode"),
                                                                StringArgumentType.getString(c, "facilityId"),
                                                                null))
                                                        .then(Commands.argument("category", ResourceLocationArgument.id())
                                                                .executes(c -> setLock(
                                                                        c.getSource(),
                                                                        BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                        StringArgumentType.getString(c, "mode"),
                                                                        StringArgumentType.getString(c, "facilityId"),
                                                                        ResourceLocationArgument.getId(c, "category")))))))
                                .then(Commands.literal("autoclose")
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(0, 600))
                                                .executes(c -> setAutoClose(
                                                        c.getSource(),
                                                        BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        IntegerArgumentType.getInteger(c, "seconds")))))
                                .then(Commands.literal("clear")
                                        .executes(c -> clearLock(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"))))
                                .then(Commands.literal("info")
                                        .executes(c -> infoLock(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"))))))
                .then(Commands.literal("door")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.literal("jam")
                                        .executes(c -> jamDoor(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), 0))
                                        .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 86400))
                                                .executes(c -> jamDoor(
                                                        c.getSource(),
                                                        BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        IntegerArgumentType.getInteger(c, "seconds")))))
                                .then(Commands.literal("free")
                                        .executes(c -> freeDoor(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"))))))
                .then(Commands.literal("broadcast")
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((c, builder) -> SharedSuggestionProvider.suggest(Broadcast.LOADER.entries().keySet().stream().map(ResourceLocation::getPath), builder))
                                .executes(c -> broadcast(c.getSource(), StringArgumentType.getString(c, "kind"), 0))
                                .then(Commands.argument("take", IntegerArgumentType.integer(1))
                                        .executes(c -> broadcast(c.getSource(), StringArgumentType.getString(c, "kind"), IntegerArgumentType.getInteger(c, "take"))))))
                .then(Commands.literal("crossing")
                        .then(Commands.literal("ring")
                                .executes(c -> ringCrossing(c.getSource(), null))
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((c, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(Ringing.Kind.values()).map(Ringing.Kind::getSerializedName), builder))
                                        .executes(c -> ringCrossing(c.getSource(), StringArgumentType.getString(c, "kind"))))))
                .then(Commands.literal("reactor")
                        .then(Commands.literal("status").executes(c -> reactor(c.getSource(), Reactors::status)))
                        .then(Commands.literal("roll").executes(c -> reactor(c.getSource(), (level, core) -> Reactors.roll(level, core)
                                .map(blows -> blows ? "drawn: it blows up. " + Reactors.status(level, core) : "drawn: nothing").orElse("it has had its turn"))))
                        .then(Commands.literal("omen").executes(c -> reactor(c.getSource(), (level, core) -> Reactors.set(level, core, Course.OMEN) ? "the omen begins" : "it lies there blown up")))
                        .then(Commands.literal("blast").executes(c -> reactor(c.getSource(), (level, core) -> Reactors.set(level, core, 0) ? "it blows up" : "it lies there blown up"))))
                .then(Commands.literal("givekey")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .then(Commands.argument("durability", IntegerArgumentType.integer(1, 100))
                                                .then(Commands.argument("facilityId", StringArgumentType.string())
                                                        .executes(c -> giveKey(
                                                                c.getSource(),
                                                                EntityArgument.getPlayers(c, "targets"),
                                                                StringArgumentType.getString(c, "type"),
                                                                IntegerArgumentType.getInteger(c, "durability"),
                                                                StringArgumentType.getString(c, "facilityId"),
                                                                null))
                                                        .then(Commands.argument("category", ResourceLocationArgument.id())
                                                                .executes(c -> giveKey(
                                                                        c.getSource(),
                                                                        EntityArgument.getPlayers(c, "targets"),
                                                                        StringArgumentType.getString(c, "type"),
                                                                        IntegerArgumentType.getInteger(c, "durability"),
                                                                        StringArgumentType.getString(c, "facilityId"),
                                                                        ResourceLocationArgument.getId(c, "category")))))))))
                .then(Commands.literal("givecard")
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("tier", StringArgumentType.word())
                                        .suggests((c, builder) -> SharedSuggestionProvider.suggest(CARDS.keySet(), builder))
                                        .then(Commands.argument("facilityId", StringArgumentType.string())
                                                .executes(c -> giveCard(
                                                        c.getSource(),
                                                        EntityArgument.getPlayers(c, "targets"),
                                                        StringArgumentType.getString(c, "tier"),
                                                        StringArgumentType.getString(c, "facilityId"),
                                                        null))
                                                .then(Commands.argument("category", ResourceLocationArgument.id())
                                                        .executes(c -> giveCard(
                                                                c.getSource(),
                                                                EntityArgument.getPlayers(c, "targets"),
                                                                StringArgumentType.getString(c, "tier"),
                                                                StringArgumentType.getString(c, "facilityId"),
                                                                ResourceLocationArgument.getId(c, "category")))))))));
    }

    /** Has the loudspeakers of the town one stands in say it now; {@code take} 0 for any. */
    private static int broadcast(CommandSourceStack source, String kind, int take) {
        ServerLevel level = source.getLevel();
        TownQuery.Town town = TownQuery.get().town(level, new ChunkPos(BlockPos.containing(source.getPosition()))).orElse(null);
        Map.Entry<ResourceLocation, Broadcast> what = Broadcast.LOADER.entries().entrySet().stream().filter(e -> e.getKey().getPath().equals(kind)).findFirst().orElse(null);
        if (town == null || what == null || take > what.getValue().takes().size()) {
            source.sendFailure(Component.literal(town == null ? "This is no town" : what == null ? "No broadcast " + kind : kind + " has " + what.getValue().takes().size() + " takes"));
            return 0;
        }
        int which = take > 0 ? take - 1 : level.random.nextInt(what.getValue().takes().size());
        Broadcasts.start(level, town, new Broadcasts.Choice(what.getKey(), which, what.getValue().takes().get(which)));
        source.sendSuccess(() -> Component.literal("On the air in ").append(town.name()).append(": " + kind + " " + (which + 1)), true);
        return 1;
    }

    /** Has the nearest level crossing ring, whether it rests or not: {@code kind} whole, bell or cut, or by chance. */
    private static int ringCrossing(CommandSourceStack source, @Nullable String kind) {
        ServerLevel level = source.getLevel();
        Optional<Ringing.Kind> of = Arrays.stream(Ringing.Kind.values()).filter(k -> k.getSerializedName().equals(kind)).findFirst();
        if (kind != null && of.isEmpty()) {
            source.sendFailure(Component.literal("Unknown kind (expected whole, bell, cut): " + kind));
            return 0;
        }
        List<CrossingSignalBlockEntity> near = Crossings.round(level, BlockPos.containing(source.getPosition()), CROSSING_REACH);
        if (near.isEmpty()) {
            source.sendFailure(Component.literal("No level crossing signal within " + CROSSING_REACH + " blocks"));
            return 0;
        }
        List<CrossingSignalBlockEntity> all = Crossings.of(level, near.getFirst());
        long now = level.getGameTime();
        Ringing ringing = of.map(k -> Ringing.of(now, k, level.random)).orElseGet(() -> Ringing.draw(now, level.random));
        Crossings.ring(level, all, ringing);
        source.sendSuccess(() -> Component.literal("The crossing at " + all.getFirst().getBlockPos().toShortString() + " rings (" + ringing.kind().getSerializedName() + "): " + all.size() + " signals, " + ringing.length() / 20 + " s"), true);
        return all.size();
    }

    /** The nearest reactor that can blow up, among those loaded. */
    private static int reactor(CommandSourceStack source, BiFunction<ServerLevel, RadiationSourceBlockEntity, String> does) {
        Optional<RadiationSourceBlockEntity> core = Reactors.nearest(source.getLevel(), source.getPosition());
        if (core.isEmpty()) {
            source.sendFailure(Component.literal("No reactor that can blow up is loaded"));
            return 0;
        }
        String said = does.apply(source.getLevel(), core.get());
        source.sendSuccess(() -> Component.literal("The reactor at " + core.get().getBlockPos().toShortString() + ": " + said), true);
        return 1;
    }

    private static int jamDoor(CommandSourceStack source, BlockPos pos, int seconds) {
        if (!Jams.INSTANCE.jam(source.getLevel(), pos, Jams.COMMAND, seconds * 20)) {
            source.sendFailure(Component.literal("No door at " + pos.toShortString()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Jammed the door at " + pos.toShortString() + (seconds == 0 ? "" : " for " + seconds + " s")), true);
        return 1;
    }

    /** Lets go of it, whatever jams it. */
    private static int freeDoor(CommandSourceStack source, BlockPos pos) {
        int causes = 0;
        for (Optional<ResourceLocation> by = Jams.INSTANCE.by(source.getLevel(), pos); by.isPresent(); by = Jams.INSTANCE.by(source.getLevel(), pos)) {
            if (!Jams.INSTANCE.free(source.getLevel(), pos, by.get())) break;
            causes++;
        }
        if (causes == 0) {
            source.sendFailure(Component.literal("No jammed door at " + pos.toShortString()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("The door at " + pos.toShortString() + " moves again"), true);
        return causes;
    }

    private static SecurityLockBlockEntity resolveLockEntity(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos target = state.getBlock() instanceof SecurityDoorBlock ? SecurityDoorBlock.lowerPos(pos, state) : pos;
        return level.getBlockEntity(target) instanceof SecurityLockBlockEntity be ? be : null;
    }

    private static int setLock(CommandSourceStack source, BlockPos pos, String modeName, String facilityArg, ResourceLocation category) {
        LockMode mode = parseMode(modeName);
        if (mode == null) {
            source.sendFailure(Component.literal("Unknown mode (expected key, keycard, either): " + modeName));
            return 0;
        }
        Optional<ResourceLocation> facilityId = parseOptionalId(facilityArg);
        if (facilityId == null) {
            source.sendFailure(Component.literal("Invalid facility ID: " + facilityArg));
            return 0;
        }
        SecurityLockBlockEntity be = resolveLockEntity(source.getLevel(), pos);
        if (be == null) {
            source.sendFailure(Component.literal("No security lock at " + pos.toShortString()));
            return 0;
        }
        List<ResourceLocation> cats = category != null ? List.of(category) : List.of();
        AccessLock prev = be.lock();
        be.setLock(new AccessLock(facilityId, cats, mode, prev.autoCloseSeconds()));
        source.sendSuccess(() -> Component.literal("Updated lock at " + pos.toShortString() + " (" + mode.getSerializedName() + ")"), true);
        return 1;
    }

    private static int setAutoClose(CommandSourceStack source, BlockPos pos, int seconds) {
        SecurityLockBlockEntity be = resolveLockEntity(source.getLevel(), pos);
        if (be == null) {
            source.sendFailure(Component.literal("No security lock at " + pos.toShortString()));
            return 0;
        }
        be.setLock(be.lock().withAutoCloseSeconds(seconds));
        source.sendSuccess(() -> Component.literal("Set auto-close to " + seconds + "s at " + pos.toShortString()), true);
        return 1;
    }

    private static int clearLock(CommandSourceStack source, BlockPos pos) {
        SecurityLockBlockEntity be = resolveLockEntity(source.getLevel(), pos);
        if (be == null) {
            source.sendFailure(Component.literal("No security lock at " + pos.toShortString()));
            return 0;
        }
        AccessLock prev = be.lock();
        be.setLock(AccessLock.unlocked(prev.mode(), prev.autoCloseSeconds()));
        source.sendSuccess(() -> Component.literal("Cleared lock at " + pos.toShortString()), true);
        return 1;
    }

    private static int infoLock(CommandSourceStack source, BlockPos pos) {
        SecurityLockBlockEntity be = resolveLockEntity(source.getLevel(), pos);
        if (be == null) {
            source.sendFailure(Component.literal("No security lock at " + pos.toShortString()));
            return 0;
        }
        AccessLock lock = be.lock();
        source.sendSuccess(() -> Component.literal(
                "Lock[" + pos.toShortString() + "] locked=" + lock.isLocked()
                        + " mode=" + lock.mode().getSerializedName()
                        + " facility=" + lock.facilityId().map(ResourceLocation::toString).orElse("none")
                        + " categories=" + lock.allowedCategories()
                        + " autoClose=" + lock.autoCloseSeconds() + "s"), false);
        return 1;
    }

    private static int giveKey(
            CommandSourceStack source, Collection<ServerPlayer> targets, String type, int durability,
            String facilityArg, ResourceLocation category) {
        Item item = switch (type.toLowerCase()) {
            case "storeroom" -> FacilityItems.STOREROOM_KEY.get();
            case "armory" -> FacilityItems.ARMORY_KEY.get();
            default -> null;
        };
        if (item == null) {
            source.sendFailure(Component.literal("Unknown key type (expected storeroom, armory): " + type));
            return 0;
        }
        Optional<ResourceLocation> facilityId = parseOptionalId(facilityArg);
        if (facilityId == null) {
            source.sendFailure(Component.literal("Invalid facility ID: " + facilityArg));
            return 0;
        }
        List<ResourceLocation> cats = category != null ? List.of(category) : List.of();
        for (ServerPlayer player : targets) {
            ItemStack stack = new ItemStack(item);
            stack.set(DataComponents.MAX_DAMAGE, durability);
            stack.set(DataComponents.DAMAGE, 0);
            if (facilityId.isPresent() || !cats.isEmpty()) {
                FacilityItems.setCredential(stack, facilityId, cats);
            }
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        source.sendSuccess(() -> Component.literal("Gave " + type + " key to " + targets.size() + " player(s)"), true);
        return targets.size();
    }

    private static int giveCard(
            CommandSourceStack source, Collection<ServerPlayer> targets, String tier,
            String facilityArg, ResourceLocation category) {
        DeferredItem<? extends Item> item = CARDS.get(tier.toLowerCase(Locale.ROOT));
        if (item == null) {
            source.sendFailure(Component.literal("Unknown card tier (expected " + String.join(", ", CARDS.keySet()) + "): " + tier));
            return 0;
        }
        Optional<ResourceLocation> facilityId = parseOptionalId(facilityArg);
        if (facilityId == null) {
            source.sendFailure(Component.literal("Invalid facility ID: " + facilityArg));
            return 0;
        }
        List<ResourceLocation> cats = category != null ? List.of(category) : List.of();
        for (ServerPlayer player : targets) {
            ItemStack stack = new ItemStack(item.get());
            if (facilityId.isPresent() || !cats.isEmpty()) {
                FacilityItems.setCredential(stack, facilityId, cats);
            }
            if (!player.getInventory().add(stack)) player.drop(stack, false);
        }
        source.sendSuccess(() -> Component.literal("Gave " + tier + " keycard to " + targets.size() + " player(s)"), true);
        return targets.size();
    }

    private static LockMode parseMode(String mode) {
        return switch (mode.toLowerCase()) {
            case "key", "key_only" -> LockMode.KEY_ONLY;
            case "keycard", "keycard_only" -> LockMode.KEYCARD_ONLY;
            case "either" -> LockMode.EITHER;
            default -> null;
        };
    }

    /** Returns null on parse error, Optional.empty() for "none". */
    @SuppressWarnings("OptionalAssignedToNull")
    private static Optional<ResourceLocation> parseOptionalId(String raw) {
        if ("none".equalsIgnoreCase(raw)) return Optional.empty();
        ResourceLocation parsed = ResourceLocation.tryParse(raw.contains(":") ? raw : ApocFacility.MODID + ":" + raw);
        return parsed == null ? null : Optional.of(parsed);
    }
}
