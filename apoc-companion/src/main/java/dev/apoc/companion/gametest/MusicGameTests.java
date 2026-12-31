package dev.apoc.companion.gametest;

import static dev.apoc.companion.gametest.Squaddies.*;

import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.companion.compat.starbloom_orchestra.Orchestra;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.squad.Squads;
import dev.apoc.companion.squad.WheelEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public final class MusicGameTests {
    public static void place(ServerLevel l,BlockPos pos,String id,Direction face) {
        var b=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("starbloom_orchestra",id));
        var state=b.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING,face);
        l.setBlockAndUpdate(pos,state);
        b.setPlacedBy(l,pos,state,null,ItemStack.EMPTY);
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="orchestra_order",timeoutTicks=380)
    public static void markSeatPlayAndLeave(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        var p=player(h,18.5,9.5,0);
        net.neoforged.neoforge.network.registration.ChannelAttributes.getOrCreateAdHocChannels(p.connection.getConnection())
                .add(ResourceLocation.fromNamespaceAndPath("starbloom_orchestra","instrument_live_notes_out"));
        var c=companion(h,19.5,10.5,p,"senryou",WeaponClass.RIFLE);
        Recruiting.join(c,p.getUUID());
        var pos=new BlockPos(20,0,13);
        var bench=h.absolutePos(pos);
        var l=h.getLevel();
        place(l,bench.south(),"electronic_keyboard",Direction.NORTH);
        place(l,bench,"starbloom_bench",Direction.SOUTH);
        var mark=block(h,pos,Direction.UP);
        h.startSequence().thenIdle(34).thenExecute(()->{
            h.assertTrue(Orchestra.loaded(),"Missing performer API");
            var slot=Orchestra.find(l,bench);
            h.assertTrue(slot!=null && slot.kind().equals("electronic_keyboard") && slot.source().equals(bench.south()),"unlinked");
            h.assertTrue(slot.equals(Orchestra.find(l,bench.south().east())),"second key block");
            p.setOnGround(true);
            Squads.wheel(p,sky(),WheelEntry.DOWNTIME);
        }).thenIdle(5).thenExecute(()->{
            Squads.ping(p,mark);
            h.assertTrue(c.together().music().active(),"order refused "+c.body().describe());
            h.assertTrue(!c.isPassenger(),"teleported to station");
        }).thenWaitUntil(()->h.assertTrue(c.isPassenger(),"not seated "+c.position()+" "+c.body().describe()))
          .thenIdle(12).thenExecute(()->{
              h.assertTrue(bench.south().equals(Orchestra.source(c)),"lost station");
              h.assertTrue(Orchestra.note(c,null,64,72,230),"note not sent");
              h.assertTrue(Orchestra.ensemble(c)==null,"practice is not an ensemble");
              p.setShiftKeyDown(true);
              Squads.ping(p,mark);
              p.setShiftKeyDown(false);
          }).thenIdle(36).thenExecute(()->{
              h.assertTrue(c.together().music().seated(),"encore dismissed musician");
              Squads.ping(p,mark);
              h.assertTrue(!c.isPassenger() && !c.together().music().active(),"not released");
              Squads.ping(p,mark);
          }).thenWaitUntil(()->h.assertTrue(c.together().music().seated(),"could not remount"))
          .thenExecute(()->l.destroyBlock(bench,false)).thenIdle(8).thenExecute(()->{
              h.assertTrue(!c.isPassenger() && !c.together().music().active(),"orphaned seat");
              Squads.forget(p.getUUID());leave(p);discard(c);CombatGameTests.clean(h);RecruitGameTests.noHires(h);
          }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="orchestra_cello",timeoutTicks=360)
    public static void celloReservesOneStoolAndObeysRecall(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        var p=player(h,18.5,9.5,0);
        var a=companion(h,19.5,11.5,p,"kotoba",WeaponClass.RIFLE);
        var b=companion(h,21.5,10.5,p,"senryou",WeaponClass.RIFLE);
        Recruiting.join(a,p.getUUID());
        Recruiting.join(b,p.getUUID());
        var pos=new BlockPos(20,0,14);
        place(h.getLevel(),h.absolutePos(pos),"hexen_cello",Direction.SOUTH);
        var aim=block(h,pos,Direction.UP);
        h.startSequence().thenIdle(34).thenExecute(()->{
            p.setOnGround(true);
            Squads.wheel(p,sky(),WheelEntry.DOWNTIME);
        }).thenIdle(5).thenExecute(()->{
            Squads.ping(p,aim);
            h.assertTrue(a.together().music().active(),"cello specialist not selected");
            Squads.orders(p).select(b.getUUID());
            Squads.ping(p,aim);
            h.assertTrue(a.together().music().active() && !b.together().music().active(),"stole occupied stool");
        }).thenWaitUntil(()->h.assertTrue(a.together().music().seated(),"could not reach cello"))
          .thenIdle(12).thenExecute(()->{
              h.assertTrue(a.isPassenger() && a.getVehicle().shouldRiderSit(),"no cello stool");
              Squads.orders(p).select(a.getUUID());
              Squads.ping(p,sky());
          }).thenIdle(5).thenExecute(()->{
              h.assertTrue(!a.isPassenger() && !a.together().engaged(),"still playing on recall");
              Squads.forget(p.getUUID());leave(p);discard(a,b);CombatGameTests.clean(h);RecruitGameTests.noHires(h);
          }).thenSucceed();
    }

    @GameTest(templateNamespace=CompatTests.NAMESPACE,template=FIELD,batch="orchestra_standing",timeoutTicks=340)
    public static void standingAndBackToDuty(GameTestHelper h) {
        CombatGameTests.clean(h);
        RecruitGameTests.noHires(h);
        var p=player(h,17.5,10.5,0);
        var c=companion(h,19.5,11.5,p,"haibara_yui",WeaponClass.RIFLE);
        Recruiting.join(c,p.getUUID());
        var pos=new BlockPos(20,0,14);
        var main=h.absolutePos(pos);
        place(h.getLevel(),main,"hexen_glockenspiel",Direction.NORTH);
        var aim=block(h,pos,Direction.UP);
        h.startSequence().thenIdle(34).thenExecute(()->{
            p.setOnGround(true);
            Squads.wheel(p,sky(),WheelEntry.DOWNTIME);
        }).thenIdle(5).thenExecute(()->Squads.ping(p,aim))
          .thenWaitUntil(()->h.assertTrue(c.together().music().seated(),"missing post "+c.body().describe()))
          .thenIdle(22).thenExecute(()->{
              h.assertTrue(c.isPassenger() && !c.getVehicle().shouldRiderSit(),"wrong standing pose");
              h.assertTrue(main.equals(Orchestra.source(c)),"wrong sound origin");
              Squads.wheel(p,sky(),WheelEntry.DOWNTIME);
          }).thenIdle(5).thenExecute(()->{
              h.assertTrue(!c.isPassenger() && !c.together().engaged(),"still playing");
              Squads.forget(p.getUUID());leave(p);discard(c);CombatGameTests.clean(h);RecruitGameTests.noHires(h);
          }).thenSucceed();
    }
}
