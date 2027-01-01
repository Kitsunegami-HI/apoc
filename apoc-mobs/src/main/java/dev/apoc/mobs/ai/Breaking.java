package dev.apoc.mobs.ai;

import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.entity.Bulwark;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.Peril;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * What the infected may break, and the budget they break it from (design doc, mobs: breaching; the data is apoc-mobs'
 * own). Only while a player is within {@link #PLAYER_RANGE} blocks (decision 37: a camp's chunks may be kept loaded with
 * nobody there); only blocks in {@code #apoc:breakable}, and for one that takes down walls ({@link #wall}) common blocks too; never in a safe zone; the mobGriefing rule unless the pack turned that
 * off for its own budget; protection always asked ({@code LivingDestroyBlockEvent}, which the ark's hull and claim mods
 * answer); and at most {@code perSecond} blocks a second on the server and {@code perChunkPerTenSeconds} in one chunk; the
 * {@link Bulwark}, which comes alone and strikes once in three seconds, neither draws on that nor waits for it.
 * The budget lives in memory: a restart starts it afresh, and so does a server stopping (single player changing worlds).
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public final class Breaking {
    /** Ticks the chunk budget runs over. */
    static final int CHUNK_WINDOW = 200;
    /** Walls that not even a breaker takes down. */
    public static final TagKey<Block> SPARED = TagKey.create(Registries.BLOCK, ApocMobs.id("spared_by_breakers"));

    /** With no player this near nothing is broken, in blocks. */
    public static final double PLAYER_RANGE = 64;

    private static long second = -1;
    private static int brokenThisSecond;
    private static final Map<ResourceKey<Level>, Map<Long, ArrayDeque<Long>>> BY_CHUNK = new HashMap<>();
    private static Supplier<RegionQuery> regions = RegionQuery::get;

    private Breaking() {}

    /** Whether {@code mob} may break {@code pos}, the budget aside: the tag, a player near, safe zones, griefing and protection. */
    public static boolean allowed(Mob mob, BlockPos pos, BlockState state) {
        if (!(mob.level() instanceof ServerLevel level) || !state.is(ApocTags.Blocks.BREAKABLE)
                && !((mob instanceof Bulwark || mob instanceof Infected infected && (infected.hasSmashingArm() || infected.has(Ability.DIG))) && wall(level, pos, state))) return false;
        return mayChange(mob, level, pos) && EventHooks.onEntityDestroyBlock(mob, pos, state);
    }

    /** Whether {@code mob} may change anything at {@code pos}, whatever is there: a player near, safe zones and griefing. */
    static boolean mayChange(Mob mob, ServerLevel level, BlockPos pos) {
        if (level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, PLAYER_RANGE, e -> !e.isSpectator()) == null) return false;
        if (regions.get().at(level, pos).safeZone()) return false;
        return !MobsConfig.obeyMobGriefing() || EventHooks.canEntityGrief(level, mob);
    }

    /**
     * What a breaker takes down with its arm: any block that stands in the way and can be broken at all, but those that hold
     * something (a chest, a machine), those in {@link #SPARED}, and the steps others of them have grown.
     */
    static boolean wall(ServerLevel level, BlockPos pos, BlockState state) {
        return state.getDestroySpeed(level, pos) >= 0 && !state.hasBlockEntity() && !state.is(SPARED) && !state.is(AshClot.BLOCK.get()) && !state.getCollisionShape(level, pos).isEmpty();
    }

    /** Whether the budget has room for one more block at {@code pos} now. */
    public static boolean budgetAllows(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (now / 20 != second) {
            second = now / 20;
            brokenThisSecond = 0;
        }
        float peril = Peril.at(level, pos);
        if (brokenThisSecond >= MobsConfig.perSecond(peril)) return false;
        ArrayDeque<Long> times = chunk(level, pos);
        // A time after now is from another world (single player, an older save): forget it.
        if (!times.isEmpty() && times.peekLast() > now) times.clear();
        while (!times.isEmpty() && now - times.peekFirst() >= CHUNK_WINDOW) times.pollFirst();
        return times.size() < MobsConfig.perChunk(peril);
    }

    static void charge(ServerLevel level, BlockPos pos) {
        brokenThisSecond++;
        chunk(level, pos).addLast(level.getGameTime());
    }

    /**
     * Breaks {@code pos} if it is still allowed and the budget has room, charging the budget; no drops. Returns whether
     * it broke.
     */
    public static boolean tryBreak(Mob mob, BlockPos pos) {
        if (!(mob.level() instanceof ServerLevel level)) return false;
        BlockState state = level.getBlockState(pos);
        if (!allowed(mob, pos, state)) return false;
        if (!(mob instanceof Bulwark)) {
            if (!budgetAllows(level, pos)) return false;
            charge(level, pos);
        }
        return level.destroyBlock(pos, false, mob);
    }

    private static ArrayDeque<Long> chunk(ServerLevel level, BlockPos pos) {
        Map<Long, ArrayDeque<Long>> chunks = BY_CHUNK.computeIfAbsent(level.dimension(), d -> new HashMap<>());
        if (chunks.size() > 4096) {
            long now = level.getGameTime();
            chunks.values().removeIf(t -> t.isEmpty() || now - t.peekLast() >= CHUNK_WINDOW || t.peekLast() > now);
        }
        return chunks.computeIfAbsent(ChunkPos.asLong(pos), c -> new ArrayDeque<>());
    }

    /** A stopped server leaves nothing behind for the next world. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        resetBudget();
    }

    /** Where safe zones are: the provider, or a test's. */
    public static RegionQuery regions() {
        return regions.get();
    }

    /** For tests: where safe zones are, in place of the region provider; null puts the provider back. */
    public static void setRegionsForTests(@Nullable RegionQuery query) {
        regions = query == null ? RegionQuery::get : () -> query;
    }

    /** For tests: an empty budget everywhere. */
    public static void resetBudget() {
        second = -1;
        brokenThisSecond = 0;
        BY_CHUNK.clear();
    }
}
