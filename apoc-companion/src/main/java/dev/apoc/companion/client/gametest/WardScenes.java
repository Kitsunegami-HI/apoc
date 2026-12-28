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
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;

/** Isolated client fixture, -PcompanionScenes=ward. With ark, map and medical use the actual private ward. Not packaged. */
final class WardScenes {
    private static final List<UUID> ids = new ArrayList<>();
    private static final Minecraft MC = Minecraft.getInstance();

    private static final boolean CABIN = ModList.get().isLoaded("apoc_ark");

    private static void command(ServerPlayer player, String cmd) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), "apoc_ark " + cmd);
    }

    static void setUp(ServerPlayer player) {
        var level = player.serverLevel();
        level.setDayTime(6000);
        MC.execute(() -> {
            MC.getWindow().setWindowed(1480, 820);
            MC.options.guiScale().set(3);
            MC.options.fov().set(52);
            MC.resizeDisplay();
        });
        player.setInvisible(true);
        if (CABIN) {
            command(player, "cabin @s tier 1");
            var cabins = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("apoc_ark:cabins")));
            if (cabins == null) throw new AssertionError("Missing cabin dimension");
            // Fresh world, plot zero. The client and server use the real cabin guard, medical seats and fittings.
            command(player, "permit @s apoc_ark:cabins");
            player.teleportTo(cabins, 502.5, 64, 532.5, 90, 0);
            if (player.serverLevel() != cabins) throw new AssertionError("Cabin entry failed");
            var visitor = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(cabins);
            visitor.moveTo(player.position());
            var pillow = new BlockPos(502, 64, 528);
            if (cabins.mayInteract(visitor, pillow) || !cabins.mayInteract(player, pillow))
                throw new AssertionError("Incorrect cabin ownership");
            return;
        }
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
            admit(player, actor, new Vec3(x + .5, -60, 1.5));
        }
    }

    private static void admit(ServerPlayer player, String actor, Vec3 at) {
        var level = player.serverLevel();
        var files = Hires.of(player.server);
        var her = ApocCompanion.COMPANION.get().create(level);
        her.setCharacter(ApocCompanion.id(actor));
        her.setCustomName(dev.apoc.companion.hub.Who.name(actor));
        her.moveTo(at.x, at.y, at.z, 0, 0);
        if (!level.addFreshEntity(her)) throw new AssertionError("No patient " + actor);
        Recruiting.join(her, player.getUUID());
        her.setOutfit(Outfit.FIELD);
        UUID id = her.getUUID();
        files.admit(id, false);
        files.setPlight(id, Plight.RESTING, 0, files.of(id).orElseThrow().restUntil(), true);
        if (!Roster.dischargeBed(files, files.of(id).orElseThrow(), her)) throw new AssertionError("Not stored");
        if (CABIN && ids.isEmpty()) {
            command(player, "module set infirmary 0");
            if (Duty.set(player, id, true).done() || !files.parked(id)) throw new AssertionError("Infirmary off");
            command(player, "module set infirmary 100");
        }
        var result = Duty.set(player, id, true);
        if (!result.done()) throw new AssertionError("No bed for " + actor + " at " + player.position() + ": " + result.message().getString());
        ids.add(id);
    }

    private static void cabinShot(int step) {
        switch (step) {
            case 0 -> BedScenes.place(new Vec3(507.4, 66.54, 532.5), new Vec3(499.5, 65.2, 532.5));
            case 1 -> BedScenes.place(new Vec3(503.72, 65.76, 531.13), new Vec3(502.5, 64.99, 529.1));
            case 2 -> BedScenes.place(new Vec3(501.7, 66.14, 531.05), new Vec3(502.5, 65.04, 535.9));
            case 3 -> BedScenes.place(new Vec3(500.23, 65.65, 530.65), new Vec3(499.5, 65.05, 529.0));
            default -> BedScenes.place(new Vec3(507.15, 66.64, 532.5), new Vec3(501.4, 64.87, 532.5));
        }
    }

    static void run(int tick) {
        if (CABIN && tick == 16) BedScenes.onServer(player -> {
            for (String actor : List.of("senryou", "kotoba", "nekoyashiki", "kosaka_akane", "uzuki_akari", "haibara_yui"))
                admit(player, actor, player.position());
        });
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
        if (CABIN && tick < 233) cabinShot(step);
        else if (tick < 233) BedScenes.place(new Vec3(.5, -57.1, 4.38), new Vec3(.5, -59.03, -.2));
        if (tick == 233) {
            MC.setCameraEntity(MC.player);
            MC.setScreen(new HubScreen(HubScreen.Tab.COMPANIONS));
        }
        if (tick == 55 || tick == 112 || tick == 170 || tick == 228 || tick == 282)
            Screenshot.grab(MC.gameDirectory, (CABIN ? "pod_" : "ward_") + step + ".png", MC.getMainRenderTarget(), c -> {});
        if (tick == 295) {
            MC.setScreen(null);
            BedScenes.onServer(owner -> {
                var files = Hires.of(owner.server);
                owner.setShiftKeyDown(true);
                if (!Ward.point(owner, owner.position().add(1, 0, 0))) throw new AssertionError("No exercise response");
                owner.setShiftKeyDown(false);
                for (UUID id : ids) {
                    var her = Whereabouts.find(owner.server, id);
                    for (int i = 0; i < 95 && files.care(id) != null; i++)
                        Rescues.look(owner.server, files.of(id).orElseThrow(), her);
                    if (files.plight(id) != Plight.FINE) throw new AssertionError("Review did not complete");
                }
            });
        }
        if (CABIN && tick >= 296) cabinShot(5);
        else if (tick >= 296) BedScenes.place(new Vec3(.5, -57.5, 5.7), new Vec3(.5, -59.1, 0));
        if (tick == 316) Screenshot.grab(MC.gameDirectory, CABIN ? "pod_5.png" : "ward_5.png", MC.getMainRenderTarget(), c -> {});
        if (tick > 330) MC.stop();
    }
}
