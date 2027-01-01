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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Cross-mod check with apoc-medical and apoc-raid: what a desperate player shuts a wound with (powder, tape, wool, a belt,
 * spirits, snow; the lead, 2026-12-26) is no medicine to her. Bleeding, with all of it on her, she uses none of it on
 * herself or on her owner; given a bandage she does. And in hand apoc-raid's things are still what they were.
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

    /** Use the actual terminal damage of the medical clock. Identical source, two different contracts. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "reserve_expiry")
    public static void onlyTheRegularIsHeldOnBleedOut(GameTestHelper h) {
        var owner = Squaddies.player(h, 20.5, 20.5, 0);
        var hires = dev.apoc.companion.recruit.Hires.of(owner.server);
        var reserve = Squaddies.companion(h, 18.5, 18.5, owner, "reserve_assault", WeaponClass.NONE);
        var regular = Squaddies.companion(h, 21.5, 18.5, owner, "kotoba", WeaponClass.NONE);
        dev.apoc.companion.squad.SquadConfig.permadeathForTests(false);
        try {
            var type = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                    ResourceLocation.parse("apoc_medical:bleed_out"));
            var source = new net.minecraft.world.damagesource.DamageSource(
                    owner.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE).getHolderOrThrow(type));
            for (var c : List.of(reserve, regular)) {
                dev.apoc.companion.recruit.Recruiting.join(c, owner.getUUID());
                c.hurt(source, Float.MAX_VALUE);
            }
            h.assertTrue(reserve.isDeadOrDying() && !MedicalApi.get().isHeld(reserve)
                    && hires.of(reserve.getUUID()).isEmpty(), "reserve survived the terminal damage");
            var remains = h.getLevel().getEntitiesOfClass(dev.apoc.companion.rescue.Fallen.class, reserve.getBoundingBox().inflate(2));
            h.assertTrue(remains.size() == 1 && remains.getFirst().limp() && MedicalApi.get().treatment(remains.getFirst()).isEmpty()
                    && !MedicalApi.get().isHeld(remains.getFirst()) && !MedicalApi.get().help(owner, remains.getFirst()), "treatable remains");
            remains.getFirst().discard();
            h.assertTrue(regular.isAlive() && MedicalApi.get().isHeld(regular) && regular.awaitingRescue()
                    && hires.of(regular.getUUID()).isPresent(), "lost a regular companion");
        } finally {
            dev.apoc.companion.squad.SquadConfig.permadeathForTests(null);
            for (var c : List.of(reserve, regular)) {
                hires.forget(c.getUUID());
                c.discard();
            }
            Squaddies.leave(owner);
        }
        h.succeed();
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

    /**
     * In a player's hand apoc-raid's are what they were, however he bleeds: the moonshine is drunk, the lighter is
     * flicked, or put down when sneaking, the rest do nothing; none treats him.
     */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "rough_medicine")
    public static void inHandTheyAreWhatTheyWere(GameTestHelper h) {
        ServerPlayer player = Squaddies.player(h, 20.5, 20.5, 0);
        bleed(player);
        int wounds = MedicalApi.get().treatment(player).orElseThrow().wounds();
        for (String id : List.of("military_powder", "duct_tape", "drive_belt", "latex_tubing", "medical_alcohol")) {
            ItemStack stack = new ItemStack(item("apoc_raid:" + id), 2);
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            h.assertFalse(player.gameMode.useItem(player, h.getLevel(), stack, InteractionHand.MAIN_HAND).consumesAction() || player.isUsingItem() || stack.getCount() != 2, id + " in hand does something");
        }
        BlockPos stone = new BlockPos(20, 0, 23);
        h.setBlock(stone, Blocks.STONE);
        ItemStack lighter = new ItemStack(item("apoc_raid:chrome_lighter"));
        player.setItemInHand(InteractionHand.MAIN_HAND, lighter);
        BlockHitResult top = new BlockHitResult(Vec3.atCenterOf(h.absolutePos(stone)).add(0, 0.5, 0), Direction.UP, h.absolutePos(stone), false);
        h.assertTrue(player.gameMode.useItem(player, h.getLevel(), lighter, InteractionHand.MAIN_HAND).consumesAction() && lighter.getCount() == 1, "the lighter is not flicked");
        player.getCooldowns().removeCooldown(lighter.getItem());
        player.setShiftKeyDown(true);
        player.gameMode.useItemOn(player, h.getLevel(), lighter, InteractionHand.MAIN_HAND, top);
        player.setShiftKeyDown(false);
        h.assertTrue(lighter.isEmpty() && BuiltInRegistries.BLOCK.getKey(h.getBlockState(stone.above()).getBlock()).getPath().equals("chrome_lighter"), "the lighter was not put down: " + h.getBlockState(stone.above()));
        ItemStack moonshine = new ItemStack(item("apoc_raid:moonshine"));
        player.setItemInHand(InteractionHand.MAIN_HAND, moonshine);
        h.assertTrue(player.gameMode.useItem(player, h.getLevel(), moonshine, InteractionHand.MAIN_HAND).consumesAction() && player.isUsingItem()
                && moonshine.getUseAnimation() == UseAnim.DRINK, "the moonshine is not being drunk");
        moonshine.finishUsingItem(h.getLevel(), player);
        player.stopUsingItem();
        h.assertTrue(moonshine.isEmpty() && player.hasEffect(MobEffects.DAMAGE_RESISTANCE), "drinking it did not do what it does");
        h.assertTrue(MedicalApi.get().treatment(player).orElseThrow().wounds() == wounds, "one of them treated him from the hand");
        Squaddies.leave(player);
        h.succeed();
    }

    private static int count(CompanionEntity her, Item item) {
        var bag = Carried.of(her);
        int n = 0;
        for (int slot = 0; slot < bag.getSlots(); slot++) if (bag.getStackInSlot(slot).is(item)) n += bag.getStackInSlot(slot).getCount();
        return n;
    }
}
