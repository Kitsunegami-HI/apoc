package dev.apoc.instance.client.gametest;

import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.Instances;
import dev.apoc.instance.client.gametest.Script.Step;
import dev.apoc.instance.line.Stage;
import dev.apoc.instance.line.TramStops;
import dev.apoc.instance.world.Setting;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * Development only ({@code -PinstanceScenes=line}, with apoc-ark, apoc-raid, apoc-facility, apoc-gear, apoc-mobs, apoc-medical
 * and apoc-companion): a whole trip by the last tram: a plain stop, its lamps, the tram out of nothing, in with a companion,
 * through the dark, out into the dream, the fight, two trams, on with the one, and home with the other. {@code line_film}: a
 * picture every other tick besides. {@code line_fight}: only as far as the first station, and there at the real pace. {@code line_station:<name>}: to that
 * station of the dream, and what is to be done there done, step by step;
 * {@code line_film:<name>}: with a picture every other tick of what is worth it there.
 */
@EventBusSubscriber(modid = ApocInstance.MODID, value = Dist.CLIENT)
public final class LineScenes {
    private static final String SCENE = System.getProperty("apoc.instance.scenes", "");
    private static final boolean ON = SCENE.startsWith("line"), FILM = SCENE.equals("line_film");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Runnable NOTHING = () -> {};
    private static BlockPos stop = BlockPos.ZERO;
    private static volatile boolean standing;
    private static volatile int number;
    private static int ticks;
    private static boolean shoot, begun, filming;

    private static final List<Step> STEPS = List.of(
            new Step("away", LineScenes::away, NOTHING, () -> true, 60),
            new Step("stop", LineScenes::stop, NOTHING, () -> true, 40),
            new Step("lamps", p -> run(p, "apoc_instance stop now"), NOTHING, () -> lit(MC.player.blockPosition()), 30),
            new Step("forms", p -> look(p, tram(p)), NOTHING, () -> tram() != null, 34),
            new Step("comes", p -> look(p, tram(p)), NOTHING, () -> true, 62),
            new Step("stands", p -> look(p, stopped(p).add(0, 2, 0)), NOTHING, () -> standing, 20),
            new Step("aboard", p -> inside(p, 0, 2.2), NOTHING, () -> true, 50),
            new Step("rows", p -> inside(p, 0, -4.5), NOTHING, () -> true, 30),
            new Step("seat", LineScenes::sit, NOTHING, () -> MC.player.isPassenger(), 20),
            new Step("leaves", p -> {}, NOTHING, () -> !standing, 75),
            new Step("dream", p -> {}, NOTHING, () -> in(Setting.DREAM), 24),
            new Step("dream_rides", p -> {}, NOTHING, () -> true, 30),
            new Step("dream_stands", p -> {}, NOTHING, () -> standing, 30),
            new Step("platform", p -> {
                out(p);
                // Else no horde comes at all.
                run(p, "gamerule doMobSpawning true");
            }, NOTHING, () -> !MC.player.isPassenger(), 60),
            new Step("holds", p -> {}, NOTHING, () -> true, 110),
            new Step("held", LineScenes::enemies, NOTHING, () -> true, 50),
            new Step("two_trams", p -> look(p, tram(p)), NOTHING, () -> trams() >= 2 && standing, 90),
            new Step("on", p -> inside(p, 0, 0), NOTHING, () -> true, 30),
            new Step("second", p -> {}, NOTHING, () -> number == 2, 60),
            new Step("second_stands", p -> {}, NOTHING, () -> standing, 30),
            new Step("second_platform", LineScenes::out, NOTHING, () -> true, 260),
            new Step("second_trams", p -> look(p, tram(p)), NOTHING, () -> trams() >= 2 && standing, 90),
            new Step("back", p -> inBack(p), NOTHING, () -> true, 30),
            new Step("home", p -> {}, NOTHING, () -> MC.level.dimension() == net.minecraft.world.level.Level.OVERWORLD, 60),
            new Step("home_stands", p -> {}, NOTHING, () -> standing, 30),
            new Step("home_platform", LineScenes::out, NOTHING, () -> true, 200));
    /** As far as the first station, and there at the real pace: what comes, and when. */
    private static List<Step> fight() {
        List<Step> steps = new java.util.ArrayList<>(STEPS.subList(0, STEPS.stream().map(Step::name).toList().indexOf("holds")));
        steps.add(new Step("real_time", p -> {
            Stage.hurry = 1;
            // Who does not fight back is pushed out of the station.
            run(p, "attribute @s minecraft:generic.knockback_resistance base set 1");
        }, NOTHING, () -> true, 200));
        for (int i = 1; i <= 3; i++) steps.add(new Step("fight_" + i * 15, LineScenes::enemies, NOTHING, () -> true, 300));
        steps.add(new Step("fight_over", p -> Stage.hurry = 5, NOTHING, () -> true, 60));
        steps.add(new Step("fight_trams", p -> look(p, tram(p)), NOTHING, () -> trams() >= 2 && standing, 60));
        steps.add(new Step("fight_ebb", LineScenes::enemies, NOTHING, () -> true, 200));
        return steps;
    }

