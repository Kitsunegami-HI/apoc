package dev.apoc.optics.device;

import dev.apoc.optics.ApocOptics;
import java.util.function.Consumer;
import net.minecraft.world.item.ItemStack;

/** A device, be it a stack of its own or mounted on a helmet or a gun. */
public final class Devices {
    private Devices() {}

    /** The device that {@code stack} is, or has mounted on it; empty if there is none. To change it, {@link #change}. */
    public static ItemStack in(ItemStack stack) {
        Mounted mounted = stack.get(ApocOptics.MOUNTED);
        ItemStack device = mounted == null ? stack : mounted.device();
        return device.getItem() instanceof DeviceItem ? device : ItemStack.EMPTY;
    }

    /** Changes the device that {@code stack} is or has mounted on it. */
    public static void change(ItemStack stack, Consumer<ItemStack> how) {
        Mounted mounted = stack.get(ApocOptics.MOUNTED);
        ItemStack device = mounted == null ? stack : mounted.device().copy();
        how.accept(device);
        if (mounted != null) stack.set(ApocOptics.MOUNTED, new Mounted(device));
    }

    public static boolean on(ItemStack device) {
        return device.getOrDefault(ApocOptics.ON, false);
    }

    static void turn(ItemStack device, boolean on) {
        if (on) device.set(ApocOptics.ON, true);
        else device.remove(ApocOptics.ON);
    }

    /** How much of its charge it has left, 0–1. */
    public static float charge(ItemStack device) {
        return device.getOrDefault(ApocOptics.CHARGE, 1F);
    }

    static void charge(ItemStack device, float charge) {
        if (charge >= 1) device.remove(ApocOptics.CHARGE);
        else device.set(ApocOptics.CHARGE, charge);
    }
}
