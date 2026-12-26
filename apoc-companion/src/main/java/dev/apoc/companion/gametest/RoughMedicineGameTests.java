package dev.apoc.companion.gametest;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.hub.Arms;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.MedicalApi;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Cross-mod check with apoc-medical and apoc-raid: what a desperate player shuts a wound with (powder, tape, wool, a belt,
 * spirits, snow; the lead, 2026-12-26) is no medicine to her. Bleeding, with all of it on her, she uses none of it on
 * herself or on her owner; given a bandage she does.
 */
@PrefixGameTestTemplate(false)
public final class RoughMedicineGameTests {
    private static final List<String> THINGS = List.of("minecraft:gunpowder", "minecraft:flint_and_steel", "minecraft:lead", "minecraft:snowball", "minecraft:white_wool",
            "minecraft:red_carpet", "apoc_raid:military_powder", "apoc_raid:duct_tape", "apoc_raid:drive_belt", "apoc_raid:latex_tubing", "apoc_raid:medical_alcohol",
            "apoc_raid:moonshine");

    private RoughMedicineGameTests() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow(() -> new IllegalStateException("no " + id));
    }

    private static void bleed(LivingEntity who) {
        for (String wound : List.of("light_bleed", "burn")) MedicalApi.get().injure(who, ResourceLocation.parse("apoc_medical:" + wound), 1, null);
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "rough_medicine", timeoutTicks = 800)
    public static void sheKeepsHerPowder(GameTestHelper h) {
        ServerPlayer owner = Squaddies.player(h, 20.5, 20.5, 0);
        CompanionEntity her = Squaddies.companion(h, 18.5, 18.5, owner, "kotoba", WeaponClass.RIFLE);
        // Room for the lot.
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.CAMPER_PACK.toStack());
        List<ItemStack> things = new ArrayList<>();
        for (String id : THINGS) {
            ItemStack stack = new ItemStack(item(id));
            things.add(stack);
            h.assertTrue(Carried.put(her, stack.copy()).isEmpty(), "no room for " + id);
        }
        bleed(her);
        bleed(owner);
        ItemStack bandage = new ItemStack(item("apoc_medical:bandage"));
        MedicalApi api = MedicalApi.get();
        h.assertTrue(api.plan(her, bandage) != null && api.plan(her, owner, bandage) != null, "she is not bleeding, or not his to treat");
        for (ItemStack stack : things) {
            h.assertTrue(api.plan(her, stack) == null && api.plan(her, owner, stack) == null && !api.stopsBleeding(her, owner, stack), "she would use " + stack);
            h.assertFalse(stack.is(Arms.MEDICINE), stack + " counts as her medicine");
        }
        h.assertTrue(Arms.medicine(her) == 0 && bandage.is(Arms.MEDICINE), "medicine on her: " + Arms.medicine(her));
        h.startSequence().thenIdle(300).thenExecute(() -> {
            for (ItemStack stack : things) h.assertTrue(count(her, stack.getItem()) == 1, "gone: " + stack);
            h.assertTrue(api.plan(her, bandage) != null, "she is no longer bleeding");
            Carried.put(her, bandage.copy());
        }).thenWaitUntil(() -> h.assertTrue(count(her, bandage.getItem()) == 0, "her bandage is not used"))
                .thenExecute(() -> {
                    for (ItemStack stack : things) h.assertTrue(count(her, stack.getItem()) == 1, "gone since: " + stack);
                    Squaddies.leave(owner);
                }).thenSucceed();
    }

    private static int count(CompanionEntity her, Item item) {
        var bag = Carried.of(her);
        int n = 0;
        for (int slot = 0; slot < bag.getSlots(); slot++) if (bag.getStackInSlot(slot).is(item)) n += bag.getStackInSlot(slot).getCount();
        return n;
    }
}
