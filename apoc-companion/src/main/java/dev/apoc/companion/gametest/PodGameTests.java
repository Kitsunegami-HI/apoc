package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.rescue.Ward;
import dev.apoc.companion.squad.Beds;
import dev.apoc.lib.service.MedicalApi;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** With -PcompatTests -PcompanionWith=apoc-ark,apoc-map,apoc-medical: actual pods, canopies and medical seats. */
@PrefixGameTestTemplate(false)
public final class PodGameTests {
    private PodGameTests() {}

    private static UUID patient(ServerPlayer player, String character) {
        var files = Hires.of(player.server);
        var her = ApocCompanion.COMPANION.get().create(player.serverLevel());
        her.setCharacter(ApocCompanion.id(character));
        her.moveTo(player.position());
        if (!player.level().addFreshEntity(her)) throw new AssertionError("Cannot create " + character);
        Recruiting.join(her, player.getUUID());
        UUID id = her.getUUID();
        files.admit(id, false);
        files.setPlight(id, Plight.RESTING, 0, files.of(id).orElseThrow().restUntil(), true);
        if (!Roster.dischargeBed(files, files.of(id).orElseThrow(), her)) throw new AssertionError("Not stored");
        return id;
    }

    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = Squaddies.FIELD, batch = "private_ward", timeoutTicks = 360)
    public static void personalWard(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        var owner = Squaddies.player(h, 8, 10, 0);
        var server = owner.server;
        var files = Hires.of(server);
        var pods = h.getLevel();
        BlockPos aisle = h.absolutePos(new BlockPos(14, 1, 14));
        var pod = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("apoc_ark:recovery_pod"));
        var detail = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("apoc_ark:suite_detail"));
        var canopy = detail.defaultBlockState().setValue((IntegerProperty) detail.getStateDefinition().getProperty("kind"), 15);
        // No extra dimensions in GameTest. Build the two rows as in a cabin and test its guard in the client scene.
        for (int x : new int[]{-3, 0, 3}) for (var to : new Direction[]{Direction.NORTH, Direction.SOUTH}) {
            BlockPos head = aisle.offset(x, 0, 0).relative(to, 4);
            var state = pod.defaultBlockState().setValue(BedBlock.FACING, to);
            pods.setBlock(head, state.setValue(BedBlock.PART, BedPart.HEAD), 2);
            pods.setBlock(head.relative(to.getOpposite()), state.setValue(BedBlock.PART, BedPart.FOOT), 2);
            pods.setBlock(head.above(), canopy, 2);
        }
        for (BlockPos p : BlockPos.betweenClosed(aisle.offset(-6, -1, -6), aisle.offset(6, -1, 6)))
            pods.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        owner.moveTo(aisle.getBottomCenter());
        var ids = new ArrayList<UUID>();
        for (String actor : new String[]{"senryou", "kotoba", "nekoyashiki", "kosaka_akane", "uzuki_akari", "makino_haru"})
            ids.add(patient(owner, actor));
        UUID spare = patient(owner, "haibara_yui");
        var first = ids.getFirst();
        var wanted = aisle.east(3).north(4);
        var ordinary = aisle.west(2);
        var bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST);
        pods.setBlock(ordinary.east(), bed.setValue(BedBlock.PART, BedPart.FOOT), 2);
        pods.setBlock(ordinary, bed.setValue(BedBlock.PART, BedPart.HEAD), 2);
        h.startSequence().thenExecute(() -> {
            h.assertTrue(Beds.pod(pods.getBlockState(wanted)) && Beds.at(pods, wanted) != null, "missing suite pods");
            pods.setBlock(wanted.above(), Blocks.STONE.defaultBlockState(), 2);
            h.assertFalse(Beds.clear(pods, wanted, true), "solid head obstruction");
            pods.setBlock(wanted.above(), canopy, 2);
            Squaddies.face(owner, Vec3.atCenterOf(wanted.south()));
            for (UUID id : ids) {
                var result = Duty.set(owner, id, true);
                h.assertTrue(result.done(), "admit " + ids.indexOf(id) + ": " + result.message().getString());
                var her = Whereabouts.find(server, id);
                h.assertTrue(her != null && her.bed() != null && MedicalApi.get().onSurgeryBed(her), "not seated");
                var head = her.bed().head();
                h.assertTrue(!id.equals(first) || wanted.equals(head), "did not prefer aimed foot " + head);
                h.assertTrue(Beds.pod(pods.getBlockState(head)) && Beds.at(pods, head).taken(), "not occupied");
                h.assertTrue(her.getEyeY() < aisle.getY() + 1.5 && Ward.near(owner, her), "under canopy " + head);
                h.assertTrue(Ward.nurse(owner, id, 0).done(), "start care");
                owner.setXRot(0);
            }
            h.assertFalse(Beds.at(pods, ordinary).taken(), "preferred the closer ordinary bed over a pod");
            pods.setBlockAndUpdate(ordinary, Blocks.AIR.defaultBlockState());
            h.assertFalse(Duty.set(owner, spare, true).done() || !files.parked(spare), "seventh admission");
        }).thenIdle(45).thenExecute(() -> {
            int left = files.care(first).left();
            h.assertTrue(left < 60 && left > 55, "care did not progress");
            for (UUID id : ids) h.assertTrue(files.care(id).left() < 60, "no simultaneous care");
            h.assertTrue(Duty.set(owner, first, false).done() && !Beds.at(pods, wanted).taken(), "not released");
            pods.setBlock(wanted.above(), Blocks.STONE.defaultBlockState(), 2);
            h.assertFalse(Duty.set(owner, first, true).done() || !files.parked(first), "admitted under solid block");
            pods.setBlock(wanted.above(), canopy, 2);
            h.assertTrue(Duty.set(owner, first, true).done() && files.care(first).left() == left, "lost visit");
            var her = Whereabouts.find(server, first);
            for (int stage = 0; stage < 4; stage++) {
                h.assertTrue(Ward.nurse(owner, first, 2 * stage).done(), "stage " + stage);
                if (stage == 3) {
                    owner.setShiftKeyDown(true);
                    h.assertTrue(Ward.point(owner, owner.position().add(1, 0, 0)), "rehab");
                }
                int seconds = files.care(first).left();
                for (int s = 0; s < seconds; s++) Rescues.look(server, files.of(first).orElseThrow(), her);
            }
            h.assertTrue(files.onDuty(first) && her.bed() == null && !Beds.at(pods, wanted).taken(), "still in pod");
            h.assertTrue(her.getBbHeight() > 1 && pods.noCollision(her, her.getBoundingBox()), "under canopy after discharge");
            her.discard();
            h.assertTrue(Duty.set(owner, spare, true).done(), "cannot reuse freed pod");
            var last = Whereabouts.find(server, spare);
            h.assertTrue(last != null && wanted.equals(last.bed().head()), "wrong bed reused");
            h.assertTrue(Ward.nurse(owner, spare, 0).done(), "seventh patient");
            Rescues.look(server, files.of(spare).orElseThrow(), last);
            int progress = files.care(spare).left();
            owner.moveTo(aisle.east(20).getBottomCenter());
            for (int second = 0; second < 30; second++) Rescues.look(server, files.of(spare).orElseThrow(), last);
            h.assertTrue(files.parked(spare) && files.care(spare).left() == progress && !Beds.at(pods, wanted).taken(), "away");
            owner.moveTo(aisle.getBottomCenter());
            for (UUID id : ids) if (!first.equals(id)) h.assertTrue(Duty.set(owner, id, false).done(), "recall");
            Squaddies.leave(owner);
            RecruitGameTests.noHires(h);
        }).thenSucceed();
    }
}
