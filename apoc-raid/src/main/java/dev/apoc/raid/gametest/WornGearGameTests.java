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

    /** apoc-gear as these tests need it: four slots that take anything, and nine slots carried. */
    private static final class Stand implements GearQuery {
        final Map<UUID, ItemStack[]> worn = new HashMap<>();
        final Map<UUID, ItemStackHandler> carried = new HashMap<>();

        ItemStack[] slots(LivingEntity wearer) {
            return worn.computeIfAbsent(wearer.getUUID(), id -> {
                ItemStack[] slots = new ItemStack[SLOTS];
                java.util.Arrays.fill(slots, ItemStack.EMPTY);
                return slots;
            });
        }

        @Override
        public List<ItemStack> worn(LivingEntity wearer) {
            return List.of(slots(wearer));
        }

        @Override
        public IItemHandlerModifiable carried(LivingEntity wearer) {
            return carried.computeIfAbsent(wearer.getUUID(), id -> new ItemStackHandler(9));
        }

        @Override
        public List<ItemStack> takeOff(LivingEntity wearer) {
            ItemStack[] slots = slots(wearer);
            List<ItemStack> off = new ArrayList<>(List.of(slots));
            java.util.Arrays.fill(slots, ItemStack.EMPTY);
            return off;
        }

        @Override
        public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
            ItemStack[] slots = slots(wearer);
            if (!slots[slot].isEmpty()) return stack;
            slots[slot] = stack.split(1);
            return stack;
        }
    }

    private static Stand standIn() {
        Stand stand = new Stand();
        Worn.standIn(stand);
        return stand;
    }

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** Dying, what is worn goes into the corpse's gear slots; the owner, putting everything back on, wears it again. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theCorpseTakesWhatIsWorn(GameTestHelper h) {
        Stand stand = standIn();
        ServerPlayer player = player(h);
        try {
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.CARVED_PUMPKIN);
            stand.slots(player)[GearQuery.RIG] = new ItemStack(Items.BUNDLE);
            player.kill();
            List<? extends CorpseEntity> corpses = h.getLevel().getEntities(Corpses.TYPE.get(), c -> c.owner().equals(Optional.of(player.getUUID())));
            h.assertTrue(corpses.size() == 1, "corpses: " + corpses);
            CorpseEntity corpse = corpses.getFirst();
            h.assertTrue(corpse.search().item(CorpseEntity.GEAR_SLOTS + GearQuery.FACE).is(Items.CARVED_PUMPKIN)
                    && corpse.search().item(CorpseEntity.GEAR_SLOTS + GearQuery.RIG).is(Items.BUNDLE), "the corpse holds " + Corpses.items(corpse));
            h.assertTrue(stand.worn(player).stream().allMatch(ItemStack::isEmpty), "the dead still wear it");
            ServerPlayer back = player.server.getPlayerList().respawn(player, false, net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            try {
                corpse.putBackOn(back);
                h.assertTrue(stand.worn(back).get(GearQuery.FACE).is(Items.CARVED_PUMPKIN) && stand.worn(back).get(GearQuery.RIG).is(Items.BUNDLE),
                        "put back on: " + stand.worn(back));
                h.assertTrue(back.getInventory().isEmpty(), "it went into the inventory");
            } finally {
                RaidTestPlayers.leave(back);
            }
        } finally {
            Worn.standIn(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Intel in the rig or backpack is stamped like the inventory's, and settled on extracting. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void intelInsideIsSettled(GameTestHelper h) {
        Stand stand = standIn();
        ServerPlayer player = player(h);
        try {
            Sortie sortie = Sorties.start(player, player.blockPosition());
            stand.carried(player).setStackInSlot(4, new ItemStack(Intel.FIELD_NOTES.get(), 2));
            player.closeContainer();
            h.assertTrue(Intel.stampedWith(stand.carried(player).getStackInSlot(4), sortie.id()), "intel in the rig is not stamped");
            SortieSummary summary = Sorties.extract(player, Sorties.BY_COMMAND).orElseThrow();
            h.assertTrue(summary.intel().stacks().size() == 1 && summary.intel().stacks().getFirst().getCount() == 2, "settled " + summary.intel());
            h.assertTrue(stand.carried(player).getStackInSlot(4).isEmpty(), "settled intel is still in the rig");
        } finally {
            Worn.standIn(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Armour put in the rig or backpack before setting out counts as if it were worn. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void armourInsideCounts(GameTestHelper h) {
        Stand stand = standIn();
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
            Worn.standIn(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What keeps the ash out: what is in the protection tag, on the head or on the face, all of it; nothing, none. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aMaskOnTheFace(GameTestHelper h) {
        Stand stand = standIn();
        ServerPlayer player = player(h);
        try {
            DisasterEffect.Exposure exposure = new DisasterEffect.Exposure(0.05, Optional.of(Disasters.ASH_MASKS));
            h.assertTrue(Disasters.protection(player, exposure) == 0, "bare, it keeps out " + Disasters.protection(player, exposure));
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.TURTLE_HELMET);
            h.assertTrue(Disasters.protection(player, exposure) == 1, "a mask on the face keeps out " + Disasters.protection(player, exposure));
            stand.slots(player)[GearQuery.FACE] = new ItemStack(Items.STONE);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.TURTLE_HELMET));
            h.assertTrue(Disasters.protection(player, exposure) == 1, "a mask on the head keeps out " + Disasters.protection(player, exposure));
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            h.assertTrue(Disasters.protection(player, exposure) == 0, "a stone on the face keeps out " + Disasters.protection(player, exposure));
        } finally {
            Worn.standIn(null);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
