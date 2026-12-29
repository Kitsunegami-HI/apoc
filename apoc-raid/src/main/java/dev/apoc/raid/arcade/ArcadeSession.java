package dev.apoc.raid.arcade;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.raid.ApocRaid;
import java.lang.ref.WeakReference;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** One transient session on the server player. Neither a dropped item nor an unloaded level is kept alive. */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class ArcadeSession {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);
    private static final Supplier<AttachmentType<ArcadeSession>> TYPE = ATTACHMENTS.register("arcade_session",
            () -> AttachmentType.builder(ArcadeSession::new).build());
    // A real cabinet sends at most one launch every three ticks plus a sync each second. Leave room for jitter.
    private static final int MAX_REQUESTS_PER_TICK = 24;
    private static final long CABINET_IDLE_MS = 30_000;

    private final long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
    private WeakReference<?> target;
    private @Nullable PachinkoRound round;
    private long nextBuy;
    private long lastInput;
    private int requestTick, requests;

    private ArcadeSession() {}

    static void register(IEventBus bus) {
        ATTACHMENTS.register(bus);
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) close(player);
    }

    public static void close(ServerPlayer player) {
        player.removeData(TYPE);
    }

    /** Called only from the server's item/block use handlers. Zero is reserved for local practice. */
    public static long open(ServerPlayer player, Object device) {
        close(player);
        ArcadeSession session = player.getData(TYPE);
        session.target = new WeakReference<>(device);
        if (device instanceof PachinkoBlockEntity machine) {
            int balls = machine.isOwner(player) ? PachinkoBlockEntity.BALLS_PER_BUY : 0;
            session.lastInput = Util.getMillis();
            session.round = new PachinkoRound(session.id, balls, session.lastInput);
        }
        return session.id;
    }

    private static @Nullable ArcadeSession find(ServerPlayer player, long id) {
        if (!player.hasData(TYPE)) return null;
        ArcadeSession session = player.getData(TYPE);
        if (session.id != id) return null;
        int tick = player.server.getTickCount();
        if (tick != session.requestTick) {
            session.requestTick = tick;
            session.requests = 0;
        }
        if (++session.requests > MAX_REQUESTS_PER_TICK) return null;
        if (!player.isAlive() || player.isRemoved() || player.isSpectator()
                || session.round != null && Util.getMillis() - session.lastInput > CABINET_IDLE_MS
                || !session.inReach(player)) {
            close(player);
            return null;
        }
        return session;
    }

    private boolean inReach(ServerPlayer player) {
        Object device = target.get();
        if (device instanceof ItemStack stack) {
            // Wherever it is on them by now: they may have turned to another slot before the screen came up.
            if (!stack.is(ArcadeLoot.CONSOLE_ITEM.get())) return false;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) if (player.getInventory().getItem(i) == stack) return true;
            return false;
        }
        if (!(device instanceof BlockEntity be) || be.isRemoved() || be.getLevel() != player.level()) return false;
        BlockPos pos = be.getBlockPos();
        return player.distanceToSqr(pos.getCenter()) <= 64 && player.serverLevel().isLoaded(pos)
                && player.serverLevel().getBlockEntity(pos) == be && player.level().mayInteract(player, pos);
    }

    /** A save consumes the session, even if the action has since been vetoed. */
    public static void save(ServerPlayer player, long id, byte[] world) {
        ArcadeSession session = find(player, id);
        if (session == null || session.round != null) return;
        close(player);
        if (world.length != PocketMcGame.PACKED_BYTES || !PlayerActionEvent.allowed(player, ArcadeLoot.CONSOLE_ACTION)) return;
        Object target = session.target.get();
        if (target instanceof TheWorldConsoleBlockEntity be && be.isOwner(player)) {
            be.setWorld(new PocketWorldData(world));
        } else if (target instanceof ItemStack stack) {
            stack.set(ArcadeLoot.POCKET_WORLD.get(), new PocketWorldData(world));
        }
    }

    public static @Nullable PachinkoBlockEntity.BuyOutcome buy(ServerPlayer player, long id) {
        ArcadeSession session = find(player, id);
        if (session == null || session.round == null || !(session.target.get() instanceof PachinkoBlockEntity machine)) return null;
        long now = Util.getMillis();
        if (now < session.nextBuy) return null;
        session.nextBuy = now + 200;
        var result = machine.buyBalls(player);
        session.round.refill(result.balls());
        return result;
    }

    public static void play(ServerPlayer player, long id, int frame, float power, boolean finish) {
        ArcadeSession session = find(player, id);
        if (session == null || session.round == null || !(session.target.get() instanceof PachinkoBlockEntity machine)) return;
        if (finish) close(player);
        if (!PlayerActionEvent.allowed(player, ArcadeLoot.PACHINKO_ACTION)) {
            close(player);
            return;
        }
        session.lastInput = Util.getMillis();
        boolean won = session.round.advance(frame, power, session.lastInput);
        // What it can no longer follow it would never count again: no more balls are sold for it.
        if (session.round.lost()) close(player);
        if (finish || won) machine.reportResult(player, Math.min(999_999, session.round.score()), won);
    }
}
