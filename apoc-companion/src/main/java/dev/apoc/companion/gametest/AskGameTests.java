package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.character.Recruitment;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.recruit.Candidates;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.gear.ordnance.Ordnance;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The characters who join when asked ({@link Recruitment#ASK}; design doc: companions, 入队; the lead, 2026-12-20): each
 * stands, once, a few blocks from where players come aboard for everyone ({@link Candidates}); a player who talks
 * to her has her screen, and asked, she joins him with nothing to pay, as the checks every way of taking one on makes let
 * her ({@link Recruiting#enlist}). In mobs' arena (17 × 4 × 17 of air), its middle standing in for the ark's arrivals;
 * apoc-raid's squads stood in for ({@link TestSquads}). Who has taken whom on is the world's, kept from run to run: each
 * test is a batch of its own, begun and ended with nobody taken on ({@link RecruitGameTests#noHires}).
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class AskGameTests {
    private static final String ARENA = "gametest/arena";

    private AskGameTests() {}

    /** {@code who}, waiting to be asked along at {@code x, z} of the arena. */
    static CompanionEntity candidate(GameTestHelper h, String who, double x, double z) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(x, 1, z));
        Candidates.dress(her, ApocCompanion.id(who));
        return her;
    }

    @GameTest(template = ARENA, batch = "ask_haru")
    public static void haruKeepsHerSummerOutfitAndArmourOnRecall(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        CompanionEntity post = candidate(h, "makino_haru", 8.5, 8.5);
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(post.model().equals(ApocCompanion.id("makino_haru_shop")), "wrong post");
            h.assertTrue(Recruiting.enlist(player, post).ok(), "failed to recruit Haru");
            CompanionEntity her = RecruitGameTests.follower(player);
            h.assertTrue(her.model().equals(ApocCompanion.id("makino_haru_field")) && her.action().equals("act_thanks"), "wrong arrival");
            h.assertTrue(her.persona().specialty() == dev.apoc.companion.character.Specialty.SCOUT, "not a scout");
            h.assertTrue(her.senses().hearing() > 1.1 && her.senses().fov() > 150, "scout senses not loaded");
            var id = her.getUUID();
            her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            her.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            for (Outfit outfit : List.of(Outfit.BEACH, Outfit.SWIM, Outfit.FIELD)) {
                h.assertTrue(HubActions.act(player, HubActions.Kind.OUTFIT, java.util.Optional.of(id),
                        java.util.Optional.of(outfit)).done(), "cannot choose " + outfit);
                h.assertTrue(Duty.set(player, id, false).done() && Duty.set(player, id, true).done(), "recall");
                her = RecruitGameTests.follower(player);
                h.assertTrue(her.getUUID().equals(id) && her.model().equals(ApocCompanion.id("makino_haru_" + outfit.serialName()))
                        && her.outfit().showsGear(), "wrong return outfit " + outfit);
                h.assertTrue(her.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                        && her.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "lost armour");
            }
            h.assertTrue(post.model().equals(ApocCompanion.id("makino_haru_shop")), "re-dressed public post");
            h.assertTrue(post.candidate() && post.getOwnerUUID() == null, "took the post");
        } finally {
            RecruitGameTests.leave(player);
            post.discard();
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "ask_yui")
    public static void yuiKeepsHerSummerOutfitAndArmourOnRecall(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        CompanionEntity post = candidate(h, "haibara_yui", 8.5, 8.5);
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(post.model().equals(ApocCompanion.id("haibara_yui_shop")), "wrong post");
            h.assertTrue(Recruiting.enlist(player, post).ok(), "failed to recruit Yui");
            CompanionEntity her = RecruitGameTests.follower(player);
            h.assertTrue(her.model().equals(ApocCompanion.id("haibara_yui_field")) && her.action().equals("act_thanks"), "wrong arrival");
            h.assertTrue(her.persona().specialty() == dev.apoc.companion.character.Specialty.RECLAIMER, "not a surveyor");
            h.assertTrue(dev.apoc.companion.character.Aptitudes.of(her.persona()).get(dev.apoc.lib.service.Skills.SEARCHING).start() == 4, "survey skill");
            var id = her.getUUID();
            her.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            her.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            for (Outfit outfit : List.of(Outfit.BEACH, Outfit.SWIM, Outfit.FIELD)) {
                h.assertTrue(HubActions.act(player, HubActions.Kind.OUTFIT, java.util.Optional.of(id),
                        java.util.Optional.of(outfit)).done(), "cannot choose " + outfit);
                h.assertTrue(Duty.set(player, id, false).done() && Duty.set(player, id, true).done(), "recall");
                her = RecruitGameTests.follower(player);
                h.assertTrue(her.getUUID().equals(id) && her.model().equals(ApocCompanion.id("haibara_yui_" + outfit.serialName()))
                        && her.outfit().showsGear(), "wrong return outfit " + outfit);
                h.assertTrue(her.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET)
                        && her.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "lost armour");
            }
            h.assertTrue(post.model().equals(ApocCompanion.id("haibara_yui_shop")), "re-dressed public post");
            h.assertTrue(post.candidate() && post.getOwnerUUID() == null, "took the post");
        } finally {
            RecruitGameTests.leave(player);
            post.discard();
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    @GameTest(template = ARENA, batch = "ask_akari")
    public static void akariJoinsOnceWithHerKitAndOwnWardrobe(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        CompanionEntity post = candidate(h, "uzuki_akari", 8.5, 8.5);
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(post.model().equals(ApocCompanion.id("uzuki_akari_shop")), "wrong candidate outfit");
            h.assertTrue(Recruiting.enlist(player, post).ok(), "could not ask Akari");
            CompanionEntity her = RecruitGameTests.follower(player);
            h.assertTrue(her.model().equals(ApocCompanion.id("uzuki_akari_field")) && her.action().equals("act_thanks"), "wrong arrival");
            h.assertTrue(Recruiting.enlist(player, post) == Recruiting.Outcome.HAS_ONE, "repeat recruitment");
            h.assertTrue(CombatGameTests.carried(her, Ordnance.C2_CHARGE.get()) == 1
                    && CombatGameTests.carried(her, Ordnance.M57_DETONATOR.get()) == 1, "missing or duplicated kit");
            var id = her.getUUID();
            var target = java.util.Optional.of(id);
            her.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
            for (Outfit outfit : List.of(Outfit.BEACH, Outfit.SWIM)) {
                h.assertTrue(HubActions.act(player, HubActions.Kind.OUTFIT, target, java.util.Optional.of(outfit)).done(), "cannot wear " + outfit);
                var model = ApocCompanion.id("uzuki_akari_" + outfit.serialName());
                h.assertTrue(her.model().equals(model) && her.outfit().showsGear(), "wrong model or armour hidden in " + outfit);
                h.assertTrue(Duty.set(player, id, false).done() && Duty.set(player, id, true).done(), "recall failed");
                her = RecruitGameTests.follower(player);
                h.assertTrue(id.equals(her.getUUID()) && her.model().equals(model), "lost outfit on return");
                h.assertTrue(her.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)
                        && CombatGameTests.carried(her, Ordnance.C2_CHARGE.get()) == 1
                        && CombatGameTests.carried(her, Ordnance.M57_DETONATOR.get()) == 1, "gear changed on return");
                h.assertTrue(post.model().equals(ApocCompanion.id("uzuki_akari_shop")), "changed the shared candidate");
            }
            h.assertTrue(HubActions.act(player, HubActions.Kind.OUTFIT, target, java.util.Optional.of(Outfit.SHOP)).done()
                    && her.outfit() == Outfit.SHOP, "could not put on her jacket");
        } finally {
            RecruitGameTests.leave(player);
            RecruitGameTests.noHires(h);
        }
        h.succeed();
    }

    /**
     * Asked along, she is his for nothing: no longer waiting, in her field clothes, her gun as it was, noted as his as who
     * she is; neither paid for (she keeps no shop) nor asked again once she is his; and a second of her waits in vain for
     * him while he has her. Her screen asks, not sells, and stays open only while she waits.
     */
    @GameTest(template = ARENA, batch = "ask_joins")
    public static void sheJoinsWhoAsksHer(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        CompanionEntity her = candidate(h, "kotoba", 8.5, 8.5);
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(her.candidate() && her.outfit() == Outfit.SHOP && her.persona().recruit() == Recruitment.ASK, "she does not wait to be asked");
            h.assertTrue(!her.getMainHandItem().isEmpty(), "she waits without her gun");
            h.assertTrue(Recruiting.check(player, her) == Recruiting.Outcome.NOT_FOR_HIRE, "she may be paid for, waiting to be asked");
            h.assertTrue(Recruiting.checkAsk(player, her) == null, "she may not be asked: " + Recruiting.checkAsk(player, her));
            RecruitMenu screen = new RecruitMenu(0, player.getInventory(), her, 0, 0, false, true, "apoc_companion.line.kotoba.greeting.1");
            h.assertTrue(screen.ask() && screen.stillValid(player), "her screen does not ask her along");
            Recruiting.Outcome asked = Recruiting.enlist(player, her);
            h.assertTrue(asked == Recruiting.Outcome.HIRED, "asked, she did not join: " + asked);
            CompanionEntity post = her;
            her = RecruitGameTests.follower(player);
            h.assertTrue(her != post && post.candidate() && post.getOwnerUUID() == null, "the shared post was consumed");
            h.assertTrue(player.getUUID().equals(her.getOwnerUUID()) && !her.candidate() && !her.hasRestriction(), "she is not his, free to follow");
            h.assertTrue(her.outfit() == Outfit.FIELD, "she joined in her everyday clothes");
            h.assertTrue(Hires.of(h.getLevel().getServer()).has(player.getUUID(), "kotoba"), "the world does not have her as his kotoba");
            h.assertTrue(screen.stillValid(player) && Recruiting.enlist(player, post) == Recruiting.Outcome.HAS_ONE,
                    "a stale click could grant another copy");
            h.assertTrue(Recruiting.enlist(player, her) == Recruiting.Outcome.NOT_FOR_HIRE, "she was asked again once his");
            CompanionEntity another = candidate(h, "kotoba", 5.5, 8.5);
            h.assertTrue(Recruiting.checkAsk(player, another) == Recruiting.Outcome.HAS_ONE, "a second kotoba may join him");
            CompanionEntity other = candidate(h, "nekoyashiki", 11.5, 8.5);
            h.assertTrue(Recruiting.checkAsk(player, other) == null, "having kotoba keeps another character from him");
            h.succeed();
        } finally {
            RecruitGameTests.leave(player);
            RecruitGameTests.noHires(h);
        }
    }

    /**
     * Shot dead while she waits, nobody's, she is gone for good and leaves nothing: the gun she stood with goes with her,
     * since another of her stands in her place a few seconds on with a gun of her own.
     */
    @GameTest(template = ARENA, batch = "ask_drops")
    public static void sheLeavesNothingShotWhileSheWaits(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        CompanionEntity her = candidate(h, "nekoyashiki", 8.5, 8.5);
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            h.assertTrue(!her.getMainHandItem().isEmpty(), "she waits without her gun");
            her.hurt(h.getLevel().damageSources().playerAttack(player), 10_000);
            h.assertTrue(!her.isAlive(), "shot, she lives on");
            List<ItemEntity> left = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(her.blockPosition()).inflate(4));
            h.assertTrue(left.isEmpty(), "she left " + left.stream().map(i -> i.getItem().toString()).toList());
            h.succeed();
        } finally {
            RecruitGameTests.leave(player);
            RecruitGameTests.noHires(h);
        }
    }

    /**
     * About the arrivals point, each who joins when asked stands once: none on it, nor close to another, nor in the way
     * through a door; all in their everyday clothes; looked over again, nobody more. Only a missing representative is replaced.
     */
    @GameTest(template = ARENA, batch = "ask_stand")
    public static void eachStandsOnceForEveryone(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        BlockPos at = h.absolutePos(new BlockPos(8, 1, 8));
        // A door 3 blocks west of the point, where one would stand first were it not there.
        BlockPos door = new BlockPos(5, 1, 8);
        h.setBlock(door, net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState());
        h.setBlock(door.above(), net.minecraft.world.level.block.Blocks.OAK_DOOR.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        ServerPlayer player = RecruitGameTests.player(h, 8.5, 12.5);
        try {
            List<ResourceLocation> who = Candidates.characters();
            h.assertTrue(who.size() == 7 && who.contains(ApocCompanion.id("reserve_assault")) && who.contains(ApocCompanion.id("haibara_yui")) && who.contains(ApocCompanion.id("makino_haru")) && who.contains(ApocCompanion.id("uzuki_akari")), "wrong public candidates: " + who);
            List<CompanionEntity> stood = Candidates.stand(h.getLevel(), at);
            h.assertTrue(stood.size() == who.size(), "not each stood: " + stood.size());
            Set<ResourceLocation> seen = new HashSet<>();
            for (CompanionEntity c : stood) {
                seen.add(c.character());
                h.assertTrue(c.candidate() && c.outfit() == Outfit.SHOP && c.getOwnerUUID() == null, c.character() + " does not wait");
                h.assertTrue(c.position().distanceTo(Vec3.atBottomCenterOf(at)) >= 3 - 0.01, c.character() + " stands on the way in");
                BlockPos doorAt = h.absolutePos(door);
                h.assertTrue(Math.abs(c.getBlockX() - doorAt.getX()) > 2 || Math.abs(c.getBlockZ() - doorAt.getZ()) > 2, c.character() + " stands in the doorway");
                for (CompanionEntity d : stood) {
                    if (c != d) h.assertTrue(c.position().distanceTo(d.position()) >= 2 - 0.01, c.character() + " stands on " + d.character());
                }
            }
            h.assertTrue(seen.equals(new HashSet<>(who)), "one stood twice: " + seen);
            h.assertTrue(Candidates.stand(h.getLevel(), at).isEmpty(), "looked over again, more stood");
            CompanionEntity kotoba = stood.stream().filter(c -> c.character().getPath().equals("kotoba")).findFirst().orElseThrow();
            h.assertTrue(Recruiting.enlist(player, kotoba) == Recruiting.Outcome.HIRED, "kotoba did not join");
            h.assertTrue(Candidates.stand(h.getLevel(), at).isEmpty(), "another stood in kotoba's place while she is his");
            h.assertTrue(kotoba.isAlive() && kotoba.getOwnerUUID() == null, "recruitment removed the public candidate");
            CompanionEntity duplicate = candidate(h, "kotoba", 9.5, 9.5);
            h.assertTrue(Candidates.stand(h.getLevel(), at).isEmpty() && (duplicate.isRemoved() != kotoba.isRemoved()), "duplicate public posts");
            if (!duplicate.isRemoved()) duplicate.discard();
            kotoba.discard();
            List<CompanionEntity> again = Candidates.stand(h.getLevel(), at);
            h.assertTrue(again.size() == 1 && again.get(0).character().getPath().equals("kotoba"), "kotoba did not stand again: " + again.size());
            h.succeed();
        } finally {
            RecruitGameTests.leave(player);
            RecruitGameTests.noHires(h);
        }
    }
}
