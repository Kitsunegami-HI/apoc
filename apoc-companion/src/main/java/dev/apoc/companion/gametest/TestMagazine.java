package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * A gun with a magazine, for the GameTests (which run without TaCZ, whose guns hold many rounds; a crossbow holds one): a
 * bow marked with a class ({@link TestWeapons}) and as this, firing arrows as a crossbow does, {@link #SIZE} to a
 * magazine, loaded from the arrows she carries. So a burst is more than one round, and a reload comes after a magazine.
 * Not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestMagazine implements Firearm {
    private static final String MARK = "apoc_companion_test_magazine", ROUNDS = "rounds", TAKES = "takes";
    static final int SIZE = 8, RELOAD = 30;
    private static final TestMagazine GUN = new TestMagazine();

    private TestMagazine() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        Firearms.register(TestMagazine::of);
        // What is in one wherever it lies (her sidearm in her pack, say), as the brain asks of a gun.
        dev.apoc.companion.brain.Guns.register(stack -> of(stack) != null ? rounds(stack) : null);
    }

    private static @Nullable Firearm of(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return stack.is(Items.BOW) && data != null && data.contains(MARK) ? GUN : null;
    }

    /** One of these, of the class {@code kind}, empty. */
    static ItemStack of(WeaponClass kind) {
        ItemStack stack = new ItemStack(Items.BOW);
        stack.set(DataComponents.CUSTOM_DATA, TestWeapons.of(kind).get(DataComponents.CUSTOM_DATA));
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putBoolean(MARK, true);
            tag.putInt(ROUNDS, 0);
        });
        return stack;
    }

    /** One of these, of the class {@code kind}, full. */
    public static ItemStack loaded(WeaponClass kind) {
        ItemStack stack = of(kind);
        rounds(stack, SIZE);
        return stack;
    }

    /** One of these, of the class {@code kind}, with {@code n} rounds in it. */
    static ItemStack holding(WeaponClass kind, int n) {
        ItemStack stack = of(kind);
        rounds(stack, n);
        return stack;
    }

    /** An empty one, of the class {@code kind}, that takes {@code ticks} to reload: a rifle takes longer than {@link #RELOAD}. */
    static ItemStack slow(WeaponClass kind, int ticks) {
        ItemStack stack = of(kind);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(TAKES, ticks));
        return stack;
    }

    static int rounds(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null ? 0 : data.copyTag().getInt(ROUNDS);
    }

    static void rounds(ItemStack stack, int n) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(ROUNDS, n));
    }

    @Override
    public boolean loaded(Mob by) {
        return rounds(by.getMainHandItem()) > 0;
    }

    @Override
    public boolean fire(Mob by, Vec3 aim, double distance) {
        ItemStack gun = by.getMainHandItem();
        int left = rounds(gun);
        if (left <= 0) return false;
        Arrow arrow = new Arrow(by.level(), by, new ItemStack(Items.ARROW), null);
        arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        arrow.shoot(aim.x, aim.y + distance * 0.0025, aim.z, 3.15F, 0);
        by.level().addFreshEntity(arrow);
        rounds(gun, left - 1);
        return true;
    }

    @Override
    public int reload(Mob by) {
        CustomData data = by.getMainHandItem().get(DataComponents.CUSTOM_DATA);
        return data != null && data.contains(TAKES) ? data.copyTag().getInt(TAKES) : RELOAD;
    }

    @Override
    public void load(Mob by) {
        rounds(by.getMainHandItem(), SIZE);
    }

    @Override
    public int load(Mob by, IItemHandler from) {
        int want = SIZE - rounds(by.getMainHandItem()), got = 0;
        for (int i = 0; i < from.getSlots() && got < want; i++) {
            if (from.getStackInSlot(i).is(Items.ARROW)) got += from.extractItem(i, want - got, false).getCount();
        }
        rounds(by.getMainHandItem(), rounds(by.getMainHandItem()) + got);
        return got;
    }

    @Override
    public boolean hasRounds(Mob by, IItemHandler from) {
        for (int i = 0; i < from.getSlots(); i++) if (from.getStackInSlot(i).is(Items.ARROW)) return true;
        return false;
    }

    @Override
    public int loadsPerMagazine() {
        return 1;
    }

    @Override
    public int magazineRounds(Mob by) {
        return SIZE;
    }
}
