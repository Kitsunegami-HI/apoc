package dev.apoc.raid.gametest;

import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.disaster.DisasterEffect;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * What raid does with apoc-gear's slots (lib 1.18.0), with a stand-in for apoc-gear (none is on this server): the corpse
 * takes what is worn into its own four slots and puts it back on; intel in the rig and backpack is stamped and settled;
 * the loadout difficulty counts armour put in them; a mask on the face keeps the ash out as on the head.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class WornGearGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_worn_gear";

    private WornGearGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** Dying, what is worn goes into the corpse's gear slots; the owner, putting everything back on, wears it again. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCorpseTakesWhatIsWorn(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            stand.slots(player)[GearQuery.EYES] = new ItemStack(Items.SPYGLASS);
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.CARVED_PUMPKIN);
            stand.slots(player)[GearQuery.RIG] = new ItemStack(Items.BUNDLE);
            ItemStack cursed = new ItemStack(Items.LEATHER);
            cursed.enchant(h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                    .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.VANISHING_CURSE), 1);
            stand.slots(player)[GearQuery.BACKPACK] = cursed;
            CorpseTestHooks.addDrop = true;
            try {
                player.kill();
            } finally {
                CorpseTestHooks.addDrop = false;
            }
            List<? extends CorpseEntity> corpses = h.getLevel().getEntities(Corpses.TYPE.get(), c -> c.owner().equals(Optional.of(player.getUUID())));
            h.assertTrue(corpses.size() == 1, "corpses: " + corpses);
            CorpseEntity corpse = corpses.getFirst();
            // As the corpse's slots are laid out: the off hand 40, the eyes 41, the face 42, the rig 43, the backpack 44, other drops 45.
            h.assertTrue(corpse.search().item(40).is(Items.SHIELD) && corpse.search().item(41).is(Items.SPYGLASS) && corpse.search().item(42).is(Items.CARVED_PUMPKIN)
                    && corpse.search().item(43).is(Items.BUNDLE) && corpse.search().item(45).is(CorpseTestHooks.DROP), "the corpse holds " + Corpses.items(corpse));
            h.assertTrue(corpse.search().item(44).isEmpty() && !Corpses.items(corpse).stream().anyMatch(st -> st.is(Items.LEATHER)), "the cursed piece did not vanish");
            h.assertTrue(stand.worn(player).stream().allMatch(ItemStack::isEmpty), "the dead still wear it");
            ServerPlayer back = player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            try {
                corpse.putBackOn(back);
                h.assertTrue(stand.worn(back).get(GearQuery.FACE).is(Items.CARVED_PUMPKIN) && stand.worn(back).get(GearQuery.RIG).is(Items.BUNDLE),
                        "put back on: " + stand.worn(back));
                for (net.minecraft.world.item.Item piece : List.of(Items.SPYGLASS, Items.CARVED_PUMPKIN, Items.BUNDLE)) {
                    h.assertTrue(!back.getInventory().contains(new ItemStack(piece)), piece + " went into the inventory");
                }
                h.assertTrue(stand.worn(back).get(GearQuery.EYES).is(Items.SPYGLASS) && back.getOffhandItem().is(Items.SHIELD), "the eyes and off hand: "
                        + stand.worn(back).get(GearQuery.EYES) + ", " + back.getOffhandItem());
            } finally {
                RaidTestPlayers.leave(back);
            }
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Intel in the rig or backpack is stamped like the inventory's, and settled on extracting. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void intelInsideIsSettled(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            Sortie sortie = Sorties.start(player, player.blockPosition());
            stand.carried(player).setStackInSlot(4, new ItemStack(Intel.FIELD_NOTES.get(), 2));
            stand.carried(player).setStackInSlot(5, new ItemStack(Items.NETHER_STAR, 3));
            player.closeContainer();
            h.assertTrue(Intel.stampedWith(stand.carried(player).getStackInSlot(4), sortie.id()), "intel in the rig is not stamped");
            // Come in with no container closed since (in a rig picked up and put on): stamped as it is settled.
            stand.carried(player).setStackInSlot(6, new ItemStack(Intel.FIELD_NOTES.get(), 1));
            SortieSummary summary = Sorties.extract(player, Sorties.BY_COMMAND).orElseThrow();
            h.assertTrue(summary.intel().stacks().size() == 1 && summary.intel().stacks().getFirst().getCount() == 3, "settled " + summary.intel());
            h.assertTrue(stand.carried(player).getStackInSlot(4).isEmpty(), "settled intel is still in the rig");
            h.assertTrue(summary.carried().stacks().stream().anyMatch(st -> st.is(Items.NETHER_STAR) && st.getCount() == 3), "the summary lists " + summary.carried());
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Armour put in the rig or backpack before setting out counts as if it were worn. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void armourInsideCounts(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            double bare = PlayerDifficulty.loadout(player, RaidConfig.difficulty());
            stand.carried(player).setStackInSlot(0, new ItemStack(Items.DIAMOND_CHESTPLATE));
            double packed = PlayerDifficulty.loadout(player, RaidConfig.difficulty());
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            stand.carried(player).setStackInSlot(0, ItemStack.EMPTY);
            double worn = PlayerDifficulty.loadout(player, RaidConfig.difficulty());
            h.assertTrue(packed > bare && Math.abs(packed - worn) < 1e-9, "bare " + bare + ", packed " + packed + ", worn " + worn);
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What keeps the ash out: what is in the protection tag, on the head or on the face, all of it; nothing, none. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aMaskOnTheFace(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            DisasterEffect.Exposure exposure = new DisasterEffect.Exposure(0.05, Optional.of(Disasters.ASH_MASKS), true);
            h.assertTrue(Disasters.protection(player, exposure) == 0, "bare, it keeps out " + Disasters.protection(player, exposure));
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.TURTLE_HELMET);
            h.assertTrue(Disasters.protection(player, exposure) == 1, "a mask on the face keeps out " + Disasters.protection(player, exposure));
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.STONE);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
            h.assertTrue(Disasters.protection(player, exposure) == 1, "a mask on the head keeps out " + Disasters.protection(player, exposure));
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            h.assertTrue(Disasters.protection(player, exposure) == 0, "a stone on the face keeps out " + Disasters.protection(player, exposure));
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** A full rig in the corpse that cannot go back on (a rig is worn) stays in the corpse: it goes in no other slot. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aFullRigStaysInTheCorpse(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            ItemStack full = new ItemStack(Items.CHEST);
            full.set(net.minecraft.core.component.DataComponents.CONTAINER,
                    net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(new ItemStack(Items.ARROW, 5))));
            stand.slots(player)[GearQuery.RIG] = full;
            player.kill();
            CorpseEntity corpse = h.getLevel().getEntities(Corpses.TYPE.get(), c -> c.owner().equals(Optional.of(player.getUUID()))).getFirst();
            ServerPlayer back = player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            try {
                stand.slots(back)[GearQuery.RIG] = new ItemStack(Items.BUNDLE);
                corpse.putBackOn(back);
                h.assertTrue(corpse.search().item(CorpseEntity.GEAR_SLOTS + GearQuery.RIG).is(Items.CHEST) && !back.getInventory().contains(new ItemStack(Items.CHEST)),
                        "the full rig left the corpse: " + Corpses.items(corpse));
            } finally {
                RaidTestPlayers.leave(back);
            }
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** The death's summary counts this sortie's intel in a rig or backpack on the corpse. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aDeathCountsIntelInTheRig(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        SortieTestHooks.keepSummaries();
        ServerPlayer player = player(h);
        try {
            Sortie sortie = Sorties.start(player, player.blockPosition());
            ItemStack notes = new ItemStack(Intel.FIELD_NOTES.get(), 2);
            Intel.stampWith(player.server, notes, sortie.id());
            ItemStack rig = new ItemStack(Items.CHEST);
            rig.set(net.minecraft.core.component.DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents.fromItems(List.of(notes)));
            stand.slots(player)[GearQuery.RIG] = rig;
            player.kill();
            ServerPlayer back = player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            try {
                List<SortieSummary> sent = SortieTestHooks.summariesTo(player.getUUID());
                h.assertTrue(sent.size() == 1 && sent.getFirst().intelCount() == 2, "the death's summary counts " + (sent.isEmpty() ? "nothing" : sent.getFirst().intel()));
            } finally {
                RaidTestPlayers.leave(back);
            }
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
