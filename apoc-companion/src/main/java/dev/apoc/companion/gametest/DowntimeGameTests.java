package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.*;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Doing;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class DowntimeGameTests {
    private static ServerPlayer owner(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        TestMedical.DOWN.clear();
        TestMedical.HURT.clear();
        TestMedical.DISABLED.clear();
        return player(h, 20.5, 8.5, 0);
    }

    private static CompanionEntity hire(GameTestHelper h, ServerPlayer owner, int x) {
        CompanionEntity c = companion(h, x + .5, 9.5, owner, x < 20 ? "kotoba" : "senryou", WeaponClass.RIFLE);
        Recruiting.join(c, owner.getUUID());
        c.setSatiety(55);
        return c;
    }

    @GameTest(template = FIELD, batch = "present_cast")
    public static void eachCompanionSignsADifferentKeepsake(GameTestHelper h) {
        var p = owner(h);
        var seen = new java.util.HashSet<net.minecraft.world.item.Item>();
        var hires = dev.apoc.companion.recruit.Hires.of(p.server);
        for (String role : List.of("senryou", "nekoyashiki", "kotoba", "kosaka_akane",
                "uzuki_akari", "makino_haru", "haibara_yui")) {
            var c = companion(h, 18.5, 9.5, p, role, WeaponClass.RIFLE);
            Recruiting.join(c, p.getUUID());
            var profile = dev.apoc.companion.bond.Memento.of(c);
            var response = new dev.apoc.companion.bond.Disposition.Response(30, 26, 1, dev.apoc.companion.face.Face.CONTENT);
            hires.remember(c, p.getUUID(), profile.favourite(), response);
            h.assertTrue(hires.gift(p, c) == dev.apoc.companion.bond.Closeness.Reply.TOKEN, "no gift " + role);
            var stack = dev.apoc.companion.bond.Memento.signed(profile, p, c, profile.favourite());
            var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA).copyTag();
            h.assertTrue(seen.add(stack.getItem()) && data.getUUID("recipient").equals(p.getUUID())
                    && data.getUUID("giver").equals(c.getUUID()) && stack.getMaxStackSize() == 1, "bad signature " + role);
            hires.remember(c, p.getUUID(), Bond.Event.HIT, response);
            h.assertTrue(hires.gift(p, c) == dev.apoc.companion.bond.Closeness.Reply.NONE, "ignored recent hit");
            hires.forget(c.getUUID());
            c.discard();
        }
        end(h, p);
        h.succeed();
    }

    @GameTest(template = FIELD, batch = "present_once", timeoutTicks = 610)
    public static void aGiftSurvivesFullPocketsAndRecall(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        var hires = dev.apoc.companion.recruit.Hires.of(p.server);
        var token = ApocCompanion.MEMENTOS.get("snow_prescription").get();
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            hires.remember(c, p.getUUID(), Bond.Event.AID, new dev.apoc.companion.bond.Disposition.Response(
                    35, 30, 8, dev.apoc.companion.face.Face.CONTENT));
            for (int i = 0; i < 36; i++) p.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        }).thenIdle(10).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, at(c), WheelEntry.GIFT);
        }).thenWaitUntil(() -> h.assertTrue(dev.apoc.companion.bond.Memento.handing(c), "no approach"))
          .thenIdle(20).thenExecute(() -> {
              h.assertTrue(hires.presentedAt(p.getUUID(), c.getUUID()) < 0 && p.getInventory().countItem(token) == 0, "lost gift");
              p.getInventory().clearContent();
          }).thenIdle(128).thenExecute(() -> {
              p.setOnGround(true);
              Squads.wheel(p, at(c), WheelEntry.GIFT);
          }).thenWaitUntil(() -> h.assertTrue(dev.apoc.companion.bond.Memento.handing(c), "no retry"))
          .thenIdle(9).thenExecute(() -> h.assertTrue(p.getInventory().countItem(token) == 0, "early delivery"))
          .thenIdle(13).thenExecute(() -> {
              h.assertTrue(p.getInventory().countItem(token) == 1, "no item");
              var reload = dev.apoc.companion.recruit.Hires.read(hires.save(new net.minecraft.nbt.CompoundTag(),
                      p.registryAccess()), p.registryAccess());
              h.assertTrue(reload.presentedAt(p.getUUID(), c.getUUID()) >= 0
                      && reload.presentedAt(java.util.UUID.randomUUID(), c.getUUID()) < 0
                      && reload.gift(p, c) != dev.apoc.companion.bond.Closeness.Reply.TOKEN, "bad gift history");
              h.assertTrue(hires.bond(p.getUUID(), c.getUUID()).affection() == 35, "gift boosted relationship");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "present_auto", timeoutTicks = 800)
    public static void aHungryOwnerGetsOneSnackAndCanDecline(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        var hires = dev.apoc.companion.recruit.Hires.of(p.server);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            p.getFoodData().setFoodLevel(9);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            hires.remember(c, p.getUUID(), Bond.Event.COMPANY, new dev.apoc.companion.bond.Disposition.Response(
                    18, 17, 5, dev.apoc.companion.face.Face.CONTENT));
        }).thenWaitUntil(() -> h.assertTrue(dev.apoc.companion.bond.Memento.handing(c), "did not bring food"))
          .thenExecute(() -> p.setShiftKeyDown(true))
          .thenIdle(5).thenExecute(() -> {
              p.setShiftKeyDown(false);
              h.assertTrue(!c.together().engaged() && p.getInventory().countItem(Items.APPLE) == 0, "not canceled");
          }).thenIdle(125).thenExecute(() -> {
              p.setOnGround(true);
              Squads.wheel(p, at(c), WheelEntry.GIFT);
          }).thenWaitUntil(() -> h.assertTrue(p.getInventory().countItem(Items.APPLE) == 1, "no snack"))
          .thenExecute(() -> {
              h.assertTrue(hires.gift(p, c) == dev.apoc.companion.bond.Closeness.Reply.NONE, "snack farm");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "together_carry", timeoutTicks = 200)
    public static void cradleIsOnlyForAnAwakeOffDutyFollower(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            h.assertTrue(c.startRiding(p, true), "mount failed");
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(c.togetherPose() == Pose.NONE, "cradle on duty");
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
        }).thenIdle(6).thenExecute(() -> {
            h.assertTrue(c.togetherPose() == Pose.CRADLE, "no cradle " + c.body().describe());
            TestMedical.down(c, true);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(c.togetherPose() == Pose.NONE, "cradle during rescue");
            TestMedical.down(c, false);
            c.stopRiding();
            end(h, p, c);
        }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "grooming", timeoutTicks = 340)
    public static void brushRequiresTrustAndSwitchesPartsWithoutDroppingTheRequest(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.COMB_TAIL);
            h.assertTrue(!c.together().engaged(), "accepted a stranger");
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(35, 34, 8, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, at(c), WheelEntry.TOWEL);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.BRUSH, "no towel"))
          .thenIdle(166).thenExecute(() -> {
              h.assertTrue(c.together().recentCare(p).equals("towel"), "missed drying");
              Squads.wheel(p, at(c), WheelEntry.BRUSH);
          }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.BRUSH, "no hair care"))
          .thenIdle(25).thenExecute(() -> {
              h.assertTrue(!dev.apoc.companion.bond.Together.opposite(c.reaction()), "wrong hair variant");
              Squads.wheel(p, at(c), WheelEntry.COMB_TAIL);
          }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.BRUSH
                  && dev.apoc.companion.bond.Together.opposite(c.reaction()), "tail variant lost"))
          .thenExecute(() -> p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BREAD)))
          .thenIdle(4).thenExecute(() -> {
              h.assertTrue(c.reaction() == 0 && !c.together().engaged(), "stale grooming");
              h.assertTrue(c.together().recentCare(p).equals("towel"), "interruption replaced care");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "tender_offer", timeoutTicks = 770)
    public static void afterASharedMealSheAsksBeforeNuzzling(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 22);
        h.startSequence().thenIdle(31).thenExecute(() -> {
            p.setOnGround(true);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.MEAL,
                    new dev.apoc.companion.bond.Disposition.Response(26, 22, 6, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.OFFER, "no offer"))
          .thenIdle(20).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.OFFER
                      && dev.apoc.companion.bond.Together.part(c.reaction()) == Pose.RUB, "did not wait for answer");
              Squads.wheel(p, at(c), WheelEntry.ANSWER);
          }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.RUB, "no nuzzle"))
          .thenExecute(() -> p.setShiftKeyDown(true))
          .thenIdle(4).thenExecute(() -> {
              h.assertTrue(!c.together().engaged() && c.reaction() == 0, "stale nuzzle");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "tender_pillow", timeoutTicks = 330)
    public static void pillowRequiresClearanceAndReleasesOnEquipmentChange(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(35, 34, 8, dev.apoc.companion.face.Face.CONTENT));
            var at = Pose.PILLOW.spot(p.position(), p.yBodyRot);
            var floor = net.minecraft.core.BlockPos.containing(at).below();
            var block = p.level().getBlockState(floor);
            p.level().removeBlock(floor, false);
            Squads.wheel(p, at(c), WheelEntry.PILLOW);
            p.level().setBlockAndUpdate(floor, block);
            h.assertTrue(!c.together().engaged(), "seat over a hole");
            Squads.wheel(p, at(c), WheelEntry.PILLOW);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.PILLOW, "no pillow"))
          .thenIdle(42).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.PILLOW, "pillow stopped early");
              p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
          }).thenIdle(4).thenExecute(() -> {
              h.assertTrue(!c.together().engaged() && c.reaction() == 0, "helmet did not stop pose");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "lap_rest", timeoutTicks = 260)
    public static void lapRestChecksTheGroundAndReleasesOnMovement(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(35, 34, 8, dev.apoc.companion.face.Face.CONTENT));
            var at = Pose.LAP.spot(p.position(), p.yBodyRot);
            var floor = net.minecraft.core.BlockPos.containing(at).below();
            var block = p.level().getBlockState(floor);
            p.level().removeBlock(floor, false);
            Squads.wheel(p, at(c), WheelEntry.LAP);
            p.level().setBlockAndUpdate(floor, block);
            h.assertTrue(!c.together().engaged(), "lap over a hole");
            Squads.wheel(p, at(c), WheelEntry.LAP);
            h.assertTrue(c.together().engaged(), "no lap on flat ground");
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.LAP, "not seated"))
          .thenIdle(46).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.LAP, "left too early");
              p.moveTo(p.position().add(0, 0, -1));
          }).thenIdle(3).thenExecute(() -> {
              h.assertTrue(!c.together().engaged(), "did not release");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "duet_floor", timeoutTicks = 380)
    public static void duetChecksBothFeetAndEndsOnSneakOrItem(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h,p,19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p,sky(),WheelEntry.DOWNTIME);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c,p.getUUID(),Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(40,38,9,dev.apoc.companion.face.Face.CONTENT));
        }).thenIdle(5).thenExecute(() -> {
            var at = Pose.DANCE.spot(p.position(),p.yBodyRot);
            var floor = net.minecraft.core.BlockPos.containing(at).below();
            var state = p.level().getBlockState(floor);
            p.level().removeBlock(floor,false);
            Squads.wheel(p,at(c),WheelEntry.DANCE);
            p.level().setBlockAndUpdate(floor,state);
            h.assertTrue(!c.together().engaged(),"dancing on thin air");
            Squads.wheel(p,at(c),WheelEntry.DANCE);
            h.assertTrue(c.together().engaged(),"dance request lost");
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose()==Pose.DANCE,"not dancing"))
          .thenIdle(56).thenExecute(() -> {
              h.assertTrue(c.togetherPose()==Pose.DANCE,"dance cut short");
              p.setShiftKeyDown(true);
          }).thenIdle(4).thenExecute(() -> {
              h.assertTrue(!c.together().engaged(),"still dancing after sneak");
              p.setShiftKeyDown(false);
              Squads.wheel(p,at(c),WheelEntry.SNUG);
          }).thenWaitUntil(() -> h.assertTrue(c.togetherPose()==Pose.SNUG,"not snuggling"))
          .thenIdle(45).thenExecute(() -> p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.BREAD)))
          .thenIdle(4).thenExecute(() -> {
              h.assertTrue(!c.together().engaged(),"occupied hands");
              end(h,p,c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "visit", timeoutTicks = 440)
    public static void companyAllowsInventoryButReleasesOnSneak(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(33, 30, 9, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, at(c), WheelEntry.LINGER);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.LINGER, "not beside owner"))
          .thenExecute(() -> p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD)))
          .thenIdle(150).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.LINGER, "inventory interrupted company");
              p.setShiftKeyDown(true);
          }).thenIdle(3).thenExecute(() -> {
              h.assertTrue(!c.together().engaged(), "did not release on sneak");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "visit_outfit", timeoutTicks = 240)
    public static void feedbackNeedsARealShowAndRemembersTheOwnersChoice(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(33, 30, 9, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, at(c), WheelEntry.COMPLIMENT);
            h.assertTrue(!c.getPersistentData().contains("apoc_companion:compliment"), "unsolicited praise");
            dev.apoc.companion.Outfit.SHOP.putOn(c);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.PARADE, "no turn after changing"))
          .thenExecute(() -> {
              Squads.wheel(p, at(c), WheelEntry.COMPLIMENT);
              var saved = c.getPersistentData().getCompound("apoc_companion:compliment");
              h.assertTrue(saved.hasUUID("owner") && saved.getUUID("owner").equals(p.getUUID())
                      && saved.getString("look").equals("shop"), "wrong outfit");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "together_cup", timeoutTicks = 200)
    public static void aCupStopsForAHelmet(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(33, 30, 9, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, at(c), WheelEntry.CUP);
            h.assertTrue(!c.together().engaged(), "cup on duty");
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.CUP);
            h.assertTrue(c.together().engaged(), "invite rejected " + c.body().describe());
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.CUP, "no cup " + c.body().describe()))
          .thenExecute(() -> c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET)))
          .thenIdle(3).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.NONE && !c.together().engaged(), "stuck in cup");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "together_pat", timeoutTicks = 200)
    public static void aPatNeedsDowntimeAndStopsWhenHandsAreBusy(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, at(c), WheelEntry.PAT);
            h.assertTrue(!c.together().engaged(), "pat on duty");
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.PAT);
            h.assertTrue(c.together().engaged(), "invite rejected " + c.body().describe());
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.PAT, "no pat " + c.body().describe()))
          .thenExecute(() -> p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD)))
          .thenIdle(3).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.NONE && !c.together().engaged(), "stuck in pat");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "together_walk", timeoutTicks = 230)
    public static void handHoldingFollowsSlowStepsAndLetsGoOnSneak(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 22);
        h.startSequence().thenIdle(28).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.STROLL);
            h.assertTrue(!c.together().engaged(), "stranger accepted");
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(16, 12, 1, dev.apoc.companion.face.Face.CONTENT));
        }).thenIdle(42).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, at(c), WheelEntry.STROLL);
            h.assertTrue(c.together().engaged(), "declined " + c.body().describe());
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.HAND, "no hand " + c.body().describe()))
          .thenExecuteFor(28, () -> {
              p.setPos(p.getX(), p.getY(), p.getZ() + .21585);
              p.setOnGround(true);
              h.assertTrue(c.togetherPose() == Pose.HAND, "lost grip " + c.distanceTo(p) + c.body().describe());
          }).thenExecute(() -> {
              h.assertTrue(c.distanceTo(p) < 1.25, "fell behind");
              p.setShiftKeyDown(true);
          }).thenIdle(3).thenExecute(() -> {
              h.assertTrue(!c.together().engaged(), "sneak did not release");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "invitation", timeoutTicks = 810)
    public static void sheComesCloserAndWaitsForAnAnswer(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 19);
        h.startSequence().thenIdle(30).thenExecute(() -> {
            p.setOnGround(true);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(20, 20, 3, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.OFFER, "no offer " + c.body().describe()))
          .thenIdle(20).thenExecute(() -> {
              h.assertTrue(c.togetherPose() == Pose.OFFER && c.distanceTo(p) < 1.6, "touched before answer");
              Squads.wheel(p, at(c), WheelEntry.ANSWER);
          }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.LEAN, "no shoulder"))
          .thenExecute(() -> {
              Squads.wheel(p, at(c), WheelEntry.END_MOMENT);
              h.assertTrue(!c.together().engaged() && c.reaction() == 0, "did not stop");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "ear_tail", timeoutTicks = 340)
    public static void touchRespectsTrustAndInterruption(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 22);
        h.startSequence().thenIdle(30).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.TAIL);
            h.assertTrue(!c.together().engaged() && c.reaction() != 0, "no boundary");
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(33, 30, 9, dev.apoc.companion.face.Face.CONTENT));
        }).thenIdle(101).thenExecute(() -> {
            p.setOnGround(true);
            Squads.wheel(p, at(c), WheelEntry.EAR_OTHER);
        }).thenWaitUntil(() -> h.assertTrue(c.togetherPose() == Pose.EAR, "no ear " + c.body().describe()))
          .thenExecute(() -> {
              h.assertTrue(dev.apoc.companion.bond.Together.opposite(c.reaction()), "ear side lost");
              h.assertTrue(dev.apoc.companion.bond.Together.reply(c.reaction()) == dev.apoc.companion.bond.Closeness.Reply.PLAYFUL, "wrong emotion");
              p.setShiftKeyDown(true);
          }).thenIdle(4).thenExecute(() -> {
              h.assertTrue(c.reaction() == 0 && !c.together().engaged(), "stale touch");
              end(h, p, c);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "attention_turn", timeoutTicks = 450)
    public static void aWitnessWaitsAndGetsHerOwnTurn(GameTestHelper h) {
        var p = owner(h);
        var one = hire(h, p, 19);
        var two = hire(h, p, 22);
        var hires = dev.apoc.companion.recruit.Hires.of(p.server);
        hires.remember(two, p.getUUID(), Bond.Event.MEAL, new dev.apoc.companion.bond.Disposition.Response(
                25, 20, 1, dev.apoc.companion.face.Face.CONTENT));
        var before = hires.bond(p.getUUID(), two.getUUID());
        Runnable watch = () -> {
            p.setOnGround(true);
            double x = p.getX() - two.getX(), z = p.getZ() - two.getZ();
            float angle = (float) Math.toDegrees(Math.atan2(-x, z));
            two.setYRot(angle);
            two.setYHeadRot(angle);
            two.setXRot(0);
        };
        h.startSequence().thenIdle(26).thenExecute(() -> {
            watch.run();
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(one), WheelEntry.PAT);
        }).thenWaitUntil(() -> h.assertTrue(one.togetherPose() == Pose.PAT, "first pat"))
          .thenExecuteFor(60, watch).thenExecute(() -> {
              h.assertTrue(dev.apoc.companion.bond.Attention.waitingSince(two) < 0, "one turn was enough");
              Squads.wheel(p, at(one), WheelEntry.PAT);
          }).thenWaitUntil(() -> h.assertTrue(one.togetherPose() == Pose.PAT, "second pat"))
          .thenExecuteFor(35, watch).thenExecute(() -> {
              h.assertTrue(dev.apoc.companion.bond.Attention.waitingSince(two) >= 0, "missed both pats");
              h.assertTrue(!two.together().engaged(), "interrupted someone else");
          }).thenWaitUntil(() -> h.assertTrue(two.togetherPose() == Pose.OFFER, "did not ask " + two.body().describe()))
          .thenExecute(() -> Squads.wheel(p, at(two), WheelEntry.ANSWER))
          .thenWaitUntil(() -> h.assertTrue(two.togetherPose() == Pose.HAND, "no turn"))
          .thenIdle(27).thenExecute(() -> {
              h.assertTrue(dev.apoc.companion.bond.Attention.waitingSince(two) < 0, "no reconciliation");
              h.assertTrue(before.equals(hires.bond(p.getUUID(), two.getUUID())), "charged bond");
              end(h, p, one, two);
          }).thenSucceed();
    }

    private static int bread(CompanionEntity c) {
        return Carried.count(c, new ItemStack(Items.BREAD));
    }

    private static void end(GameTestHelper h, ServerPlayer owner, Entity... all) {
        Squads.forget(owner.getUUID());
        leave(owner);
        discard(all);
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
    }

    @GameTest(template = FIELD, batch = "downtime_table", timeoutTicks = 360)
    public static void aMarkedMealFeedsBothOnceAndKeepsHoldFire(GameTestHelper h) {
        var p = owner(h);
        var a = hire(h, p, 18);
        var b = hire(h, p, 22);
        Carried.put(a, new ItemStack(Items.BREAD, 2));
        Carried.put(b, new ItemStack(Items.BREAD, 2));
        h.startSequence().thenIdle(25).thenExecute(() -> {
            Squads.wheel(p, sky(), WheelEntry.HOLD_FIRE);
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            h.assertTrue(Squads.orders(p).downtime().relaxed(), "did not relax");
            Squads.wheel(p, ground(h, 20, 12), WheelEntry.MEAL);
            h.assertTrue(Squads.orders(p).downtime().place(p, a.getUUID(), now(h)) != null, "invitation rejected");
        }).thenWaitUntil(() -> h.assertTrue(a.satiety() == 80 && b.satiety() == 80,
                "not fed: " + a.satiety() + " / " + b.satiety() + " " + a.body().describe() + b.body().describe()))
                .thenIdle(50).thenExecute(() -> {
                    h.assertTrue(a.stance() == Doing.Stance.SIT && b.stance() == Doing.Stance.SIT && a.distanceTo(b) > 1, "not seated apart");
                    h.assertTrue(bread(a) == 1 && bread(b) == 1, "not one meal each");
                    var journal = dev.apoc.companion.hub.BondReport.of(p).entries();
                    h.assertTrue(journal.get(a.getUUID()).memories().containsKey(Bond.Event.MEAL)
                            && journal.get(b.getUUID()).memories().containsKey(Bond.Event.MEAL), "missing shared meal");
                    Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
                    h.assertTrue(Squads.orders(p).engagement() == Engagement.HOLD_FIRE, "changed engagement");
                }).thenWaitUntil(() -> h.assertTrue(!a.relaxed() && job(a).kind() == Job.Kind.FORMATION, "did not resume"))
                .thenExecute(() -> end(h, p, a, b)).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_food", timeoutTicks = 400)
    public static void giveOneAndFollowTheOwnersExample(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD, 2));
        Squads.wheel(p, at(c), WheelEntry.OFFER_FOOD);
        h.assertTrue(bread(c) == 1 && p.getMainHandItem().getCount() == 1, "bad hand-off");
        Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
        h.startSequence().thenIdle(35).thenExecute(() -> {
            p.getFoodData().setFoodLevel(10);
            p.startUsingItem(InteractionHand.MAIN_HAND);
        }).thenExecuteFor(38, () -> {
            // This embedded player receives no movement packets to advance vanilla item use.
            if (p.isUsingItem()) p.doTick();
        }).thenExecute(() -> h.assertTrue(p.getMainHandItem().isEmpty(), "player has not finished eating"))
                .thenWaitUntil(() -> h.assertTrue(c.satiety() > 55, "did not join his meal " + c.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(p.getMainHandItem().isEmpty() && bread(c) == 0, "food count");
                    end(h, p, c);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_threat", timeoutTicks = 300)
    public static void dangerInterruptsBeforeTheLastBite(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        Carried.put(c, new ItemStack(Items.BREAD));
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.MEAL))
                .thenWaitUntil(() -> h.assertTrue(!c.meal().isEmpty(), "not eating " + c.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(bread(c) == 1, "debited before finishing");
                    var threat = CombatGameTests.standing(h, 20.5, 14.5);
                    dev.apoc.companion.brain.SquadBrains.noticed(c, threat);
                }).thenWaitUntil(() -> h.assertTrue(c.meal().isEmpty() && !c.relaxed(), "not responding to danger"))
                .thenExecute(() -> {
                    h.assertTrue(c.satiety() == 55 && bread(c) == 1, "interruption spent food");
                    h.assertTrue(dev.apoc.companion.hub.BondReport.of(p).entries().get(c.getUUID()).memories().isEmpty(), "interrupted meal counted");
                    end(h, p, c);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_single", timeoutTicks = 350)
    public static void selectedGuestAloneGetsDinnerAndFullnessSurvivesSave(GameTestHelper h) {
        var p = owner(h);
        var a = hire(h, p, 18);
        var b = hire(h, p, 22);
        Carried.put(a, new ItemStack(Items.BREAD));
        Carried.put(b, new ItemStack(Items.BREAD));
        h.startSequence().thenIdle(25).thenExecute(() -> {
            Squads.ping(p, at(a));
            Squads.wheel(p, ground(h, 20, 10), WheelEntry.MEAL);
            var table = Squads.orders(p).downtime();
            h.assertTrue(table.place(p, a.getUUID(), now(h)) != null && table.place(p, b.getUUID(), now(h)) == null, "wrong invitees");
        }).thenWaitUntil(() -> h.assertTrue(a.satiety() == 80, "selected follower not fed"))
                .thenExecute(() -> {
                    h.assertTrue(b.satiety() == 55 && bread(b) == 1, "unselected companion spent food");
                    var journal = dev.apoc.companion.hub.BondReport.of(p).entries();
                    h.assertTrue(journal.get(a.getUUID()).affection() > 0 && journal.get(b.getUUID()).equals(Bond.NEW), "wrong guest remembers");
                    var saved = new net.minecraft.nbt.CompoundTag();
                    a.addAdditionalSaveData(saved);
                    var copy = ApocCompanion.COMPANION.get().create(h.getLevel());
                    copy.readAdditionalSaveData(saved);
                    h.assertTrue(copy.satiety() == 80 && copy.meals().clock() == a.meals().clock() && copy.meal().isEmpty(), "save");
                    end(h, p, a, b);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_full", timeoutTicks = 280)
    public static void aFullGuestSitsWithoutSpendingFood(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        c.setSatiety(100);
        Carried.put(c, new ItemStack(Items.BREAD));
        h.startSequence().thenIdle(20).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.MEAL))
                .thenWaitUntil(() -> h.assertTrue(c.stance() == Doing.Stance.SIT, "did not take a seat"))
                .thenIdle(75).thenExecute(() -> {
                    h.assertTrue(c.meal().isEmpty() && c.satiety() == 100 && bread(c) == 1, "spent food when full");
                    end(h, p, c);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_removed", timeoutTicks = 350)
    public static void takingFoodAwayMidBiteDoesNotCreateFoodOrSpendTheReplacement(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        c.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.BREAD));
        h.startSequence().thenIdle(25).thenExecute(() -> Squads.wheel(p, sky(), WheelEntry.MEAL))
                .thenWaitUntil(() -> h.assertTrue(c.meal().is(Items.BREAD), "not eating"))
                .thenExecute(() -> c.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND)))
                .thenIdle(60).thenExecute(() -> {
                    h.assertTrue(c.satiety() == 55 && c.getOffhandItem().is(Items.DIAMOND) && bread(c) == 0 && c.meal().isEmpty(),
                            "spent the wrong item or awarded free food");
                    end(h, p, c);
                }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "downtime_supply", timeoutTicks = 600)
    public static void aHungryFollowerUsesHerOwnPodShare(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        c.setSatiety(24);
        Entity pod = TestSupplyPod.put(h, 20.5, 18.5, List.of(p, c), new ItemStack(Items.BREAD, 2));
        h.startSequence().thenIdle(20).thenExecute(() -> {
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            var plan = dev.apoc.companion.squad.Resupply.divide(p, TestSupplyPod.offers(List.of(p, c), new ItemStack(Items.BREAD, 2)));
            h.assertTrue(plan.stream().anyMatch(v -> v.recipient().equals(p.getUUID()) && v.amount() == 1), "nothing left for player");
            Squads.ping(p, at(pod));
            h.assertTrue(TestSupplyPod.due(pod, c) == 1, "expected one personal portion");
        }).thenWaitUntil(() -> h.assertTrue(c.satiety() > 24, "did not eat pod ration " + c.body().describe()))
                .thenExecute(() -> {
                    h.assertTrue(bread(c) == 0 && TestSupplyPod.due(pod, c) == 0, "used another portion");
                    end(h, p, c, pod);
                }).thenSucceed();
    }

    /** On the edge of a roof, the place at his left hand is over the street. */
    @GameTest(template = FIELD, batch = "together_ledge", timeoutTicks = 260)
    public static void sheDoesNotStepOffALedgeToTakeHisHand(GameTestHelper h) {
        var p = owner(h);
        var c = hire(h, p, 18);
        fill(h, 14, 0, 4, 20, 3, 12, net.minecraft.world.level.block.Blocks.STONE);
        var roof = h.absoluteVec(new net.minecraft.world.phys.Vec3(20.6, 4, 8.5));
        p.moveTo(roof.x, roof.y, roof.z, 0, 0);
        c.moveTo(roof.x - 2, roof.y, roof.z, 0, 0);
        h.startSequence().thenIdle(32).thenExecute(() -> {
            p.setOnGround(true);
            dev.apoc.companion.recruit.Hires.of(p.server).remember(c, p.getUUID(), Bond.Event.COMPANY,
                    new dev.apoc.companion.bond.Disposition.Response(20, 20, 3, dev.apoc.companion.face.Face.CONTENT));
            Squads.wheel(p, sky(), WheelEntry.DOWNTIME);
            Squads.wheel(p, at(c), WheelEntry.STROLL);
            h.assertTrue(c.together().engaged(), "declined " + c.body().describe());
        }).thenExecuteFor(100, () -> h.assertTrue(c.getY() > roof.y - .1, "walked off the roof"))
          .thenExecute(() -> {
              h.assertTrue(!c.together().engaged(), "still reaching for him");
              end(h, p, c);
          }).thenSucceed();
    }
}
