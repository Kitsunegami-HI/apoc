package dev.apoc.trade.gametest;

import dev.apoc.lib.event.SortieEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.bounty.Bounties;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Fox;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Bounties: here 5 for a silverfish, 3 for any arthropod, 7 for a fox by its colour, 4 for a chicken by what it does not say. And what players get advancements for. */
@GameTestHolder(ApocTrade.MODID)
@PrefixGameTestTemplate(false)
public final class BountyTests {
    private static final String EMPTY = "gametest/empty";

    private static void with(GameTestHelper h, Consumer<ServerPlayer> test) {
        ServerPlayer player = TestPlayers.join(h);
        try {
            test.accept(player);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    private static void kill(GameTestHelper h, ServerPlayer player, EntityType<? extends LivingEntity> type) {
        LivingEntity victim = h.spawn(type, 1, 1, 1);
        victim.hurt(h.getLevel().damageSources().playerAttack(player), 1000);
        h.assertTrue(victim.isDeadOrDying(), type + " did not die");
        victim.discard();
    }

    private static void has(GameTestHelper h, ServerPlayer player, long money) {
        long has = Accounts.get(player.server).total(player.getUUID());
        h.assertTrue(has == money, "should have " + money + ", not " + has);
    }

    /** Twice for the first of each kind; the highest of several; nothing for the rest. */
    @GameTest(template = EMPTY)
    public static void theFirstOfEachKindPaysTwice(GameTestHelper h) {
        with(h, player -> {
            kill(h, player, EntityType.PIG);
            has(h, player, 0);
            h.assertFalse(TestPlayers.has(player, TradeMilestones.BOUNTY), "an advancement for a pig");
            kill(h, player, EntityType.SILVERFISH);
            has(h, player, 10);
            h.assertTrue(TestPlayers.has(player, TradeMilestones.BOUNTY), "no advancement for the first bounty");
            kill(h, player, EntityType.SILVERFISH);
            has(h, player, 15);
            kill(h, player, EntityType.ENDERMITE);
            has(h, player, 21);
        });
    }

    /** Where a type is many, as the bosses are, the first of each pays twice; one that does not say which it is goes by its type. */
    @GameTest(template = EMPTY)
    public static void theFirstOfEachOfATypePaysTwice(GameTestHelper h) {
        with(h, player -> {
            fox(h, player, Fox.Type.RED);
            has(h, player, 14);
            fox(h, player, Fox.Type.SNOW);
            has(h, player, 28);
            fox(h, player, Fox.Type.RED);
            has(h, player, 35);
            CompoundTag saved = Bounties.get(player.server).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag again = Bounties.load(saved, h.getLevel().registryAccess()).save(new CompoundTag(), h.getLevel().registryAccess());
            h.assertTrue(again.getCompound(player.getStringUUID()).getCompound("killed").getAllKeys().equals(Set.of("minecraft:fox#red", "minecraft:fox#snow")),
                    "kept as " + again.getCompound(player.getStringUUID()));
            kill(h, player, EntityType.CHICKEN);
            has(h, player, 43);
            kill(h, player, EntityType.CHICKEN);
            has(h, player, 47);
        });
    }

    private static void fox(GameTestHelper h, ServerPlayer player, Fox.Type type) {
        Fox fox = h.spawn(EntityType.FOX, 1, 1, 1);
        fox.setVariant(type);
        fox.hurt(h.getLevel().damageSources().playerAttack(player), 1000);
        h.assertTrue(fox.isDeadOrDying(), "the fox did not die");
        fox.discard();
    }

    /** On a sortie it waits for the extraction, and is lost without. */
    @GameTest(template = EMPTY)
    public static void bountiesWaitForTheExtraction(GameTestHelper h) {
        with(h, player -> {
            NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, UUID.randomUUID(), BlockPos.ZERO));
            kill(h, player, EntityType.SILVERFISH);
            kill(h, player, EntityType.SILVERFISH);
            has(h, player, 0);
            CompoundTag saved = Bounties.get(player.server).save(new CompoundTag(), h.getLevel().registryAccess());
            CompoundTag again = Bounties.load(saved, h.getLevel().registryAccess()).save(new CompoundTag(), h.getLevel().registryAccess());
            h.assertTrue(again.getCompound(player.getStringUUID()).equals(saved.getCompound(player.getStringUUID()))
                    && again.getCompound(player.getStringUUID()).getLong("waiting") == 15, "kept as " + again.getCompound(player.getStringUUID()));
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), ApocTrade.id("gametest")));
            has(h, player, 15);

            NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, UUID.randomUUID(), BlockPos.ZERO));
            kill(h, player, EntityType.SILVERFISH);
            NeoForge.EVENT_BUS.post(new SortieEvent.Fail(player, UUID.randomUUID(), SortieEvent.Reason.DIED));
            NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, UUID.randomUUID(), ApocTrade.id("gametest")));
            has(h, player, 15);
            kill(h, player, EntityType.SILVERFISH);
            has(h, player, 20);
        });
    }

    /** The other firsts: a commission, trust, an unlock. (The first trade is in {@link ServiceTests}.) */
    @GameTest(template = EMPTY)
    public static void firstsAreAdvancements(GameTestHelper h) {
        with(h, player -> {
            ResourceLocation guild = ApocTrade.id("gametest/guild"), deliver = ApocTrade.id("gametest/deliver");
            for (ResourceLocation id : List.of(TradeMilestones.COMMISSION, TradeMilestones.TRUST, TradeMilestones.UNLOCK)) {
                h.assertFalse(TestPlayers.has(player, id), "has " + id + " already");
            }
            Commissions.act(player, guild, deliver);
            player.getInventory().add(new ItemStack(Items.STICK, 8));
            Commissions.act(player, guild, deliver);
            h.assertTrue(TestPlayers.has(player, TradeMilestones.COMMISSION), "none for a commission");
            Trust.get(player.server).add(player.getUUID(), guild, 500);
            Trust.risen(player, guild, 1, Component.empty());
            h.assertTrue(TestPlayers.has(player, TradeMilestones.TRUST), "none for trust");
            Unlocks.give(player, ApocTrade.id("gametest/spear"));
            h.assertTrue(TestPlayers.has(player, TradeMilestones.UNLOCK), "none for an unlock");
        });
    }
}
