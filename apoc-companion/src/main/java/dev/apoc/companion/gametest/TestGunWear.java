package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.GunWear;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * apoc-guns' wear, as far as her mending her armour asks it (lib 1.34.0), for her GameTests (which run without it): a
 * piece wears once {@link #worn} has made it so; leather gives one back {@link #LEATHER} at once, as apoc-guns' GameTest
 * data has it; a brush is the repair kit, a hundredth a point, {@link #EVERY} ticks each, spending only what it mends. One
 * not a player's own repairs cost what it can have again {@link #LOSS} of what they give, as apoc-guns' by default. And
 * jams (lib 1.35.0): a gun is jammed once {@link #jam} has made it so; clearing it takes {@link #CLEARING} ticks, as
 * apoc-guns' does, and gives back an arrow (the stand-in guns' round) into what she carries, or at her feet. Only without
 * apoc-guns; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestGunWear implements GunWear {
    private static final String LEFT = "gametest_left", MOST = "gametest_most", JAMMED = "gametest_jammed";
    static final double LOSS = 0.25, LEATHER = 0.25, BIT = 0.01;
    static final int EVERY = 3, CLEARING = 30;

    private TestGunWear() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_guns")) ApocServices.provide(GunWear.KEY, new TestGunWear(), ApocCompanion.MODID);
    }

    /** Makes {@code stack} a piece that wears, with {@code left} of what a new one has, and {@code most} it can have again. */
    static ItemStack worn(ItemStack stack, double left, double most) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putDouble(LEFT, left);
            tag.putDouble(MOST, most);
        });
        return stack;
    }

    /** Jams {@code gun}, as apoc-guns does at a shot. */
    static void jam(ItemStack gun) {
        CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putBoolean(JAMMED, true));
    }

    private static CompoundTag data(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    @Override
    public boolean wears(ItemStack stack) {
        return data(stack).contains(LEFT);
    }

    @Override
    public double left(ItemStack stack) {
        return wears(stack) ? data(stack).getDouble(LEFT) : 1;
    }

    @Override
    public double most(ItemStack stack) {
        return wears(stack) ? data(stack).getDouble(MOST) : 1;
    }

    @Override
    public double repair(ItemStack stack, double amount, double loss) {
        double back = Math.min(amount, (most(stack) - left(stack)) / (1 + loss));
        if (!wears(stack) || back <= 0) return 0;
        worn(stack, left(stack) + back, most(stack) - loss * back);
        return back;
    }

    @Override
    public void wearTo(ItemStack stack, double left) {
        if (wears(stack) && left < left(stack)) worn(stack, left, most(stack));
    }

    @Override
    public @Nullable Repair planRepair(LivingEntity by, ItemStack with, ItemStack piece) {
        if (with.isEmpty() || !wears(piece)) return null;
        double room = (most(piece) - left(piece)) / (1 + LOSS);
        if (room < 1e-9) return null;
        if (with.is(Items.LEATHER)) return new Repair(Math.min(LEATHER, room), LEATHER, 0);
        if (!with.is(Items.BRUSH)) return null;
        int bits = Math.min(with.getMaxDamage() - with.getDamageValue(), bits(room));
        if (bits <= 0) return null;
        double gives = Math.min(room, bits * BIT);
        return new Repair(gives, gives, bits * EVERY);
    }

    @Override
    public double repairWith(LivingEntity by, ItemStack with, ItemStack piece) {
        Repair plan = planRepair(by, with, piece);
        if (plan == null) return 0;
        double given = repair(piece, plan.gives(), LOSS);
        if (given <= 0) return 0;
        if (with.is(Items.BRUSH)) with.hurtAndBreak(bits(given), (ServerLevel) by.level(), null, item -> {});
        else with.shrink(1);
        return given;
    }

    @Override
    public boolean jammed(ItemStack gun) {
        return data(gun).getBoolean(JAMMED);
    }

    @Override
    public int clearTicks() {
        return CLEARING;
    }

    @Override
    public boolean clearJam(LivingEntity by, ItemStack gun, IItemHandler into) {
        if (by instanceof Player || !jammed(gun)) return false;
        CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.remove(JAMMED));
        ItemStack rest = ItemHandlerHelper.insertItemStacked(into, new ItemStack(Items.ARROW), false);
        if (!rest.isEmpty()) by.spawnAtLocation(rest);
        return true;
    }

    private static int bits(double share) {
        return (int) Math.ceil(share / BIT - 1e-6);
    }
}
