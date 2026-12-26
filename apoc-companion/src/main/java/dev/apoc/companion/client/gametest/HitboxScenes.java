package dev.apoc.companion.client.gametest;

import com.mojang.logging.LogUtils;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.client.ragdoll.Ragdolls;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.recruit.Recruiting;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.LyingPart;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): whether what lies on the ground can be clicked and shot where it is seen
 * ({@code ./gradlew :apoc-companion:runClient -PcompanionScenes=hitboxes -PcompanionWith=apoc-medical,apoc-guns}). A
 * companion knocked down, a ragdoll: from four sides the client looks at each of her limbs, and the log says how many it
 * finds her at (and how many it would by the box she has where she stands); then the player picks her up by the foot with
 * his keys. A shambler on a stump: the same for its body, then his gun at the leg it has left. Pictures with the boxes
 * drawn go to {@code screenshots/apoc-companion_hitboxes_<shot>.png}; the client quits after the last.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, value = Dist.CLIENT)
public final class HitboxScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "hitboxes".equals(System.getProperty("apoc.companion.scenes"));
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double GROUND = -60;
    private static final Vec3 HERS = new Vec3(0.5, GROUND, 2.5), ITS = new Vec3(12.5, GROUND, 2.5);
    private static int stage = -3, ticks, side, met, own, asked;
    private static @Nullable UUID senryou, crawler;

    private HitboxScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        ticks++;
        switch (stage) {
            case -3 -> {
                if (MC.screen instanceof AccessibilityOnboardingScreen) {
                    MC.options.onboardAccessibility = false;
                    MC.options.save();
                    MC.setScreen(new TitleScreen());
                } else if (MC.screen instanceof TitleScreen && MC.getOverlay() == null) {
                    MC.getWindow().setWindowed(1280, 800);
                    createWorld();
                    next(-1);
                }
            }
            case -1 -> {
                if (MC.player == null || MC.getSingleplayerServer() == null) return;
                MC.getTutorial().setStep(TutorialSteps.NONE);
                MC.options.pauseOnLostFocus = false;
                MC.options.hideGui = true;
                MC.getEntityRenderDispatcher().setRenderHitBoxes(true);
                onServer(HitboxScenes::setUp);
                next(0);
            }
            case 0 -> {
                if (ticks == 40) onServer(HitboxScenes::fall);
                if (ticks < 160) return;
                next(1);
            }
            case 1 -> {
                CompanionEntity her = her();
                if (her == null || Ragdolls.debug(her) == null || Ragdolls.debug(her).body() == null) return;
                AABB stands = her.getType().getDimensions().makeBoundingBox(her.position());
                List<Vec3> limbs = Ragdolls.debug(her).body().stream().map(g -> at(g, Ragdolls.debug(her).origin())).toList();
                if (!round(her.getBoundingBox().getCenter(), limbs, e -> e == her, stands, "her ragdoll")) return;
                LOG.info("hitboxes: her box is {} wide, {} long, {} from where she stands", her.getBoundingBox().getXsize(), her.getBoundingBox().getZsize(),
                        her.getBoundingBox().getCenter().subtract(her.position()).horizontalDistance());
                next(2);
            }
            case 2 -> {
                CompanionEntity her = her();
                if (her == null) return;
                if (ticks == 1) {
                    Seg foot = Ragdolls.debug(her).body().stream().filter(g -> g.name.contains("Foot") || g.name.contains("LowerLeg")).findFirst().orElseThrow();
                    look(at(foot, Ragdolls.debug(her).origin()));
                }
                if (ticks == 6) shot("ragdoll");
                if (ticks == 10) MC.options.keyShift.setDown(true);
                if (ticks == 16) KeyMapping.click(MC.options.keyUse.getKey());
                if (ticks == 22) MC.options.keyShift.setDown(false);
                if (ticks < 40) return;
                LOG.info("hitboxes: picked up by the leg, she rides {}, her box {}", her.getVehicle(), her.getBoundingBox());
                next(3);
            }
            case 3 -> {
                if (ticks == 1) onServer(HitboxScenes::toTheCrawler);
                if (ticks < 60) return;
                next(4);
            }
            case 4 -> {
                Infected it = it();
                if (it == null) return;
                double yaw = Math.toRadians(it.yBodyRot);
                Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
                List<Vec3> body = List.of(it.position().add(0, 0.2, 0), it.position().add(ahead.scale(-0.45)).add(0, 0.2, 0), it.position().add(ahead.scale(-0.95)).add(right.scale(0.13)).add(0, 0.12, 0),
                        it.position().add(ahead.scale(-1.35)).add(right.scale(0.13)).add(0, 0.12, 0));
                if (!round(it.position().add(ahead.scale(-0.6)), body, e -> e == it || e instanceof LyingPart part && part.getParent() == it, it.getBoundingBox(), "the crawler")) return;
                next(5);
            }
            case 5 -> {
                Infected it = it();
                if (it == null) return;
                double yaw = Math.toRadians(it.yBodyRot);
                Vec3 leg = it.position().add(new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)).scale(-1.2)).add(new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(0.13)).add(0, 0.12, 0);
                if (ticks == 1) {
                    MC.player.setPos(leg.x + 1.5, GROUND, leg.z + 0.8);
                    look(leg);
                }
                if (ticks == 6) shot("crawler");
                if (ticks == 20) IClientPlayerGunOperator.fromLocalPlayer(MC.player).draw(ItemStack.EMPTY);
                if (ticks > 60) look(leg);
                if (ticks == 64 || ticks == 84 || ticks == 104) LOG.info("hitboxes: the gun says {}", IClientPlayerGunOperator.fromLocalPlayer(MC.player).shoot());
                if (ticks < 120) return;
                shot("crawler_shot");
                onServer(p -> {
                    if (!(p.serverLevel().getEntity(crawler) instanceof Infected t)) return;
                    AnatomyState state = Anatomies.state(t);
                    LOG.info("hitboxes: shot in the leg it had left, that is {}, its health {}, alive {}", state.limb(Limb.RIGHT_LEG), t.getHealth(), t.isAlive());
                });
                next(6);
            }
            default -> {
                if (ticks > 20) MC.stop();
            }
        }
    }

    /** From four sides, one a tick or two, looks at each of {@code points}: how often the client's own pick finds {@code who}, and how often a ray meets {@code stands}. True when done. */
    private static boolean round(Vec3 middle, List<Vec3> points, java.util.function.Predicate<Entity> who, AABB stands, String what) {
        if (ticks == 1) side = met = own = asked = 0;
        if (ticks % 3 == 1) {
            double a = Math.PI / 2 * side + 0.4;
            MC.player.setPos(middle.x + Math.cos(a) * 1.9, GROUND, middle.z + Math.sin(a) * 1.9);
            return false;
        }
        if (ticks % 3 != 0) return false;
        for (Vec3 point : points) {
            look(point);
            MC.gameRenderer.pick(1);
            asked++;
            if (MC.hitResult instanceof EntityHitResult hit && who.test(hit.getEntity())) met++;
            Vec3 eye = MC.player.getEyePosition();
            if (stands.clip(eye, eye.add(MC.player.getViewVector(1).scale(MC.player.entityInteractionRange()))).isPresent()) own++;
        }
        if (++side < 4) return false;
        LOG.info("hitboxes: {}: looked at {} times, found {}; by its own box where it stands {}", what, asked, met, own);
        return true;
    }

    private static Vec3 at(Seg g, BlockPos origin) {
        return new Vec3(origin.getX() + g.p[0] / 32, origin.getY() + g.p[1] / 32, origin.getZ() + g.p[2] / 32);
    }

    private static void look(Vec3 at) {
        MC.player.lookAt(EntityAnchorArgument.Anchor.EYES, at);
        MC.player.yRotO = MC.player.getYRot();
        MC.player.xRotO = MC.player.getXRot();
        MC.player.xo = MC.player.getX();
        MC.player.yo = MC.player.getY();
        MC.player.zo = MC.player.getZ();
    }

    private static @Nullable CompanionEntity her() {
        return find(senryou) instanceof CompanionEntity her ? her : null;
    }

    private static @Nullable Infected it() {
        return find(crawler) instanceof Infected it ? it : null;
    }

    private static @Nullable Entity find(@Nullable UUID id) {
        if (MC.level != null && id != null) for (Entity e : MC.level.entitiesForRendering()) if (id.equals(e.getUUID())) return e;
        return null;
    }

    private static void next(int s) {
        stage = s;
        ticks = 0;
    }

    private static void shot(String name) {
        Screenshot.grab(MC.gameDirectory, "apoc-companion_hitboxes_" + name + ".png", MC.getMainRenderTarget(), m -> LOG.info("hitboxes: {}", m.getString()));
    }

    private static void onServer(Consumer<ServerPlayer> task) {
        MinecraftServer server = MC.getSingleplayerServer();
        if (server == null || MC.player == null) return;
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(MC.player.getUUID());
            if (player != null) task.accept(player);
        });
    }

    private static void setUp(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 0.5, GROUND, 0.5, 0, 10);
        player.getInventory().clearContent();
        CompanionEntity her = ApocCompanion.COMPANION.get().create(level);
        her.moveTo(HERS.x, HERS.y, HERS.z, 180, 0);
        level.addFreshEntity(her);
        Recruiting.join(her, player.getUUID());
        senryou = her.getUUID();
    }

    /** A hard blow, then the death it is not to be: she lies a ragdoll, waiting to be rescued. */
    private static void fall(ServerPlayer player) {
        if (!(player.serverLevel().getEntity(senryou) instanceof CompanionEntity her)) return;
        her.hurt(her.damageSources().playerAttack(player), 15);
        her.invulnerableTime = 0;
        her.hurt(her.damageSources().fellOutOfWorld(), Float.MAX_VALUE);
    }

    private static void toTheCrawler(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        player.ejectPassengers();
        Infected it = InfectedTypes.of(Archetype.SHAMBLER).create(level);
        it.setNoAi(true);
        it.moveTo(ITS.x, ITS.y, ITS.z, 30, 0);
        it.setYBodyRot(30);
        it.setYHeadRot(30);
        level.addFreshEntity(it);
        crawler = it.getUUID();
        GunEvents.listen();
        // Its left leg off.
        CompoundTag tag = new CompoundTag();
        tag.putFloat("core", -1);
        ListTag limbs = new ListTag();
        for (int s : new int[] {0, 0, 0, 2}) limbs.add(IntTag.valueOf(s));
        tag.put("limb_states", limbs);
        AnatomyState state = AnatomyState.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        it.setData(Anatomies.STATE, state);
        it.anatomyChanged(Anatomies.of(it.getType()), state, null);
        LOG.info("hitboxes: its left leg is {}, right {}", Anatomies.state(it).limb(Limb.LEFT_LEG), Anatomies.state(it).limb(Limb.RIGHT_LEG));
        player.teleportTo(level, ITS.x - 1, GROUND, ITS.z + 2, 0, 0);
        it.setHealth(it.getMaxHealth());
        player.setItemInHand(InteractionHand.MAIN_HAND, GunItemBuilder.create().setId(ResourceLocation.parse("tacz:deagle")).setAmmoCount(7).setAmmoInBarrel(true)
                .setFireMode(FireMode.SEMI).build(level.registryAccess()));
    }

    // Keep the optional gun event out of the subscriber's method signatures during event-bus discovery.
    private static final class GunEvents {
        static void listen() {
            NeoForge.EVENT_BUS.addListener((EntityHurtByGunEvent.Pre e) -> {
                if (e.getLogicalSide().isServer()) LOG.info("hitboxes: a round of {} struck {}, a headshot {}", e.getBaseAmount(), e.getHurtEntity() instanceof LyingPart part ? "its " + part.limb() : e.getHurtEntity(), e.isHeadShot());
            });
        }
    }

    private static void createWorld() {
        Path saves = MC.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-companion-hitboxes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }
}
