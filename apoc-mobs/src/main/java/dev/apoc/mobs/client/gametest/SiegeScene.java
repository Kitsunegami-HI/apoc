package dev.apoc.mobs.client.gametest;

import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.entity.Infected;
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
            ArmorStand eye = new ArmorStand(level, 23.5, y + 17, -23.5);
            eye.setYRot(45);
            eye.setYHeadRot(45);
            eye.setXRot(30);
            eye.setNoGravity(true);
            eye.setInvisible(true);
            eye.setInvulnerable(true);
            level.addFreshEntity(eye);
            MinecraftServer server = level.getServer();
            server.tell(new TickTask(server.getTickCount() + 40, () -> wave(level)));
        }));
    }

    private static void wave(ServerLevel level) {
        ServerPlayer p = level.players().getFirst();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, level.getServer());
        p.setGameMode(GameType.SURVIVAL);
        p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100000, 4, false, false));
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        Peril.everywhere(5);
        boolean came = HordeService.get().request(level, new HordeService.Request(p.blockPosition(), 4, 5, Optional.empty(), ApocMobs.id("scene")), List.of(p.getUUID())).isPresent();
        ApocMobs.LOG.info("apoc-mobs siege: a wave of {}: {}", MobsConfig.hordeSize(4, 1), came);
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
            ApocMobs.LOG.info("apoc-mobs siege: {} real, {} within six blocks; wall {} of {}, tower {} of {}, {} clots; player at {}; {} ms a tick", all.size(), near,
                    wall, 8 * WALL * 4, tower, 25 * TOWER, clots, p.position(), String.format("%.2f", server.getAverageTickTimeNanos() / 1e6));
        });
    }

    private static void set(ServerLevel level, int x, int y, int z, Block block) {
        level.setBlock(new BlockPos(x, y, z), block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }
}
