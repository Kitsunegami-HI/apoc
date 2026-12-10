package dev.apoc.raid.client.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.CorpsePose;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.corpse.MobCorpse;
import dev.apoc.raid.region.Regions;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs corpses, each scene with a living player beside them for their size. Runs
 * with {@code ./gradlew :apoc-raid:runClient -PraidScenes=corpse}; saves {@code screenshots/apoc-raid-corpse-<scene>.png}
 * and quits. Each pose on open ground; then a passage, holes a block wide, the edge of a drop, stairs, slabs and a corner,
 * where the corpses come to lie by themselves; the boxes a player aims at; and one opened by aiming at its toes.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class CorpseScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "corpse".equals(System.getProperty("apoc.raid.scenes"));
    private static final int GROUND = -60, APART = 48;
    private static final int WARM_UP = 100, SETTLE = 70;
    private static final String OPENED = "opened";

    /** A scene, in blocks from its own origin on the ground. */
    private record Scene(String name, Vec3 camera, Vec3 target, boolean boxes, Consumer<Stage> build) {}

    /** Where a scene is put up, on the server. */
    private record Stage(ServerLevel level, int x, List<Living> living) {
        void block(int dx, int dy, int dz, BlockState state) {
            level.setBlockAndUpdate(new BlockPos(x + dx, GROUND + dy, dz), state);
        }

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
            for (BlockPos p : BlockPos.betweenClosed(x1, y1, z1, x2, y2, z2)) block(p.getX(), p.getY(), p.getZ(), state);
        }

        /** Someone fell there, and would lie in {@code pose} first if there is room. */
        void fell(CorpsePose pose, double dx, double dy, double dz, float yaw) {
            fell(pose, dx, dy, dz, yaw, WHO);
        }

        private void fell(CorpsePose pose, double dx, double dy, double dz, float yaw, UUID owner) {
            CorpseEntity corpse = new CorpseEntity(Corpses.TYPE.get(), level);
            UUID id = UUID.randomUUID();
            while (CorpsePose.wanted(id).getFirst() != pose) id = UUID.randomUUID();
            corpse.setUUID(id);
            corpse.moveTo(x + dx, GROUND + dy, dz, yaw, 0);
            CompoundTag tag = corpse.saveWithoutId(new CompoundTag());
            tag.putUUID("owner", owner);
            tag.putLong("died_at", Regions.now(level.getServer()));
            corpse.load(tag);
            level.addFreshEntity(corpse);
        }

        /** A monster's. */
        void mob(String kind, CorpsePose pose, double dx, double dy, double dz, float yaw) {
            MobCorpse corpse = new MobCorpse(Corpses.MOB.get(), level);
            UUID id = UUID.randomUUID();
            while (MobCorpse.wanted(id).getFirst() != pose) id = UUID.randomUUID();
            corpse.setUUID(id);
            corpse.moveTo(x + dx, GROUND + dy, dz, yaw, 0);
            CompoundTag tag = corpse.saveWithoutId(new CompoundTag());
            tag.putString("mob", BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(kind)) ? kind : "minecraft:husk");
            tag.putLong("died_at", Regions.now(level.getServer()));
            tag.putLong("epoch", RegionQuery.get().at(level, corpse.blockPosition()).epoch());
            corpse.load(tag);
            level.addFreshEntity(corpse);
        }

        void stands(double dx, double dy, double dz, float yaw) {
            living.add(new Living(new Vec3(x + dx, GROUND + dy, dz), yaw));
        }
    }

    private record Living(Vec3 at, float yaw) {}

    /** With the outer layer of the skin on, as corpses have. */
    private static final class Dressed extends RemotePlayer {
        Dressed(ClientLevel level, GameProfile profile) {
            super(level, profile);
            entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
        }
    }

    /** Whose corpses they are, and who stands beside them: the same skin. */
    private static final UUID WHO = UUID.fromString("5c1e8e0e-3c43-4d5b-9c2f-7a52f1c30b01");
    private static final BlockState STONE = Blocks.STONE_BRICKS.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        for (CorpsePose pose : List.of(CorpsePose.BACK, CorpsePose.FRONT, CorpsePose.CURLED)) {
            scene("pose-" + pose.getSerializedName(), new Vec3(0.5, 1.7, 1.9), new Vec3(0, 0.6, -0.4), s -> {
                s.fell(pose, 0, 0, 0, pose == CorpsePose.CURLED ? 0 : 90);
                s.stands(0, 0, -1.3, 0);
            });
        }
        scene("pose-sitting", new Vec3(1.3, 1.5, 1.7), new Vec3(0.4, 0.7, -0.5), s -> {
            s.fill(-3, 0, -2, 3, 2, -2, STONE);
            s.fell(CorpsePose.SITTING, -0.2, 0, -0.4, 0);
            s.stands(1.2, 0, -0.6, 0);
        });
        scene("flat", new Vec3(0, 3.4, 4.2), new Vec3(0, 0.2, -0.3), s -> {
            CorpsePose[] poses = {CorpsePose.BACK, CorpsePose.FRONT, CorpsePose.CURLED};
            for (int i = 0; i < 6; i++) s.fell(poses[i % 3], -2.6 + i % 3 * 2.6, 0, -1.6 + i / 3 * 2.8, 60 + i * 130);
            s.stands(1.3, 0, -0.2, 0);
        });
        scene("passage", new Vec3(4.2, 2.6, 0.5), new Vec3(0, 0.5, 0.5), s -> {
            s.fill(-5, 0, -1, 5, 1, -1, STONE);
            s.fill(-5, 0, 1, 5, 1, 1, STONE);
            s.fell(CorpsePose.BACK, 1.3, 0, 0.3, 25);
            s.stands(-0.6, 0, 0.5, -90);
        });
        for (CorpsePose pose : List.of(CorpsePose.CURLED, CorpsePose.SITTING)) {
            // A hole a block wide, its south side shut by a block that does not show.
            scene("hole-" + pose.getSerializedName(), new Vec3(0.4, 2.2, 4.0), new Vec3(0.8, 0.7, 0.9), s -> {
                s.fill(-1, 0, -1, 1, 2, 1, STONE);
                s.fill(0, 0, 0, 0, 2, 0, AIR);
                s.fill(0, 0, 1, 0, 2, 1, Blocks.BARRIER.defaultBlockState());
                s.fell(pose, 0.4, 0, 0.6, 20);
                s.stands(1.7, 0, 2.4, 10);
            });
        }
        scene("edge", new Vec3(1.6, 3.5, 3.4), new Vec3(0.1, 2.3, 0.5), s -> {
            s.fill(-5, 0, -4, 5, 1, 0, STONE);
            s.fell(CorpsePose.FRONT, 0.5, 2, 1.2, 0);
            s.stands(-1.1, 2, 0.2, -10);
        });
        scene("stairs", new Vec3(-1.2, 2.5, 3.8), new Vec3(0.6, 1.8, 1.2), s -> {
            BlockState stair = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
            for (int i = 0; i < 4; i++) {
                s.fill(-2, i, 2 - i, 2, i, 2 - i, stair);
                s.fill(-2, 0, 1 - i, 2, i, 1 - i, STONE);
            }
            s.fell(CorpsePose.BACK, 0.5, 1.5, 1.8, 60);
            s.stands(1.8, 1.5, 1.75, 10);
        });
        scene("slabs", new Vec3(1.4, 2.4, 3.2), new Vec3(0.4, 0.7, 0), s -> {
            s.fill(-4, 0, 0, 4, 0, 1, Blocks.STONE_BRICK_SLAB.defaultBlockState());
            s.fill(-4, 0, -3, 4, 0, -1, STONE);
            s.fell(CorpsePose.BACK, 0.4, 0.5, 0.2, 10);
            s.fell(CorpsePose.FRONT, -1.2, 1, -0.6, -60);
            s.stands(2.2, 0.5, 0.6, 20);
        });
        scene("corner", new Vec3(2.9, 2.2, 3.1), new Vec3(0.6, 0.6, 0.6), s -> {
            s.fill(-1, 0, -1, 5, 2, -1, STONE);
            s.fill(-1, 0, -1, -1, 2, 5, STONE);
            s.fell(CorpsePose.BACK, 0.3, 0, 0.3, 200);
            s.fell(CorpsePose.SITTING, 0.4, 0, 2.6, -80);
            s.stands(1.6, 0, 0.6, -20);
        });
        SCENES.add(new Scene("boxes", new Vec3(0.4, 2.9, 3.2), new Vec3(0.1, 0.2, -0.1), true, s -> {
            s.fill(-1, 0, -3, 4, 2, -3, STONE);
            s.fell(CorpsePose.BACK, -1.4, 0, 0.6, 45);
            s.fell(CorpsePose.CURLED, 1.4, 0, 0.8, 0);
            s.fell(CorpsePose.SITTING, 1.2, 0, -1.4, 0);
            s.stands(-1.8, 0, -1.8, 0);
        }));
        // Monsters': apoc-mobs' elites if it is there (-PfxSeed, its jar in mods/), else vanilla's nearest thing to one.
        scene("mobs", new Vec3(0.3, 2.6, 3.0), new Vec3(0, 0.3, -0.2), s -> {
            s.mob("apoc_mobs:shambler_elite", CorpsePose.BACK, -1.4, 0, 0, 70);
            s.mob("apoc_mobs:runner_elite", CorpsePose.FRONT, 1.2, 0, 0.2, 110);
            s.stands(0, 0, -1.6, 0);
        });
        scene("mob-close", new Vec3(0.9, 1.5, 1.5), new Vec3(0, 0.1, 0), s -> s.mob("apoc_mobs:shambler_elite", CorpsePose.BACK, 0, 0, 0, 60));
        scene("mob-killed", new Vec3(1.2, 1.9, 2.3), new Vec3(0, 0.3, 0), s -> {
            Entity elite = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("apoc_mobs:shambler_elite")).orElse(EntityType.STRAY).create(s.level());
            elite.moveTo(s.x(), GROUND, 0, 30, 0);
            s.level().addFreshEntity(elite);
            elite.kill();
        });
        scene("mob-hole", new Vec3(0.5, 2.6, 3.4), new Vec3(0.5, 0.6, 0.5), s -> {
            s.fill(-1, 0, -1, 1, 1, 1, STONE);
            s.fill(0, 0, 0, 0, 1, 0, AIR);
            s.fill(0, 0, 1, 0, 1, 1, AIR);
            s.mob("apoc_mobs:shambler_elite", CorpsePose.BACK, 0.5, 0, 0.5, 0);
        });
        // Aimed at the toes of one that lies askew, which lie past the corpse's own box: it opens.
        scene(OPENED, new Vec3(-1.5, 1.62, 1.3), new Vec3(-0.6, 0.15, 0.6), s -> {
            SummaryScenes.player(s.level().getServer()).setGameMode(GameType.CREATIVE);
            s.fell(CorpsePose.BACK, 0, 0, 0, 45, SummaryScenes.player(s.level().getServer()).getUUID());
        });
    }

    private static void scene(String name, Vec3 camera, Vec3 target, Consumer<Stage> build) {
        SCENES.add(new Scene(name, camera, target, false, build));
    }

    private static int step = -2;
    private static int ticks;
    private static boolean shoot;
    private static final List<Living> LIVING = new ArrayList<>();
    private static final List<RemotePlayer> PLAYERS = new ArrayList<>();

    private CorpseScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= SCENES.size()) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (step == -2) {
            if (mc.screen instanceof AccessibilityOnboardingScreen) {
                mc.options.onboardAccessibility = false;
                mc.options.save();
                mc.setScreen(new TitleScreen());
            } else if (mc.screen instanceof TitleScreen && mc.getOverlay() == null) {
                SummaryScenes.createWorld(mc);
                step = -1;
            }
        } else if (step == -1) {
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) ticks = 0;
            else if (ticks == 1) {
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> {
                    SummaryScenes.player(server).setGameMode(GameType.SPECTATOR);
                    server.overworld().setDayTime(5000);
                    server.overworld().setWeatherParameters(6000, 0, false, false);
                });
            } else if (ticks > WARM_UP) next(mc);
        } else if (ticks == SETTLE / 2) {
            for (int i = 0; i < LIVING.size(); i++) {
                RemotePlayer player = new Dressed(mc.level, new GameProfile(WHO, "Living"));
                player.setId(-1000 - i);
                player.moveTo(LIVING.get(i).at(), LIVING.get(i).yaw(), 0);
                player.yHeadRot = player.yHeadRotO = player.yBodyRot = player.yBodyRotO = LIVING.get(i).yaw();
                mc.level.addEntity(player);
                PLAYERS.add(player);
            }
            if (SCENES.get(step).name().equals(OPENED)) {
                Entity aimedAt = mc.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
                LOG.info("apoc-raid corpse scene: aimed at {}", aimedAt);
                if (aimedAt != null) mc.gameMode.interact(mc.player, aimedAt, InteractionHand.MAIN_HAND);
            }
        } else if (ticks >= SETTLE) {
            mc.getToasts().clear();
            shoot = true;
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-corpse-" + SCENES.get(step).name() + ".png";
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof CorpseEntity corpse) LOG.info("apoc-raid corpse scene {}: {} facing {} at {}", file, corpse.pose(), corpse.getYRot(), corpse.position());
        }
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid corpse scene {}: {}", file, m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        for (RemotePlayer player : PLAYERS) mc.level.removeEntity(player.getId(), Entity.RemovalReason.DISCARDED);
        PLAYERS.clear();
        LIVING.clear();
        step++;
        ticks = 0;
        if (step >= SCENES.size()) {
            LOG.info("apoc-raid corpse scenes done");
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(step);
        mc.getEntityRenderDispatcher().setRenderHitBoxes(scene.boxes());
        int x = step * APART;
        MinecraftServer server = mc.getSingleplayerServer();
        Vec3 eye = scene.camera().add(x, GROUND, 0), way = scene.target().subtract(scene.camera());
        float yaw = (float) Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG, pitch = (float) -Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG;
        List<Living> living = new ArrayList<>();
        server.execute(() -> {
            SummaryScenes.player(server).teleportTo(server.overworld(), eye.x, eye.y - 1.62, eye.z, yaw, pitch);
            scene.build().accept(new Stage(server.overworld(), x, living));
            mc.execute(() -> LIVING.addAll(living));
        });
    }
}
