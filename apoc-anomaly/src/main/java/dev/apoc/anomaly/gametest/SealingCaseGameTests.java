package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.anomaly.relic.SealingCaseItem;
import dev.apoc.lib.data.Contents;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 封印匣, as it is worked in an inventory. That nothing works from inside it, each relic's own test looks at. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
public final class SealingCaseGameTests {
    private static final String ROOM = "gametest/field";
    private static final int A = InventoryMenu.INV_SLOT_START, B = A + 1, C = A + 2, LEFT = 0, RIGHT = 1;

    private static ItemStack box() {
        return new ItemStack(RelicItems.SEALING_CASE.get());
    }

    private static ItemStack relic() {
        return new ItemStack(RelicItems.THUNDER_CORE.get());
    }

    private static String said(GameTestHelper h, ItemStack box) {
        return box.getTooltipLines(Item.TooltipContext.of(h.getLevel()), null, TooltipFlag.NORMAL).stream().map(line -> line.getContents().toString()).toList().toString();
    }

    private static boolean holds(ItemStack box) {
        return box.is(RelicItems.SEALING_CASE) && box.getCount() == 1 && SealingCaseItem.inside(box).is(RelicItems.THUNDER_CORE);
    }

    private static boolean empty(ItemStack box) {
        return box.is(RelicItems.SEALING_CASE) && SealingCaseItem.inside(box).isEmpty();
    }

    /** Both ways round: the relic taken to the case, and the case to the relic; and out again by the other button. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_case_clicks")
    public static void itIsWorkedByClicks(GameTestHelper h) {
        var p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        AbstractContainerMenu menu = p.inventoryMenu;
        menu.getSlot(A).set(box());
        menu.setCarried(relic());
        menu.clicked(A, LEFT, ClickType.PICKUP, p);
        h.assertTrue(holds(menu.getSlot(A).getItem()) && menu.getCarried().isEmpty(), "a relic put in: " + menu.getSlot(A).getItem() + ", in hand " + menu.getCarried());
        menu.clicked(A, RIGHT, ClickType.PICKUP, p);
        h.assertTrue(empty(menu.getSlot(A).getItem()) && menu.getCarried().is(RelicItems.THUNDER_CORE), "taken out: " + menu.getCarried());
        menu.clicked(B, LEFT, ClickType.PICKUP, p);
        menu.clicked(A, LEFT, ClickType.PICKUP, p);
        h.assertTrue(empty(menu.getCarried()) && menu.getSlot(A).getItem().isEmpty(), "the case taken up: " + menu.getCarried());
        menu.clicked(B, LEFT, ClickType.PICKUP, p);
        h.assertTrue(holds(menu.getCarried()) && menu.getSlot(B).getItem().isEmpty(), "taken in from a slot: " + menu.getCarried());
        menu.clicked(C, RIGHT, ClickType.PICKUP, p);
        h.assertTrue(empty(menu.getCarried()) && menu.getSlot(C).getItem().is(RelicItems.THUNDER_CORE), "left in a slot: " + menu.getSlot(C).getItem());
        menu.clicked(C, LEFT, ClickType.PICKUP, p);
        menu.clicked(A, LEFT, ClickType.PICKUP, p);
        h.assertTrue(holds(menu.getSlot(A).getItem()) && menu.getCarried().isEmpty(), "a full one put down: " + menu.getSlot(A).getItem());
        TestPlayers.leave(p);
        h.succeed();
    }

    /** One relic, and nothing else: not a second one, no case in a case, nothing that is no relic. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_case_takes")
    public static void itTakesOneRelic(GameTestHelper h) {
        ItemStack box = box();
        h.assertTrue(!SealingCaseItem.seal(box, box()) && !SealingCaseItem.seal(box, new ItemStack(Items.DIAMOND)) && !SealingCaseItem.seal(box, new ItemStack(RelicItems.BOLT.get())), "it takes what is no relic");
        h.assertTrue(SealingCaseItem.seal(box, relic()) && !SealingCaseItem.seal(box, relic()) && holds(box), "one, and one only");
        h.assertTrue(!SealingCaseItem.seal(box(), box), "a full one goes into another");
        String says = said(h, box);
        h.assertTrue(says.contains("sealing_case.inside") && says.contains("thunder_core") && said(h, box()).contains("sealing_case.empty"), "it does not say what is in it: " + says);
        var p = TestPlayers.join(h, new Vec3(3.5, 2, 3.5));
        AbstractContainerMenu menu = p.inventoryMenu;
        menu.getSlot(A).set(box.copy());
        menu.setCarried(new ItemStack(RelicItems.ZERO_CRYSTAL.get()));
        menu.clicked(A, LEFT, ClickType.PICKUP, p);
        h.assertTrue(holds(menu.getCarried()) && menu.getSlot(A).getItem().is(RelicItems.ZERO_CRYSTAL), "a full one and another relic change places: " + menu.getCarried());
        TestPlayers.leave(p);
        // Whoever buys it or insures it is told that there is something in it.
        ItemStack emptied = box.copy();
        Contents.clear(emptied);
        h.assertTrue(Contents.of(box).toList().size() == 1 && Contents.any(box) && !Contents.any(box()) && empty(emptied), "what is in it is not known: " + Contents.of(box).toList());
        // What is in it is saved with it, and is no inventory for others to look into, which would keep it out of a backpack.
        ItemStack again = ItemStack.parseOptional(h.getLevel().registryAccess(), (net.minecraft.nbt.CompoundTag) box.save(h.getLevel().registryAccess()));
        h.assertTrue(holds(again), "saved and read: " + again);
        h.assertTrue(again.getCapability(Capabilities.ItemHandler.ITEM) == null && !again.has(net.minecraft.core.component.DataComponents.CONTAINER) && !again.has(net.minecraft.core.component.DataComponents.BUNDLE_CONTENTS), "it is a container");
        h.succeed();
    }

    /** Broken where it lies, it leaves what was in it. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_case_broken")
    public static void brokenItLeavesTheRelic(GameTestHelper h) {
        ItemStack box = box();
        SealingCaseItem.seal(box, relic());
        Vec3 at = h.absoluteVec(new Vec3(8.5, 2, 8.5));
        ItemEntity lies = new ItemEntity(h.getLevel(), at.x, at.y, at.z, box, 0, 0, 0);
        h.getLevel().addFreshEntity(lies);
        lies.hurt(h.getLevel().damageSources().generic(), 100);
        h.assertTrue(lies.isRemoved(), "it is not broken");
        List<ItemEntity> left = h.getLevel().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(at, 3, 3, 3), e -> e.isAlive());
        h.assertTrue(left.size() == 1 && left.getFirst().getItem().is(RelicItems.THUNDER_CORE), "left: " + left);
        left.forEach(ItemEntity::discard);
        h.succeed();
    }
}
