package dev.apoc.meme;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A batch belongs to the first bather to finish. Changing riders cannot refill or rename it. */
public final class Tub extends BlockEntity {
    public static final int CAPACITY = 5;
    public static final int CLEAR = 0x78CEEB;
    private int amount;
    private int rgb = CLEAR;
    private String owner = "";
    private boolean catBath;
    private Component companion;
    final CompanionBath guest = new CompanionBath();

    public Tub(BlockPos pos, BlockState state) {
        super(ApocMeme.TANK.get(), pos, state);
    }

    public int amount() { return amount; }
    public int color() { return rgb; }
    public boolean ready() { return amount > 0 && (catBath || companion != null || !owner.isEmpty()); }
    public float surface() { return (3.5f + 7f * amount / CAPACITY) / 16f; }

    boolean fill() {
        if (amount != 0) return false;
        amount = CAPACITY;
        sync();
        return true;
    }

    void infuse(String name, int color) {
        if (amount == 0 || ready() || name.isBlank()) return;
        rgb = color & 0xFFFFFF;
        owner = name;
        sync();
    }

    void infuseCompanion(Component name) {
        if (amount == 0 || ready()) return;
        companion = name.copy();
        rgb = BathBottle.COMPANION_COLOR;
        sync();
    }

    void infuseCat() {
        if (amount == 0 || ready()) return;
        catBath = true;
        rgb = BathBottle.CAT_COLOR;
        sync();
    }

    ItemStack draw() {
        if (!ready()) return ItemStack.EMPTY;
        ItemStack result = catBath ? ApocMeme.CAT_BOTTLE.toStack()
                : companion != null ? BathBottle.companion(companion) : BathBottle.make(owner, rgb);
        if (--amount == 0) {
            rgb = CLEAR;
            owner = "";
            catBath = false;
            companion = null;
            BathSeat.empty(this);
        }
        sync();
        return result;
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Doses", amount);
        tag.putString("Bather", owner);
        tag.putBoolean("CatBath", catBath);
        if (companion != null) tag.putString("Companion", Component.Serializer.toJson(companion, registries));
        tag.putInt("Color", rgb);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        amount = Math.clamp(tag.getInt("Doses"), 0, CAPACITY);
        owner = amount == 0 ? "" : tag.getString("Bather");
        catBath = amount > 0 && tag.getBoolean("CatBath");
        companion = amount > 0 && tag.contains("Companion") ? Component.Serializer.fromJson(tag.getString("Companion"), registries) : null;
        rgb = ready() ? tag.getInt("Color") & 0xFFFFFF : CLEAR;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveCustomOnly(registries); }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
