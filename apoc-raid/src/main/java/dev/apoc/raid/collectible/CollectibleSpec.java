package dev.apoc.raid.collectible;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.disaster.Disasters;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Definition and interactive behavior of one placeable, fidgetable collectible.
 * Never persists play counts on ItemStacks so stacks stay clean for value lookup and trade.
 */
public record CollectibleSpec(
        String id,
        Rarity rarity,
        VoxelShape shape,
        boolean toggleable,
        int autoResetTicks,
        int cooldownTicks,
        float noiseLoudness,
        int baseLight,
        int activeLight,
        Behavior behavior) {

    public CollectibleSpec(String id, Rarity rarity, VoxelShape shape, boolean toggleable, int autoResetTicks,
                           int cooldownTicks, float noiseLoudness, Behavior behavior) {
        this(id, rarity, shape, toggleable, autoResetTicks, cooldownTicks, noiseLoudness, 0, 0, behavior);
    }

    public static final VoxelShape FLAT = Block.box(3, 0, 3, 13, 4, 13);
    public static final VoxelShape BOWL = Block.box(4, 0, 4, 12, 6, 12);
    public static final VoxelShape MEDIUM = Block.box(3, 0, 3, 13, 10, 13);
    public static final VoxelShape TALL = Block.box(2, 0, 2, 14, 14, 14);
    public static final VoxelShape GPU = Block.box(1.5, 0, 4, 14.5, 8, 12);
    public static final VoxelShape NIXIE = Block.box(1, 0, 4.5, 15, 8, 12.5);

    private static final float[] MUSIC_BOX_TUNE = {0.7937f, 0.9439f, 1.1892f, 1.0595f, 0.9439f};
    private static final float[] PHONOGRAPH_TUNE = {0.7071f, 0.8909f, 1.0595f, 1.1892f, 1.4142f, 1.1892f};
    private static final float[] EGG_TUNE = {1.0595f, 1.3348f, 1.5874f, 1.4142f, 1.5874f, 1.7818f};
    private static final float[] MINECRAFT_MOTIF = {1.3348f, 1.1892f, 1.0000f, 0.7937f, 1.1892f, 1.0000f, 0.8909f, 0.7937f};
    private static final int[] MINECRAFT_DELAYS = {14, 6, 14, 22, 14, 6, 14, 1};
    private static final String[] WORLDLINES = {"0.337187", "0.409420", "0.456903", "0.523299", "0.571024", "1.130205", "1.130426"};
    private static final int RADIO_LINES = 8;
    private static final int FORTUNE_LINES = 10;

    @FunctionalInterface
    public interface Behavior {
        /** Runs on the server when clicked in hand or on a table; returns effective noise loudness (0 for silent). */
        float play(ServerLevel level, Vec3 pos, Player player, boolean wasActive);
    }

    public void trigger(ServerLevel level, Vec3 pos, Player player, boolean wasActive) {
        float loudness = behavior.play(level, pos, player, wasActive);
        if (loudness > 0) {
            NoiseEvent.post(level, pos, loudness, Collectibles.PLAY_ACTION, player);
        }
    }

    private static void broadcastNearby(ServerLevel level, Vec3 pos, Component message) {
        List<ServerPlayer> near = level.getEntitiesOfClass(ServerPlayer.class, AABB.ofSize(pos, 16, 10, 16));
        for (ServerPlayer p : near) {
            p.displayClientMessage(message, true);
        }
    }

    private static void tell(Player player, Component message) {
        if (player instanceof ServerPlayer server) {
            server.displayClientMessage(message, true);
        }
    }

    // --- Template A: Mechanical fidgets ---

    public static Behavior lighter(float noise) {
        return (level, pos, player, wasActive) -> {
            if (wasActive) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 1.8f);
                return noise * 0.5f;
            }
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 0.7f, 1.35f);
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.35, pos.z, 3, 0.04, 0.04, 0.04, 0.01);
            level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y + 0.4, pos.z, 2, 0.04, 0.05, 0.04, 0.01);
            return noise;
        };
    }

    public static Behavior spinner(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.55f, 1.75f);
            level.sendParticles(ParticleTypes.CRIT, pos.x, pos.y + 0.25, pos.z, 5, 0.18, 0.05, 0.18, 0.02);
            return noise;
        };
    }

    public static Behavior pocketWatch(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6f, 1.85f);
            long dayTime = (level.getDayTime() + 6000L) % 24000L;
            int hour = (int) (dayTime / 1000L);
            int minute = (int) ((dayTime % 1000L) * 60L / 1000L);
            tell(player, Component.translatable("apoc_raid.collectible.watch.time", String.format("%02d:%02d", hour, minute)));
            return noise;
        };
    }

    public static Behavior puzzleCube(float noise) {
        return (level, pos, player, wasActive) -> {
            RandomSource r = level.random;
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, 0.6f, 1.3f + r.nextFloat() * 0.4f);
            level.sendParticles(ParticleTypes.ENCHANT, pos.x, pos.y + 0.35, pos.z, 6, 0.2, 0.2, 0.2, 0.05);
            if (r.nextInt(16) == 0) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.7f, 1.5f);
                level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.35, pos.z, 12, 0.25, 0.25, 0.25, 0.04);
                tell(player, Component.translatable("apoc_raid.collectible.cube.solved"));
            }
            return noise;
        };
    }

    public static Behavior toyRevolver(float dryNoise, float bangNoise) {
        return (level, pos, player, wasActive) -> {
            if (level.random.nextInt(6) == 0) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.BLOCKS, 1.0f, 1.15f);
                level.sendParticles(ParticleTypes.FIREWORK, pos.x, pos.y + 0.35, pos.z, 14, 0.25, 0.25, 0.25, 0.08);
                level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 0.35, pos.z, 4, 0.12, 0.12, 0.12, 0.02);
                broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.revolver.bang", player.getDisplayName()));
                return bangNoise;
            }
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 0.6f, 1.65f);
            broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.revolver.click", player.getDisplayName()));
            return dryNoise;
        };
    }

    public static Behavior gpuSpool(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5f, 1.85f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y + 0.35, pos.z, 8, 0.25, 0.12, 0.2, 0.02);
            tell(player, Component.translatable("apoc_raid.collectible.btx.test"));
            return noise;
        };
    }

    // --- Template B: Audio / Music / Radio ---

    public static Behavior windupFrog(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.7f, 1.6f);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.SLIME_JUMP_SMALL, SoundSource.BLOCKS, 0.6f, 1.3f);
            level.sendParticles(ParticleTypes.CRIT, pos.x, pos.y + 0.2, pos.z, 5, 0.15, 0.15, 0.15, 0.03);
            return noise;
        };
    }

    public static Behavior musicBox(float noise) {
        return (level, pos, player, wasActive) -> {
            CollectibleTunes.play(level, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), MUSIC_BOX_TUNE, 7, 0.75f, false);
            return noise;
        };
    }

    public static Behavior vintageRadio(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.6f, 1.1f);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.CONDUIT_AMBIENT_SHORT, SoundSource.BLOCKS, 0.5f, 1.5f);
            int line = level.random.nextInt(RADIO_LINES) + 1;
            broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.radio." + line));
            return noise;
        };
    }

    public static Behavior goldenPhonograph(float noise) {
        return (level, pos, player, wasActive) -> {
            CollectibleTunes.play(level, pos, SoundEvents.NOTE_BLOCK_BELL.value(), PHONOGRAPH_TUNE, 8, 0.85f, true);
            return noise;
        };
    }

    // --- Template C: Multiplayer fortune / RNG ---

    public static Behavior ivoryDice(float noise) {
        return (level, pos, player, wasActive) -> {
            int d1 = level.random.nextInt(6) + 1;
            int d2 = level.random.nextInt(6) + 1;
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BONE_BLOCK_PLACE, SoundSource.BLOCKS, 0.75f, 1.4f);
            if (d1 == d2) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.6f, 1.4f);
                level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.3, pos.z, 8, 0.2, 0.15, 0.2, 0.02);
                broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.dice.doubles", player.getDisplayName(), d1, d2, d1 + d2));
            } else {
                broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.dice.roll", player.getDisplayName(), d1, d2, d1 + d2));
            }
            return noise;
        };
    }

    public static Behavior goldCoin(float noise) {
        return (level, pos, player, wasActive) -> {
            boolean heads = level.random.nextBoolean();
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 0.7f, 1.9f);
            level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.4, pos.z, 5, 0.15, 0.15, 0.15, 0.02);
            broadcastNearby(level, pos, Component.translatable(heads ? "apoc_raid.collectible.coin.heads" : "apoc_raid.collectible.coin.tails", player.getDisplayName()));
            return noise;
        };
    }

    public static Behavior divinationOrb() {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.6f, 0.7f);
            level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 0.35, pos.z, 10, 0.2, 0.2, 0.2, 0.05);
            int line = level.random.nextInt(FORTUNE_LINES) + 1;
            tell(player, Component.translatable("apoc_raid.collectible.orb." + line));
            return 0f;
        };
    }

    // --- Template D: Luxury statues & arcane curios ---

    public static Behavior stormGlass() {
        return (level, pos, player, wasActive) -> {
            BlockPos bp = BlockPos.containing(pos);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.GLASS_HIT, SoundSource.BLOCKS, 0.4f, 1.6f);
            RegionQuery.Info region = RegionQuery.get().at(level, bp);
            if (!Disasters.at(level, bp).isEmpty()) {
                level.sendParticles(ParticleTypes.ASH, pos.x, pos.y + 0.4, pos.z, 10, 0.2, 0.2, 0.2, 0.02);
                tell(player, Component.translatable("apoc_raid.collectible.storm_glass.disaster"));
            } else if (region.surge() != SurgePhase.CALM) {
                level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y + 0.4, pos.z, 10, 0.2, 0.2, 0.2, 0.02);
                tell(player, Component.translatable("apoc_raid.collectible.storm_glass.surge"));
            } else if (level.isThundering() || level.isRaining()) {
                level.sendParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y + 0.4, pos.z, 8, 0.18, 0.18, 0.18, 0.01);
                tell(player, Component.translatable("apoc_raid.collectible.storm_glass.rain"));
            } else {
                level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y + 0.35, pos.z, 6, 0.15, 0.15, 0.15, 0.01);
                tell(player, Component.translatable("apoc_raid.collectible.storm_glass.calm"));
            }
            return 0f;
        };
    }

    public static Behavior gildedRooster(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.CHICKEN_AMBIENT, SoundSource.BLOCKS, 0.7f, 0.85f);
            level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.4, pos.z, 8, 0.2, 0.2, 0.2, 0.02);
            return noise;
        };
    }

    public static Behavior silverSamovar(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.35f, 1.7f);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 0.65, pos.z, 5, 0.08, 0.12, 0.08, 0.015);
            return noise;
        };
    }

    public static Behavior arkSnowglobe() {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.5f, 1.5f);
            level.sendParticles(ParticleTypes.SNOWFLAKE, pos.x, pos.y + 0.4, pos.z, 10, 0.22, 0.22, 0.22, 0.01);
            level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.4, pos.z, 4, 0.18, 0.18, 0.18, 0.01);
            return 0f;
        };
    }

    public static Behavior brassAstrolabe(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.SPYGLASS_USE, SoundSource.BLOCKS, 0.7f, 1.25f);
            level.sendParticles(ParticleTypes.ENCHANT, pos.x, pos.y + 0.45, pos.z, 10, 0.22, 0.22, 0.22, 0.04);
            return noise;
        };
    }

    public static Behavior goldenLion(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.6f, 1.65f);
            level.sendParticles(ParticleTypes.WAX_ON, pos.x, pos.y + 0.5, pos.z, 10, 0.22, 0.22, 0.22, 0.02);
            return noise;
        };
    }

    public static Behavior arcaneOrrery(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.CONDUIT_ACTIVATE, SoundSource.BLOCKS, 0.55f, 1.55f);
            level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y + 0.5, pos.z, 10, 0.25, 0.25, 0.25, 0.02);
            level.sendParticles(ParticleTypes.ENCHANT, pos.x, pos.y + 0.5, pos.z, 12, 0.3, 0.25, 0.3, 0.05);
            return noise;
        };
    }

    public static Behavior jeweledEgg(float noise) {
        return (level, pos, player, wasActive) -> {
            CollectibleTunes.play(level, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), EGG_TUNE, 6, 0.85f, true);
            return noise;
        };
    }

    public static Behavior amberReliquary() {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.7f, 0.6f);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y + 0.45, pos.z, 8, 0.22, 0.2, 0.22, 0.01);
            level.sendParticles(ParticleTypes.GLOW, pos.x, pos.y + 0.45, pos.z, 10, 0.25, 0.2, 0.25, 0.01);
            return 0f;
        };
    }

    // --- Batch 2 meme & tribute collectibles ---

    public static Behavior porcelainBowl(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.DECORATED_POT_HIT, SoundSource.BLOCKS, 0.7f, 1.65f);
            return noise;
        };
    }

    public static Behavior steelPlate45(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.45f, 1.85f);
            level.sendParticles(ParticleTypes.CRIT, pos.x, pos.y + 0.4, pos.z, 6, 0.15, 0.2, 0.15, 0.05);
            if (level.random.nextInt(5) == 0) {
                tell(player, Component.translatable("apoc_raid.collectible.steel_plate_45.taunt"));
            }
            return noise;
        };
    }

    public static Behavior gildedClock(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 0.85f, 0.88f);
            long dayTime = (level.getDayTime() + 6000L) % 24000L;
            int hour = (int) (dayTime / 1000L);
            int minute = (int) ((dayTime % 1000L) * 60L / 1000L);
            broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.clock.chime", String.format("%02d:%02d", hour, minute)));
            return noise;
        };
    }

    public static Behavior heartOfTheWorld(float noise) {
        return (level, pos, player, wasActive) -> {
            CollectibleTunes.play(level, pos, SoundEvents.NOTE_BLOCK_CHIME.value(), MINECRAFT_MOTIF, MINECRAFT_DELAYS, 0.85f, true);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.x, pos.y + 0.45, pos.z, 10, 0.24, 0.24, 0.24, 0.02);
            return noise;
        };
    }

    public static Behavior divergenceMeter(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.7f, 1.45f);
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.4, pos.z, 4, 0.25, 0.05, 0.08, 0.005);
            if (level.random.nextInt(7) == 0) {
                level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.8f, 1.35f);
                broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.divergence.steins_gate"));
            } else {
                String line = WORLDLINES[level.random.nextInt(WORLDLINES.length)];
                broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.divergence.reading", line));
            }
            return noise;
        };
    }

    public static Behavior neuralyzerPen(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.65f, 2.0f);
            level.sendParticles(ParticleTypes.FLASH, pos.x, pos.y + 0.45, pos.z, 1, 0, 0, 0, 0);
            NeuralyzerFlash.flashNearby(level, pos, player);
            return noise;
        };
    }

    public static Behavior bonfireBonsai(float noise) {
        return (level, pos, player, wasActive) -> {
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.7f, 0.9f);
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 0.35, pos.z, 14, 0.16, 0.2, 0.16, 0.02);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.x, pos.y + 0.5, pos.z, 4, 0.1, 0.15, 0.1, 0.01);
            broadcastNearby(level, pos, Component.translatable("apoc_raid.collectible.bonfire_lit"));
            return noise;
        };
    }
}
