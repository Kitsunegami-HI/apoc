package dev.apoc.mobs.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Hounds;
import dev.apoc.mobs.entity.BulwarkPart;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WreckMimic;
import dev.apoc.mobs.gametest.TestSevering;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.kind.Breath;
import dev.apoc.mobs.kind.Gob;
import dev.apoc.mobs.kind.Puddle;
import dev.apoc.mobs.kind.Scream;
import dev.apoc.mobs.kind.Spit;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the infected and the bosses in set poses, so a change to the model,
 * animations, layers or a skin can be checked by eye. Runs when the client starts with {@code -Dapoc.mobs.scenes} set
 * ({@code ./gradlew :apoc-mobs:runClient -PmobsScenes}; {@code -PmobsScenes=boss} for only the scenes whose names start
 * so; a boss in her own gear needs apoc-guns and TaCZ in {@code run/mods}, {@code -PmobsSeed}): it creates a superflat
 * world at noon, sets each scene up on
 * the integrated server, lets it run for the scene's ticks, saves {@code screenshots/apoc-mobs-<scene>.png} in the run
 * directory, and quits.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class MobsScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.mobs.scenes") != null;
    /** The scenes to take: those whose names start with one of these, commas between; all for {@code all}. */
    private static final String ONLY = System.getProperty("apoc.mobs.scenes", "all");
    /** Ticks for the world's chunks to load and draw before the first scene. */
    private static final int WARM_UP_TICKS = 80;
    /** The ground of the superflat world: the top of its grass is at y = -61. */
    static final double GROUND = -60;
    /** Where the scene's entities stand; cleared between scenes. */
    private static final AABB STAGE = new AABB(-16, -64, -16, 16, -40, 32);

    /**
     * @param name   the picture's name
     * @param ticks  how long the scene runs before the picture
     * @param camera where the player stands (feet)
     * @param yaw    the player's yaw (0 faces south, +z)
     * @param pitch  the player's pitch (positive looks down)
     * @param setup  puts the scene's entities in the level
     */
    record Scene(String name, int ticks, Vec3 camera, float yaw, float pitch, Consumer<ServerLevel> setup) {}

    private enum Stage { TITLE, LOADING, WARMING, RUNNING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static final List<Scene> SCENES = new ArrayList<>();

    static {
        Vec3 front = new Vec3(0.5, GROUND, 0.5);
        SCENES.add(new Scene("idle_front", 20, front, 0, 12, level -> {
            still(level, InfectedTypes.SHAMBLER.get(), -0.5, 3.5, 180);
            still(level, InfectedTypes.RUNNER.get(), 1.5, 3.5, 180);
        }));
        SCENES.add(new Scene("idle_side", 20, new Vec3(4.5, GROUND, 3.5), 90, 12, level -> {
            still(level, InfectedTypes.SHAMBLER.get(), 0.5, 2.5, 180);
            still(level, InfectedTypes.RUNNER.get(), 0.5, 5.5, 180);
        }));
        // The outer layers (#88), once drawn: hair and hoods from behind, and up close, the hood clear in front of the core.
        SCENES.add(new Scene("idle_back", 20, front, 0, 12, level -> {
            still(level, InfectedTypes.SHAMBLER.get(), -0.5, 3.5, 0);
            still(level, InfectedTypes.RUNNER.get(), 1.5, 3.5, 0);
        }));
        SCENES.add(new Scene("faces_close", 20, new Vec3(0.5, GROUND, 1.6), 0, 4, level -> {
            still(level, InfectedTypes.SHAMBLER.get(), 0.0, 3.1, 180);
            still(level, InfectedTypes.RUNNER.get(), 1.0, 3.1, 180);
        }));
        // Elites (design decision 40): the crystals on the right shoulder, from the front and turned to show them.
        SCENES.add(new Scene("elites_front", 20, front, 0, 12, level -> {
            still(level, InfectedTypes.SHAMBLER_ELITE.get(), -0.5, 3.5, 180);
            still(level, InfectedTypes.RUNNER_ELITE.get(), 1.5, 3.5, 180);
        }));
        SCENES.add(new Scene("elites_close", 20, new Vec3(0.5, GROUND, 1.6), 0, 4, level -> {
            still(level, InfectedTypes.SHAMBLER_ELITE.get(), 0.0, 3.1, 145);
            still(level, InfectedTypes.RUNNER_ELITE.get(), 1.0, 3.1, 215);
        }));
        // One who has risen (design decision 57): in what they wore, with what they held; bare; helmeted, an arm gone; crawling.
        SCENES.add(new Scene("risen", 20, front, 0, 14, level -> {
            Infected armed = still(level, InfectedTypes.RISEN.get(), -1.0, 3.5, 180);
            wear(armed, Items.IRON_SWORD, Items.SHIELD, Items.AIR, Items.IRON_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.IRON_BOOTS);
            still(level, InfectedTypes.RISEN.get(), 0.5, 3.5, 180);
            Infected hurt = still(level, InfectedTypes.RISEN.get(), 2.0, 3.5, 180);
            wear(hurt, Items.AIR, Items.AIR, Items.IRON_HELMET, Items.AIR, Items.AIR, Items.AIR);
            body(hurt, 1, false, 0, 2, 0, 0);
        }));
        SCENES.add(new Scene("risen_crawl", 10, new Vec3(4.5, GROUND, 3.5), 90, 20, level -> {
            Infected crawling = still(level, InfectedTypes.RISEN.get(), 0.5, 3.5, 180);
            wear(crawling, Items.AIR, Items.AIR, Items.AIR, Items.IRON_CHESTPLATE, Items.AIR, Items.AIR);
            body(crawling, 0, 0, 0, 2);
        }));
        SCENES.add(new Scene("shamble", 50, new Vec3(5.5, GROUND, 4.5), 90, 12, level -> {
            Infected s = still(level, InfectedTypes.SHAMBLER.get(), 0.5, 10.5, 180);
            s.setNoAi(false);
            Villager lure = still(level, EntityType.VILLAGER, 0.5, -8.5, 0);
            s.setTarget(lure);
        }));
        SCENES.add(new Scene("run", 38, new Vec3(6.5, GROUND, 17.5), 90, 8, level -> {
            Infected r = still(level, InfectedTypes.RUNNER.get(), 0.5, 22.5, 180);
            Villager prey = still(level, EntityType.VILLAGER, 0.5, -10.5, 0);
            r.setNoAi(false);
            r.setTarget(prey);
        }));
        SCENES.add(new Scene("crawl", 10, new Vec3(4.5, GROUND, 3.5), 90, 20, level -> {
            body(still(level, InfectedTypes.SHAMBLER.get(), 0.5, 3.5, 180), 0, 0, 0, 2);
            body(still(level, InfectedTypes.RUNNER.get(), -1.5, 5.5, 200), 2, 0, 2, 0);
        }));
        SCENES.add(new Scene("armless_front", 10, front, 0, 12, level -> {
            body(still(level, InfectedTypes.SHAMBLER.get(), -0.5, 3.5, 180), 2, 2, 0, 0);
            // An outer layer's sleeve goes with the arm.
            body(still(level, InfectedTypes.RUNNER.get(), 1.5, 3.5, 180), 2, 0, 0, 0);
        }));
        // What came off, and the crystal at the cuts: standing without an arm, a head just gone, a leg gone; from in front and the side.
        SCENES.add(new Scene("cuts_front", 10, new Vec3(0.5, GROUND, 0.4), 0, 10, level -> {
            body(still(level, InfectedTypes.SHAMBLER.get(), 2.0, 3.5, 180), 2, 0, 0, 0);
            body(still(level, InfectedTypes.RUNNER.get(), 0.5, 3.5, 160), 0, 2, 0, 0, 2);
            body(still(level, InfectedTypes.SHAMBLER_ELITE.get(), -1.0, 3.5, 200), 3, 3, 0, 0);
        }));
        SCENES.add(new Scene("cuts_crawl", 10, new Vec3(2.4, GROUND, 2.2), 58, 32, level -> {
            body(still(level, InfectedTypes.SHAMBLER.get(), 0.5, 3.5, 180), 0, 0, 0, 2);
            Infected risen = still(level, InfectedTypes.RISEN.get(), -1.5, 4.5, 200);
            body(risen, 2, 0, 2, 0);
        }));
        // Those that go off: from in front and from behind, walking up, about to, and doing it; one of each kind's lost heads and arms.
        for (float yaw : new float[] {180, 0}) {
            SCENES.add(new Scene("kinds_blast_" + (yaw == 0 ? "back" : "front"), 20, front, 0, 12, level -> {
                still(level, InfectedTypes.LUNGER.get(), 2.0, 3.5, yaw + 15);
                still(level, InfectedTypes.BLOATER.get(), 0.5, 3.5, yaw);
                still(level, InfectedTypes.FESTERER.get(), -1.0, 3.5, yaw - 15);
            }));
        }
        SCENES.add(new Scene("kinds_blast_run", 34, new Vec3(6.5, GROUND, 17.5), 90, 8, level -> {
            Infected r = still(level, InfectedTypes.LUNGER.get(), 0.5, 22.5, 180);
            r.setNoAi(false);
            r.setTarget(still(level, EntityType.VILLAGER, 0.5, -10.5, 0));
        }));
        SCENES.add(new Scene("kinds_blast_lit", 27, front, 0, 12, level -> {
            still(level, InfectedTypes.LUNGER.get(), 2.0, 3.5, 195).setAct(32);
            still(level, InfectedTypes.BLOATER.get(), 0.5, 3.5, 180).setAct(32);
            still(level, InfectedTypes.FESTERER.get(), -1.6, 3.5, 100).hurt(level.damageSources().generic(), 100);
        }));
        for (int t : new int[] {14, 26, 31, 34}) {
            SCENES.add(new Scene("kinds_blast_off_" + t, t, new Vec3(0.5, GROUND, -1.8), 0, 8, level -> {
                still(level, InfectedTypes.BLOATER.get(), 1.8, 3.5, 170).light();
                still(level, InfectedTypes.FESTERER.get(), -1.2, 3.5, 180).hurt(level.damageSources().generic(), 100);
            }));
        }
        SCENES.add(new Scene("kinds_blast_cuts", 20, new Vec3(0.6, GROUND, 0.4), 0, 18, level -> {
            shoot(level, still(level, InfectedTypes.LUNGER.get(), 2.0, 3.5, 185), 0.29, 1.1, 16, 1);
            shoot(level, still(level, InfectedTypes.FESTERER.get(), -0.8, 3.5, 170), 0, 1.55, 30, 1);
        }));
        // Those that spit and breathe fire: at rest, winding up, at it, and what is left on the ground, over a step too.
        for (float yaw : new float[] {180, 0}) {
            SCENES.add(new Scene("kinds_spit_" + (yaw == 0 ? "back" : "front"), 20, front, 0, 12, level -> {
                still(level, InfectedTypes.SPITTER.get(), 1.5, 3.5, yaw + 15);
                still(level, InfectedTypes.SCORCHER.get(), -0.5, 3.5, yaw - 15);
            }));
        }
        SCENES.add(new Scene("kinds_spit_wind_up", 13, new Vec3(0.5, GROUND, 0.4), 0, 8, level -> {
            still(level, InfectedTypes.SPITTER.get(), 1.7, 3.5, 150).setAct(16);
            still(level, InfectedTypes.SCORCHER.get(), -0.7, 3.5, 210).setAct(18);
        }));
        SCENES.add(new Scene("kinds_spit_gobs", 12, new Vec3(5.5, GROUND, 6.5), 90, 6, level -> {
            Infected spitter = still(level, InfectedTypes.SPITTER.get(), 0.5, 11.5, 180);
            Gob.spit(level, spitter, new Vec3(0.5, GROUND, 0.5), Spit.ALL.of(spitter.getType()));
        }));
        SCENES.add(new Scene("kinds_spit_fire", 24, new Vec3(6.5, GROUND, 4.5), 90, 10, level -> still(level, InfectedTypes.SCORCHER.get(), 0.5, 7.5, 180).setAct(-40)));
        // Those with a voice and the breaker: at rest, winding up, at it; the strike from the side; and all the kinds in the dark, far off and near.
        for (float yaw : new float[] {180, 0}) {
            SCENES.add(new Scene("kinds_voice_" + (yaw == 0 ? "back" : "front"), 20, new Vec3(0.5, GROUND, -0.6), 0, 8, level -> {
                still(level, InfectedTypes.SCREAMER.get(), 2.6, 3.5, yaw + 15);
                still(level, InfectedTypes.RESONATOR.get(), 0.5, 3.5, yaw);
                still(level, InfectedTypes.BREAKER.get(), -1.8, 3.5, yaw - 15);
            }));
        }
        SCENES.add(new Scene("kinds_voice_wind_up", 16, new Vec3(0.5, GROUND, -0.6), 0, 8, level -> {
            still(level, InfectedTypes.SCREAMER.get(), 2.6, 3.5, 160).setAct(24);
            still(level, InfectedTypes.RESONATOR.get(), 0.5, 3.5, 200).setAct(18);
            still(level, InfectedTypes.BREAKER.get(), -1.8, 3.5, 200).setAct(18);
        }));
        SCENES.add(new Scene("kinds_voice_at_it", 5, new Vec3(0.5, GROUND, -0.6), 0, 8, level -> {
            still(level, InfectedTypes.SCREAMER.get(), 2.6, 3.5, 160).setAct(-20);
            still(level, InfectedTypes.BREAKER.get(), -1.2, 3.5, 220).setAct(-10);
        }));
        SCENES.add(new Scene("kinds_voice_strike", 4, new Vec3(8.5, GROUND, 6.5), 90, 4, level -> {
            Infected resonator = still(level, InfectedTypes.RESONATOR.get(), 0.5, 12.5, 180);
            resonator.setAct(-20);
            still(level, EntityType.VILLAGER, 0.5, 2.5, 0);
            Scream.ALL.of(resonator.getType()).strike().orElseThrow().strike(level, resonator, resonator.getEyePosition().add(0, -0.15, 0), new Vec3(0, -0.03, -1));
        }));
        // The strains, shambler and runner of each: from in front, from behind, and what falls off them.
        for (float yaw : new float[] {180, 0}) {
            SCENES.add(new Scene("kinds_strain_" + (yaw == 0 ? "back" : "front"), 20, new Vec3(0.5, GROUND, -2.6), 0, 8, level -> {
                String[] strains = {"frozen", "charred", "rotten", "dried"};
                for (int i = 0; i < strains.length; i++) {
                    still(level, InfectedTypes.SHAMBLER.get(), 5.2 - i * 2.7, 3.5, yaw + 12).takeAfter(ApocMobs.id(strains[i]));
                    still(level, InfectedTypes.RUNNER.get(), 4.0 - i * 2.7, 4.3, yaw - 12).takeAfter(ApocMobs.id(strains[i]));
                }
            }));
        }
        SCENES.add(new Scene("kinds_strain_cuts", 22, new Vec3(0.6, GROUND, 0.4), 0, 18, level -> {
            Infected frozen = still(level, InfectedTypes.SHAMBLER.get(), 2.0, 3.5, 185), rotten = still(level, InfectedTypes.SHAMBLER.get(), -0.8, 3.5, 170);
            frozen.takeAfter(ApocMobs.id("frozen"));
            rotten.takeAfter(ApocMobs.id("rotten"));
            shoot(level, frozen, 0.29, 1.1, 16, 0.8F);
            shoot(level, rotten, 0, 1.55, 30, 1);
        }));
        SCENES.add(new Scene("gunner_front", 20, front, 0, 12, level -> still(level, InfectedTypes.GUNNER.get(), 0.5, 3.5, 180)));
        SCENES.add(new Scene("gunner_side", 20, new Vec3(4.5, GROUND, 3.5), 90, 12, level -> still(level, InfectedTypes.GUNNER.get(), 0.5, 3.5, 180)));
        SCENES.add(new Scene("gunner_raising", 15, new Vec3(3.5, GROUND, 0.5), 45, 10, level ->
                still(level, InfectedTypes.GUNNER.get(), 0.5, 3.5, 180).setAct(25)));
        SCENES.add(new Scene("gunner_firing", 3, new Vec3(4.5, GROUND, 2.5), 75, 8, level ->
                still(level, InfectedTypes.GUNNER.get(), 0.5, 3.5, 180).setAct(-4)));
        SCENES.add(new Scene("gunner_clubbing", 4, new Vec3(3.5, GROUND, 3.5), 90, 12, level -> {
            Infected gunner = still(level, InfectedTypes.GUNNER.get(), 0.5, 3.5, 180);
            level.broadcastEntityEvent(gunner, Infected.EVENT_ATTACK);
        }));
        for (double z : new double[] {4.5, 26}) {
            SCENES.add(new Scene("kinds_night_" + (z > 10 ? "far" : "near"), 20, new Vec3(0.5, GROUND, -4.5), 0, z > 10 ? 0 : 4, level -> {
                level.setDayTime(18000);
                List<EntityType<Infected>> kinds = List.of(InfectedTypes.SHAMBLER.get(), InfectedTypes.LUNGER.get(), InfectedTypes.BLOATER.get(), InfectedTypes.FESTERER.get(),
                        InfectedTypes.SPITTER.get(), InfectedTypes.SCORCHER.get(), InfectedTypes.SCREAMER.get(), InfectedTypes.RESONATOR.get(),
                        InfectedTypes.BREAKER.get(), InfectedTypes.GUNNER.get());
                for (int i = 0; i < kinds.size(); i++) still(level, kinds.get(i), 0.5 + (kinds.size() / 2 - i) * (z > 10 ? 2.6 : 1.55), z, 180);
            }));
        }
        // Parts falling, lying and turning to ash: a sword's work on an arm, a leg and a head.
        for (int t : new int[] {5, 26, 46}) {
            SCENES.add(new Scene("fallen_" + t, t, new Vec3(0.8, GROUND, 0.6), 0, 22, level -> {
                shoot(level, still(level, InfectedTypes.SHAMBLER.get(), 2.2, 3.6, 190), 0.29, 1.1, 16, 1);
                shoot(level, still(level, InfectedTypes.SHAMBLER_ELITE.get(), -0.8, 3.6, 170), 0.29, 1.1, 24, 1);
                shoot(level, still(level, InfectedTypes.RUNNER.get(), 0.7, 3.4, 180), 0, 1.55, 30, 1);
            }));
        }
        // The same of one who has risen: in their own skin, and the head gone from over what they wore.
        SCENES.add(new Scene("fallen_risen", 20, new Vec3(0.6, GROUND, 0.8), 0, 24, level -> {
            Infected arm = still(level, InfectedTypes.RISEN.get(), 1.7, 3.4, 190);
            wear(arm, Items.AIR, Items.AIR, Items.IRON_HELMET, Items.AIR, Items.LEATHER_LEGGINGS, Items.AIR);
            shoot(level, arm, 0.29, 1.1, 18, 1);
            shoot(level, still(level, InfectedTypes.RISEN.get(), -0.6, 3.4, 170), 0, 1.55, 30, 1);
        }));
        // Bursts: a leg, a head, and the whole body.
        for (int t : new int[] {2, 6, 14}) {
            SCENES.add(new Scene("burst_" + t, t, new Vec3(0.5, GROUND, -1.4), 0, 8, level -> {
                shoot(level, still(level, InfectedTypes.SHAMBLER.get(), 2.6, 3.5, 180), -0.12, 0.4, 1, 100);
                shoot(level, still(level, InfectedTypes.RUNNER.get(), 0.6, 3.5, 180), 0, 1.55, 1, 100);
                shoot(level, still(level, InfectedTypes.SHAMBLER.get(), -1.6, 3.5, 180), 0, 1.1, 1, 100);
            }));
        }
        // To the core in the forehead: a heavy round takes the head with it, a light one only the core.
        for (int t : new int[] {3, 9}) {
            SCENES.add(new Scene("burst_core_" + t, t, new Vec3(0.5, GROUND, 0.2), 0, 8, level -> {
                shoot(level, still(level, InfectedTypes.SHAMBLER.get(), 1.7, 3.5, 180), 0, 1.82, 10, 4);
                shoot(level, still(level, InfectedTypes.SHAMBLER.get(), -0.7, 3.5, 180), 0, 1.82, 10, 1);
            }));
        }
        SCENES.add(new Scene("dormant", 20, new Vec3(4.5, GROUND, 3.5), 70, 15, level -> {
            for (int y = 0; y < 3; y++) level.setBlockAndUpdate(BlockPos.containing(-1.5, GROUND + y, 2.5), Blocks.STONE_BRICKS.defaultBlockState());
            still(level, InfectedTypes.SHAMBLER.get(), -0.5, 2.5, 0).fallDormant();
            still(level, InfectedTypes.RUNNER.get(), 0.5, 6.5, 150).fallDormant();
        }));
        SCENES.add(new Scene("core_glow", 10, front, 0, 12, level -> {
            body(still(level, InfectedTypes.SHAMBLER.get(), 2.5, 3.5, 180), -1, false, 0, 0, 0, 0);
            body(still(level, InfectedTypes.SHAMBLER.get(), 0.5, 3.5, 180), 8, false, 0, 0, 0, 0);
            body(still(level, InfectedTypes.SHAMBLER.get(), -1.5, 3.5, 180), 1, false, 0, 0, 0, 0);
        }));
        for (int t : new int[] {2, 9, 15}) {
            SCENES.add(new Scene("shatter_" + t, t, new Vec3(3.5, GROUND, 1.5), 45, 12, level -> {
                Infected s = still(level, InfectedTypes.SHAMBLER.get(), 0.5, 4.5, 180);
                body(s, 0, true, 0, 0, 0, 0);
                s.kill();
            }));
        }
        SCENES.add(new Scene("attack", 4, new Vec3(3.5, GROUND, 4.5), 90, 12, level -> {
            Infected s = still(level, InfectedTypes.SHAMBLER.get(), 0.5, 4.5, 180);
            level.broadcastEntityEvent(s, Infected.EVENT_ATTACK);
        }));
        // The bosses (design doc, mobs: bosses), in what their tiers give them, a veteran beside for size; and 绮良's skin bare.
        SCENES.add(new Scene("boss_front", 20, front, 0, 12, level -> {
            boss(level, "kirara", -0.5, 3.5, 180);
            bandit(level, "veteran", 1.5, 3.5, 180);
        }));
        SCENES.add(new Scene("boss_side", 20, new Vec3(4.5, GROUND, 3.5), 90, 12, level -> boss(level, "kirara", 0.5, 3.5, 180)));
        SCENES.add(new Scene("boss_back", 20, front, 0, 12, level -> boss(level, "kirara", 0.5, 3.5, 0)));
        SCENES.add(new Scene("boss_close", 20, new Vec3(0.5, GROUND, 1.6), 0, 4, level -> boss(level, "kirara", 0.5, 3.1, 160)));
        SCENES.add(new Scene("boss_bare", 20, front, 0, 12, level -> {
            for (float yaw : new float[] {180, 90}) {
                Bandit bare = boss(level, "kirara", yaw == 180 ? -0.5 : 1.5, 3.5, yaw);
                for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    bare.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }));
        // The boss squad: Nikita, Vyacheslav and Anton side by side, from the front, the back and near; and their skins bare.
        SCENES.add(new Scene("boss_squad_front", 20, front, 0, 12, level -> squad(level, 180)));
        SCENES.add(new Scene("boss_squad_back", 20, front, 0, 12, level -> squad(level, 0)));
        SCENES.add(new Scene("boss_squad_close", 20, new Vec3(0.5, GROUND, 1.2), 0, 6, level -> squad(level, 180)));
        SCENES.add(new Scene("boss_squad_bare", 20, front, 0, 12, level -> {
            for (Bandit b : squad(level, 180)) {
                for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) b.setItemSlot(slot, ItemStack.EMPTY);
                dev.apoc.lib.service.GearQuery.get().takeOff(b);
            }
        }));
        // "Red Phosphorus" Andrei: bare scarred veteran head, red-phosphorus 6B23-2, SVT-40 and AVT-40 (plus veteran scale).
        SCENES.add(new Scene("boss_andrei_front", 20, front, 0, 12, level -> {
            boss(level, "andrei", -0.5, 3.5, 180);
            Bandit alt = boss(level, "andrei", 1.5, 3.5, 215);
            ItemStack stowed = alt.stowed().copy();
            if (!stowed.isEmpty()) alt.setItemSlot(EquipmentSlot.MAINHAND, stowed);
        }));
        SCENES.add(new Scene("boss_andrei_close", 20, new Vec3(0.5, GROUND, 1.5), 0, 4, level -> boss(level, "andrei", 0.5, 3.0, 205)));
        SCENES.add(new Scene("boss_andrei_back", 20, front, 0, 12, level -> boss(level, "andrei", 0.5, 3.5, 0)));
        SCENES.add(new Scene("boss_andrei_bare", 20, front, 0, 12, level -> {
            for (float yaw : new float[] {180, 90}) {
                Bandit bare = boss(level, "andrei", yaw == 180 ? -0.5 : 1.5, 3.5, yaw);
                for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    bare.setItemSlot(slot, ItemStack.EMPTY);
                }
            }
        }));
        // Alpha Wolf: three biome camo variants side by side (woodland + enlarged hound, snow, desert), back, close-up, red aiming laser, and bare skin.
        SCENES.add(new Scene("boss_alpha_wolf_front", 20, new Vec3(0.7, GROUND, -0.8), 0, 10, level -> {
            boss(level, "alpha_wolf", 2.1, 4.0, 170).applyCamo("snow");
            Bandit woodland = boss(level, "alpha_wolf", 0.3, 3.8, 180);
            boss(level, "alpha_wolf", -1.5, 4.0, 190).applyCamo("desert");
            Wolf hound = Hounds.summon(level, woodland, woodland.tier().hound().orElseThrow());
            if (hound != null) {
                hound.moveTo(3.5, GROUND, 3.5, 160, 0);
                hound.setYHeadRot(160);
                hound.yBodyRot = 160;
                hound.setNoAi(true);
            }
        }));
        SCENES.add(new Scene("boss_alpha_wolf_back", 20, new Vec3(0.5, GROUND, -0.2), 0, 12, level -> {
            boss(level, "alpha_wolf", 2.3, 4.0, 0).applyCamo("snow");
            boss(level, "alpha_wolf", 0.5, 3.8, 0);
            boss(level, "alpha_wolf", -1.3, 4.0, 0).applyCamo("desert");
        }));
        SCENES.add(new Scene("boss_alpha_wolf_close", 20, new Vec3(0.5, GROUND, 1.5), 0, 5, level -> boss(level, "alpha_wolf", 0.5, 3.1, 165)));
        SCENES.add(new Scene("boss_alpha_wolf_laser", 20, new Vec3(0.0, GROUND, 0.2), 0, 9, level -> {
            Bandit sniper = boss(level, "alpha_wolf", -1.9, 4.0, 270);
            sniper.setAiming(true);
            if (sniper.hands().gun() != null) sniper.hands().gun().raise(sniper, true);
            still(level, EntityType.VILLAGER, 1.9, 4.0, 90);
            sniper.setLaser(new Vec3(1.9, GROUND + 1.25, 4.0));
        }));
        SCENES.add(new Scene("boss_alpha_wolf_bare", 20, front, 0, 12, level -> {
            for (double[] pos : new double[][] {{-0.5, 180}, {1.5, 110}}) {
                Bandit bare = boss(level, "alpha_wolf", pos[0], 3.5, (float) pos[1]);
                for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    bare.setItemSlot(slot, ItemStack.EMPTY);
                }
                dev.apoc.lib.service.GearQuery.get().takeOff(bare);
            }
        }));
        // "Rail-Hung" Old Greg: hanging beneath a powered overhead ceiling_rail crossroad, holding M249 (plus M320 sidearm & bare skin).
        SCENES.add(new Scene("boss_greg_front", 20, new Vec3(0.5, GROUND, -0.4), 0, 4, level -> {
            clearRailStage(level);
            hangRail(level, 0, 4);
            Bandit g = boss(level, "greg", 0.5, 4.5, 180);
            g.updateRailState();
            bandit(level, "veteran", 2.2, 4.5, 185);
        }));
        SCENES.add(new Scene("boss_greg_back", 20, new Vec3(0.5, GROUND, 0.0), 0, 3, level -> {
            clearRailStage(level);
            hangRail(level, 0, 4);
            Bandit g = boss(level, "greg", 0.5, 4.5, 0);
            g.updateRailState();
        }));
        SCENES.add(new Scene("boss_greg_close", 20, new Vec3(0.5, GROUND, 0.8), 0, 4, level -> {
            clearRailStage(level);
            hangRail(level, -1, 4);
            hangRail(level, 1, 4);
            Bandit lmg = boss(level, "greg", -0.5, 4.5, 165);
            lmg.updateRailState();
            Bandit gl = boss(level, "greg", 1.5, 4.5, 195);
            ItemStack stowed = gl.stowed().copy();
            if (!stowed.isEmpty()) gl.setItemSlot(EquipmentSlot.MAINHAND, stowed);
            gl.updateRailState();
        }));
        SCENES.add(new Scene("boss_greg_bare", 20, front, 0, 12, level -> {
            clearRailStage(level);
            for (double[] pos : new double[][] {{-0.5, 180}, {1.5, 100}}) {
                Bandit bare = boss(level, "greg", pos[0], 3.5, (float) pos[1]);
                for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                    bare.setItemSlot(slot, ItemStack.EMPTY);
                }
                dev.apoc.lib.service.GearQuery.get().takeOff(bare);
            }
        }));
        // From here on they change the ground, and so come last.
        SCENES.add(new Scene("kinds_spit_puddles", 40, new Vec3(0.5, GROUND + 1, -1.5), 0, 28, level -> {
            for (int x = -4; x <= 0; x++) for (int z = 3; z <= 6; z++) level.setBlockAndUpdate(BlockPos.containing(x, GROUND - 1, z), x < -2 ? Blocks.STONE.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
            for (int z = 3; z <= 6; z++) level.setBlockAndUpdate(BlockPos.containing(3, GROUND, z), Blocks.STONE_SLAB.defaultBlockState());
            Puddle.spill(level, Spit.ALL.of(InfectedTypes.SPITTER.get()).puddle(), new Vec3(2.2, GROUND, 4.2), null);
            Puddle.spill(level, Breath.ALL.of(InfectedTypes.SCORCHER.get()).puddle(), new Vec3(-1.6, GROUND, 4.2), null);
        }));
        // Up a ladder to someone on a roof, and over a wall on each other's backs, at several moments.
        for (int t : new int[] {50, 70}) {
            SCENES.add(new Scene("climb_ladder_" + t, t, new Vec3(5.2, GROUND + 1, 3.0), 50, -8, level -> {
                build(level, -2, 8, 2, 11, 4, false);
                for (int y = 0; y < 4; y++) level.setBlockAndUpdate(new BlockPos(0, (int) GROUND + y, 7), Blocks.LADDER.defaultBlockState());
                Villager prey = still(level, EntityType.VILLAGER, 0.5, 10.5, 180);
                prey.moveTo(0.5, GROUND + 4, 10.5);
                hunt(level, prey, InfectedTypes.SHAMBLER.get(), 0.5, 5.5);
                hunt(level, prey, InfectedTypes.RUNNER.get(), 1.6, 3.5);
                hunt(level, prey, InfectedTypes.SHAMBLER.get(), -1.2, 3.5);
            }));
        }
        for (int t : new int[] {55, 70, 85, 110}) {
            SCENES.add(new Scene("climb_wall_" + t, t, new Vec3(3.2, GROUND + 1, 3.6), 45, 2, level -> {
                build(level, -4, 8, 5, 16, 3, true);
                Villager prey = still(level, EntityType.VILLAGER, 0.5, 12.5, 180);
                for (int i = 0; i < 9; i++) hunt(level, prey, i % 3 == 2 ? InfectedTypes.RUNNER.get() : InfectedTypes.SHAMBLER.get(), -2 + i % 5, 4.5 - i / 5 * 1.5);
            }));
        }
        // A horde on its way, by day and by night; the player turns to it before the picture ({@link #turn}).
        for (long time : new long[] {6000, 18000}) {
            SCENES.add(new Scene("horde_" + (time == 6000 ? "day" : "night"), 760, new Vec3(0.5, GROUND, 0.5), 0, 2, level -> {
                build(level, 0, 1, 0, 1, 0, false);
                level.setDayTime(200 * 24000 + time); // the 200th day: threat 50, so of every kind
                GameRules.BooleanValue spawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
                spawning.set(true, level.getServer());
                HordeService.get().request(level, new HordeService.Request(BlockPos.containing(0, GROUND, 0), 40, 1, Optional.empty(), ApocMobs.id("scenes")));
                spawning.set(false, level.getServer());
            }));
        }
        for (String name : List.of("wreck_parked", "wreck_awake", "wreck_cut")) {
            boolean awake = !name.equals("wreck_parked");
            SCENES.add(new Scene(name, name.equals("wreck_cut") ? 243 : 38,
                    new Vec3(4.2, GROUND + 1, 0), 39, awake ? 11 : 15, level -> {
                int y = (int) GROUND;
                for (int x = -6; x <= 7; x++) {
                    for (int z = -4; z <= 22; z++) {
                        Block road = x == 3 && Math.floorMod(z, 7) < 4 ? Blocks.WHITE_CONCRETE : Blocks.GRAY_CONCRETE;
                        level.setBlockAndUpdate(new BlockPos(x, y - 1, z), road.defaultBlockState());
                        if (x == -6 || x == 7 || z == 22) {
                            level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.STONE_BRICKS.defaultBlockState());
                            level.setBlockAndUpdate(new BlockPos(x, y + 1, z), Blocks.IRON_BARS.defaultBlockState());
                        }
                    }
                }
                var car = still(level, InfectedTypes.WRECK_MIMIC.get(), 0.5, 4.5, 180);
                if (awake) car.hurt(level.damageSources().generic(), 1);
            }));
        }
        for (String name : List.of("front", "side", "back", "open", "sweep", "knee", "crawl", "horde")) {
            int ticks = switch (name) {
                case "open" -> 14;
                case "sweep" -> 30;
                default -> 38;
            };
            float yaw = switch (name) {
                case "side" -> 90;
                case "back" -> 180;
                case "front" -> 0;
                default -> 34;
            };
            boolean horde = name.equals("horde");
            Vec3 camera = new Vec3(0.5, GROUND + (horde ? 2.8 : 0.6), 5.5)
                    .subtract(Vec3.directionFromRotation(0, yaw).scale(horde ? 10 : 6.5));
            SCENES.add(new Scene("bulwark_" + name, ticks, camera, yaw, horde ? 12 : 3, level -> {
                boolean blow = name.equals("open") || name.equals("sweep");
                var boss = still(level, InfectedTypes.BULWARK.get(), 0.5, blow ? 5.5 : 7.5, 180);
                if (name.equals("knee") || name.equals("crawl")) {
                    for (var part : boss.getParts()) {
                        if (part.place == BulwarkPart.Place.LEFT || name.equals("crawl") && part.place == BulwarkPart.Place.RIGHT) {
                            boss.invulnerableTime = 0;
                            part.hurt(level.damageSources().generic(), 40);
                        }
                    }
                }
                Villager prey = still(level, EntityType.VILLAGER, 0.5, blow ? 1.5 : -12.5, 0);
                prey.setInvisible(true);
                boss.setTarget(prey);
                boss.setNoAi(false);
                if (horde) for (int i = 0; i < 10; i++) {
                    still(level, InfectedTypes.SHAMBLER.get(), -2.5 + i % 5 * 1.5 + i / 5 * 0.6, 9 + i / 5 * 1.7, 180);
                }
            }));
        }
        HordeAfarScenes.add(SCENES);
        HordeSeaScenes.add(SCENES);
        SiegeScene.add(SCENES);
        for (String name : List.of("ray_glide", "ray_carry", "ray_drop", "ray_cut", "ray_clump", "ray_clump_drop")) {
            boolean yard = name.endsWith("_drop"), cut = name.equals("ray_cut"), clump = name.startsWith("ray_clump");
            boolean carrying = name.equals("ray_carry") || clump || yard;
            Vec3 camera = yard ? new Vec3(4.5, GROUND + 9, -2.5) : new Vec3(2.5, GROUND, 1.5);
            SCENES.add(new Scene(name, cut ? 24 : 36, camera, yard ? 24 : 22, yard ? 29 : carrying ? -35 : -30, level -> {
                build(level, -4, 3, 4, 11, yard ? 4 : 1, true);
                if (yard) level.setBlockAndUpdate(BlockPos.containing(camera).below(), Blocks.STONE_BRICKS.defaultBlockState());
                var ray = still(level, InfectedTypes.RAY.get(), 0.5, 7.5, 164);
                ray.setPos(0.5, GROUND + (carrying ? 6 : cut ? 9 : 4), 7.5);
                if (carrying) {
                    if (clump) {
                        var ball = still(level, InfectedTypes.CLUMP.get(), 0.5, 7.5, 164);
                        ball.count(5);
                        ball.startRiding(ray);
                        ray.positionRider(ball);
                    } else still(level, InfectedTypes.SHAMBLER.get(), 0.5, 7.5, 164).startRiding(ray);
                    if (yard) ray.dip(22);
                } else if (cut) {
                    ray.getParts()[1].hurt(level.damageSources().arrow(new Arrow(EntityType.ARROW, level), null), 10);
                    ray.setNoAi(false);
                }
            }));
        }
        if (!ONLY.equals("all")) SCENES.removeIf(scene -> Arrays.stream(ONLY.split(",")).noneMatch(scene.name()::startsWith));
    }

    /** A block of stone bricks {@code high} high from {@code x0, z0} to {@code x1, z1}, or only its outer wall, on ground cleared first. */
    private static void build(ServerLevel level, int x0, int z0, int x1, int z1, int high, boolean hollow) {
        int gy = (int) GROUND;
        for (BlockPos pos : BlockPos.betweenClosed(-8, gy, 1, 8, gy + 6, 18)) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        for (BlockPos pos : BlockPos.betweenClosed(x0, gy, z0, x1, gy + high - 1, z1)) {
            boolean edge = pos.getX() == x0 || pos.getX() == x1 || pos.getZ() == z0 || pos.getZ() == z1;
            if (edge || !hollow) level.setBlockAndUpdate(pos, Blocks.STONE_BRICKS.defaultBlockState());
        }
    }

    /** An infected that acts, after {@code prey}. */
    private static void hunt(ServerLevel level, Mob prey, EntityType<Infected> type, double x, double z) {
        Infected t = still(level, type, x, z, 0);
        t.setNoAi(false);
        t.setTarget(prey);
    }

    private static void clearRailStage(ServerLevel level) {
        int gy = (int) GROUND;
        for (int x = -4; x <= 4; x++) {
            for (int z = 1; z <= 7; z++) {
                for (int y = gy + 2; y <= gy + 5; y++) {
                    level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }
            }
        }
    }

    private static void hangRail(ServerLevel level, int cx, int cz) {
        int railY = (int) GROUND + 3;
        int ceilY = (int) GROUND + 4;
        Block railBlock = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("apoc_facility", "ceiling_rail"))
                .filter(b -> b != Blocks.AIR).orElse(Blocks.IRON_BARS);
        int[][] offsets = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] o : offsets) {
            BlockPos rp = new BlockPos(cx + o[0], railY, cz + o[1]);
            level.setBlock(new BlockPos(cx + o[0], ceilY, cz + o[1]), Blocks.POLISHED_DEEPSLATE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            BlockState st = railBlock.defaultBlockState();
            boolean center = o[0] == 0 && o[1] == 0;
            st = setProp(st, "powered", "true");
            st = setProp(st, "broken", "false");
            st = setProp(st, "mount", "drop");
            st = setProp(st, "north", String.valueOf(center || o[1] == 1));
            st = setProp(st, "south", String.valueOf(center || o[1] == -1));
            st = setProp(st, "east", String.valueOf(center || o[0] == -1));
            st = setProp(st, "west", String.valueOf(center || o[0] == 1));
            level.setBlock(rp, st, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState setProp(BlockState state, String name, String value) {
        for (Property p : state.getProperties()) {
            if (!p.getName().equals(name)) continue;
            for (Object allowed : p.getPossibleValues()) {
                String ser = allowed instanceof StringRepresentable sr ? sr.getSerializedName() : String.valueOf(allowed);
                if (ser.equals(value)) return state.setValue(p, (Comparable) allowed);
            }
        }
        return state;
    }

    private MobsScenes() {}

    /** Puts things on it: in the right hand, the left, then head to foot. */
    /** The boss squad in a row, facing {@code yaw}: Nikita, Vyacheslav, Anton from the left as one faces them. */
    static List<Bandit> squad(ServerLevel level, float yaw) {
        return List.of(boss(level, "nikita", 2.0, 3.5, yaw), boss(level, "vyacheslav", 0.5, 3.5, yaw), boss(level, "anton", -1.0, 3.5, yaw));
    }

    /** A boss of tier {@code apoc_mobs:<tier>}, standing still, geared as one comes. */
    static Bandit boss(ServerLevel level, String tier, double x, double z, float yaw) {
        return still(level, Bandits.BOSS.get(), tier, x, z, yaw);
    }

    /** A bandit of tier {@code apoc_mobs:<tier>}, the same. */
    static Bandit bandit(ServerLevel level, String tier, double x, double z, float yaw) {
        return still(level, Bandits.BANDIT.get(), tier, x, z, yaw);
    }

    private static Bandit still(ServerLevel level, EntityType<Bandit> type, String tier, double x, double z, float yaw) {
        Bandit b = type.create(level);
        if (b == null) throw new IllegalStateException("cannot create " + type);
        CompoundTag tag = b.saveWithoutId(new CompoundTag());
        tag.putString("tier", ApocMobs.id(tier).toString());
        b.load(tag); // told its tier before it comes, as a spawn marker's are
        b.moveTo(x, GROUND, z, yaw, 0);
        b.setYHeadRot(yaw);
        b.yBodyRot = yaw;
        b.setNoAi(true);
        b.setPersistenceRequired();
        level.addFreshEntity(b);
        return b;
    }

    static void wear(Infected infected, Item... things) {
        EquipmentSlot[] slots = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int i = 0; i < slots.length; i++) infected.setItemSlot(slots[i], new ItemStack(things[i]));
    }

    /** Sets {@code infected}'s limbs (right arm, left arm, right leg, left leg, and the head if given: 0 intact, 1 crippled, 2 severed, 3 burst). */
    static void body(Infected infected, int... limbs) {
        body(infected, -1, false, limbs);
    }

    /** A round through {@code infected}, {@code right} of its middle and {@code up} from its feet, worth {@code worth} against a limb. */
    static void shoot(ServerLevel level, Infected infected, double right, double up, float damage, float worth) {
        Vec3 at = infected.position().add(HitLocator.alongBody(infected.yBodyRot, new Vec3(right, up, 0)));
        Vec3 ahead = HitLocator.alongBody(infected.yBodyRot, new Vec3(0, 0, 1));
        Snowball round = new Snowball(EntityType.SNOWBALL, level);
        round.setPos(at.add(ahead.scale(15)));
        round.setDeltaMovement(ahead.scale(-25));
        TestSevering.worth(round, worth);
        infected.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/bullet"))), round, null), damage);
    }

    /** Sets its core (below zero: whole) and limbs, as a booking would. */
    static void body(Infected infected, float core, boolean shattered, int... limbs) {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("core", core);
        tag.putBoolean("shattered", shattered);
        ListTag states = new ListTag();
        for (int s : limbs) states.add(IntTag.valueOf(s));
        tag.put("limb_states", states);
        AnatomyState state = AnatomyState.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        infected.setData(Anatomies.STATE, state);
        infected.anatomyChanged(Anatomies.of(infected.getType()), state, null);
    }

    /** A mob with no AI at {@code x, z} on the ground, turned to {@code yaw}. */
    static <T extends Mob> T still(ServerLevel level, EntityType<T> type, double x, double z, float yaw) {
        T mob = type.create(level);
        if (mob == null) throw new IllegalStateException("cannot create " + type);
        mob.moveTo(x, GROUND, z, yaw, 0);
        mob.setYHeadRot(yaw);
        mob.yBodyRot = yaw;
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.options.hideGui = true;
                    // The window is usually not in front while the scenes run; a paused server would freeze them.
                    mc.options.pauseOnLostFocus = false;
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) next(mc);
            }
            case RUNNING -> {
                if (timed(index)) return;
                // While the camera is elsewhere the client's own player is shoved about, and tells nobody.
                if (SCENES.get(index).name().startsWith("siege") && mc.getCameraEntity() != mc.player && mc.player != null) {
                    mc.player.setPos(SCENES.get(index).camera());
                    mc.player.setDeltaMovement(Vec3.ZERO);
                }
                if (SCENES.get(index).name().startsWith("siege") && ticks % SiegeScene.EVERY == SiegeScene.EVERY - 10 || SiegeScene.film(SCENES.get(index).name()) > 0 && ticks == 20) SiegeScene.look(mc);
                if (SCENES.get(index).name().startsWith("siege") && ticks > 0 && ticks % (SiegeScene.film(SCENES.get(index).name()) > 0 ? SiegeScene.film(SCENES.get(index).name()) : SiegeScene.EVERY) == 0) also = true;
                if (SCENES.get(index).name().equals("wreck_cut")) cutWreck(mc);
                if (SCENES.get(index).name().startsWith("horde_") && ticks == SCENES.get(index).ticks() - 20) turn(mc);
                if (++ticks >= SCENES.get(index).ticks()) {
                    stage = Stage.SHOOT;
                    MinecraftServer server = mc.getSingleplayerServer();
                    server.execute(() -> server.overworld().getEntities((Entity) null, STAGE, e -> e instanceof Mob)
                            .forEach(e -> LOG.info("apoc-mobs scene {}: {} at {}", SCENES.get(index).name(), e.getType().toShortString(), e.position())));
                }
            }
            default -> {}
        }
    }

    /** No flames before the camera: whoever burns is not who looks. */
    @SubscribeEvent
    static void overlay(RenderBlockScreenEffectEvent event) {
        if (ENABLED) event.setCanceled(true);
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED) return;
        if (also) {
            also = false;
            Minecraft mc = Minecraft.getInstance();
            Screenshot.grab(mc.gameDirectory, "apoc-mobs-" + SCENES.get(index).name() + "_" + ticks + ".png", mc.getMainRenderTarget(), m -> {});
        }
        if (stage == Stage.RUNNING && timed(index)
                && HordeAfarScenes.frame(SCENES.get(index).name())) stage = Stage.SHOOT;
        if (stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        String name = "apoc-mobs-" + SCENES.get(index).name() + ".png";
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> LOG.info("apoc-mobs scene {}: {}", name, m.getString()));
        next(mc);
    }

    /** Whether how long its frames take is measured. */
    private static boolean timed(int index) {
        String name = SCENES.get(index).name();
        return name.startsWith("horde_afar") || name.startsWith("horde_sea");
    }

    /** Another picture while the scene goes on. */
    private static boolean also;

    /** A mix of ordinary cuts and heavy shots, leaving the wreck grounded with just two lashes. */
    private static void cutWreck(Minecraft mc) {
        if (ticks < 32 || (ticks - 32) % 16 != 0) return;
        int[] order = {11, 8, 12, 9, 7, 0, 3, 4, 6, 1, 2, 5};
        int shot = (ticks - 32) / 16;
        if (shot >= order.length) return;
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            for (WreckMimic car : level.getEntitiesOfClass(WreckMimic.class, STAGE)) {
                if (car.getParts() == null) continue;
                Arrow arrow = new Arrow(EntityType.ARROW, level);
                boolean crush = shot % 3 == 1;
                TestSevering.worth(arrow, crush ? 4 : 1);
                car.invulnerableTime = 0;
                Arrays.stream(car.getParts()).filter(part -> part.index() == order[shot]).findFirst()
                        .ifPresent(part -> part.hurt(level.damageSources().arrow(arrow, null), crush ? 5 : 16));
                car.setDeltaMovement(Vec3.ZERO);
            }
        });
    }

    /** The player faces the middle of the infected there are. */
    private static void turn(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerPlayer p = server.getPlayerList().getPlayers().getFirst();
            List<Infected> all = server.overworld().getEntitiesOfClass(Infected.class, p.getBoundingBox().inflate(64));
            Vec3 middle = all.stream().map(Entity::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / Math.max(1, all.size()));
            float yaw = (float) (Math.atan2(middle.z - p.getZ(), middle.x - p.getX()) * 180 / Math.PI) - 90;
            p.teleportTo(server.overworld(), p.getX(), p.getY(), p.getZ(), yaw, 2);
        });
    }

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        boolean afar = index < SCENES.size() && timed(index);
        if (afar) HordeAfarScenes.begin(mc.options);
        else HordeAfarScenes.restore(mc.options);
        if (index >= SCENES.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-mobs scenes done: {} pictures in {}", SCENES.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Scene scene = SCENES.get(index);
        LOG.info("apoc-mobs scene {}", scene.name());
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            level.setDayTime(6000);
            Hordes.clear();
            level.getEntities((Entity) null, STAGE, e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
            scene.setup().accept(level);
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                p.teleportTo(level, scene.camera().x, scene.camera().y, scene.camera().z, scene.yaw(), scene.pitch());
            }
            if (afar) HordeAfarScenes.ready();
        });
        stage = Stage.RUNNING;
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-mobs-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        // Not peaceful: that would take the monsters away. The player is in creative, so nothing hunts it.
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }
}
