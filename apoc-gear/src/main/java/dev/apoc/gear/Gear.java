package dev.apoc.gear;

import java.util.function.Supplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * What someone wears in apoc-gear's slots ({@link GearSlot}): an attachment, saved with them, sent to every client that
 * sees them (it is drawn on them) and to their own ({@link GearSync}). Death drops it ({@link Wearing}), but for
 * {@code keepInventory}.
 *
 * <p>What a rig or a backpack holds is on its stack; {@link #carrier} gives it live, written back to the stack at each
 * change and sent on like any change here.
 */
public final class Gear extends ItemStackHandler {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocGear.MODID);
    public static final Supplier<AttachmentType<Gear>> TYPE = ATTACHMENTS.register("gear",
            () -> AttachmentType.serializable(Gear::new).copyOnDeath().build());

    private final IAttachmentHolder holder;
    @Nullable
    private CarrierInventory rig;
    @Nullable
    private CarrierInventory backpack;

    public Gear(IAttachmentHolder holder) {
        super(GearSlot.values().length);
        this.holder = holder;
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static Gear of(LivingEntity wearer) {
        return wearer.getData(TYPE);
    }

    public ItemStack get(GearSlot slot) {
        return getStackInSlot(slot.ordinal());
    }

    public void set(GearSlot slot, ItemStack stack) {
        setStackInSlot(slot.ordinal(), stack);
    }

    /** Takes what is in {@code slot} out of it. */
    public ItemStack take(GearSlot slot) {
        ItemStack stack = get(slot);
        if (!stack.isEmpty()) set(slot, ItemStack.EMPTY);
        return stack;
    }

    /** What the rig or backpack worn holds, live; null without one. */
    public @Nullable CarrierInventory carrier(Carrier.Kind kind) {
        ItemStack stack = get(GearSlot.of(kind));
        Carrier carrier = Carrier.of(stack);
        if (carrier == null || carrier.kind() != kind) return null;
        CarrierInventory held = kind == Carrier.Kind.RIG ? rig : backpack;
        if (held == null || held.carrier() != stack || held.getSlots() != carrier.slots()) {
            held = new CarrierInventory(stack, this::changed);
            if (kind == Carrier.Kind.RIG) rig = held;
            else backpack = held;
        }
        return held;
    }

    /** Writes back what was changed in place in the rig and the backpack worn (see {@link CarrierInventory#flush}). */
    public void flush() {
        if (rig != null && rig.carrier() == get(GearSlot.RIG)) rig.flush();
        if (backpack != null && backpack.carrier() == get(GearSlot.BACKPACK)) backpack.flush();
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        flush();
        super.setStackInSlot(slot, stack);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (!simulate) flush();
        return super.extractItem(slot, amount, simulate);
    }

    @Override
    public net.minecraft.nbt.CompoundTag serializeNBT(net.minecraft.core.HolderLookup.Provider provider) {
        flush();
        return super.serializeNBT(provider);
    }

    /** How many slots the rig or backpack worn has; 0 without one. */
    public int slots(Carrier.Kind kind) {
        CarrierInventory held = carrier(kind);
        return held == null ? 0 : held.getSlots();
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return GearSlot.values()[slot].accepts(stack);
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    protected void onContentsChanged(int slot) {
        changed();
    }

    /** Sends it on ({@link GearSync}), from the server. */
    public void changed() {
        if (holder instanceof LivingEntity wearer && !wearer.level().isClientSide) GearSync.send(wearer);
    }

    /** On a client: what the server sent. */
    void load(java.util.List<ItemStack> sent) {
        for (int i = 0; i < Math.min(sent.size(), stacks.size()); i++) stacks.set(i, sent.get(i));
    }
}
