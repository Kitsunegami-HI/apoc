package dev.apoc.companion.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.Outfit;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.ground.GroundBackpackEntity;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Her equipment screen: what goes where, that nothing is made or lost, her outfit, and what she drops. */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class CompanionGameTests {
    private static final String EMPTY = "gametest/empty";

    private CompanionGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "gt-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.closeContainer();
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
    }

    private static CompanionEntity companion(GameTestHelper h) {
        return h.spawn(ApocCompanion.COMPANION.get(), new Vec3(2.5, 1, 2.5));
    }

    /**
     * Her screen as using her opens it. The test players' connections cannot carry NeoForge's screen-opening payload, so
     * the menu is made here as {@link CompanionEntity#mobInteract} makes it.
     */
    private static CompanionMenu open(GameTestHelper h, ServerPlayer player, CompanionEntity companion) {
        CompanionMenu menu = new CompanionMenu(1, player.getInventory(), companion);
        player.containerMenu = menu;
        return menu;
    }

    /**
     * What she is doing that her clips show goes to her clients as it is set: how she stands, holds a gun, leans; each
     * round, reload and action counts up (with its length), so each plays once. Whether she keeps shop is saved.
     */
    @GameTest(template = EMPTY)
    public static void whatSheDoesIsToldToHerClients(GameTestHelper h) {
        CompanionEntity companion = companion(h);
        h.assertTrue(companion.stance() == Doing.Stance.STAND && companion.gun() == Doing.Gun.LOWERED && companion.lean() == Doing.Lean.NONE
                && !companion.keepsShop(), "she does not begin standing, her gun down, upright, keeping no shop");
        companion.setStance(Doing.Stance.PRONE);
        companion.setGun(Doing.Gun.AIM);
        companion.setLean(Doing.Lean.OVER);
        companion.setKeepsShop(true);
        h.assertTrue(companion.stance() == Doing.Stance.PRONE && companion.gun() == Doing.Gun.AIM && companion.lean() == Doing.Lean.OVER
                && companion.keepsShop(), "what was set is not what she has");
        int shots = companion.shots(), reloads = companion.reloads(), actions = companion.actions();
        companion.fired();
        companion.fired();
        companion.reloading(45, true);
        companion.act("act_med_kit", 70);
        h.assertTrue(companion.shots() == shots + 2, "two rounds counted as " + (companion.shots() - shots));
        h.assertTrue(companion.reloads() == reloads + 1 && companion.reloadTicks() == 45 && companion.reloadDry(), "the reload is not as begun");
        h.assertTrue(companion.actions() == actions + 1 && companion.action().equals("act_med_kit") && companion.actionTicks() == 70, "the action is not as begun");
        // All of it in her synced data, which is what her clients get.
        java.util.List<net.minecraft.network.syncher.SynchedEntityData.DataValue<?>> dirty = companion.getEntityData().getNonDefaultValues();
        h.assertTrue(dirty != null && dirty.size() >= 10, "not all of it is synced: " + (dirty == null ? 0 : dirty.size()));
        CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
        copy.load(companion.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
        h.assertTrue(copy.keepsShop(), "saved and loaded, she keeps no shop");
        h.succeed();
    }

    /** Shift-clicking from the player's inventory puts each thing on her where it goes (her gun in her hand), and back again. */
    @GameTest(template = EMPTY)
    public static void shiftClickDressesHer(GameTestHelper h) {
        ServerPlayer player = player(h);
        CompanionEntity companion = companion(h);
        player.getInventory().setItem(9, new ItemStack(Items.IRON_HELMET));
        player.getInventory().setItem(10, new ItemStack(Items.IRON_BOOTS));
        player.getInventory().setItem(11, ApocGear.D3CRM_RIG.toStack());
        player.getInventory().setItem(12, TestWeapons.of(dev.apoc.companion.brain.WeaponClass.RIFLE));
        CompanionMenu menu = open(h, player, companion);
        for (int inv = 9; inv <= 12; inv++) menu.quickMoveStack(player, CompanionMenu.HER + inv - 9);
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "the helmet did not go on her head");
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS), "the boots did not go on her feet");
        h.assertTrue(Gear.of(companion).get(GearSlot.RIG).is(ApocGear.D3CRM_RIG.get()), "the rig did not go on her");
        h.assertTrue(companion.getMainHandItem().is(Items.CROSSBOW), "the gun did not go in her hand");
        for (int inv = 9; inv <= 12; inv++) h.assertTrue(player.getInventory().getItem(inv).isEmpty(), "slot " + inv + " still has " + player.getInventory().getItem(inv));
        menu.quickMoveStack(player, 0);
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "the helmet stayed on her");
        h.assertTrue(player.getInventory().contains(new ItemStack(Items.IRON_HELMET)), "the helmet did not come back");
        leave(player);
        h.succeed();
    }

    /** A second helmet does not go over the first; a stone does not go on her at all except in her hand. */
    @GameTest(template = EMPTY)
    public static void onlyWhatFitsGoesOn(GameTestHelper h) {
        ServerPlayer player = player(h);
        CompanionEntity companion = companion(h);
        companion.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
        player.getInventory().setItem(9, new ItemStack(Items.IRON_HELMET));
        player.getInventory().setItem(10, new ItemStack(Items.STONE, 5));
        CompanionMenu menu = open(h, player, companion);
        menu.quickMoveStack(player, CompanionMenu.HER);
        menu.quickMoveStack(player, CompanionMenu.HER + 1);
        h.assertTrue(companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET), "the second helmet replaced the first");
        h.assertTrue(player.getInventory().countItem(Items.IRON_HELMET) == 1, "the iron helmet was lost or doubled");
        h.assertTrue(player.getInventory().countItem(Items.STONE) == 5, "stone went onto her: " + player.getInventory().countItem(Items.STONE));
        h.assertFalse(menu.slots.get(0).mayPlace(new ItemStack(Items.STONE)), "her head slot takes stone");
        leave(player);
        h.succeed();
    }

    /**
     * Her screen's list puts on her the outfit picked, whichever she wears, and her field clothes back on; a button of no
     * outfit does nothing. Each is in her synced data, so all who see her see it, and saved and loaded she wears it still.
     */
    @GameTest(template = EMPTY)
    public static void theOutfitPickedIsTheOneSheWears(GameTestHelper h) {
        ServerPlayer player = player(h);
        CompanionEntity companion = companion(h);
        CompanionMenu menu = open(h, player, companion);
        h.assertTrue(companion.outfit() == Outfit.FIELD, "she does not start in her field clothes");
        for (Outfit outfit : java.util.List.of(Outfit.SWIM, Outfit.BEACH, Outfit.SHOP, Outfit.SWIM, Outfit.FIELD, Outfit.BEACH)) {
            h.assertTrue(menu.clickMenuButton(player, CompanionMenu.outfitButton(outfit)) && companion.outfit() == outfit,
                    "picked " + outfit + ", she wears " + companion.outfit());
            CompanionEntity seen = ApocCompanion.COMPANION.get().create(h.getLevel()), loaded = ApocCompanion.COMPANION.get().create(h.getLevel());
            var synced = companion.getEntityData().getNonDefaultValues();
            if (synced != null) seen.getEntityData().assignValues(synced);
            h.assertTrue(seen.outfit() == outfit, "in " + outfit + ", her clients are told of " + seen.outfit());
            loaded.load(companion.saveWithoutId(new net.minecraft.nbt.CompoundTag()));
            h.assertTrue(loaded.outfit() == outfit, "saved in " + outfit + ", she is loaded in " + loaded.outfit());
        }
        h.assertFalse(menu.clickMenuButton(player, -1) || menu.clickMenuButton(player, Outfit.values().length), "a button of no outfit did something");
        h.assertTrue(companion.outfit() == Outfit.BEACH, "a button of no outfit changed her clothes");
        leave(player);
        h.succeed();
    }

    /** Far off, the screen closes; sneaking does not open it. */
    @GameTest(template = EMPTY)
    public static void theScreenNeedsHerNear(GameTestHelper h) {
        ServerPlayer player = player(h);
        CompanionEntity companion = companion(h);
        player.setShiftKeyDown(true);
        companion.interact(player, InteractionHand.MAIN_HAND);
        h.assertFalse(player.containerMenu instanceof CompanionMenu, "sneaking opened her screen");
        player.setShiftKeyDown(false);
        CompanionMenu menu = open(h, player, companion);
        h.assertTrue(menu.stillValid(player), "her screen is not valid beside her");
        player.teleportTo(player.getX() + 20, player.getY(), player.getZ());
        h.assertFalse(menu.stillValid(player), "her screen stays open 20 blocks away");
        leave(player);
        h.succeed();
    }

    /** She drops everything she wears and holds, apoc-gear's too (a backpack lies as a ground backpack), once; whatever the mob loot rule says. */
    @GameTest(template = EMPTY)
    public static void sheDropsWhatSheWears(GameTestHelper h) {
        h.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT).set(false, h.getLevel().getServer());
        CompanionEntity companion = companion(h);
        companion.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        Gear.of(companion).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        companion.kill();
        h.runAfterDelay(5, () -> {
            AABB around = new AABB(h.absolutePos(new net.minecraft.core.BlockPos(2, 1, 2))).inflate(4);
            var drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, around);
            long chest = drops.stream().filter(e -> e.getItem().is(Items.IRON_CHESTPLATE)).count();
            long sword = drops.stream().filter(e -> e.getItem().is(Items.IRON_SWORD)).count();
            var packs = h.getLevel().getEntitiesOfClass(GroundBackpackEntity.class, around);
            long pack = packs.stream().filter(e -> e.getBackpack().is(ApocGear.DAYPACK.get())).count();
            h.assertTrue(chest == 1 && sword == 1 && pack == 1, "dropped chest " + chest + ", sword " + sword + ", backpack " + pack);
            h.assertTrue(Gear.of(companion).get(GearSlot.BACKPACK).isEmpty(), "the backpack is still on her as well");
            drops.forEach(ItemEntity::discard);
            packs.forEach(GroundBackpackEntity::discard);
            h.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBLOOT).set(true, h.getLevel().getServer());
            h.succeed();
        });
    }
}
