package dev.apoc.raid.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.TownQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.loot.ContainerType;
import dev.apoc.raid.loot.ContainerTypes;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.LootMarks;
import dev.apoc.raid.loot.LootValues;
import dev.apoc.raid.loot.SearchContainerBlock;
import dev.apoc.raid.loot.world.SearchableBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /apoc_raid loot}, for builders (permission level 2), on the container the player looks at ({@link LootMarks}):
 * <ul>
 * <li>{@code loot mark <base> [lock]}: marks it with a base (clamped to 10-50) and, if given, a lock (a category the
 *     {@code loot_value} data knows, or {@code none}); without a lock the place's counts. Every block of a container more
 *     than one block big is marked;
 * <li>{@code loot mark clear}: takes its marks off;
 * <li>{@code loot show}: its base and lock (marked or not), the structure it is in, its kind, the danger there, the
 *     region's tier, and the budget they make;
 * <li>{@code loot hand <base> [lock]}, {@code loot hand clear}: the same on the item in the main hand, which places a
 *     container so marked.
 * </ul>
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class LootCommands {
    private static final SimpleCommandExceptionType NOT_LOOKING = new SimpleCommandExceptionType(Component.translatable("commands.apoc_raid.loot.not_looking"));
    private static final DynamicCommandExceptionType NOT_CONTAINER = new DynamicCommandExceptionType(
            block -> Component.translatable("commands.apoc_raid.loot.not_container", block));
    private static final DynamicCommandExceptionType NO_BLOCK_ENTITY = new DynamicCommandExceptionType(
            block -> Component.translatable("commands.apoc_raid.loot.no_block_entity", block));
    private static final DynamicCommandExceptionType UNKNOWN_LOCK = new DynamicCommandExceptionType(
            lock -> Component.translatable("commands.apoc_raid.loot.unknown_lock", lock,
                    LootValues.lockCategories().stream().map(ResourceLocation::toString).collect(Collectors.joining(", "))));
    private static final SimpleCommandExceptionType EMPTY_HAND = new SimpleCommandExceptionType(Component.translatable("commands.apoc_raid.loot.empty_hand"));

    private LootCommands() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // No requirement on the root: Brigadier keeps the first registration's, and /apoc_raid squad is for everyone.
        dispatcher.register(Commands.literal(ApocRaid.MODID).then(Commands.literal("loot").requires(s -> s.hasPermission(2))
                .then(marking(Commands.literal("mark"), false))
                .then(marking(Commands.literal("hand"), true))
                .then(Commands.literal("show").executes(LootCommands::show))));
    }

    private static ArgumentBuilder<CommandSourceStack, ?> marking(ArgumentBuilder<CommandSourceStack, ?> root, boolean hand) {
        return root.then(Commands.literal("clear").executes(c -> mark(c, LootMarks.NONE, hand)))
                .then(Commands.argument("base", IntegerArgumentType.integer())
                        .executes(c -> mark(c, new LootMarks(Optional.of(IntegerArgumentType.getInteger(c, "base")), Optional.empty()), hand))
                        .then(Commands.argument("lock", ResourceLocationArgument.id())
                                .suggests((c, builder) -> SharedSuggestionProvider.suggest(Stream.concat(Stream.of(LootMarks.Lock.NONE_NAME),
                                        LootValues.lockCategories().stream().map(ResourceLocation::toString)), builder))
                                .executes(c -> mark(c, new LootMarks(Optional.of(IntegerArgumentType.getInteger(c, "base")), Optional.of(lock(c))), hand))));
    }

    /** The lock argument: {@code none}, or a category the data knows. */
    private static LootMarks.Lock lock(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ResourceLocation id = ResourceLocationArgument.getId(c, "lock");
        if (id.getPath().equals(LootMarks.Lock.NONE_NAME) && id.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) return LootMarks.Lock.NONE;
        if (!LootValues.lockCategories().contains(id)) throw UNKNOWN_LOCK.create(id.toString());
        return LootMarks.Lock.of(id);
    }

    /** The container the player looks at. */
    private record Looked(ServerLevel level, BlockPos pos, BlockState state, ResourceLocation kind, List<BlockPos> blocks) {}

    private static Looked looked(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        HitResult hit = player.pick(player.blockInteractionRange(), 1, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) throw NOT_LOOKING.create();
        ServerLevel level = player.serverLevel();
        BlockPos pos = block.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof SearchContainerBlock container) {
            ResourceLocation kind = level.getBlockEntity(pos) instanceof LootContainerBlockEntity entity ? entity.type() : ContainerTypes.DEFAULT;
            return new Looked(level, pos, state, kind, container.blocksOf(level, pos, state));
        }
        Optional<ResourceLocation> kind = SearchableBlocks.kindAnywhere(level, pos, state);
        if (kind.isEmpty()) throw NOT_CONTAINER.create(state.getBlock().getName());
        return new Looked(level, pos, state, kind.get(), SearchableBlocks.blocksOf(level, pos, state));
    }

    private static int mark(CommandContext<CommandSourceStack> c, LootMarks marks, boolean hand) throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        Component shown = marks.isEmpty() ? null : Component.translatable("apoc_raid.loot_marks", marks.base().map(String::valueOf).orElse(""),
                marks.lock().map(lock -> LootMarks.lockName(lock.category())).orElse(Component.translatable("commands.apoc_raid.loot.by_place")));
        if (hand) {
            ItemStack stack = source.getPlayerOrException().getMainHandItem();
            if (stack.isEmpty()) throw EMPTY_HAND.create();
            if (marks.isEmpty()) stack.remove(Loot.MARKS.get());
            else stack.set(Loot.MARKS.get(), marks);
            source.sendSuccess(() -> shown == null ? Component.translatable("commands.apoc_raid.loot.hand_cleared", stack.getHoverName())
                    : Component.translatable("commands.apoc_raid.loot.hand_marked", stack.getHoverName(), shown), true);
            return 1;
        }
        Looked looked = looked(source);
        List<BlockEntity> entities = new ArrayList<>();
        for (BlockPos pos : looked.blocks()) {
            BlockEntity entity = looked.level().getBlockEntity(pos);
            if (entity != null) entities.add(entity);
        }
        if (entities.isEmpty()) throw NO_BLOCK_ENTITY.create(looked.state().getBlock().getName());
        entities.forEach(entity -> LootMarks.set(entity, marks));
        BlockPos at = looked.pos();
        source.sendSuccess(() -> shown == null ? Component.translatable("commands.apoc_raid.loot.cleared", at.toShortString())
                : Component.translatable("commands.apoc_raid.loot.marked", at.toShortString(), shown), true);
        return entities.size();
    }

    private static int show(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack source = c.getSource();
        Looked looked = looked(source);
        ServerLevel level = looked.level();
        BlockPos main = looked.blocks().isEmpty() ? looked.pos() : looked.blocks().getFirst();
        LootMarks marks = LootMarks.first(level, looked.blocks());
        Optional<ContainerType> kind = ContainerTypes.get(looked.kind());
        boolean searchable = looked.state().getBlock() instanceof SearchContainerBlock || SearchableBlocks.kindAt(level, looked.pos(), looked.state()).isPresent();
        source.sendSuccess(() -> Component.translatable("commands.apoc_raid.loot.show", ContainerType.name(looked.kind()), looked.kind().toString(),
                main.toShortString(), Component.translatable(searchable ? "commands.apoc_raid.loot.searchable" : "commands.apoc_raid.loot.not_here"),
                marks.describe(level, main)), false);
        if (kind.isEmpty()) return 1;
        LootByValue.Budget budget = LootByValue.Budget.of(level, main, kind.get(), RegionQuery.get().at(level, main).tier(), marks);
        Component lock = budget.lockMarked() ? LootMarks.lockName(marks.lock().flatMap(LootMarks.Lock::category))
                : Component.translatable("apoc_raid.loot_marks.auto", LootMarks.lockName(LootValues.best(budget.locks())));
        Component structure = budget.placed().structure().<Component>map(id -> Component.literal(id.toString()))
                .orElseGet(() -> Component.translatable(TownQuery.get().isTown(level, main) ? "commands.apoc_raid.loot.town" : "commands.apoc_raid.loot.no_structure"));
        source.sendSuccess(() -> Component.translatable("commands.apoc_raid.loot.budget", LootMarks.number(budget.base()), lock, LootMarks.number(budget.lock()),
                structure, LootMarks.number(budget.placed().place().value()), LootMarks.number(budget.kind()), LootMarks.number(budget.danger()),
                budget.tier(), LootMarks.number(budget.tierTerm()), LootMarks.number(budget.total())), false);
        return Math.max(1, (int) Math.round(budget.total()));
    }
}
