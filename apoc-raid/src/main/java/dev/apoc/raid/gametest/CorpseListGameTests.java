package dev.apoc.raid.gametest;

import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.CorpseRegistry;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Where players' corpses lie, for the other mods (the lib's {@link CorpseQuery}, 1.14.0): every corpse still there, kept
 * with the world, until it is emptied, its time is up or it is destroyed.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class CorpseListGameTests {
    private static final String EMPTY = "gametest/empty";

    private CorpseListGameTests() {}

    private static @Nullable CorpseEntity die(ServerPlayer player) {
        player.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
        CorpseTestHooks.record();
        player.kill();
        for (CorpseEvent e : CorpseTestHooks.stop()) {
            if (e instanceof CorpseEvent.Created c && c.owner().equals(player.getUUID()) && c.level().getEntity(c.corpseId()) instanceof CorpseEntity corpse) return corpse;
        }
        return null;
    }

    private static Optional<CorpseQuery.Corpse> listed(MinecraftServer server, CorpseEntity corpse) {
        return CorpseQuery.get().lying(server).stream().filter(c -> c.corpse().equals(corpse.getUUID())).findFirst();
    }

    /**
     * raid provides the query: a corpse is listed as it is made, whose and where, and still after a restart; once its owner
     * has put everything back on, it is not.
     */
    @GameTest(template = EMPTY)
    public static void aCorpseIsListedUntilItsOwnerTakesItAllBack(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer dead = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        ServerPlayer owner = dead;
        try {
            CorpseEntity corpse = die(dead);
            h.assertTrue(corpse != null, "no corpse");
            CorpseQuery.Corpse found = listed(server, corpse).orElse(null);
            h.assertTrue(found != null, "the corpse is not listed");
            h.assertTrue(found.owner().equals(dead.getUUID()) && found.ownerName().equals(dead.getGameProfile().getName()), "listed as someone else's: " + found);
            h.assertTrue(found.pos().dimension().equals(h.getLevel().dimension()) && found.pos().pos().equals(corpse.blockPosition()),
                    "listed at " + found.pos() + ", not where it lies, " + corpse.blockPosition());
            CorpseRegistry.reloadForTests(server);
            h.assertTrue(listed(server, corpse).equals(Optional.of(found)), "read back, the corpse is listed as " + listed(server, corpse));
            owner = server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
            owner.setShiftKeyDown(true);
            corpse.interact(owner, InteractionHand.MAIN_HAND);
            h.assertTrue(corpse.isRemoved(), "the emptied corpse stayed");
            h.assertTrue(listed(server, corpse).isEmpty(), "the emptied corpse is still listed");
        } finally {
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(owner);
        }
        h.succeed();
    }

    /**
     * Destroyed (here by /kill), a corpse goes off the list. One whose time is up is off it at once, before it has even
     * ticked: where its chunk is not loaded it would go as soon as it is.
     */
    @GameTest(template = EMPTY)
    public static void destroyedAndExpiredCorpsesAreNotListed(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer first = RaidTestPlayers.at(h, 1.5, 1, 1.5), second = RaidTestPlayers.at(h, 2.5, 1, 2.5);
        try {
            CorpseEntity killed = die(first), old = die(second);
            h.assertTrue(killed != null && old != null, "no corpses");
            h.assertTrue(listed(server, killed).isPresent() && listed(server, old).isPresent(), "the corpses are not listed");
            killed.kill();
            h.assertTrue(listed(server, killed).isEmpty(), "a destroyed corpse is still listed");
            old.backdate(RaidConfig.corpseLifetimeMinutes() * 60L * 20L);
            h.assertTrue(listed(server, old).isEmpty(), "a corpse whose time is up is still listed");
            old.kill();
        } finally {
            RaidTestPlayers.leave(first);
            RaidTestPlayers.leave(second);
        }
        h.succeed();
    }

    /**
     * Emptied by someone looking in, a corpse stays until they close it, but is off the list at once; filled again before
     * that, it is back on.
     */
    @GameTest(template = EMPTY)
    public static void anEmptiedCorpseIsOffTheListWhileItIsStillOpen(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        try {
            CorpseEntity corpse = die(player);
            h.assertTrue(corpse != null, "no corpse");
            h.assertTrue(listed(server, corpse).isPresent(), "the corpse is not listed");
            for (int i = 0; i < corpse.search().size(); i++) corpse.search().setItem(i, ItemStack.EMPTY);
            corpse.searchChanged();
            h.assertFalse(corpse.isRemoved(), "the corpse went while still open");
            h.assertTrue(listed(server, corpse).isEmpty(), "the emptied corpse is still listed");
            corpse.search().setItem(0, new ItemStack(Items.DIRT));
            corpse.searchChanged();
            h.assertTrue(listed(server, corpse).isPresent(), "filled again, the corpse is not listed");
            corpse.kill();
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }
}
