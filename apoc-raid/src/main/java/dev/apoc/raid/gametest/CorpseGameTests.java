package dev.apoc.raid.gametest;

import dev.apoc.raid.corpse.CorpseRegistry;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
            h.assertTrue(events.stream().anyMatch(e -> e instanceof CorpseEvent.Expired x && x.corpseId().equals(corpse.getUUID()) && x.left().size() == 1 && x.left().get(0).is(Items.STONE)),
                    "a corpse killed with things on it went without a word, or not of what was on it: " + events);
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Its time up where nothing is loaded, it is told of all the same, with what was on it when it was last seen, after a
     * restart too; and not again when its chunk loads: it is just gone then.
     */
    @GameTest(template = EMPTY, timeoutTicks = 100, batch = "apoc_raid_corpse_expiry_unloaded")
    public static void goneWhereNothingIsLoaded(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.getInventory().setItem(0, new ItemStack(Items.STONE));
        player.getInventory().setItem(1, new ItemStack(Items.IRON_SWORD));
        CorpseEntity corpse = die(player);
        RaidTestPlayers.leave(player);
        h.assertTrue(corpse != null, "no corpse");
        corpse.search().setItem(0, ItemStack.EMPTY);
        corpse.searchChanged();
        corpse.backdate(RaidConfig.corpseLifetimeMinutes() * 60L * 20L);
        CompoundTag saved = new CompoundTag();
        corpse.save(saved);
        corpse.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        CorpseRegistry.reloadForTests(h.getLevel().getServer());
        CorpseTestHooks.record();
        CorpseEntity[] back = new CorpseEntity[1];
        h.runAfterDelay(5, () -> CorpseRegistry.expireForTests(h.getLevel().getServer()));
        h.runAfterDelay(20, () -> {
            back[0] = (CorpseEntity) EntityType.create(saved, h.getLevel()).orElseThrow();
            h.getLevel().addWorldGenChunkEntities(java.util.stream.Stream.of(back[0]));
        });
        h.runAfterDelay(60, () -> {
            List<CorpseEvent> told = CorpseTestHooks.stop().stream().filter(e -> e.corpseId().equals(corpse.getUUID())).toList();
            h.assertTrue(told.size() == 1 && told.get(0) instanceof CorpseEvent.Expired x && x.left().size() == 1 && x.left().get(0).is(Items.IRON_SWORD), "told: " + told);
            h.assertTrue(back[0].isRemoved(), "the body lies there still");
            h.succeed();
        });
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
    /**
     * Someone who is not a player leaves a corpse (lib 1.27.0 {@code CorpseQuery#leave}: a hired companion who counts as
     * dead; a villager stands in for her): where she is, holding what she carried in order, looking like her and called by
     * her name, her owner's: private to him and his squad, opened by them at once, by a stranger only once it is no longer
     * private; listed with players' corpses under his name; not put back on him in one go (his sneaking opens it); no
     * corpse event posted for it. With nothing to hold, none.
     */
    @GameTest(template = EMPTY)
    public static void aCompanionLeavesACorpseForHerOwner(GameTestHelper h) {
        ServerPlayer owner = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer mate = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer stranger = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        Squads squads = Squads.of(h.getLevel().getServer());
        net.minecraft.world.entity.npc.Villager her = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.VILLAGER, new Vec3(3.5, 1, 3.5));
        her.setCustomName(net.minecraft.network.chat.Component.literal("Senryou"));
        try {
            squads.invite(owner.getUUID(), mate.getUUID(), 0, 4);
            squads.accept(mate.getUUID(), 0, 4);
            h.assertTrue(dev.apoc.lib.service.CorpseQuery.get().leave(her, owner.getUUID(), List.of(ItemStack.EMPTY)).isEmpty(), "a corpse with nothing in it");
            CorpseTestHooks.record();
            java.util.Optional<java.util.UUID> id = dev.apoc.lib.service.CorpseQuery.get().leave(her, owner.getUUID(),
                    List.of(new ItemStack(Items.CROSSBOW), ItemStack.EMPTY, new ItemStack(Items.ARROW, 12), new ItemStack(Items.IRON_HELMET)));
            List<CorpseEvent> events = CorpseTestHooks.stop();
            h.assertTrue(id.isPresent() && h.getLevel().getEntity(id.get()) instanceof CorpseEntity, "no corpse left: " + id);
            CorpseEntity corpse = (CorpseEntity) h.getLevel().getEntity(id.get());
            h.assertTrue(events.isEmpty(), "a companion's corpse posted " + events);
            h.assertTrue(corpse.position().distanceTo(her.position()) < 0.01, "the corpse lies at " + corpse.position() + ", she at " + her.position());
            h.assertTrue(corpse.owner().equals(java.util.Optional.of(owner.getUUID())) && corpse.ownerName().equals(owner.getGameProfile().getName()),
                    "the corpse is " + corpse.owner() + " " + corpse.ownerName() + "'s");
            h.assertTrue(corpse.leftByAnother() && corpse.body().equals(java.util.Optional.of(net.minecraft.world.entity.EntityType.VILLAGER)),
                    "it does not look like her: " + corpse.body());
            h.assertTrue(corpse.search().item(0).is(Items.CROSSBOW) && corpse.search().item(1).is(Items.ARROW) && corpse.search().item(1).getCount() == 12
                    && corpse.search().item(2).is(Items.IRON_HELMET), "it does not hold what she carried, in order");
            h.assertTrue(corpse.searchTitle(owner) != null && corpse.searchTitle(owner).getString().contains("Senryou"), "it is called " + corpse.searchTitle(owner));
            h.assertTrue(corpse.mayOpen(owner) && corpse.mayOpen(mate) && !corpse.mayOpen(stranger), "who may open it is wrong");
            h.assertTrue(corpse.search().visibleTo(0, owner) && corpse.search().visibleTo(0, mate) && !corpse.search().visibleTo(0, stranger),
                    "who sees what is in it at once is wrong");
            h.assertTrue(Corpses.lying(h.getLevel().getServer()).stream().anyMatch(c -> c.corpse().equals(corpse.getUUID()) && c.owner().equals(owner.getUUID())),
                    "it is not listed with players' corpses as his");
            owner.setShiftKeyDown(true);
            corpse.interact(owner, InteractionHand.MAIN_HAND);
            h.assertTrue(owner.getInventory().countItem(Items.CROSSBOW) == 0 && !corpse.search().item(0).isEmpty(), "her things were put on him in one go");
            owner.closeContainer();
            corpse.backdate(RaidConfig.corpsePrivateMinutes() * 60L * 20L);
            h.assertTrue(corpse.mayOpen(stranger), "a stranger still may not open it after " + RaidConfig.corpsePrivateMinutes() + " active minutes");
            corpse.discard();
        } finally {
            squads.leave(owner.getUUID());
            squads.leave(mate.getUUID());
            RaidTestPlayers.leave(owner);
            RaidTestPlayers.leave(mate);
            RaidTestPlayers.leave(stranger);
            her.discard();
        }
        h.succeed();
    }

    /** Her corpse runs its time out as a player's does, and goes, telling of it. */
    @GameTest(template = EMPTY, timeoutTicks = 60, batch = "apoc_raid_companion_corpse_expiry")
    public static void aCompanionsCorpseGoesAfterItsTime(GameTestHelper h) {
        net.minecraft.world.entity.npc.Villager her = h.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.VILLAGER, new Vec3(1.5, 1, 1.5));
        java.util.UUID owner = java.util.UUID.randomUUID();
        java.util.Optional<java.util.UUID> id = dev.apoc.lib.service.CorpseQuery.get().leave(her, owner, List.of(new ItemStack(Items.STONE)));
        her.discard();
        h.assertTrue(id.isPresent() && h.getLevel().getEntity(id.get()) instanceof CorpseEntity, "no corpse left");
        CorpseEntity corpse = (CorpseEntity) h.getLevel().getEntity(id.get());
        corpse.backdate(RaidConfig.corpseLifetimeMinutes() * 60L * 20L);
        CorpseTestHooks.record();
        h.succeedWhen(() -> {
            h.assertTrue(corpse.isRemoved(), "her corpse outlived its time");
            List<CorpseEvent> events = CorpseTestHooks.stop();
            h.assertTrue(events.stream().anyMatch(e -> e instanceof CorpseEvent.Expired x && x.corpseId().equals(corpse.getUUID()) && x.owner().equals(owner)),
                    "no Expired event for her owner: " + events);
        });
    }
}
