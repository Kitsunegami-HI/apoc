package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.hub.HubViews;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Candidates;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.lib.service.CompanionQuery;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class RosterGameTests {
    private static final String ARENA = "gametest/arena";

    private RosterGameTests() {}

    @GameTest(template = ARENA, batch = "roster_shared")
    public static void bothPlayersCanAskAllThreeAtOnePost(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 8.5);
        ServerPlayer b = RecruitGameTests.player(h, 9.5, 8.5);
        Hires hires = Hires.of(a.server);
        try {
            BlockPos pos = h.absolutePos(new BlockPos(8, 1, 8));
            List<CompanionEntity> posts = Candidates.stand(h.getLevel(), pos);
            h.assertTrue(posts.size() == 3, "missing posts");
            for (CompanionEntity post : posts) {
                for (ServerPlayer player : List.of(a, b)) {
                    h.assertTrue(Recruiting.enlist(player, post).ok(), "could not recruit " + post.character());
                    h.assertTrue(Recruiting.enlist(player, post) == Recruiting.Outcome.HAS_ONE, "repeat click accepted");
                }
                h.assertTrue(post.candidate() && post.getOwnerUUID() == null, "recruitment took a post");
            }
            List<UUID> first = hires.companionsOf(a.getUUID()), second = hires.companionsOf(b.getUUID());
            h.assertTrue(first.size() == 3 && second.size() == 3 && java.util.Collections.disjoint(first, second), "shared roster");
            h.assertFalse(Duty.set(b, first.getFirst(), false).done(), "another player recalled her");
            RecruitGameTests.leave(a);
            h.assertTrue(first.stream().allMatch(id -> hires.parked(id) && Whereabouts.find(b.server, id) == null), "offline entities left behind");
            h.assertTrue(second.stream().allMatch(id -> Whereabouts.find(b.server, id) != null), "wrong owner affected");
            h.assertTrue(Candidates.stand(h.getLevel(), pos).isEmpty(), "posts multiplied");
        } finally {
            RecruitGameTests.leave(a);
            RecruitGameTests.leave(b);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "roster_rejoin", timeoutTicks = 120)
    public static void reconnectOnlyRestoresPreviouslyDeployedCompanions(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 9.5);
        UUID owner = a.getUUID();
        Hires hires = Hires.of(a.server);
        CompanionEntity post = AskGameTests.candidate(h, "kotoba", 6.5, 8.5);
        h.assertTrue(Recruiting.enlist(a, post).ok(), "first join");
        CompanionEntity her = RecruitGameTests.follower(a);
        UUID id = her.getUUID();
        her.setSatiety(61);
        her.setHealth(13);
        her.setOutfit(Outfit.SHOP);
        Carried.put(her, new ItemStack(Items.EMERALD, 7));
        h.assertTrue(Recruiting.enlist(a, AskGameTests.candidate(h, "nekoyashiki", 7.5, 8.5)).ok(), "second join");
        UUID off = hires.companionsOf(owner).getLast();
        h.assertTrue(Duty.set(a, off, false).done() && Duty.set(a, off, false).done(), "recall was not idempotent");
        RecruitGameTests.leave(a);
        h.assertTrue(her.isRemoved() && CompanionQuery.get().onDutyOf(owner).isEmpty(), "logout did not release places");
        var registries = h.getLevel().registryAccess();
        CompoundTag tag = hires.save(new CompoundTag(), registries);
        Hires read = Hires.read(tag, registries);
        h.assertTrue(read.parked(id) && read.parked(off) && read.of(id).orElseThrow().onDuty()
                && !read.of(off).orElseThrow().onDuty() && tag.equals(read.save(new CompoundTag(), registries)), "saved intent or body lost");
        ServerPlayer back = RecruitGameTests.player(h, 12.5, 12.5, owner);
        h.startSequence().thenIdle(24).thenExecute(() -> {
            try {
                CompanionEntity restored = Whereabouts.find(back.server, id);
                h.assertTrue(restored != null && restored != her && restored.distanceTo(back) < 6, "no restore near owner");
                h.assertTrue(restored.satiety() == 61 && restored.getHealth() == 13 && restored.outfit() == Outfit.SHOP, "condition reset");
                h.assertTrue(Carried.count(restored, new ItemStack(Items.EMERALD)) == 7, "inventory lost or doubled");
                h.assertTrue(hires.parked(off) && Whereabouts.find(back.server, off) == null && CompanionQuery.get().onDutyOf(owner).equals(List.of(id)),
                        "recalled companion returned too");
                h.assertTrue(Duty.set(back, id, true).done() && Whereabouts.find(back.server, id) == restored, "duplicate summon");
                h.assertTrue(Duty.set(back, off, true).done() && Whereabouts.find(back.server, off) != null, "manual return failed");
            } finally {
                RecruitGameTests.leave(back);
                RecruitGameTests.noHires(h);
            }
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_blocked")
    public static void noFootingCostsNothingAndDoesNotConsumeSnapshots(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer owner = RecruitGameTests.player(h, 8.5, 8.5);
        Hires hires = Hires.of(owner.server);
        CompanionEntity post = ShopkeeperGameTests.senryou(h, 2.5, 8.5);
        TestWallet.BALANCES.put(owner.getUUID(), Recruiting.price());
        try {
            for (BlockPos p : BlockPos.betweenClosed(new BlockPos(4, 1, 4), new BlockPos(12, 3, 12))) {
                if (p.getX() != 8 || p.getZ() != 8) h.setBlock(p, net.minecraft.world.level.block.Blocks.STONE);
            }
            h.assertTrue(Recruiting.hire(owner, post) == Recruiting.Outcome.NO_SPACE && Recruiting.balance(owner) == Recruiting.price()
                    && hires.companionsOf(owner.getUUID()).isEmpty(), "blocked recruitment charged the player");
            var clear = h.absolutePos(new BlockPos(2, 1, 6)).getBottomCenter();
            var sealed = owner.position();
            owner.moveTo(clear);
            h.assertTrue(Recruiting.hire(owner, post).ok(), "could not try again on open ground");
            CompanionEntity her = RecruitGameTests.follower(owner);
            UUID id = her.getUUID();
            her.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(HubViews.build(owner).mates().getFirst().state() == HubView.State.DISTANT, "missing remote recall");
            h.assertTrue(Duty.set(owner, id, false).done() && hires.parked(id), "remote recall failed");
            owner.moveTo(sealed);
            h.assertFalse(Duty.set(owner, id, true).done() || !hires.parked(id) || hires.onDuty(id), "blocked summon lost her");
            owner.moveTo(clear);
            h.assertTrue(Duty.set(owner, id, true).done() && RecruitGameTests.follower(owner).getUUID().equals(id), "retry failed");
        } finally {
            RecruitGameTests.leave(owner);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "roster_post", timeoutTicks = 60)
    public static void aDisplacedPostKeepsItsHome(GameTestHelper h) {
        CompanionEntity post = AskGameTests.candidate(h, "kotoba", 3.5, 8.5);
        BlockPos home = post.getRestrictCenter();
        post.moveTo(h.absolutePos(new BlockPos(12, 1, 8)).getBottomCenter());
        CompanionEntity copy = ApocCompanion.COMPANION.get().create(h.getLevel());
        copy.load(post.saveWithoutId(new CompoundTag()));
        h.assertTrue(copy.candidate() && copy.getRestrictCenter().equals(home), "home changed on save");
        h.startSequence().thenIdle(4).thenExecute(() -> h.assertTrue(post.isAlive() && post.blockPosition().closerThan(home, 3),
                "a push made a roaming candidate")).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "roster_unload")
    public static void unloadedChunkCannotDuplicateARecalledHire(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        ServerPlayer a = RecruitGameTests.player(h, 8.5, 10.5);
        Hires hires = Hires.of(a.server);
        h.assertTrue(Recruiting.enlist(a, AskGameTests.candidate(h, "kotoba", 8.5, 8.5)).ok(), "join");
        CompanionEntity her = RecruitGameTests.follower(a);
        UUID id = her.getUUID();
        CompoundTag old = her.saveWithoutId(new CompoundTag());
        her.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        RecruitGameTests.leave(a);
        h.assertTrue(hires.parked(id), "unloaded companion not stored");
        ServerPlayer back = RecruitGameTests.player(h, 8.5, 10.5, a.getUUID());
        try {
            TestSquadControl.form(a.getUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            Hires.Hire hire = hires.of(id).orElseThrow();
            Roster.tick(back.server, hires, hire, null);
            h.assertTrue(hires.parked(id) && HubViews.build(back).mates().getFirst().state() == HubView.State.RETURNING, "ignored full squad");
            TestSquadControl.reset();
            Roster.tick(back.server, hires, hire, null);
            CompanionEntity restored = RecruitGameTests.follower(back);
            restored.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            CompanionEntity stale = ApocCompanion.COMPANION.get().create(h.getLevel());
            stale.load(old);
            h.assertFalse(h.getLevel().addFreshEntity(stale), "older chunk copy accepted");
        } finally {
            TestSquadControl.reset();
            RecruitGameTests.leave(back);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }
}