    /** To one station, on a sortie, and through it. */
    private static List<Step> station(String name) {
        List<Step> steps = new java.util.ArrayList<>(STEPS.subList(0, STEPS.stream().map(Step::name).toList().indexOf("holds")));
        steps.add(2, new Step("next", p -> {
            run(p, "apoc_raid sortie start @s");
            run(p, "gamerule doMobSpawning true");
            run(p, "apoc_instance stop next apoc_instance:" + name);
        }, NOTHING, () -> true, 10));
        if (name.equals("offing")) {
            // Before anybody comes: who is with him comes along through the water, and stands in it.
            steps.add(new Step("along", p -> {
                Stage.hurry = 1;
                at(p, "gate", -62, -1, 50, 0, 1, 0);
            }, NOTHING, () -> true, 150));
            steps.add(new Step("came_along", LineScenes::companions, NOTHING, () -> true, 20));
        }
        steps.add(new Step("sortie", p -> {
            Stage.hurry = 1;
            run(p, "attribute @s minecraft:generic.knockback_resistance base set 1");
            run(p, "apoc_raid sortie status");
        }, NOTHING, () -> true, 240));
        steps.add(new Step("begins", LineScenes::enemies, NOTHING, () -> true, 40));
        if (SCENE.startsWith("line_film:hanging")) {
            // From up in the air, over the whole of it: box after box, and the trams.
            steps.add(new Step("film_dark", LineScenes::hover, () -> filming = true, () -> true, 50));
            for (int i = 1; i <= 3; i++) {
                String box = "box_" + i;
                steps.add(new Step("film_" + box, p -> Instances.around(p).flatMap(at -> at.place(box)).ifPresent(at -> {
                    BlockPos breaker = at.above();
                    run(p, "setblock " + breaker.getX() + " " + breaker.getY() + " " + breaker.getZ() + " apoc_facility:electric_breaker[state=on,facing=" + (box.equals("box_3") ? "north" : "south") + "]");
                }), NOTHING, () -> true, 150));
            }
            steps.add(new Step("film_trams", p -> {}, NOTHING, () -> trams() >= 2 && standing, 60));
            return steps;
        }
        switch (name) {
            case "sunken" -> {
                steps.add(new Step("wades", p -> at(p, "gate", -14, 0, -13, 10, 2, -2), () -> MC.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT), () -> true, 160));
                steps.add(new Step("waded", LineScenes::companions, () -> MC.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON), () -> true, 60));
                steps.add(new Step("search", LineScenes::search, NOTHING, () -> true, 30));
                steps.add(new Step("half", p -> kill(p, 0.55), NOTHING, () -> true, 60));
                steps.add(new Step("few", p -> {
                    at(p, "gate", 0, 0, 0, 0, 1.6, -20);
                    kill(p, 0.7);
                    enemies(p);
                }, NOTHING, () -> true, 340));
                steps.add(new Step("called", LineScenes::enemies, NOTHING, () -> true, 20));
                steps.add(new Step("clear", p -> kill(p, 1), NOTHING, () -> trams() >= 2 && standing, 60));
            }
            case "hanging" -> {
                steps.add(new Step("dark", p -> at(p, "gate", -36, -0.4, -12, 0, 10, 0), NOTHING, () -> true, 60));
                for (int i = 1; i <= 3; i++) {
                    String box = "box_" + i;
                    steps.add(new Step(box, p -> at(p, box, 0, 0, box.equals("box_3") ? -3 : 3, 0, 1.5, 0), () -> filming = false, () -> true, 50));
                    steps.add(new Step(box + "_on", LineScenes::switches, () -> filming = true, () -> true, 20));
                    steps.add(new Step(box + "_lights", p -> at(p, "gate", -36, -0.4, -12, 0, 10, 0), () -> filming = true, () -> true, i == 3 ? 120 : 160));
                }
                steps.add(new Step("relit", p -> at(p, "gate", 0, 0, 0, -20, 30, 20), NOTHING, () -> trams() >= 2 && standing, 60));
            }
            default -> {
                for (int i = 1; i <= 5; i++) steps.add(new Step("wades_" + i, p -> {
                    companions(p);
                    enemies(p);
                }, NOTHING, () -> true, 160));
                steps.add(new Step("held_out", p -> at(p, "gate", 0, 0, 0, 20, 2, 20), NOTHING, () -> trams() >= 2 && standing, 60));
            }
        }
        steps.add(new Step("lost", p -> {
            at(p, "lost", 0, 0, -2, 0, 0.3, 0);
            foes(p).forEach(Entity::kill);
        }, NOTHING, () -> true, 40));
        steps.add(new Step("lost_open", LineScenes::switches, NOTHING, () -> true, 160));
        return steps;
    }

    private static final Script SCRIPT = new Script("line", SCENE.equals("line_fight") ? fight() : SCENE.contains(":") ? station(SCENE.substring(SCENE.indexOf(':') + 1)) : STEPS, server -> {
        ServerPlayer p = Script.player(server);
        standing = p.serverLevel().getEntities(p, p.getBoundingBox().inflate(60), e -> is(e, "tram")).stream().anyMatch(e -> e instanceof dev.apoc.lib.service.Trams.Tram tram && tram.open());
        number = Instances.around(p).map(i -> i.stage() == null ? 0 : i.stage().number()).orElse(0);
    }, 2400);

    private LineScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ON) return;
        if (!begun) Stage.hurry = 5;
        begun = true;
        MC.options.hideGui = FILM;
        SCRIPT.tick();
        shoot = (FILM || filming && SCENE.startsWith("line_film:")) && MC.level != null && ++ticks % 2 == 0;
        if (filming) MC.options.hideGui = true;
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!shoot) return;
        shoot = false;
        Screenshot.grab(MC.gameDirectory, String.format("film_%05d.png", ticks), MC.getMainRenderTarget(), said -> {});
    }

    // ---- On the server.

    private static void run(ServerPlayer player, String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4), command);
    }

    private static boolean is(Entity e, String name) {
        return EntityType.getKey(e.getType()).toString().equals("apoc_ark:" + name);
    }

    /** Well away from where the ark puts its camp. */
    private static void away(ServerPlayer p) {
        run(p, "time set 17000");
        run(p, "gamerule doDaylightCycle false");
        run(p, "weather clear 100000");
        p.teleportTo(p.serverLevel(), 600.5, p.getY(), 600.5, Set.of(), -90, 0);
    }

    private static void stop(ServerPlayer p) {
        run(p, "apoc_instance stop build fishing");
        p.setGameMode(GameType.SURVIVAL);
        run(p, "effect give @s minecraft:resistance infinite 4 true");
        stop = TramStops.nearest(p.serverLevel(), p.blockPosition(), 32).orElseThrow().getBlockPos();
        run(p, "apoc_companion shopkeeper");
        for (LivingEntity post : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(4), e -> EntityType.getKey(e.getType()).getNamespace().equals("apoc_companion"))) {
            run(p, "apoc_companion recruit " + post.getStringUUID() + " " + p.getScoreboardName());
            post.discard();
        }
        p.teleportTo(p.serverLevel(), stop.getX() + 7.5, stop.getY() + 2, stop.getZ() + 4.5, Set.of(), 110, 0);
    }

    private static void hover(ServerPlayer p) {
        p.setGameMode(GameType.CREATIVE);
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        at(p, "gate", -62, 13, -44, 8, 21, 4);
    }

    /** So far from a marker of the station, looking at what is so far from it. */
    private static void at(ServerPlayer p, String marker, double x, double y, double z, double tx, double ty, double tz) {
        Vec3 o = Vec3.atBottomCenterOf(Instances.around(p).orElseThrow().place(marker).orElseThrow()), to = o.add(x, y, z);
        p.teleportTo(p.serverLevel(), to.x, to.y, to.z, Set.of(), 0, 0);
        look(p, o.add(tx, ty, tz));
    }

    private static List<Entity> foes(ServerPlayer p) {
        return p.serverLevel().getEntities(p, p.getBoundingBox().inflate(160), e -> e instanceof net.minecraft.world.entity.monster.Enemy && e.isAlive());
    }

    /** That part of those there. */
    private static void kill(ServerPlayer p, double part) {
        List<Entity> all = foes(p);
        all.stream().limit(Math.round(all.size() * part)).forEach(Entity::kill);
        com.mojang.logging.LogUtils.getLogger().info("LINE {} of {} are dead", Math.round(all.size() * part), all.size());
    }

    private static void companions(ServerPlayer p) {
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(40), e -> EntityType.getKey(e.getType()).getNamespace().equals("apoc_companion"))) {
            com.mojang.logging.LogUtils.getLogger().info("LINE {} stands at {}, {} blocks off, on {}, in water {}", e.getName().getString(), e.position(), String.format("%.1f", e.distanceTo(p)), e.getBlockStateOn(), e.isInWater());
            look(p, e.getEyePosition());
        }
    }

    /** What the nearest thing to search is worth, as apoc-raid has it. */
    private static void search(ServerPlayer p) {
        BlockPos.findClosestMatch(p.blockPosition(), 24, 4, pos -> p.serverLevel().getBlockEntity(pos) != null && p.serverLevel().getBlockState(pos).getBlock().getDescriptionId().matches("block\\.apoc_facility\\.(tansu|home_fridge|shoe_rack|kitchen_counter|cardboard_boxes|clothes_basket|.*wardrobe)")).ifPresent(pos -> {
            p.teleportTo(p.serverLevel(), pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, Set.of(), 0, 90);
            look(p, pos.getCenter());
            com.mojang.logging.LogUtils.getLogger().info("LINE nearest to search: {} at {}", p.serverLevel().getBlockState(pos), pos);
            switches(p);
        });
    }

    /** Uses what they look at. */
    private static void switches(ServerPlayer p) {
        net.minecraft.world.phys.HitResult hit = p.pick(5, 1, false);
        if (hit instanceof net.minecraft.world.phys.BlockHitResult block) {
            p.gameMode.useItemOn(p, p.serverLevel(), net.minecraft.world.item.ItemStack.EMPTY, net.minecraft.world.InteractionHand.MAIN_HAND, block);
            com.mojang.logging.LogUtils.getLogger().info("LINE he uses {}", p.serverLevel().getBlockState(block.getBlockPos()));
        }
    }

    /** Says how many have come, and looks at the nearest. */
    private static void enemies(ServerPlayer p) {
        List<Entity> all = p.serverLevel().getEntities(p, p.getBoundingBox().inflate(80), e -> e instanceof net.minecraft.world.entity.monster.Enemy);
        com.mojang.logging.LogUtils.getLogger().info("LINE held: {} of them about, the nearest {} blocks off", all.size(), all.stream().mapToDouble(e -> e.distanceTo(p)).min().orElse(-1));
        all.stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).ifPresent(e -> look(p, e.getEyePosition()));
    }

    private static Entity tram(ServerPlayer p) {
        return p.serverLevel().getEntities(p, p.getBoundingBox().inflate(90), e -> is(e, "tram")).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(p))).orElse(null);
    }

    private static Vec3 stopped(ServerPlayer p) {
        return tram(p).position();
    }

    private static void look(ServerPlayer p, Entity at) {
        if (at != null) look(p, at.position().add(0, 2, 0));
    }

    private static void look(ServerPlayer p, Vec3 at) {
        p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
    }

    /** In the tram that is nearest, so far to its left and ahead of its middle; looking along it. */
    private static void inside(ServerPlayer p, double left, double ahead) {
        in(p, tram(p), left, ahead);
    }

    private static void in(ServerPlayer p, Entity tram, double left, double ahead) {
        Direction way = ((dev.apoc.lib.service.Trams.Tram) tram).track().way();
        Vec3 at = tram.position().add(Vec3.atLowerCornerOf(way.getNormal()).scale(ahead)).add(Vec3.atLowerCornerOf(way.getCounterClockWise().getNormal()).scale(left)).add(0, 1, 0);
        p.teleportTo(p.serverLevel(), at.x, at.y, at.z, Set.of(), way.toYRot() + (ahead > 0 ? 180 : 0), 5);
    }

    /** In the one that goes the other way than the nearest. */
    private static void inBack(ServerPlayer p) {
        for (Entity e : p.serverLevel().getEntities(p, p.getBoundingBox().inflate(60), e -> is(e, "tram"))) {
            if (((dev.apoc.lib.service.Trams.Tram) e).track().way() == Direction.WEST) in(p, e, 0, 0);
        }
    }

    private static void sit(ServerPlayer p) {
        for (Entity seat : p.serverLevel().getEntities(p, p.getBoundingBox().inflate(8), e -> is(e, "tram_seat") && !e.isVehicle())) {
            p.startRiding(seat);
            p.setYRot(seat.getYRot());
            return;
        }
    }

    /** Out of it, on the platform, looking at it. */
    private static void out(ServerPlayer p) {
        Entity tram = tram(p);
        dev.apoc.lib.service.Trams.Track track = ((dev.apoc.lib.service.Trams.Tram) tram).track();
        Direction side = track.doors() == dev.apoc.lib.service.Trams.Side.LEFT ? track.way().getCounterClockWise() : track.way().getClockWise();
        p.stopRiding();
        Vec3 at = tram.position().add(Vec3.atLowerCornerOf(side.getNormal()).scale(3.5)).add(Vec3.atLowerCornerOf(track.way().getNormal()).scale(9)).add(0, 1, 0);
        p.teleportTo(p.serverLevel(), at.x, at.y, at.z, Set.of(), 0, 0);
        look(p, tram.position().add(0, 1.8, 0));
    }

    // ---- On the client.

    private static boolean in(Setting setting) {
        return MC.level != null && MC.level.dimension() == setting.dimension();
    }

    private static Entity tram() {
        for (Entity e : MC.level.entitiesForRendering()) if (is(e, "tram")) return e;
        return null;
    }

    private static int trams() {
        int n = 0;
        for (Entity e : MC.level.entitiesForRendering()) if (is(e, "tram")) n++;
        return n;
    }

    private static boolean lit(BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-20, 0, -8), at.offset(20, 8, 8))) {
            if (MC.level.getBlockState(pos).is(TramStops.LAMPS) && MC.level.getBlockState(pos).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT)) return true;
        }
        return false;
    }
}
