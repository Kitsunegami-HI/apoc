package dev.apoc.guns.bench;

import com.tacz.guns.api.TimelessAPI;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    /** What can be pressed here, as its user sees it. @param open whether by them */
    public record Choice(Optional<ResourceLocation> round, List<Pressing.Part> parts, List<Box> boxes, boolean open) {
        static final StreamCodec<RegistryFriendlyByteBuf, Choice> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Choice::round,
                Pressing.Part.STREAM_CODEC.apply(ByteBufCodecs.list()), Choice::parts,
                Box.STREAM_CODEC.apply(ByteBufCodecs.list()), Choice::boxes,
                ByteBufCodecs.BOOL, Choice::open,
                Choice::new);
    }

    static final StreamCodec<RegistryFriendlyByteBuf, List<Choice>> CHOICES = Choice.STREAM_CODEC.apply(ByteBufCodecs.list());

    /** The buttons: the lever held and let go; a round, by its place among the choices; a calibre, by its place among the round's. */
    public static final int HOLD = 0, LET_GO = 1, ROUND = 1000, CALIBRE = 2000;
    public static final ResourceLocation ACTION = ApocGuns.id("press");
    public static final int SLOT = 18, WIDTH = 296, HEIGHT = 174, PARTS_X = 197, PARTS_Y = 1, PARTS_STEP = 26, INVENTORY_X = 1, INVENTORY_Y = 98;
    private static final ResourceKey<DamageType> PRIMER = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("primer"));
    private static final float PRIMER_DAMAGE = 4;

    private final List<Choice> choices;
    private final ContainerLevelAccess access;
    private final SimpleContainer parts = new SimpleContainer(Lever.STROKES);
    private final Lever press = new Lever();
    /** What the client is told: the round and the calibre chosen, -1 for none; the stroke, how far down it is, and how many were done well. */
    private final DataSlot round = addDataSlot(DataSlot.standalone()), calibre = addDataSlot(DataSlot.standalone()), stroke = addDataSlot(DataSlot.standalone()),
            at = addDataSlot(DataSlot.standalone()), well = addDataSlot(DataSlot.standalone());

    public BenchMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, inventory, CHOICES.decode(data), ContainerLevelAccess.NULL);
    }

    public BenchMenu(int id, Inventory inventory, List<Choice> choices, ContainerLevelAccess access) {
        super(ApocGuns.BENCH_MENU.get(), id);
        this.choices = choices;
        this.access = access;
        round.set(-1);
        calibre.set(-1);
        for (int i = 0; i < Lever.STROKES; i++) {
            int part = i;
            addSlot(new Slot(parts, i, PARTS_X + PARTS_STEP * i, PARTS_Y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return choice() == null ? BenchMenu.this.choices.stream().anyMatch(choice -> choice.parts.get(part).of().test(stack)) : choice().parts.get(part).of().test(stack);
                }
            });
        }
        for (int row = 0; row < 3; row++) for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, 9 + x + row * 9, INVENTORY_X + x * SLOT, INVENTORY_Y + row * SLOT));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inventory, x, INVENTORY_X + x * SLOT, INVENTORY_Y + 3 * SLOT + 4));
    }

    /** What {@code player} may press at a bench. */
    public static List<Choice> choices(ServerPlayer player) {
        List<ResourceLocation> calibres = TimelessAPI.getAllCommonAmmoIndex().stream().sorted(Comparator.comparingInt(ammo -> ammo.getValue().getSort())).map(Map.Entry::getKey).toList();
        return Pressing.LOADER.entries().entrySet().stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue)
                .map(pressing -> new Choice(pressing.round(), pressing.parts(),
                        calibres.stream().filter(pressing::madeIn).map(ammo -> new Box(ammo, Pressing.box(ammo))).toList(), pressing.openTo(player)))
                .filter(choice -> !choice.boxes.isEmpty()).toList();
    }

    public static void open(ServerPlayer player, BlockPos at) {
        List<Choice> choices = choices(player);
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new BenchMenu(id, inventory, choices, ContainerLevelAccess.create(player.level(), at)),
                ApocGuns.BENCH.get().getName()), data -> CHOICES.encode(data, choices));
    }

    // --- what is on it

    public List<Choice> choices() {
        return choices;
    }

    /** The round chosen; null for none yet. */
    public Choice choice() {
        return round.get() >= 0 && round.get() < choices.size() ? choices.get(round.get()) : null;
    }

    /** The calibre chosen; null for none yet. */
    public Box box() {
        Choice choice = choice();
        return choice != null && calibre.get() >= 0 && calibre.get() < choice.boxes.size() ? choice.boxes.get(calibre.get()) : null;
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
        Choice choice = choice();
        if (choice == null || !choice.open || box() == null) return false;
        for (int i = 0; i < Lever.STROKES; i++) if (!choice.parts.get(i).in(parts.getItem(i))) return false;
        return true;
    }

    // --- the lever

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button == LET_GO) {
            result((ServerPlayer) player, press.letGo());
        } else if (!PlayerActionEvent.allowed(player, ACTION)) {
            return false;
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
        Choice choice = choice();
        Box box = box();
        for (int i = 0; i < Lever.STROKES; i++) parts.removeItem(i, choice.parts.get(i).count());
        Round round = new Round(choice.round, Optional.of(player.getGameProfile().getName()));
        ItemStack most = Loads.ammunition(box.ammo, round, 1);
        for (int left = Lever.made(box.count, press.well()); left > 0; left -= most.getMaxStackSize()) {
            player.getInventory().placeItemBackInInventory(most.copyWithCount(Math.min(left, most.getMaxStackSize())));
        }
        press.reset();
    }

    /** The primer goes off, in the hand that is at it. */
    private void bang(ServerPlayer player) {
        parts.removeItem(Lever.PRIMER, choice().parts.get(Lever.PRIMER).count());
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
        return stillValid(access, player, ApocGuns.BENCH.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer) clearContainer(player, parts);
    }

    @SubscribeEvent
    static void addLoaders(AddReloadListenerEvent event) {
        event.addListener(Pressing.LOADER);
        event.addListener(Pressing.BOXES);
    }
}
