package dev.apoc.raid.gametest;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.squad.Squads;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.Sorties;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Corpses (design doc: apoc-raid, corpses; decided item 21). */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class CorpseGameTests {
    private static final String EMPTY = "gametest/empty";

    private CorpseGameTests() {}

    /** Kills {@code player} and returns the corpse they left, if any. */
    private static @Nullable CorpseEntity die(ServerPlayer player) {
        CorpseTestHooks.record();
        player.kill();
        List<CorpseEvent> events = CorpseTestHooks.stop();
        for (CorpseEvent e : events) {
            if (e instanceof CorpseEvent.Created created && created.owner().equals(player.getUUID())) {
                Entity entity = created.level().getEntity(created.corpseId());
                if (entity instanceof CorpseEntity corpse) return corpse;
            }
        }
        return null;
    }

    private static void gear(GameTestHelper h, ServerPlayer player) {
        Inventory inventory = player.getInventory();
        inventory.setItem(0, new ItemStack(Items.STONE, 5));
        inventory.setItem(36, new ItemStack(Items.IRON_BOOTS));
        inventory.setItem(40, new ItemStack(Items.SHIELD));
        ItemStack cursed = new ItemStack(Items.GOLDEN_HELMET);
        cursed.enchant(h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
        inventory.setItem(39, cursed);
    }

    /** Final death leaves a corpse with the inventory slot by slot; vanishing items vanish; nothing lies on the ground. */
    @GameTest(template = EMPTY)
    public static void deathLeavesACorpse(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            gear(h, player);
            CorpseEntity corpse = die(player);
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(corpse.owner().orElseThrow().equals(player.getUUID()), "the corpse is someone else's");
            h.assertTrue(corpse.search().item(0).is(Items.STONE) && corpse.search().item(0).getCount() == 5, "slot 0 holds " + corpse.search().item(0));
            h.assertTrue(corpse.search().item(36).is(Items.IRON_BOOTS), "the boots are not in their slot: " + corpse.search().item(36));
            h.assertTrue(corpse.search().item(40).is(Items.SHIELD), "the shield is not in the off-hand slot");
            h.assertTrue(corpse.search().item(39).isEmpty(), "a vanishing item came along: " + corpse.search().item(39));
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                h.assertTrue(player.getInventory().getItem(i).isEmpty(), "the dead player still holds " + player.getInventory().getItem(i));
            }
            h.assertItemEntityCountIs(Items.STONE, h.relativePos(player.blockPosition()), 4, 0);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What other mods add to the death's drops goes in too, past the inventory's slots. */
    @GameTest(template = EMPTY)
    public static void otherDropsGoIn(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseTestHooks.addDrop = true;
            CorpseEntity corpse;
            try {
                corpse = die(player);
            } finally {
                CorpseTestHooks.addDrop = false;
            }
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(corpse.search().item(CorpseEntity.EXTRA_SLOTS).is(CorpseTestHooks.DROP), "the added drop is not in the corpse past the gear slots");
            h.assertItemEntityCountIs(CorpseTestHooks.DROP, h.relativePos(player.blockPosition()), 4, 0);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** No corpse when the death is cancelled (downed, under apoc-medical), with keepInventory, or with nothing to hold. */
    @GameTest(template = EMPTY)
    public static void noCorpseWithoutAFinalDeath(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        // A death cancelled leaves its player at no health, where a second kill() does nothing: a fresh one for keepInventory.
        ServerPlayer keeper = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer naked = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerLevel level = h.getLevel();
        GameRules.BooleanValue keep = level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        boolean wasKeep = keep.get();
        try {
            player.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseTestHooks.cancelDeaths = true;
            try {
                h.assertTrue(die(player) == null, "a cancelled death left a corpse");
            } finally {
                CorpseTestHooks.cancelDeaths = false;
            }
            keeper.getInventory().setItem(0, new ItemStack(Items.STONE));
            keep.set(true, level.getServer());
            try {
                h.assertTrue(die(keeper) == null, "keepInventory left a corpse");
                h.assertTrue(keeper.isDeadOrDying(), "the keepInventory player did not die");
                h.assertTrue(keeper.getInventory().getItem(0).is(Items.STONE), "keepInventory did not keep the stone");
            } finally {
                keep.set(wasKeep, level.getServer());
            }
            h.assertTrue(die(naked) == null, "a player with nothing left a corpse");
        } finally {
            RaidTestPlayers.leave(player);
            RaidTestPlayers.leave(keeper);
            RaidTestPlayers.leave(naked);
        }
        h.succeed();
    }

    /**
     * For privateMinutes only the owner and their squad may open it, then anyone. The owner and squad see its contents at
     * once (decided item 21), anyone else searches them.
     */
    @GameTest(template = EMPTY)
    public static void privateAtFirstAndKnownToTheSquad(GameTestHelper h) {
        ServerPlayer owner = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer mate = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer stranger = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        try {
            squads.invite(owner.getUUID(), mate.getUUID(), 0, 4);
            squads.accept(mate.getUUID(), 0, 4);
            owner.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseEntity corpse = die(owner);
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(corpse.mayOpen(mate), "the squadmate may not open it");
            h.assertFalse(corpse.mayOpen(stranger), "a stranger may open it at once");
            corpse.interact(stranger, InteractionHand.MAIN_HAND);
            h.assertTrue(stranger.containerMenu == stranger.inventoryMenu, "a stranger opened the private corpse");
            h.assertTrue(corpse.search().visibleTo(0, mate), "the squadmate does not see the owner's things at once");
            h.assertFalse(corpse.search().visibleTo(0, stranger), "a stranger sees the owner's things without searching");
            squads.leave(mate.getUUID());
            h.assertFalse(corpse.mayOpen(mate), "a player who left the squad still opens it (squads count as someone looks)");
            corpse.backdate(RaidConfig.corpsePrivateMinutes() * 60L * 20L);
            h.assertTrue(corpse.mayOpen(stranger), "a stranger still may not open it after " + RaidConfig.corpsePrivateMinutes() + " active minutes");
        } finally {
            squads.leave(owner.getUUID());
            squads.leave(mate.getUUID());
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(mate);
            RaidTestPlayers.leave(stranger);
        }
        h.succeed();
    }

    /** The owner, back on their feet and sneaking, takes everything back, each item to its own slot where it is free. */
    @GameTest(template = EMPTY)
    public static void ownerPutsItAllBackOn(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer owner = dead;
        try {
            gear(h, dead);
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            owner = dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
            owner.getInventory().setItem(0, new ItemStack(Items.DIRT));
            owner.setShiftKeyDown(true);
            CorpseTestHooks.record();
            corpse.interact(owner, InteractionHand.MAIN_HAND);
            List<CorpseEvent> events = CorpseTestHooks.stop();
            Inventory inventory = owner.getInventory();
            h.assertTrue(inventory.getItem(36).is(Items.IRON_BOOTS), "the boots did not go back on");
            h.assertTrue(inventory.getItem(40).is(Items.SHIELD), "the shield did not go back to the off hand");
            h.assertTrue(inventory.getItem(0).is(Items.DIRT), "slot 0 lost what the owner had put there since");
            h.assertTrue(inventory.countItem(Items.STONE) == 5, "the stone did not come back: " + inventory.countItem(Items.STONE));
            h.assertTrue(events.stream().anyMatch(e -> e instanceof CorpseEvent.Looted l && l.byOwner()), "no Looted event by the owner: " + events);
            h.assertTrue(corpse.isRemoved(), "the emptied corpse stayed");
        } finally {
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(owner);
        }
        h.succeed();
    }

    /** A corpse with no owner (summoned, copied without one) is dropped at once, without taking the server down. */
    @GameTest(template = EMPTY, timeoutTicks = 60)
    public static void ownerlessCorpseIsDropped(GameTestHelper h) {
        CorpseEntity stray = new CorpseEntity(Corpses.TYPE.get(), h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        stray.moveTo(at.x, at.y, at.z);
        stray.backdate(RaidConfig.corpseLifetimeMinutes() * 60L * 20L * 2);
        h.getLevel().addFreshEntity(stray);
        h.succeedWhen(() -> h.assertTrue(stray.isRemoved(), "the ownerless corpse is still there"));
    }

    /** Destroyed with things on it (the void, /kill), a corpse tells of it as expired; emptied the ordinary way, it does not. */
    @GameTest(template = EMPTY)
    public static void lostCorpseTellsOfIt(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            player.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseEntity corpse = die(player);
            h.assertTrue(corpse != null, "no corpse");
            CorpseTestHooks.record();
            corpse.kill();
            List<CorpseEvent> events = CorpseTestHooks.stop();
            h.assertTrue(events.stream().anyMatch(e -> e instanceof CorpseEvent.Expired x && x.corpseId().equals(corpse.getUUID())),
                    "a corpse killed with things on it went without a word: " + events);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Dead in the void, the corpse lies where the player last stood on the ground. */
    @GameTest(template = EMPTY)
    public static void voidDeathLeavesTheCorpseOnTheGround(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            BlockPos ground = player.blockPosition();
            player.setOnGround(true);
            Corpses.rememberGround(player);
            ServerLevel level = h.getLevel();
            player.moveTo(player.getX(), level.getMinBuildHeight() - 20, player.getZ());
            player.getInventory().setItem(0, new ItemStack(Items.STONE));
            CorpseEntity corpse = die(player);
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(corpse.blockPosition().equals(ground), "the corpse lies at " + corpse.blockPosition() + ", not on the ground at " + ground);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Taking their things back, the owner's intel of the sortie they died in takes their new sortie's stamp. */
    @GameTest(template = EMPTY)
    public static void puttingBackOnRestampsIntel(GameTestHelper h) {
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer owner = dead;
        try {
            Sorties.start(dead, dead.blockPosition());
            ItemStack notes = new ItemStack(Intel.FIELD_NOTES.get());
            Intel.stampWith(h.getLevel().getServer(), notes, Sorties.current(dead).id());
            dead.getInventory().setItem(0, notes);
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            owner = dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
            Sortie next = Sorties.start(owner, owner.blockPosition());
            owner.setShiftKeyDown(true);
            corpse.interact(owner, InteractionHand.MAIN_HAND);
            h.assertTrue(Intel.stampedWith(owner.getInventory().getItem(0), next.id()), "the recovered intel did not take the new sortie's stamp");
        } finally {
            Sorties.abandon(owner);
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(owner);
        }
        h.succeed();
    }

    /**
     * After lifetimeMinutes of active time it is gone, with an Expired event. A batch of its own: it listens for the event
     * across ticks, through the shared corpse-event recorder.
     */
    @GameTest(template = EMPTY, timeoutTicks = 60, batch = "apoc_raid_corpse_expiry")
    public static void goneAfterItsTime(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.getInventory().setItem(0, new ItemStack(Items.STONE));
        CorpseEntity corpse = die(player);
        RaidTestPlayers.leave(player);
        h.assertTrue(corpse != null, "no corpse");
        corpse.backdate(RaidConfig.corpseLifetimeMinutes() * 60L * 20L);
        CorpseTestHooks.record();
        h.succeedWhen(() -> {
            h.assertTrue(corpse.isRemoved(), "the corpse outlived its time");
            List<CorpseEvent> events = CorpseTestHooks.stop();
            h.assertTrue(events.stream().anyMatch(e -> e instanceof CorpseEvent.Expired x && x.corpseId().equals(corpse.getUUID())), "no Expired event: " + events);
        });
    }
}
