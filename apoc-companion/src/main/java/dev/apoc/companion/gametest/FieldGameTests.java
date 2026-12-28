package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.*;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Cargo;
import dev.apoc.companion.Carried;
import dev.apoc.companion.body.Throws;
import dev.apoc.companion.brain.*;
import dev.apoc.companion.squad.*;
import dev.apoc.gear.ordnance.Ordnance;
import dev.apoc.lib.service.Skills;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class FieldGameTests {
    @GameTest(template = FIELD, batch = "field_silence", timeoutTicks = 360)
    public static void silentEvenWhenCornered(GameTestHelper h) {
        CombatGameTests.clean(h);
        var p = player(h,20.5,10.5,0);
        var c = CombatGameTests.loaded(companion(h,20.5,12.5,p,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        Squads.wheel(p,sky(),WheelEntry.SILENT);
        var foe = CombatGameTests.standing(h,20.5,15.5);
        Carried.put(c, Ordnance.M67_GRENADE.toStack(1));
        h.startSequence().thenIdle(15).thenExecute(() -> {
            h.assertTrue(FireControl.silent(c), "Wheel did not set strict silence");
            h.assertTrue(Throws.throwAt(c,SquadBrains.of(c),Throws.Kind.FRAG,c.position().add(0,0,14),h.getLevel().getGameTime())==null,
                    "Grenade escaped strict silence");
        }).thenIdle(40).thenExecute(() -> {
            h.assertTrue(c.shots()==0,"Point-blank rule fired despite silence");
            Squads.wheel(p,sky(),WheelEntry.FREE_FIRE);
        }).thenWaitUntil(() -> h.assertTrue(c.shots()>0,"Guns never resumed")).thenExecute(()->{
            discard(c,foe);
            leave(p);
        }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "field_blade", timeoutTicks = 180)
    public static void silentSideBladeReturnsToItsSlot(GameTestHelper h) {
        CombatGameTests.clean(h);
        var p=player(h,20.5,10.5,0);
        var c=CombatGameTests.loaded(companion(h,20.5,12.5,p,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        Squads.wheel(p,sky(),WheelEntry.SILENT);
        var gun=c.getMainHandItem();
        c.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.IRON_SWORD));
        var foe=CombatGameTests.standing(h,20.5,13.8);
        foe.setInvulnerable(false);
        float before=foe.getHealth();
        h.startSequence().thenWaitUntil(()->h.assertTrue(foe.getHealth() < before - 1, "Expected a real weapon strike, not a shove"))
          .thenExecute(foe::discard)
          .thenWaitUntil(()->h.assertTrue(c.getMainHandItem()==gun && c.getOffhandItem().is(Items.IRON_SWORD)
                    && c.getOffhandItem().getDamageValue()==1 && c.shots()==0,"Weapon not restored or spent incorrectly"))
          .thenExecute(()->{discard(c);leave(p);}).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "field_cargo")
    public static void gearIsRealButNotAvailableForCombat(GameTestHelper h) {
        var c=companion(h,12.5,12.5,null,null,WeaponClass.RIFLE);
        var s=new ItemStack(Items.GOLDEN_APPLE,3);
        int slot=c.cargo().slot(c,s,false);
        h.assertTrue(slot>=0,"No free space");
        h.assertTrue(c.cargo().destination(c,slot).insertItem(0,s,false).isEmpty(),"Failed to receive loot");
        h.assertTrue(Cargo.bag(c).getStackInSlot(slot).getCount()==3 && Carried.count(c,s)==0,"Reserved cargo became supplies");
        h.assertTrue(c.cargo().slot(c,s,true)==slot,"No merge into cargo stack");
        Cargo.bag(c).setStackInSlot(slot,new ItemStack(Items.GOLDEN_APPLE,2));
        c.cargo().reconcile(c);
        h.assertTrue(Carried.count(c,s)==2,"Manual change did not release reservation");
        discard(c);
        h.succeed();
    }

    @GameTest(template = FIELD, batch = "field_care", timeoutTicks = 180)
    public static void contactDuringTreatmentHandsFireToGuard(GameTestHelper h) {
        CombatGameTests.clean(h);
        var p = player(h,20.5,9.5,0);
        var a = CombatGameTests.loaded(companion(h,18.5,12.5,p,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        var b = CombatGameTests.loaded(companion(h,22.5,12.5,p,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        Squads.wheel(p,sky(),WheelEntry.FREE_FIRE);
        CasualtyGameTests.paper(a, 2);
        TestMedical.HURT.add(a);
        var enemy = new net.minecraft.world.entity.LivingEntity[1];
        boolean[] interrupted = {false};
        h.onEachTick(() -> {
            if (enemy[0]!=null && TestMedical.HURT.contains(a) && (a.shots()!=0 || !a.body().tending())) interrupted[0]=true;
        });
        h.startSequence().thenWaitUntil(()->h.assertTrue(a.body().tending(),"Not treating"))
          .thenExecute(()->enemy[0]=CombatGameTests.shooter(h,22.5,26.5))
          .thenWaitUntil(()->h.assertTrue(WorkCover.protectedWork(a) && job(b).kind()==Job.Kind.COVER,
                  "No live cover during treatment: "+job(a)+" "+job(b)))
          .thenIdle(21).thenExecute(()->{
              h.assertFalse(TestMedical.HURT.contains(a),"Stopped treating on contact");
              h.assertFalse(interrupted[0],"Worker interrupted treatment while covered");
          }).thenWaitUntil(()->h.assertTrue(b.shots()>0,"No guard fire"))
          .thenExecute(()->{ discard(a,b,enemy[0]); leave(p); }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "field_melee_only", timeoutTicks = 160)
    public static void aCompanionWithoutGunsCanDefendHerself(GameTestHelper h) {
        CombatGameTests.clean(h);
        var p=player(h,20.5,10.5,0);
        var c=companion(h,20.5,12.5,p,null,WeaponClass.NONE);
        c.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        var foe=CombatGameTests.standing(h,20.5,13.8);
        foe.setInvulnerable(false);
        float before=foe.getHealth();
        h.startSequence().thenWaitUntil(()->h.assertTrue(foe.getHealth()<before-1 && c.getMainHandItem().is(Items.IRON_AXE)
                    && c.getMainHandItem().getDamageValue()>0 && c.shots()==0,"No axe strike"))
          .thenExecute(()->{
              h.assertTrue(TestSkills.done(c,Skills.MELEE)>=1,"Her blow is no practice: "+TestSkills.done(c,Skills.MELEE));
              discard(c,foe);
              leave(p);
          }).thenSucceed();
    }

    @GameTest(template = FIELD, batch = "field_spent", timeoutTicks = 160)
    public static void noAmmoUsesTheKnifeInHerPack(GameTestHelper h) {
        CombatGameTests.clean(h);
        var p=player(h,20.5,10.5,0);
        var c=companion(h,20.5,12.5,p,null,WeaponClass.NONE);
        bolts(c,0);
        var spent=TestMagazine.of(WeaponClass.RIFLE);
        c.setItemSlot(EquipmentSlot.MAINHAND,spent);
        Carried.put(c,new ItemStack(Items.IRON_SWORD));
        var foe=CombatGameTests.standing(h,20.5,13.8);
        foe.setInvulnerable(false);
        float before=foe.getHealth();
        h.startSequence().thenWaitUntil(()->h.assertTrue(foe.getHealth()<before-1,"No strike with the empty gun stowed"))
          .thenExecute(foe::discard)
          .thenWaitUntil(()->h.assertTrue(c.getMainHandItem()==spent && TestMagazine.rounds(spent)==0 && c.shots()==0
                && Carried.count(c,new ItemStack(Items.IRON_SWORD))==1,"Lost or copied equipment"))
          .thenExecute(()->{discard(c);leave(p);}).thenSucceed();
    }
}
