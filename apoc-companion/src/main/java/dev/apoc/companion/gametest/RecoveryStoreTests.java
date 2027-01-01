package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.compat.ark.RecoveryStore;
import dev.apoc.companion.rescue.Fallen;
import dev.apoc.companion.rescue.Recovery;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

@PrefixGameTestTemplate(false)
public final class RecoveryStoreTests {
    private static int count(IItemHandler inv, Item item) {
        int n = 0;
        for (int i = 0; i < inv.getSlots(); i++) if (inv.getStackInSlot(i).is(item)) n += inv.getStackInSlot(i).getCount();
        return n;
    }

    // GameTest has no Ark dimension. Exercise its real warehouse at the confirmed-arrival boundary.
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "reserve_warehouse")
    public static void aFullWarehouseDefersTheRemainderWithoutCopyingThePack(GameTestHelper h) {
        var p = Squaddies.player(h, 20.5, 20.5, 0);
        var c = Squaddies.companion(h, 18.5, 18.5, p, "reserve_medic", WeaponClass.NONE);
        try {
            var store = RecoveryStore.warehouse(p);
            h.assertTrue(store != null, "warehouse handler missing");
            for (int i = 0; i < store.getSlots(); i++) store.insertItem(i, new ItemStack(Items.COBBLESTONE, 64), false);
            c.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            c.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            Gear.of(c).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
            h.assertTrue(Carried.put(c, new ItemStack(Items.DIAMOND, 11)).isEmpty(), "test bag");
            h.assertTrue(Fallen.leave(c, p.getUUID()), "no remains");
            var body = h.getLevel().getEntitiesOfClass(Fallen.class, c.getBoundingBox().inflate(3)).getFirst();
            Recovery.returnKit(p, body);
            h.assertTrue(body.isRemoved() && Recovery.deposit(p) == 4, "lost overflow");
            for (int i = 0; i < store.getSlots(); i++) store.extractItem(i, 64, false);
            h.assertTrue(Recovery.deposit(p) == 0, "waiting despite room");
            Recovery.returnKit(p, body);
            h.assertTrue(Recovery.deposit(p) == 0 && count(store, Items.DIAMOND) == 11
                    && count(store, Items.IRON_HELMET) == 1 && count(store, Items.IRON_SWORD) == 1
                    && count(store, ApocGear.DAYPACK.get()) == 1, "lost or duplicated equipment");
        } finally { c.discard(); Squaddies.leave(p); }
        h.succeed();
    }
}
