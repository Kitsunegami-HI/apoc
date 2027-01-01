package dev.apoc.mobs.client.gametest;

import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.threat.Peril;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** One whom nothing can hurt stands on a tower of stone within a wall of stone, and a wave of the far end comes for them: how long both last, a picture every {@link #EVERY} ticks. */
final class SiegeScene {
    static final int EVERY = 200;
    private static final int TOWER = 8, WALL = 11;

    private SiegeScene() {}

    static void add(List<MobsScenes.Scene> scenes) {
        int y = (int) MobsScenes.GROUND;
        scenes.add(new MobsScenes.Scene("siege", 9 * EVERY + 5, new Vec3(0.5, y + TOWER, 0.5), 0, 35, level -> {
            level.setDayTime(3000);
            for (int x = -WALL; x <= WALL; x++) for (int z = -WALL; z <= WALL; z++) {
                int out = Math.max(Math.abs(x), Math.abs(z));
                for (int k = 0; k < TOWER; k++) if (out <= 2 || out == WALL && k < 4) set(level, x, y + k, z, out <= 2 ? Blocks.STONE_BRICKS : Blocks.STONE);
            }
            eye(level, new Vec3(23.5, y + 17, -23.5), 45, 30);
        }));
        // On a wide plain, on nothing but a mound: from behind whoever stands there, from above, and from the crowd's own height.
        plain(scenes, "siege_plain_behind", new Vec3(0.5, y + 4.4, -9.5), 0, 9, 6000);
        plain(scenes, "siege_plain_above", new Vec3(0.5, y + 17, -22.5), 0, 28, 6000);
        plain(scenes, "siege_plain_eye", new Vec3(0.5, y + 3.7, 1.2), 0, 4, 3000);
        // For a film: a picture every other tick, from a camera that goes round and up (make them one with any tool).
        plain(scenes, "siege_film", path(0), 0, 12, 6000);
        // And of how they go: after a while the number is 0 at once (EBBS).
        plain(scenes, "siege_ebb_film", path(0), 0, 12, 6000);
        plain(scenes, "siege_plain_dusk", new Vec3(4.5, y + 7, -12.5), 20, 12, 12600);
    }

    /** How long the film of their going is, and when the number falls to 0, in ticks; over how many seconds they turn. */
    static final int EBB = 2400, EBBS = 400;
    private static final float TURN = 30;
    private static int began = -1, ebbs = Integer.MAX_VALUE;

    /** Whether it is made a film of: a picture every other tick, of the one in which they go every fourth; 0 for one that is not. */
    static int film(String name) {
        return name.equals("siege_film") ? 2 : name.equals("siege_ebb_film") ? 4 : 0;
    }

    /** Where the film's camera is, so many ticks in. */
    private static Vec3 path(int tick) {
        double round = -Math.PI / 2 + tick * 0.0055, up = Math.clamp((tick - 420) / 260.0, 0, 1), rise = up * up * (3 - 2 * up), far = 8 + 16 * rise;
        return new Vec3(0.5 + Math.cos(round) * far, MobsScenes.GROUND + 4.6 + 13 * rise, 0.5 + Math.sin(round) * far);
    }

    private static void plain(List<MobsScenes.Scene> scenes, String name, Vec3 eye, float yaw, float pitch, int time) {
        int y = (int) MobsScenes.GROUND;
        scenes.add(new MobsScenes.Scene(name, name.equals("siege_ebb_film") ? EBB : 4 * EVERY + 5, new Vec3(0.5, y + 2, 0.5), 0, 10, level -> {
            level.setDayTime(time);
            for (BlockPos at : BlockPos.betweenClosed(-WALL, y, -WALL, WALL, y + 24, WALL)) {
                int out = Math.max(Math.abs(at.getX()), Math.abs(at.getZ()));
                set(level, at.getX(), at.getY(), at.getZ(), at.getY() - y < 2 - out ? Blocks.BEDROCK : Blocks.AIR);
            }
            eye(level, eye, yaw, pitch);
            began = film(name) > 0 ? level.getServer().getTickCount() : -1;
            ebbs = film(name) == 4 ? began + EBBS : Integer.MAX_VALUE;
        }));
    }

    private static void eye(ServerLevel level, Vec3 at, float yaw, float pitch) {
        for (net.minecraft.world.entity.Entity e : level.getAllEntities()) if (e instanceof ArmorStand) e.discard();
        ArmorStand eye = new ArmorStand(level, at.x, at.y - 1.7, at.z);
        eye.setYRot(yaw);
        eye.setYHeadRot(yaw);
        eye.setXRot(pitch);
        eye.setNoGravity(true);
        eye.setInvisible(true);
        eye.setInvulnerable(true);
        level.addFreshEntity(eye);
        MinecraftServer server = level.getServer();
        server.tell(new TickTask(server.getTickCount() + 40, () -> wave(level)));
    }

    private static void wave(ServerLevel level) {
        ServerPlayer p = level.players().getFirst();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, level.getServer());
        p.setGameMode(GameType.SURVIVAL);
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100000, 4, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 100000, 0, false, false));
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        Peril.everywhere(5);
        unburnt(level.getServer(), p);
        boolean came = HordeService.get().request(level, new HordeService.Request(p.blockPosition(), 4, 5, Optional.empty(), ApocMobs.id("scene")), List.of(p.getUUID())).isPresent();
        ApocMobs.LOG.info("apoc-mobs siege: a wave of {}: {}", MobsConfig.hordeSize(4, 1), came);
    }

    /** No flames before the camera, which is the player's whatever it looks out of. */
    private static void unburnt(MinecraftServer server, ServerPlayer p) {
        p.clearFire();
        if (server.getTickCount() >= ebbs) {
            ebbs = Integer.MAX_VALUE;
            // None but them, so that whoever is there at the end is one who stayed.
            server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            Hordes.number(p.serverLevel(), p, 0, TURN);
        }
        if (began >= 0) for (net.minecraft.world.entity.Entity e : p.serverLevel().getAllEntities()) {
            if (!(e instanceof ArmorStand)) continue;
            Vec3 at = path(server.getTickCount() - began), to = p.getEyePosition().subtract(at);
            e.moveTo(at.x, at.y - 1.7, at.z, (float) (Math.atan2(to.z, to.x) * 180 / Math.PI) - 90, (float) (-Math.atan2(to.y - 0.5, to.horizontalDistance()) * 180 / Math.PI) * 0.6F);
            e.setYHeadRot(e.getYRot());
        }
        if (!p.isRemoved() && !server.isStopped()) server.tell(new TickTask(server.getTickCount() + 1, () -> unburnt(server, p)));
    }

    /** At the nearest of them, and how it stands is written down. */
    static void look(Minecraft mc) {
        // From outside, over the corner of the wall.
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) if (e instanceof ArmorStand) mc.setCameraEntity(e);
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            ServerPlayer p = level.players().getFirst();
            List<Infected> all = level.getEntitiesOfClass(Infected.class, p.getBoundingBox().inflate(80));
            int y = (int) MobsScenes.GROUND, wall = 0, tower = 0, clots = 0;
            for (BlockPos at : BlockPos.betweenClosed(-40, y, -40, 40, y + 20, 40)) {
                if (level.getBlockState(at).is(AshClot.BLOCK.get())) clots++;
                else if (level.getBlockState(at).is(Blocks.STONE) && Math.max(Math.abs(at.getX()), Math.abs(at.getZ())) == WALL) wall++;
                else if (level.getBlockState(at).is(Blocks.STONE_BRICKS)) tower++;
            }
            long near = all.stream().filter(i -> i.distanceTo(p) < 6).count();
            ApocMobs.LOG.info("apoc-mobs siege: {} of the sea; {} real, {} within six blocks; wall {} of {}, tower {} of {}, {} clots; player at {}; {} ms a tick", Hordes.number(level, p), all.size(), near,
                    wall, 8 * WALL * 4, tower, 25 * TOWER, clots, p.position(), String.format("%.2f", server.getAverageTickTimeNanos() / 1e6));
        });
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
