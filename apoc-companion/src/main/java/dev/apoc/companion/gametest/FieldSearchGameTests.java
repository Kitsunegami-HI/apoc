package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.*;

import dev.apoc.companion.Cargo;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.squad.*;
import dev.apoc.lib.service.FieldSearch;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.RegionQuery;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Native search container and real price table. Neither mod is a compile dependency. */
@PrefixGameTestTemplate(false)
public final class FieldSearchGameTests {
    private static ItemStack item(String path) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse("apoc_raid:"+path)).getDefaultInstance();
    }

    private static BlockPos box(GameTestHelper h,int x,int z) {
        return box(h,x,z,item("screw_tin"),item("reactor_core"));
    }

    private static BlockPos box(GameTestHelper h,int x,int z,ItemStack first,ItemStack second) {
        var level=h.getLevel();
        var rel=new BlockPos(x,0,z);
        h.setBlock(rel,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("apoc_raid:loot_container")));
        var pos=h.absolutePos(rel);
        var be=level.getBlockEntity(pos);
        CompoundTag tag=new CompoundTag();
        tag.putLong("epoch", RegionQuery.get().epochAt(level,pos));
        tag.putString("type","apoc_raid:junk");
        tag.putInt("size",9);
        var items=NonNullList.withSize(9,ItemStack.EMPTY);
        items.set(0,first);
        items.set(1,second);
        ContainerHelper.saveAllItems(tag,items,level.registryAccess());
        be.loadWithComponents(tag,level.registryAccess());
        return pos;
    }

    private static CompanionEntity hire(GameTestHelper h,ServerPlayer p,int x,int z) {
        var c=CombatGameTests.loaded(companion(h,x+.5,z+.5,p,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        Hires.of(p.server).note(c.getUUID(),p.getUUID(),"senryou");
        return c;
    }

    private static void cleanup(ServerPlayer p,CompanionEntity... team) {
        Squads.orders(p).search().cancel(null,true);
        for (var c:team) Hires.of(p.server).forget(c.getUUID());
        discard(team);
        p.closeContainer();
        leave(p);
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_crate",timeoutTicks=420)
    public static void selectedSearchIsGradualAndSelective(GameTestHelper h) {
        var player=player(h,20.5,16.5,0);
        var c=hire(h,player,18,18);
        var other=hire(h,player,22,18);
        var pos=box(h,18,20);
        var chest=(Container)h.getLevel().getBlockEntity(pos);
        var orders=Squads.orders(player);
        h.startSequence().thenIdle(6).thenExecute(()->{
            h.assertTrue(ItemValues.of(item("reactor_core"))==300,"Missing prices");
            orders.select(c.getUUID());
            Squads.wheel(player,block(h,new BlockPos(18,0,20),Direction.NORTH),WheelEntry.SEARCH_AREA);
            h.assertTrue(orders.search().assigned(c.getUUID()) && !orders.search().assigned(other.getUUID()),"Wrong recipients");
        }).thenIdle(6).thenExecute(()->h.assertTrue(chest.getItem(1).isEmpty(),"Skipped the search"))
        .thenWaitUntil(()->h.assertTrue(!chest.getItem(0).isEmpty(),"Did not start opening the box: "+job(c)))
        .thenWaitUntil(()->{
            var bag=Cargo.bag(c);
            int value=0;
            for(int i=0;i<bag.getSlots();i++) if(bag.getStackInSlot(i).is(item("reactor_core").getItem())) value+=bag.getStackInSlot(i).getCount();
            h.assertTrue(value==1 && chest.getItem(1).isEmpty() && chest.getItem(0).is(item("screw_tin").getItem()),"Valuable was not transferred exactly once");
        }).thenExecute(()->{
            Squads.wheel(player,sky(),WheelEntry.REGROUP);
            h.assertFalse(orders.search().assigned(c.getUUID()),"Regroup left the trip active");
            cleanup(player,c,other);
        }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="yui_crate",timeoutTicks=420)
    public static void yuiRemembersOnlyAnActualSharedFind(GameTestHelper h) {
        var player=player(h,20.5,16.5,0);
        var c=CombatGameTests.loaded(companion(h,18.5,18.5,player,null,WeaponClass.RIFLE),WeaponClass.RIFLE);
        c.setCharacter(dev.apoc.companion.character.Persona.YUI);
        Hires hires = Hires.of(player.server);
        hires.note(c.getUUID(),player.getUUID(),"haibara_yui");
        var find = dev.apoc.companion.bond.Bond.Event.SHARED_FIND;
        var other=hire(h,player,22,18);
        var pos=box(h,18,20);
        var chest=(Container)h.getLevel().getBlockEntity(pos);
        var orders=Squads.orders(player);
        h.startSequence().thenIdle(6).thenExecute(()->{
            h.assertTrue(ItemValues.of(item("reactor_core"))==300,"Missing prices");
            h.assertFalse(hires.bond(player.getUUID(),c.getUUID()).memories().containsKey(find), "premature credit");
            orders.select(c.getUUID());
            Squads.wheel(player,block(h,new BlockPos(18,0,20),Direction.NORTH),WheelEntry.SEARCH_AREA);
            h.assertTrue(orders.search().assigned(c.getUUID()) && !orders.search().assigned(other.getUUID()),"Wrong recipients");
        }).thenIdle(6).thenExecute(()->h.assertTrue(chest.getItem(1).isEmpty(),"Skipped the search"))
        .thenWaitUntil(()->h.assertTrue(!chest.getItem(0).isEmpty(),"Did not start opening the box: "+job(c)))
        .thenWaitUntil(()->{
            var bag=Cargo.bag(c);
            int value=0;
            for(int i=0;i<bag.getSlots();i++) if(bag.getStackInSlot(i).is(item("reactor_core").getItem())) value+=bag.getStackInSlot(i).getCount();
            h.assertTrue(value==1 && chest.getItem(1).isEmpty() && chest.getItem(0).is(item("screw_tin").getItem()),"Valuable was not transferred exactly once");
        }).thenExecute(()->{
            Squads.wheel(player,sky(),WheelEntry.REGROUP);
            h.assertFalse(orders.search().assigned(c.getUUID()),"Regroup left the trip active");
            var after = hires.bond(player.getUUID(), c.getUUID());
            h.assertTrue(after.memories().containsKey(find) && dev.apoc.companion.bond.Bond.load(after.save()).equals(after), "lost find");
            h.assertFalse(hires.bond(player.getUUID(),other.getUUID()).memories().containsKey(find), "shared credit");
            cleanup(player,c,other);
        }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_follow",timeoutTicks=420)
    public static void pairSplitsAndRegroupStopsBoth(GameTestHelper h) {
        var p=player(h,20.5,18.5,0);
        var a=hire(h,p,18,18);
        var b=hire(h,p,22,18);
        var center=box(h,20,20);
        var one=box(h,18,20);
        var two=box(h,22,20);
        var level=h.getLevel();
        var orders=Squads.orders(p);
        h.startSequence().thenIdle(6).thenExecute(()->{
            Squads.wheel(p,sky(),WheelEntry.SEARCH_FOLLOW);
            h.assertTrue(orders.search().following(a.getUUID())&&orders.search().following(b.getUUID()),"Pair not enrolled");
            level.getBlockState(center).useWithoutItem(level,p,new BlockHitResult(Vec3.atCenterOf(center),Direction.NORTH,center,false));
            h.assertTrue(center.equals(FieldSearch.get().browsing(p)),"Real player menu must anchor search");
        }).thenWaitUntil(()->{
            var ja=job(a);var jb=job(b);
            h.assertTrue(ja!=null && jb!=null && ja.kind()==Job.Kind.SEARCH && jb.kind()==Job.Kind.SEARCH
                    && !ja.anchor().equals(jb.anchor()) && !ja.anchor().equals(Vec3.atCenterOf(center)) && !jb.anchor().equals(Vec3.atCenterOf(center)),
                    "No distinct adjacent search jobs "+ja+" "+jb);
        }).thenIdle(22).thenExecute(()->{
            Squads.wheel(p,sky(),WheelEntry.REGROUP);
            h.assertTrue(orders.standing(a.getUUID()).kind()==OrderKind.REGROUP,"Regroup not delivered");
        }).thenIdle(100).thenExecute(()->{
            h.assertTrue(((Container)level.getBlockEntity(one)).getItem(1).isEmpty()
                    && ((Container)level.getBlockEntity(two)).getItem(1).isEmpty(),"Search continued after regroup");
            h.assertTrue(Cargo.bag(a).getStackInSlot(1).isEmpty() && Cargo.bag(b).getStackInSlot(1).isEmpty(),"Took a hidden item after regroup");
            cleanup(p,a,b);
        }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_takeover",timeoutTicks=200)
    public static void aRealPlayerCanTakeOverAtAnyTime(GameTestHelper h) {
        var p=player(h,20.5,18.5,0);
        var a=hire(h,p,19,18);
        var b=hire(h,p,21,18);
        var pos=box(h,20,20);
        var level=h.getLevel();
        h.startSequence().thenIdle(3).thenExecute(()->{
            var access=FieldSearch.get();
            var site=access.inspect(p,pos);
            var session=access.open(p,a,site);
            h.assertTrue(session!=null && session.step()==FieldSearch.Step.SEARCHING,"Worker never started");
            h.assertTrue(session.slots()==0 && session.visible(1).isEmpty(),"Hidden items disclosed");
            h.assertTrue(access.open(p,b,site)==null,"Duplicate search");
            level.getBlockState(pos).useWithoutItem(level,p,new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false));
            h.assertTrue(pos.equals(access.browsing(p)) && session.step()==FieldSearch.Step.INTERRUPTED,"Lost menu priority");
            h.assertTrue(access.open(p,b,site)==null,"Worker interrupted a player");
            h.assertTrue(session.take(1,item("reactor_core"),Cargo.bag(a))==0,"Stale worker took a stack");
            session.close();
            cleanup(p,a,b);
        }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_guard",timeoutTicks=240)
    public static void onContactOneKeepsSearchingOneCovers(GameTestHelper h) {
        var p=player(h,20.5,18.5,0);
        var a=hire(h,p,18,18);
        var b=hire(h,p,22,18);
        var center=box(h,20,20);
        box(h,18,20);
        box(h,22,20);
        var level=h.getLevel();
        var foe=new net.minecraft.world.entity.LivingEntity[1];
        var pair=new CompanionEntity[2];
        h.startSequence().thenIdle(6).thenExecute(()->{
            Squads.wheel(p,sky(),WheelEntry.FREE_FIRE);
            Squads.wheel(p,sky(),WheelEntry.SEARCH_FOLLOW);
            level.getBlockState(center).useWithoutItem(level,p,new BlockHitResult(Vec3.atCenterOf(center),Direction.NORTH,center,false));
        }).thenWaitUntil(()->h.assertTrue(job(a).kind()==Job.Kind.SEARCH && job(b).kind()==Job.Kind.SEARCH,"Pair never started"))
          .thenIdle(10).thenExecute(()->foe[0]=CombatGameTests.shooter(h,20.5,34.5))
          .thenWaitUntil(()->{
              var worker=job(a).kind()==Job.Kind.SEARCH ? a : b;
              var guard=worker==a ? b : a;
              h.assertTrue(job(worker).kind()==Job.Kind.SEARCH && job(guard).kind()==Job.Kind.COVER
                      && dev.apoc.companion.brain.WorkCover.protectedWork(worker),
                      "No fire handoff: "+job(a)+" "+job(b));
              pair[0]=worker;
              pair[1]=guard;
          }).thenWaitUntil(()->{
              h.assertTrue(pair[1].shots()>0 && pair[0].shots()==0,"Wrong shooter: "+pair[0].shots()+"/"+pair[1].shots()+" "+job(pair[0])+" "+job(pair[1]));
              h.assertTrue(job(pair[0]).kind()==Job.Kind.SEARCH,"Lost the searcher");
          }).thenExecute(()->{
              Squads.wheel(p,sky(),WheelEntry.REGROUP);
              foe[0].discard();
              cleanup(p,a,b);
          }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_merge",timeoutTicks=260)
    public static void identicalSmallStacksCanQualifyTogether(GameTestHelper h) {
        var p=player(h,20.5,18.5,0);
        var a=hire(h,p,18,18);
        var stack=item("screw_tin").copyWithCount(4);
        var pos=box(h,18,20,stack.copy(),stack.copy());
        var box=(Container)h.getLevel().getBlockEntity(pos);
        h.startSequence().thenIdle(6).thenExecute(()->{
            h.assertTrue(ItemValues.of(stack)==24 && stack.getMaxStackSize()>=8,"Wrong test prices");
            Squads.wheel(p,block(h,new BlockPos(18,0,20),Direction.NORTH),WheelEntry.SEARCH_AREA);
        }).thenWaitUntil(()->{
            var bag=Cargo.bag(a);
            int count=0;
            for(int i=0;i<bag.getSlots();i++) if(bag.getStackInSlot(i).is(stack.getItem())) count+=bag.getStackInSlot(i).getCount();
            h.assertTrue(count==8 && box.getItem(0).isEmpty() && box.getItem(1).isEmpty(),"Partial stacks lost or below threshold: "+count);
        }).thenExecute(()->cleanup(p,a)).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="field_full",timeoutTicks=480)
    public static void lastSlotIsReportedAndNeverReplacesGear(GameTestHelper h) {
        var p=player(h,20.5,18.5,0);
        var a=hire(h,p,18,18);
        var bag=Cargo.bag(a);
        for (int i=1;i<bag.getSlots()-1;i++) bag.setStackInSlot(i,new ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
        var pos=box(h,18,20,item("reactor_core"),item("reactor_core"));
        var box=(Container)h.getLevel().getBlockEntity(pos);
        boolean[] report = new boolean[2];
        h.onEachTick(()->{
            for (var line : SpeechLog.take(a)) {
                if (line.event().equals(dev.apoc.companion.Lines.FOUND_LOOT)) report[0]=true;
                if (line.event().equals(dev.apoc.companion.Lines.PACK_FULL)) report[1]=true;
            }
        });
        h.startSequence().thenIdle(6).thenExecute(()->{
            h.assertTrue(a.cargo().free(a)==1,"Expected one free slot");
            Squads.wheel(p,block(h,new BlockPos(18,0,20),Direction.NORTH),WheelEntry.SEARCH_AREA);
        }).thenWaitUntil(()->h.assertTrue(a.cargo().free(a)==0 && report[0] && report[1],
                "Missing loot or report "+report[0]+"/"+report[1]))
          .thenExecute(()->{
              int cores=bag.getStackInSlot(bag.getSlots()-1).getCount()+box.getItem(0).getCount()+box.getItem(1).getCount();
              h.assertTrue(cores==2 && bag.getStackInSlot(0).getCount()==16,"Lost gear or duplicated loot");
              cleanup(p,a);
          }).thenSucceed();
    }
}
