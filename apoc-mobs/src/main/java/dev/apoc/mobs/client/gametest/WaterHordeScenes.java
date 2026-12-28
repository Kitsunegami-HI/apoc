package dev.apoc.mobs.client.gametest;

import static dev.apoc.mobs.client.gametest.SunkenScenes.boat;
import static dev.apoc.mobs.client.gametest.SunkenScenes.look;
import static dev.apoc.mobs.client.gametest.SunkenScenes.onServer;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.client.gametest.SunkenScenes.Scene;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.WaterInfected;
import dev.apoc.mobs.horde.Hordes;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): what a signal flare brings, fired from a boat at sea, from small platforms, on a beach and
 * on a frozen sea, among {@link SunkenScenes}' own; their names begin with {@code horde}. It wants apoc-raid's jar in {@code run/mods},
 * with its extraction layer on for the whole world, and apoc-land's for the ice; without raid the horde is asked for by command.
 * The log has what came, from where, and when the first was at him.
 */
final class WaterHordeScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation FLARE = ResourceLocation.parse("apoc_raid:signal_flare");
    /** When he fires it, how long it burns and a little less, and how often the log says where they are. In ticks. */
    private static final int FIRES = 40, LASTS = 1500, TELLS = 200;

    /** What there was of one: how far off it came up, and where. */
    private record Came(String type, double off, boolean wet, double under, int at) {}

    private static final Map<Entity, Came> CAME = new LinkedHashMap<>();
    private static final Map<Entity, Vec3> WAS = new LinkedHashMap<>();
    private static int firstAt;

    private WaterHordeScenes() {}

    static void add(Deque<Scene> scenes, ServerLevel level, Vec3 top, @Nullable BlockPos beach, Direction out) {
        Minecraft mc = Minecraft.getInstance();
        int[] often = IntStream.rangeClosed(1, 36).map(i -> FIRES + 40 * i).toArray();
        for (int threat : new int[] {0, 60}) {
            scenes.add(flare("horde_boat" + threat, top, threat, p -> {
                p.startRiding(boat(p.serverLevel(), top, 0), true);
                view(p.serverLevel(), top.add(3, 2.4, -4), top.add(0, 0.2, 0));
            }, 0, 32, often));
        }
        BlockPos middle = BlockPos.containing(top.x, 63, top.z);
        for (int high : new int[] {0, 1}) {
            scenes.add(flare("horde_platform" + high, top.add(0, 1.2 + high, 0), 60, p -> {
                platform(p.serverLevel(), middle.above(high), false);
                p.teleportTo(p.serverLevel(), top.x, 64 + high, top.z, 0, 0);
                view(p.serverLevel(), top.add(5, 4.4 + high, -5), top.add(0, 0.8 + high, 0));
            }, 0, 40, often));
            scenes.add(new Scene("horde_clears" + high, top, 6000, p -> platform(p.serverLevel(), middle.above(high), true), t -> {}, 5));
        }
        // From under water, as they come: he dives when all are there, and looks to where the first is.
        scenes.add(flare("horde_under", top, 60, p -> {
            p.setGameMode(GameType.CREATIVE);
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 3000, 0, false, false));
        }, 0, 12, often));
        if (beach != null) scenes.add(flare("horde_beach", Vec3.atBottomCenterOf(beach), 0, p -> {
            Vec3 sand = Vec3.atBottomCenterOf(beach);
            view(p.serverLevel(), sand.add(Vec3.atLowerCornerOf(out.getClockWise().getNormal()).scale(9)).add(0, 6, 0), sand);
        }, out.toYRot(), 20, often));
        Vec3 ice = ice(level, BlockPos.containing(top));
        LOG.info("Water hordes: a beach at {}, ice at {}", beach, ice);
        if (ice != null) scenes.add(flare("horde_ice", ice, 0, p -> view(p.serverLevel(), ice.add(8, 6, -8), ice), 0, 20, often));
    }

    private static Scene flare(String name, Vec3 where, int threat, Consumer<ServerPlayer> setup, float yaw, float pitch, int... shots) {
        Minecraft mc = Minecraft.getInstance();
        boolean under = name.endsWith("under");
        float[] turned = {yaw};
        return new Scene(name, where, 6000, p -> {
            Hordes.clear();
            p.serverLevel().getEntities(EntityType.ARMOR_STAND, e -> true).forEach(Entity::discard);
            CAME.clear();
            WAS.clear();
            firstAt = 0;
            p.serverLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, p.server);
            p.setGameMode(GameType.SURVIVAL);
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 3000, 4, false, false));
            p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 3000, 0, false, false));
            // As much miasma as he may meet there, whatever there was.
            command(p, "difficulty set @s 100");
            command(p, "region add miasma -100");
            command(p, "region add miasma " + threat);
            setup.accept(p);
        }, t -> {
            // How a sortie went is shown over it all.
            if (mc.screen != null) mc.setScreen(null);
            look(mc, turned[0], pitch);
            Entity eye = null;
            for (Entity e : mc.level.entitiesForRendering()) if (e instanceof ArmorStand) eye = e;
            mc.setCameraEntity(eye == null || t >= FIRES + LASTS - 20 ? mc.player : eye);
            mc.options.setCameraType(under || eye != null ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
            onServer(mc, p -> {
                if (t == FIRES) fire(p);
                if (under && t == FIRES + 65) p.teleportTo(where.x, where.y - 4, where.z);
                if (t > FIRES) watch(name, p, t - FIRES);
                Entity first = under ? CAME.keySet().stream().filter(Entity::isAlive).findFirst().orElse(null) : null;
                if (first != null) turned[0] = (float) (Mth.atan2(first.getZ() - p.getZ(), first.getX() - p.getX()) * Mth.RAD_TO_DEG) - 90;
            });
            if (t == FIRES + LASTS - 20) onServer(mc, p -> {
                sum(name);
                Hordes.clear();
                p.serverLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            });
        }, FIRES + LASTS, shots);
    }

    /** From where it is seen: nothing of the player's, who stands or swims as he will. */
    private static void view(ServerLevel level, Vec3 from, Vec3 to) {
        ArmorStand eye = new ArmorStand(level, from.x, from.y, from.z);
        // Seen from elsewhere, his client says nothing of where a blow throws him: he stays where he is.
        level.players().forEach(p -> p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1));
        eye.setNoGravity(true);
        eye.setInvisible(true);
        eye.setInvulnerable(true);
        Vec3 way = to.subtract(eye.getEyePosition());
        eye.setYRot((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90);
        eye.setYHeadRot(eye.getYRot());
        eye.setYBodyRot(eye.getYRot());
        eye.setXRot((float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG));
        level.addFreshEntity(eye);
    }

    private static void command(ServerPlayer p, String what) {
        p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), "apoc_raid " + what);
    }

    /** As a right click with it does. */
    private static void fire(ServerPlayer p) {
        Item flare = BuiltInRegistries.ITEM.get(FLARE);
        if (flare == Items.AIR) {
            p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4), ApocMobs.MODID + " horde 12");
            LOG.info("Water hordes: no apoc-raid, by command");
            return;
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(flare));
        LOG.info("Water hordes: the flare: {}", flare.use(p.level(), p, InteractionHand.MAIN_HAND).getResult());
    }

    private static void watch(String name, ServerPlayer p, int t) {
        ServerLevel level = p.serverLevel();
        List<Infected> here = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof Infected one && one.isAlive() && SpawnOrigin.get(one).cause().filter(ApocMobs.id("horde")::equals).isPresent()) here.add(one);
        for (Infected one : here) {
            CAME.computeIfAbsent(one, e -> new Came(e.getType().toShortString(), e.position().subtract(p.position()).horizontalDistance(), level.getFluidState(e.blockPosition()).is(FluidTags.WATER),
                    p.getY() - e.getY(), t));
            boolean at = one.getTarget() == p && one.canStrike(p) || one instanceof WaterInfected of && of.holds() != null;
            if (at && firstAt == 0) {
                firstAt = t;
                LOG.info(String.format(Locale.ROOT, "Water hordes: %s: the first is at him %.1f s after the flare, a %s", name, t / 20.0, one.getType().toShortString()));
            }
        }
        if (t % TELLS != 0) return;
        for (Infected one : here) {
            Vec3 was = WAS.put(one, one.position());
            LOG.info(String.format(Locale.ROOT, "Water hordes: %s %d s: %s %.1f across, %.1f up from him, %s%s%s, went %.1f", name, t / 20, one.getType().toShortString(), one.position().subtract(p.position()).horizontalDistance(),
                    one.getY() - p.getY(), one.getTarget() != null ? "after him" : one.lead() != null ? "on its way" : "nowhere to go", one.isDormant() ? ", ASLEEP" : "", one instanceof WaterInfected of && of.holds() != null ? ", holds on" : "", was == null ? -1 : was.distanceTo(one.position())));
        }
    }

    private static void sum(String name) {
        Map<String, Integer> kinds = new TreeMap<>();
        CAME.values().forEach(c -> kinds.merge(c.type + (c.wet ? " out of the water" : " over land"), 1, Integer::sum));
        double near = CAME.values().stream().mapToDouble(Came::off).min().orElse(0), far = CAME.values().stream().mapToDouble(Came::off).max().orElse(0);
        LOG.info(String.format(Locale.ROOT, "Water hordes: %s in all: %s, %.0f to %.0f blocks off, up to %.0f under him, the last %.1f s after the flare; the first at him after %.1f s", name, kinds, near, far,
                CAME.values().stream().mapToDouble(Came::under).max().orElse(0), CAME.values().stream().mapToInt(Came::at).max().orElse(0) / 20.0, firstAt / 20.0));
    }

    /** Five by five, on four posts down to the bed, its boards at {@code middle}; or all of it away again. */
    private static void platform(ServerLevel level, BlockPos middle, boolean away) {
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-2, 0, -2), middle.offset(2, 0, 2))) level.setBlockAndUpdate(at, (away ? Blocks.AIR : Blocks.SPRUCE_PLANKS).defaultBlockState());
        for (int x : new int[] {-2, 2}) for (int z : new int[] {-2, 2}) {
            for (BlockPos at = middle.offset(x, -1, z); level.getBlockState(at).getCollisionShape(level, at).isEmpty() || away && level.getBlockState(at).is(Blocks.SPRUCE_LOG); at = at.below()) {
                level.setBlockAndUpdate(at, (away ? at.getY() < 63 ? Blocks.WATER : Blocks.AIR : Blocks.SPRUCE_LOG).defaultBlockState());
            }
        }
    }

    /** On the ice of the nearest frozen sea, where there is ice for thirty blocks round. */
    private static @Nullable Vec3 ice(ServerLevel level, BlockPos from) {
        var found = level.findClosestBiome3d(b -> b.is(Biomes.FROZEN_OCEAN), from, 6400, 32, 64);
        for (int i = 0; found != null && i < 1500; i++) {
            BlockPos at = found.getFirst().offset((int) (Math.sin(i * 2.4) * Math.sqrt(i) * 5), 0, (int) (Math.cos(i * 2.4) * Math.sqrt(i) * 5));
            if (!level.getBiome(at).is(Biomes.FROZEN_OCEAN)) continue;
            boolean all = true;
            for (int way = 0; all && way < 24; way++) {
                BlockPos on = at.offset((int) (Math.cos(way * 0.785) * 10 * (1 + way / 8)), 0, (int) (Math.sin(way * 0.785) * 10 * (1 + way / 8)));
                all = level.getBlockState(on.atY(level.getChunk(on).getHeight(Heightmap.Types.OCEAN_FLOOR, on.getX(), on.getZ()))).is(BlockTags.ICE);
            }
            if (all) return Vec3.atBottomCenterOf(at.atY(level.getChunk(at).getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) + 1));
        }
        return null;
    }
}
