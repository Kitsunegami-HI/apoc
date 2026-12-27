package dev.apoc.companion.client.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.client.hub.HubScreen;
import dev.apoc.companion.hub.Duty;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.rescue.Plight;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.companion.rescue.Ward;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

/** Isolated client fixture, -PcompanionScenes=ward. Not packaged. */
final class WardScenes {
    private static final List<UUID> ids = new ArrayList<>();
    private static final Minecraft MC = Minecraft.getInstance();

    static void setUp(ServerPlayer player) {
        var level = player.serverLevel();
        var files = Hires.of(player.server);
        level.setDayTime(6000);
        MC.execute(() -> {
            MC.getWindow().setWindowed(1480, 820);
            MC.options.guiScale().set(3);
            MC.options.fov().set(52);
            MC.resizeDisplay();
        });
        player.teleportTo(level, .5, -60, 2.4, 180, 15);
        for (var pos : BlockPos.betweenClosed(-8, -61, -6, 8, -61, 8))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        for (int x = -12; x <= 12; x++) for (int y = -60; y < -54; y++)
            level.setBlockAndUpdate(new BlockPos(x, y, -3), (y == -59 ? Blocks.STRIPPED_OAK_WOOD : Blocks.WHITE_CONCRETE).defaultBlockState());
        for (int x = -4; x <= 4; x += 2) {
            level.setBlockAndUpdate(new BlockPos(x, -60, -2), Blocks.SPRUCE_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, -59, -2), (x % 4 == 0 ? Blocks.LANTERN : Blocks.POTTED_FERN).defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, -59, -3), Blocks.SEA_LANTERN.defaultBlockState());
        }
        for (String actor : List.of("senryou", "nekoyashiki", "kotoba", "kosaka_akane")) {
            int x = 2 * ids.size() - 3;
            var bed = Blocks.CYAN_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
            level.setBlock(new BlockPos(x, -60, 0), bed.setValue(BedBlock.PART, BedPart.FOOT), 2);
            level.setBlockAndUpdate(new BlockPos(x, -60, -1), bed.setValue(BedBlock.PART, BedPart.HEAD));
            var her = ApocCompanion.COMPANION.get().create(level);
            her.setCharacter(ApocCompanion.id(actor));
            her.setCustomName(dev.apoc.companion.hub.Who.name(actor));
            her.moveTo(x + .5, -60, 1.5, 0, 0);
            level.addFreshEntity(her);
            Recruiting.join(her, player.getUUID());
            her.setOutfit(Outfit.FIELD);
            UUID id = her.getUUID();
            ids.add(id);
            files.admit(id, false);
            files.setPlight(id, Plight.RESTING, 0, files.of(id).orElseThrow().restUntil(), true);
            if (!Roster.dischargeBed(files, files.of(id).orElseThrow(), her) || !Duty.set(player, id, true).done())
                throw new AssertionError("Bed not available for " + actor);
        }
        player.setInvisible(true);
    }

    static void run(int tick) {
        int step = (tick - 1) / 58;
        if (tick == 32 || tick == 59 || tick == 117 || tick == 175) BedScenes.onServer(owner -> {
            Hires files = Hires.of(owner.server);
            for (var id : ids) {
                var her = Whereabouts.find(owner.server, id);
                var plan = files.care(id);
                if (her == null || plan == null) throw new AssertionError("Missing patient");
                for (int i = 0; i < 125 && plan.stage() < step; i++) Rescues.look(owner.server, files.of(id).orElseThrow(), her);
                var result = Ward.nurse(owner, id, 2L * step);
                if (!result.done()) throw new AssertionError("Visit blocked " + step + " " + her.character()
                        + " " + result.message().getString() + " distance=" + owner.distanceTo(her)
                        + " los=" + owner.hasLineOfSight(her) + " bed=" + her.bed());
            }
        });
        if (tick < 233) BedScenes.place(new Vec3(.5, -57.1, 4.38), new Vec3(.5, -59.03, -.2));
        if (tick == 233) {
            MC.setCameraEntity(MC.player);
            MC.setScreen(new HubScreen(HubScreen.Tab.COMPANIONS));
        }
        if (tick == 55 || tick == 112 || tick == 170 || tick == 228 || tick == 282)
            Screenshot.grab(MC.gameDirectory, "ward_" + step + ".png", MC.getMainRenderTarget(), c -> {});
        if (tick == 295) {
            MC.setScreen(null);
            BedScenes.onServer(owner -> {
                var files = Hires.of(owner.server);
                owner.setShiftKeyDown(true);
                if (!Ward.point(owner, new Vec3(1, -60, 1))) throw new AssertionError("No exercise response");
                owner.setShiftKeyDown(false);
                for (UUID id : ids) {
                    var her = Whereabouts.find(owner.server, id);
                    for (int i = 0; i < 95 && files.care(id) != null; i++)
                        Rescues.look(owner.server, files.of(id).orElseThrow(), her);
                    if (files.plight(id) != Plight.FINE) throw new AssertionError("Review did not complete");
                }
            });
        }
        if (tick >= 296) BedScenes.place(new Vec3(.5, -57.5, 5.7), new Vec3(.5, -59.1, 0));
        if (tick == 316) Screenshot.grab(MC.gameDirectory, "ward_5.png", MC.getMainRenderTarget(), c -> {});
        if (tick > 330) MC.stop();
    }
}
