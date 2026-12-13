package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ship.DeckCold;
import dev.apoc.lib.event.ClimateEvent;
import java.util.List;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The open deck's cold (M3b): batch {@value #DECK} stands the overworld in for the hull's dimension, with no hull, since
 * the cold goes by what is overhead and nothing in the hull.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class DeckColdTests {
    private static final String EMPTY = "gametest/empty";
    static final String DECK = "apoc_ark.deck_cold";

    private DeckColdTests() {}

    @BeforeBatch(batch = DECK)
    public static void overworldIsTheHull(ServerLevel level) {
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.OVERWORLD));
    }

    @AfterBatch(batch = DECK)
    public static void afterDeck(ServerLevel level) {
        ArkConfig.overrideShip(null);
    }

    /**
     * Out under the sky it is 25 degrees colder; under a roof, or anywhere but the hull's dimension, it is not. With nobody
     * keeping a body temperature (no apoc-medical, as on this server) the open deck freezes: a point every twenty seconds
     * for each piece of warm clothing missing, none in all four.
     */
    @GameTest(template = EMPTY, batch = DECK, skyAccess = true)
    public static void theOpenDeckIsCold(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {
            Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
            p.moveTo(at.x, at.y, at.z, 0, 0);
        });
        player.setGameMode(GameType.SURVIVAL);
        // A joining player cannot be hurt for three seconds.
        ObfuscationReflectionHelper.setPrivateValue(ServerPlayer.class, player, 0, "spawnInvulnerableTime");
        try {
            h.assertTrue(felt(player).equals(List.of(new ClimateEvent.Term(DeckCold.DECK, -25))), "on the open deck " + felt(player));
            h.setBlock(1, 4, 1, Blocks.STONE);
            h.assertTrue(felt(player).isEmpty(), "under a roof " + felt(player));
            player.setHealth(20);
            for (int i = 0; i < 10; i++) second(player);
            h.assertTrue(player.getHealth() == 20, "frozen under a roof: " + player.getHealth());
            h.setBlock(1, 4, 1, Blocks.AIR);

            for (int i = 0; i < 4; i++) second(player);
            h.assertTrue(player.getHealth() == 20, "frozen within five seconds, with all four pieces missing: " + player.getHealth());
            second(player);
            h.assertTrue(player.getHealth() == 19, "not frozen in five seconds, with all four pieces missing: " + player.getHealth());
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.LEATHER_LEGGINGS));
            for (int i = 0; i < 19; i++) second(player);
            h.assertTrue(player.getHealth() == 19, "frozen within twenty seconds, with one piece missing: " + player.getHealth());
            // Dressed for it a moment, and in again: what was owed is still owed, and leaving and coming back keeps it too.
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
            second(player);
            player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            second(player);
            h.assertTrue(player.getHealth() == 18, "not frozen in twenty seconds, with one piece missing: " + player.getHealth());
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
            for (int i = 0; i < 40; i++) second(player);
            h.assertTrue(player.getHealth() == 18, "frozen in all four pieces: " + player.getHealth());

            ArkConfig.overrideShip(null);
            h.assertTrue(felt(player).isEmpty(), "out of the hull's dimension " + felt(player));
            ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.OVERWORLD));
        } finally {
            player.server.getPlayerList().remove(player);
        }
        h.succeed();
    }

    private static List<ClimateEvent.Term> felt(ServerPlayer player) {
        return NeoForge.EVENT_BUS.post(new ClimateEvent(player, player.blockPosition())).terms();
    }

    /** A second of the deck's cold; past the half-second a hit leaves a player safe from the next. */
    private static void second(ServerPlayer player) {
        player.invulnerableTime = 0;
        DeckCold.second(player);
    }
}
