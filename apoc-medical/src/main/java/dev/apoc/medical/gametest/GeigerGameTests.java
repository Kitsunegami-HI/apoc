package dev.apoc.medical.gametest;

import static dev.apoc.medical.gametest.TestPlayers.leave;
import static dev.apoc.medical.gametest.TestPlayers.survivor;

import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.radiation.Geiger;
import dev.apoc.medical.radiation.GeigerCounterItem;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import net.neoforged.neoforge.network.registration.ChannelAttributes;

/** The Geiger counter: on and off, where it is carried, what it reads. */
@GameTestHolder(ApocMedical.MODID)
@PrefixGameTestTemplate(false)
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocMedical.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class GeigerGameTests {
    private static final String EMPTY = "gametest/empty";

    /** What gives off {@code dose} a second within {@code radius} of {@code at}, evenly: these tests' own. */
    private record Spot(Vec3 at, double radius, double dose) {}

    private static final List<Spot> SPOTS = new CopyOnWriteArrayList<>();

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        RadiationQuery.add((level, pos) -> SPOTS.stream().filter(s -> s.at().distanceTo(pos) <= s.radius()).mapToDouble(Spot::dose).sum());
    }

    /** For the pictures: {@code dose} about {@code at}, and nothing else. */
    static void around(Vec3 at, double dose) {
        SPOTS.clear();
        if (dose > 0) SPOTS.add(new Spot(at, 5, dose));
    }

    /**
     * One that is told what it reads, as is everyone who may see them, other tests' players too: their clients said nothing
     * of what they take, and it would be refused.
     */
    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = survivor(h);
        told(h);
        return player;
    }

    private static void told(GameTestHelper h) {
        for (ServerPlayer p : h.getLevel().getServer().getPlayerList().getPlayers()) {
            ChannelAttributes.getOrCreateAdHocChannels(p.connection.getConnection()).add(SyncAttachmentsPayload.TYPE.id());
        }
    }

    private static ItemStack counter(boolean on) {
        ItemStack counter = new ItemStack(MedicalItems.GEIGER_COUNTER.get());
        if (on) counter.set(Geiger.ON.get(), true);
        return counter;
    }

    private static void reads(GameTestHelper h, net.minecraft.world.entity.LivingEntity who, float reading, String when) {
        told(h);
        Geiger.look(h.getLevel().getServer());
        h.assertTrue(Geiger.reading(who) == reading, when + ": it reads " + Geiger.reading(who) + ", not " + reading);
    }

    /** The use key switches it on and off; it stays as it is in the backpack, and is used up by nothing. */
    @GameTest(template = EMPTY, batch = "geiger_switch")
    public static void itSwitchesOnAndOff(GameTestHelper h) {
        ServerPlayer player = player(h);
        player.setItemInHand(InteractionHand.MAIN_HAND, counter(false));
        for (boolean on : new boolean[] {true, false, true}) {
            player.gameMode.useItem(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
            h.assertTrue(GeigerCounterItem.on(player.getMainHandItem()) == on && player.getMainHandItem().getCount() == 1, "used: " + player.getMainHandItem() + ", not " + (on ? "on" : "off"));
        }
        h.assertTrue(ItemStack.isSameItemSameComponents(player.getMainHandItem(), counter(true)) && ItemStack.isSameItemSameComponents(counter(false), new ItemStack(MedicalItems.GEIGER_COUNTER.get())),
                "one switched off is not as a new one");
        leave(player);
        h.succeed();
    }

    /** On, it reads what is where its holder is, wherever on them it is; nothing outside, nothing off, nothing once it is gone. */
    @GameTest(template = EMPTY, batch = "geiger_reads")
    public static void itReadsWhereItIs(GameTestHelper h) {
        ServerPlayer player = player(h);
        Vec3 here = player.position();
        Spot weak = new Spot(here.add(3, 0, 0), 2.5, 0.123), strong = new Spot(here.add(6, 0, 0), 2.5, 8);
        SPOTS.addAll(List.of(weak, strong));
        try {
            player.getInventory().setItem(20, counter(true));
            reads(h, player, 0, "out of it");
            player.moveTo(here.add(2, 0, 0));
            reads(h, player, 0.12f, "at the weak one, in the inventory");
            player.moveTo(here.add(4.5, 0, 0));
            reads(h, player, 8.12f, "where the two meet");
            player.moveTo(here.add(7, 0, 0));
            player.getInventory().setItem(20, ItemStack.EMPTY);
            player.setItemSlot(EquipmentSlot.OFFHAND, counter(true));
            reads(h, player, 8, "in the other hand");
            player.setItemSlot(EquipmentSlot.OFFHAND, counter(false));
            reads(h, player, 0, "off");
            player.setItemSlot(EquipmentSlot.OFFHAND, counter(true));
            reads(h, player, 8, "on again");
            // The whole suit keeps it out of the body, not off the counter.
            for (var piece : MedicalItems.HAZMAT) player.setItemSlot(((net.minecraft.world.item.ArmorItem) piece.get()).getEquipmentSlot(), new ItemStack(piece.get()));
            reads(h, player, 8, "in the suit");
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            reads(h, player, 0, "without one");
        } finally {
            SPOTS.clear();
            leave(player);
        }
        h.succeed();
    }

    /** The least there is of it is read as a hundredth; with the system off there is none. */
    @GameTest(template = EMPTY, batch = "geiger_least")
    public static void theLeastOfIt(GameTestHelper h) {
        ServerPlayer player = player(h);
        SPOTS.add(new Spot(player.position(), 1, 0.0001));
        try {
            player.getInventory().setItem(20, counter(true));
            reads(h, player, 0.01f, "hardly any");
            MedicalConfig.without(Subsystem.RADIATION, () -> reads(h, player, 0, "with the system off"));
        } finally {
            SPOTS.clear();
            leave(player);
        }
        h.succeed();
    }

    /** A companion's works as well as a player's; no other creature's does, nor one lying about. */
    @GameTest(template = EMPTY, batch = "geiger_companion")
    public static void aCompanionsWorksToo(GameTestHelper h) {
        // #apoc:gametest/companions: a companion, here.
        Mob her = h.spawnWithNoFreeWill(EntityType.POLAR_BEAR, new BlockPos(1, 1, 1)), pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(1, 1, 1));
        SPOTS.add(new Spot(her.position(), 3, 1));
        try {
            her.setItemSlot(EquipmentSlot.MAINHAND, counter(true));
            pig.setItemSlot(EquipmentSlot.MAINHAND, counter(true));
            reads(h, her, 1, "a companion's");
            h.assertTrue(Geiger.reading(pig) == 0, "a pig's reads " + Geiger.reading(pig));
        } finally {
            SPOTS.clear();
            her.discard();
            pig.discard();
        }
        h.succeed();
    }

    /** It is read without being asked. */
    @GameTest(template = EMPTY, batch = "geiger_read_by_itself")
    public static void itReadsByItself(GameTestHelper h) {
        ServerPlayer player = player(h);
        SPOTS.add(new Spot(player.position(), 1, 2));
        player.getInventory().setItem(20, counter(true));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(Geiger.reading(player) == 2, "it reads " + Geiger.reading(player)))
                .thenExecute(() -> {
                    SPOTS.clear();
                    leave(player);
                }).thenSucceed();
    }
}
