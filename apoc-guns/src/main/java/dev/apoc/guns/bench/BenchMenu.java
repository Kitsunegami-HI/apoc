package dev.apoc.guns.bench;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.resource.index.CommonAmmoIndex;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * A reloading bench in use: what of a box of rounds goes in its four slots, which rounds it is to be, in which calibre,
 * and the lever. What is in the slots is used up when the last stroke is done, and is its owner's again if they leave.
 */
@EventBusSubscriber(modid = ApocGuns.MODID)
public final class BenchMenu extends AbstractContainerMenu {
    /** A calibre, and how many a box of it is. */
    public record Box(ResourceLocation ammo, int count) {
        static final StreamCodec<RegistryFriendlyByteBuf, Box> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Box::ammo,
                ByteBufCodecs.VAR_INT, Box::count,
                Box::new);
    }

    /** What can be pressed here: a round, in some calibres, all of them of the same parts. @param open whether by whoever is at it */
    public record Choice(Optional<ResourceLocation> round, List<Pressing.Part> parts, List<Box> boxes, boolean open) {
        static final StreamCodec<RegistryFriendlyByteBuf, Choice> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Choice::round,
                Pressing.Part.STREAM_CODEC.apply(ByteBufCodecs.list()), Choice::parts,
                Box.STREAM_CODEC.apply(ByteBufCodecs.list()), Choice::boxes,
                ByteBufCodecs.BOOL, Choice::open,
                Choice::new);
    }

    /** A round in a calibre. */
    public record Make(Choice of, Box box) {}

    /** A round, in all the calibres it can be pressed in here. */
    public record Kind(Optional<ResourceLocation> round, List<Make> makes) {
        /** Whether any of them is open. */
        public boolean open() {
            return makes.stream().anyMatch(make -> make.of.open);
        }
    }

    static final StreamCodec<RegistryFriendlyByteBuf, List<Choice>> CHOICES = Choice.STREAM_CODEC.apply(ByteBufCodecs.list());

    /** The buttons: the lever held and let go; a round, by its place among the kinds; a calibre, by its place among that round's. */
    public static final int HOLD = 0, LET_GO = 1, ROUND = 1000, CALIBRE = 2000;
    public static final ResourceLocation ACTION = ApocGuns.id("press");
    public static final int SLOT = 18, WIDTH = 334, HEIGHT = 174, PARTS_X = 197, PARTS_Y = 1, PARTS_STEP = 26, INVENTORY_X = 1, INVENTORY_Y = 98;
    private static final ResourceKey<DamageType> PRIMER = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("primer"));
    private static final float PRIMER_DAMAGE = 6;

    private final List<Kind> kinds;
    private final Block block;
    private final ContainerLevelAccess access;
    private final SimpleContainer parts = new SimpleContainer(Lever.STROKES);
    private final Lever press = new Lever();
    private boolean pulled;
    /** What the client is told: the round and the calibre chosen, -1 for none; the stroke, how far down it is, and how many were done well. */
    private final DataSlot round = addDataSlot(DataSlot.standalone()), calibre = addDataSlot(DataSlot.standalone()), stroke = addDataSlot(DataSlot.standalone()),
            at = addDataSlot(DataSlot.standalone()), well = addDataSlot(DataSlot.standalone());

    public BenchMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, inventory, CHOICES.decode(data), Blocks.AIR, ContainerLevelAccess.NULL);
    }

    public BenchMenu(int id, Inventory inventory, List<Choice> choices, Block block, ContainerLevelAccess access) {
        super(ApocGuns.BENCH_MENU.get(), id);
        Map<Optional<ResourceLocation>, List<Make>> makes = new LinkedHashMap<>();
        for (Choice choice : choices) for (Box box : choice.boxes) makes.computeIfAbsent(choice.round, round -> new ArrayList<>()).add(new Make(choice, box));
        kinds = makes.entrySet().stream().map(kind -> new Kind(kind.getKey(), kind.getValue())).toList();
        this.block = block;
        this.access = access;
        round.set(-1);
        calibre.set(-1);
        for (int i = 0; i < Lever.STROKES; i++) {
            int part = i;
            addSlot(new Slot(parts, i, PARTS_X + PARTS_STEP * i, PARTS_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    Stream<Make> makes = make() != null ? Stream.of(make()) : kind() != null ? kind().makes.stream() : kinds.stream().flatMap(kind -> kind.makes.stream());
                    return makes.anyMatch(make -> make.of.parts.get(part).of().test(stack));
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, 9 + x + row * 9, INVENTORY_X + x * SLOT, INVENTORY_Y + row * SLOT));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, INVENTORY_X + x * SLOT, INVENTORY_Y + 3 * SLOT + 4));
    }

    /** What {@code player} may press at a bench of {@code tier}: the ordinary ones first, in TaCZ's order of calibres. */
    public static List<Choice> choices(ServerPlayer player, Tier tier) {
        List<ResourceLocation> calibres = TimelessAPI.getAllCommonAmmoIndex().stream()
                .sorted(Comparator.comparingInt((Map.Entry<ResourceLocation, CommonAmmoIndex> ammo) -> ammo.getValue().getSort()).thenComparing(Map.Entry::getKey)).map(Map.Entry::getKey).toList();
        return Pressing.LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).filter(pressing -> tier.does(pressing.bench()))
                .map(pressing -> new Choice(pressing.round(), pressing.parts(),
                        calibres.stream().filter(pressing::madeIn).map(ammo -> new Box(ammo, pressing.box(ammo))).toList(), pressing.openTo(player)))
                .filter(choice -> !choice.boxes.isEmpty())
                .sorted(Comparator.comparing((Choice choice) -> choice.round.map(ResourceLocation::toString).orElse("")).thenComparing(choice -> calibres.indexOf(choice.boxes.getFirst().ammo))).toList();
    }

    public static void open(ServerPlayer player, BlockPos at, ReloadingBenchBlock bench) {
        List<Choice> choices = choices(player, bench.tier());
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new BenchMenu(id, inventory, choices, bench, ContainerLevelAccess.create(player.level(), at)),
                bench.getName()), data -> CHOICES.encode(data, choices));
    }

    // --- what is on it

    public List<Kind> kinds() {
        return kinds;
    }

    /** The round chosen; null for none yet. */
    public Kind kind() {
        return round.get() >= 0 && round.get() < kinds.size() ? kinds.get(round.get()) : null;
    }

    /** The round and the calibre chosen; null if either is not yet. */
    public Make make() {
        Kind kind = kind();
        return kind != null && calibre.get() >= 0 && calibre.get() < kind.makes.size() ? kind.makes.get(calibre.get()) : null;
    }

    public int stroke() {
        return stroke.get();
    }

    /** How far down the lever is, of {@link Lever#LENGTH}. */
    public int at() {
        return at.get();
    }

    public int well() {
        return well.get();
    }

    /** Whether there is all it takes of a box on it. */
    public boolean ready() {
        Make make = make();
        if (make == null || !make.of.open) return false;
        for (int i = 0; i < Lever.STROKES; i++) if (!make.of.parts.get(i).in(parts.getItem(i))) return false;
        return true;
    }

    // --- the lever

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!PlayerActionEvent.allowed(player, ACTION)) {
            press.reset();
            tell();
            return false;
        }
        if (button == LET_GO) {
            if (!ready()) press.reset(); // something was taken away since the last tick
            result((ServerPlayer) player, press.letGo(make() != null && make().of.parts.get(Lever.PRIMER).count() > 0));
        } else if (button == HOLD) {
            if (ready()) press.hold();
        } else if (button >= CALIBRE) {
            calibre.set(button - CALIBRE);
            press.reset();
        } else if (button >= ROUND) {
            round.set(button - ROUND);
            calibre.set(-1);
            press.reset();
        } else {
            return false;
        }
        tell();
        return true;
    }

    @SubscribeEvent
    static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.containerMenu instanceof BenchMenu menu) menu.tick(player);
    }

    /** A tick of {@code player}'s, who is at it. */
    public void tick(ServerPlayer player) {
        if (!ready()) press.reset();
        result(player, press.tick());
        tell();
    }

    private void tell() {
        stroke.set(press.stroke());
        at.set(press.at());
        well.set(press.well());
        show(press.held());
    }

    /** Has all near see its lever pulled, or let go. */
    private void show(boolean pulled) {
        if (this.pulled == pulled) return;
        this.pulled = pulled;
        access.execute((level, at) -> level.blockEvent(at, block, BenchBlockEntity.PULLED, pulled ? 1 : 0));
    }

    private void result(ServerPlayer player, Lever.Result result) {
        if (result == Lever.Result.NONE) return;
        if (result == Lever.Result.BANG) {
            bang(player);
            return;
        }
        sound(player, SOUNDS.get(press.stroke() - 1), 0.8F, 1);
        if (result == Lever.Result.WELL) sound(player, SoundEvents.NOTE_BLOCK_BELL.value(), 0.5F, 1 + 0.15F * press.well());
        if (press.done()) finish(player);
    }

    private static final List<SoundEvent> SOUNDS = List.of(SoundEvents.COPPER_PLACE, SoundEvents.TRIPWIRE_CLICK_ON, SoundEvents.SAND_PLACE, SoundEvents.PISTON_EXTEND);

    private void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        access.execute((level, at) -> level.playSound(null, at, sound, SoundSource.BLOCKS, volume, pitch));
    }

    private void finish(ServerPlayer player) {
        Make make = make();
        for (int i = 0; i < Lever.STROKES; i++) parts.removeItem(i, make.of.parts.get(i).count());
        Round round = new Round(make.of.round, Optional.of(player.getGameProfile().getName()));
        ItemStack most = Loads.ammunition(make.box.ammo, round, 1);
        for (int left = Lever.made(make.box.count, press.well()); left > 0; left -= most.getMaxStackSize()) {
            player.getInventory().placeItemBackInInventory(most.copyWithCount(Math.min(left, most.getMaxStackSize())));
        }
        press.reset();
    }

    /** The primer goes off, in the hand that is at it. */
    private void bang(ServerPlayer player) {
        parts.removeItem(Lever.PRIMER, make().of.parts.get(Lever.PRIMER).count());
        ServerLevel level = player.serverLevel();
        Vec3 right = Vec3.directionFromRotation(0, player.yBodyRot + 90), hand = player.position().add(0, player.getBbHeight() * 0.6, 0).add(right.scale(0.6));
        sound(player, SoundEvents.FIREWORK_ROCKET_BLAST, 1.2F, 0.8F);
        level.sendParticles(ParticleTypes.FLASH, hand.x, hand.y, hand.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.SMOKE, hand.x, hand.y, hand.z, 12, 0.1, 0.1, 0.1, 0.02);
        // Something to strike the arm, for whoever tells one part of the body from another by where it was struck.
        Marker splinter = new Marker(EntityType.MARKER, level);
        splinter.setPos(hand);
        splinter.setDeltaMovement(right.scale(-0.5));
        player.hurt(new DamageSource(level.registryAccess().holderOrThrow(PRIMER), splinter, null), PRIMER_DAMAGE);
    }

    // --- as any menu

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), was = stack.copy();
        if (!(index < Lever.STROKES ? moveItemStackTo(stack, Lever.STROKES, slots.size(), true) : moveItemStackTo(stack, 0, Lever.STROKES, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return was;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, block);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!(player instanceof ServerPlayer)) return;
        clearContainer(player, parts);
        show(false);
    }

    @SubscribeEvent
    static void addLoaders(AddReloadListenerEvent event) {
        event.addListener(Pressing.LOADER);
        event.addListener(Pressing.BOXES);
    }
}
