package dev.apoc.ark.cabin;

import com.mojang.authlib.GameProfile;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.travel.Companions;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.CabinLiftBlock;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.service.Wallet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.world.chunk.RegisterTicketControllersEvent;
import net.neoforged.neoforge.common.world.chunk.TicketController;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The personal cabins (design doc: ark, personal cabins; decision 73). The room is the storage: no limit on chests, only
 * on the room. Everyone has one plot in the cabins' dimension ({@link CabinPlot}, kept in {@link CabinState}), given
 * with a free T1 room the first time they take a cabin lift; it grows a tier at a time for money ({@link #upgrade}).
 *
 * <ul>
 *   <li><b>Lifts</b>: a cabin lift on the hull takes a player up to their own cabin, or to one they may visit; the lift in
 *   each room's wall takes them back down to the lift they came up by (the arrivals hall if that is gone). Each trip has
 *   a travel permit from {@link #ISSUER}, so the dimension gate lets it through.</li>
 *   <li><b>Visitors</b>: on the owner's guest list, or in the owner's squad (lib {@code SquadView}), while the owner is
 *   online. They look round; {@link CabinGuard} keeps their hands off. The owner sends them back down at will; when the
 *   owner leaves the game, so do they.</li>
 *   <li><b>Loaded</b>: the room's four chunks are held loaded and ticking (forced chunks) while the owner is online,
 *   wherever they are; rooms are so far apart that nobody near one keeps another running.
 *   Coming back after being away, the crops in it ({@link #CROPS}) and its young animals catch up on the game time they
 *   missed, up to {@code [cabins] catchUpMinutes}; nothing else does.</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Cabins {
    /** Who issues the permits for lift trips, and the reason the money for growing a cabin is taken for. */
    public static final ResourceLocation ISSUER = ApocArk.id("cabin_lift");
    /** The actions posted as {@link PlayerActionEvent}: taking a lift anywhere; growing one's cabin; the guest list and kicks. */
    public static final ResourceLocation RIDE = ApocArk.id("ride_lift"), UPGRADE = ApocArk.id("upgrade_cabin"), GUESTS = ApocArk.id("cabin_guests");
    /** The crops that catch up while their cabin's owner is away: {@code #apoc_ark:cabin_crops}. */
    public static final TagKey<Block> CROPS = TagKey.create(Registries.BLOCK, ApocArk.id("cabin_crops"));
    static final int PERMIT_TICKS = 100;
    /**
     * Holds a room's chunks, ticking, while its owner is online. NeoForge's forced chunks: they also keep the whole level
     * running with nobody in it (vanilla stops a level's entities and block entities 15 s after its last player leaves,
     * unless it has forced chunks). They are saved with the level; every one is dropped when the server starts, as nobody
     * is online then.
     */
    private static final TicketController TICKETS = new TicketController(ApocArk.id("cabin"), (level, tickets) -> {
        new ArrayList<>(tickets.getEntityTickets().keySet()).forEach(tickets::removeAllTickets);
        new ArrayList<>(tickets.getBlockTickets().keySet()).forEach(tickets::removeAllTickets);
    });

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocArk.MODID);
    private static final GlobalPos NOWHERE = GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO);
    /** On players in the cabins: the lift they came up by, which takes them back down. Not kept through death. */
    public static final Supplier<AttachmentType<GlobalPos>> CAME_FROM = ATTACHMENTS.register("cabin_lift",
            () -> AttachmentType.builder(() -> NOWHERE).serialize(GlobalPos.CODEC).build());

    /** Owners whose cabin catches up once its chunks are loaded, with how long it was away. */
    private static final Map<UUID, Long> CATCHING_UP = new HashMap<>();
    /** Players on their way home this moment: their livestock on a lead comes along ({@code Companions}). */
    private static final Set<UUID> HOME_BOUND = new HashSet<>();

    private static @Nullable Wallet testWallet;

    private Cabins() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        modBus.addListener((RegisterTicketControllersEvent event) -> event.register(TICKETS));
    }

    /** For the GameTests (there is no apoc-trade there): the wallet to charge; null for the installed mod's. */
    public static void setTestWallet(@Nullable Wallet wallet) {
        testWallet = wallet;
    }

    static Optional<Wallet> wallet() {
        if (testWallet != null) return Optional.of(testWallet);
        return Wallet.present() ? Optional.of(Wallet.get()) : Optional.empty();
    }

    /** What growing a cabin to {@code tier} costs {@code player}: nothing without a wallet. */
    public static long price(CabinTier tier) {
        return wallet().isEmpty() ? 0 : ArkConfig.cabins().price(tier.number());
    }

    /** The cabins' level; null if that dimension is missing. */
    public static @Nullable ServerLevel level(MinecraftServer server) {
        return server.getLevel(ArkDimension.cabinsKey());
    }

    public static boolean inCabins(Level level) {
        return !level.isClientSide() && ArkDimension.isCabins(level.dimension());
    }

    // ---- Where things are.

    /** The cabin whose plot holds {@code pos}, room, walls and the empty sky round them, in the cabins. */
    public static Optional<CabinState.Cabin> plotAt(Level level, BlockPos pos) {
        if (!inCabins(level) || level.getServer() == null) return Optional.empty();
        return CabinPlot.at(pos).flatMap(plot -> CabinState.get(level.getServer()).on(plot));
    }

    /** The cabin whose room (inside its walls) holds {@code pos}. */
    public static Optional<CabinState.Cabin> roomAt(Level level, BlockPos pos) {
        return plotAt(level, pos).filter(c -> c.plot().inside(c.tier()).isInside(pos) || CabinAnnex.contains(c.plot(), c.tier(), pos, false));
    }

    /** The cabin whose room, walls included, holds {@code pos}. */
    public static Optional<CabinState.Cabin> shellAt(Level level, BlockPos pos) {
        return plotAt(level, pos).filter(c -> c.plot().outside(c.tier()).isInside(pos) || CabinAnnex.contains(c.plot(), c.tier(), pos, true));
    }

    /** Whether {@code player} is on {@code cabin}'s plot: in its room, or on its roof. */
    static boolean in(Player player, CabinState.Cabin cabin) {
        return plotAt(player.level(), player.blockPosition()).orElse(null) == cabin;
    }

    /**
     * Whether there is room for one more entity that counts ({@link CabinRoom#counts}) at {@code pos}: anywhere outside the
     * cabins. Not while the room's entities are still being read in, when what is there is not all counted yet.
     */
    public static boolean hasRoomFor(Level level, BlockPos pos) {
        return roomAt(level, pos).map(c -> level instanceof ServerLevel server && loaded(server, c.plot())
                && CabinRoom.counted(level, c.plot(), c.tier()).size() < c.tier().cap()).orElse(!inCabins(level));
    }

    /** Who is in {@code cabin} besides its owner. */
    public static List<ServerPlayer> visitors(MinecraftServer server, CabinState.Cabin cabin) {
        ServerLevel level = level(server);
        if (level == null) return List.of();
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (!p.getUUID().equals(cabin.owner()) && plotAt(level, p.blockPosition()).orElse(null) == cabin) in.add(p);
        }
        return in;
    }

    /**
     * Whether {@code visitor} may go into {@code cabin}: their own, or one whose owner is online and has them on the guest
     * list or in their squad.
     */
    public static boolean mayVisit(ServerPlayer visitor, CabinState.Cabin cabin) {
        if (cabin.owner().equals(visitor.getUUID())) return true;
        ServerPlayer owner = visitor.server.getPlayerList().getPlayer(cabin.owner());
        if (owner == null) return false;
        return cabin.guests().containsKey(visitor.getUUID()) || SquadView.get().sameSquad(owner, visitor);
    }

    /** The cabins {@code player} may go into other than their own. */
    public static List<CabinState.Cabin> visitable(ServerPlayer player) {
        return CabinState.get(player.server).all().stream().filter(c -> !c.owner().equals(player.getUUID()) && mayVisit(player, c)).toList();
    }

    // ---- Lift trips.

    /**
     * Takes {@code player} up to their own cabin from the lift {@code from}; their first time, they are given one (T1,
     * free). Empty when done, else why not.
     */
    public static Optional<Component> home(ServerPlayer player, GlobalPos from) {
        ServerLevel level = level(player.server);
        if (level == null) return refusal("apoc_ark.cabin.no_dimension");
        if (PlayerActionEvent.check(player, RIDE).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElse(null);
        if (cabin == null) {
            cabin = state.give(player.getUUID(), player.getGameProfile().getName());
            CabinRoom.build(level, cabin, null);
            CabinFurnishings.welcome(level, cabin.plot().centre());
            keepLoaded(player.server, cabin, true);
        }
        state.rename(cabin, player.getGameProfile().getName());
        HOME_BOUND.add(player.getUUID());
        try {
            return enter(player, level, cabin, from);
        } finally {
            HOME_BOUND.remove(player.getUUID());
        }
    }

    /** Takes {@code player} up to {@code owner}'s cabin from the lift {@code from}, if they may go in. */
    public static Optional<Component> visit(ServerPlayer player, UUID owner, GlobalPos from) {
        if (owner.equals(player.getUUID())) return home(player, from);
        ServerLevel level = level(player.server);
        if (level == null) return refusal("apoc_ark.cabin.no_dimension");
        CabinState.Cabin cabin = CabinState.get(player.server).of(owner).orElse(null);
        if (cabin == null || !mayVisit(player, cabin)) return refusal("apoc_ark.cabin.not_invited");
        if (PlayerActionEvent.check(player, RIDE).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        return enter(player, level, cabin, from);
    }

    /** Takes {@code player} in a cabin back down to the lift they came up by, or the arrivals hall if it is gone. */
    public static Optional<Component> back(ServerPlayer player) {
        if (!inCabins(player.level())) return refusal("apoc_ark.cabin.not_in_cabin");
        if (PlayerActionEvent.check(player, RIDE).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        return sendBack(player) ? Optional.empty() : refusal("apoc_ark.cabin.no_way_back");
    }

    /**
     * Into {@code cabin}'s room, at its door. Coming from outside the cabins, the lift {@code from} is noted to go back
     * down by; from one cabin to another, the first lift still is.
     */
    private static Optional<Component> enter(ServerPlayer player, ServerLevel level, CabinState.Cabin cabin, GlobalPos from) {
        CabinAnnex.ensure(level, cabin.plot(), cabin.tier());
        CabinLiftBlock.restoreRoomLift(level, cabin.plot().lift(cabin.tier()));
        boolean fromOutside = player.level() != level;
        if (!travel(player, level, cabin.plot().door(cabin.tier()), CabinPlot.LIFT_FACING.toYRot())) return refusal("apoc_ark.cabin.cannot_now");
        if (fromOutside) player.setData(CAME_FROM, from);
        return Optional.empty();
    }

    /** Back down without asking: a kick, the owner leaving, no longer let in. False if there was nowhere to go. */
    static boolean sendBack(ServerPlayer player) {
        GlobalPos from = player.hasData(CAME_FROM) ? player.getData(CAME_FROM) : null;
        ServerLevel there = from == null ? null : player.server.getLevel(from.dimension());
        if (there != null && !ArkDimension.isCabins(there.dimension())) {
            BlockState lift = there.getBlockState(from.pos());
            if (lift.is(ArkBlocks.CABIN_LIFT.get())) {
                Direction facing = lift.getValue(CabinLiftBlock.FACING);
                if (!travel(player, there, from.pos().relative(facing, lift.getValue(CabinLiftBlock.WIDE) ? 3 : 1), facing.toYRot())) return false;
                player.removeData(CAME_FROM);
                return true;
            }
        }
        ArkState ship = ArkState.get(player.server);
        Optional<ArkState.Spot> arrivals = ship.spot(ArkPoint.ARRIVALS);
        ServerLevel origin = player.serverLevel();
        if (arrivals.isEmpty() || !ship.placedIn(ArkDimension.key()) || !ArkTravel.bringAboard(player, arrivals.get(), ISSUER)) return false;
        Companions.rideLift(player, origin);
        player.removeData(CAME_FROM);
        return true;
    }

    static boolean travel(ServerPlayer player, ServerLevel to, BlockPos at, float yaw) {
        ServerLevel origin = player.serverLevel();
        if (player.level() != to) TravelPermit.grant(player, to.dimension(), PERMIT_TICKS, ISSUER);
        player.teleportTo(to, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.of(), yaw, 0);
        if (player.level() != to) return false;
        Companions.rideLift(player, origin);
        return true;
    }

    /** Whether {@code player}, on their way to {@code to}, leads their livestock along: home to their own cabin by lift. */
    public static boolean leadsLivestock(ServerPlayer player, ResourceKey<Level> to) {
        return ArkDimension.isCabins(to) && HOME_BOUND.contains(player.getUUID());
    }

    // ---- The owner's doings.

    /**
     * Grows {@code player}'s cabin to {@code to}, for its price ({@link #price}), if that is the tier it grows to next: a
     * second press of the same button, arriving after the first has been done, buys nothing. Empty when done, else why
     * not.
     */
    public static Optional<Component> upgrade(ServerPlayer player, CabinTier to) {
        return upgrade(player, to, "");
    }

    static Optional<Component> upgrade(ServerPlayer player, CabinTier to, String choices) {
        ServerLevel level = level(player.server);
        if (level == null) return refusal("apoc_ark.cabin.no_dimension");
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElse(null);
        if (cabin == null) return refusal("apoc_ark.cabin.none_yet");
        CabinTier was = cabin.tier();
        CabinTier next = was.next().orElse(null);
        if (next == null) return refusal("apoc_ark.cabin.top");
        if (next != to) return refusal("apoc_ark.cabin.grown_already");
        if (PlayerActionEvent.check(player, UPGRADE).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        CabinBill bill = CabinBill.quote(player, next);
        if (!bill.enough() || !bill.select(choices)) return refusal("apoc_ark.cabin.short_materials");
        long price = price(next);
        if (price > 0 && !wallet().orElseThrow().withdraw(player.getUUID(), price, UPGRADE)) return refusal("apoc_ark.cabin.cannot_pay");
        bill.consume();
        state.setTier(cabin, next);
        CabinRoom.build(level, cabin, was);
        return Optional.empty();
    }

    /**
     * An operator's doing: grows {@code player}'s cabin to {@code tier} for free, a tier at a time, giving them one first
     * if they have none. False if it is bigger already (cabins never shrink) or the cabins are missing.
     */
    public static boolean grow(ServerPlayer player, CabinTier tier) {
        ServerLevel level = level(player.server);
        if (level == null) return false;
        CabinState state = CabinState.get(player.server);
        CabinState.Cabin cabin = state.of(player.getUUID()).orElse(null);
        if (cabin == null) {
            cabin = state.give(player.getUUID(), player.getGameProfile().getName());
            CabinRoom.build(level, cabin, null);
            CabinFurnishings.welcome(level, cabin.plot().centre());
            keepLoaded(player.server, cabin, true);
        }
        if (tier.compareTo(cabin.tier()) < 0) return false;
        while (cabin.tier() != tier) {
            CabinTier was = cabin.tier(), next = was.next().orElseThrow();
            state.setTier(cabin, next);
            CabinRoom.build(level, cabin, was);
        }
        return true;
    }

    /** Lets the player called {@code name} into {@code owner}'s cabin. */
    public static Optional<Component> addGuest(ServerPlayer owner, String name) {
        CabinState state = CabinState.get(owner.server);
        CabinState.Cabin cabin = state.of(owner.getUUID()).orElse(null);
        if (cabin == null) return refusal("apoc_ark.cabin.none_yet");
        if (PlayerActionEvent.check(owner, GUESTS).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        GameProfile guest = profile(owner.server, name.trim()).orElse(null);
        if (guest == null) return Optional.of(Component.translatable("apoc_ark.cabin.no_player", name.trim()));
        if (cabin.guests().size() >= CabinState.MAX_GUESTS && !cabin.guests().containsKey(guest.getId())) {
            return Optional.of(Component.translatable("apoc_ark.cabin.guests_full", CabinState.MAX_GUESTS));
        }
        if (!state.addGuest(cabin, guest.getId(), guest.getName())) return refusal("apoc_ark.cabin.already_guest");
        return Optional.empty();
    }

    private static Optional<GameProfile> profile(MinecraftServer server, String name) {
        if (name.isEmpty()) return Optional.empty();
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return Optional.of(online.getGameProfile());
        GameProfileCache cache = server.getProfileCache();
        return cache == null ? Optional.empty() : cache.get(name);
    }

    public static Optional<Component> removeGuest(ServerPlayer owner, UUID guest) {
        CabinState state = CabinState.get(owner.server);
        CabinState.Cabin cabin = state.of(owner.getUUID()).orElse(null);
        if (cabin == null) return refusal("apoc_ark.cabin.none_yet");
        if (PlayerActionEvent.check(owner, GUESTS).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        state.removeGuest(cabin, guest);
        return Optional.empty();
    }

    /** Sends {@code who}, in {@code owner}'s cabin, back down to the lift they came up by. */
    public static Optional<Component> kick(ServerPlayer owner, UUID who) {
        CabinState.Cabin cabin = CabinState.get(owner.server).of(owner.getUUID()).orElse(null);
        ServerPlayer visitor = owner.server.getPlayerList().getPlayer(who);
        if (cabin == null || visitor == null || visitor == owner || !in(visitor, cabin)) return refusal("apoc_ark.cabin.not_here");
        if (PlayerActionEvent.check(owner, GUESTS).isCanceled()) return refusal("apoc_ark.cabin.cannot_now");
        if (!sendBack(visitor)) return refusal("apoc_ark.cabin.no_way_back");
        visitor.displayClientMessage(Component.translatable("apoc_ark.cabin.kicked", owner.getGameProfile().getName()), true);
        return Optional.empty();
    }

    private static Optional<Component> refusal(String key) {
        return Optional.of(Component.translatable(key));
    }

    // ---- Kept loaded while the owner is online; catching up when they come back.

    /** Holds {@code cabin}'s room loaded and ticking ({@code keep}), or lets it go. */
    static void keepLoaded(MinecraftServer server, CabinState.Cabin cabin, boolean keep) {
        ServerLevel level = level(server);
        if (level == null) return;
        for (ChunkPos chunk : cabin.plot().chunks()) TICKETS.forceChunk(level, cabin.owner(), chunk.x, chunk.z, keep, true);
    }

    /** Whether {@code plot}'s room is loaded with its entities: what is in it is seen, and counted. */
    public static boolean roomLoaded(ServerLevel level, CabinPlot plot) {
        return loaded(level, plot);
    }

    /** For the GameTests: whether {@code chunk} in the cabins ticks fully although nobody is near it. */
    public static boolean forcedTicking(ServerLevel level, ChunkPos chunk) {
        return level.getChunkSource().chunkMap.getDistanceManager().shouldForceTicks(chunk.toLong());
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.server;
        CabinState.get(server).of(player.getUUID()).ifPresent(cabin -> {
            keepLoaded(server, cabin, true);
            if (cabin.lastSeen() != CabinState.NEVER) CATCHING_UP.put(player.getUUID(), Math.max(0, server.overworld().getGameTime() - cabin.lastSeen()));
        });
        // Logged out in somebody's cabin, and they are not here now (or no longer let them in): back down.
        CabinState.Cabin there = plotAt(player.level(), player.blockPosition()).orElse(null);
        if (there != null && !mayVisit(player, there)) sendBack(player);
        else if (there != null && BathDeck.contains(there.plot(), player.blockPosition(), false)
                && !player.serverLevel().noCollision(player)) {
            // The owner may have changed the layout while this guest was offline.
            var landing = BathDeck.lift(there.plot()).north(3);
            player.teleportTo(landing.getX() + .5, landing.getY(), landing.getZ() + .5);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MinecraftServer server = player.server;
        CabinState state = CabinState.get(server);
        state.of(player.getUUID()).ifPresent(cabin -> {
            keepLoaded(server, cabin, false);
            // Not caught up yet: it still has the time before to catch up on.
            if (CATCHING_UP.remove(player.getUUID()) == null) state.seen(cabin, server.overworld().getGameTime());
            // A cabin is open while its owner is online: those visiting go back down (not while the server shuts down).
            if (server.isRunning()) visitors(server, cabin).forEach(Cabins::sendBack);
        });
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 == 0) WorkshopUnit.tick(event.getServer());
        if (CATCHING_UP.isEmpty()) return;
        MinecraftServer server = event.getServer();
        ServerLevel level = level(server);
        if (level == null) return;
        CabinState state = CabinState.get(server);
        for (Iterator<Map.Entry<UUID, Long>> it = CATCHING_UP.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> e = it.next();
            CabinState.Cabin cabin = state.of(e.getKey()).orElse(null);
            if (cabin == null) {
                it.remove();
            } else if (loaded(level, cabin.plot())) {
                CabinAnnex.ensure(level, cabin.plot(), cabin.tier());
                CabinRoom.finishInterior(level, cabin.plot(), cabin.tier());
                catchUp(level, cabin, e.getValue());
                // Caught up: should the server go down now, the owner was online until then, with nothing to catch up on.
                state.seen(cabin, CabinState.NEVER);
                it.remove();
            }
        }
    }

    private static boolean loaded(ServerLevel level, CabinPlot plot) {
        for (ChunkPos c : plot.chunks()) {
            if (!level.hasChunk(c.x, c.z) || !level.areEntitiesLoaded(c.toLong())) return false;
        }
        return true;
    }

    /**
     * {@code cabin} was away for {@code away} ticks of game time: its crops get the random ticks they missed (at the
     * game's {@code randomTickSpeed}, by their own rules: light, water, room to grow) and its young animals grow up by
     * as much, both for at most {@code [cabins] catchUpMinutes}. Nothing else.
     */
    static void catchUp(ServerLevel level, CabinState.Cabin cabin, long away) {
        long ticks = Math.min(away, ArkConfig.cabins().catchUpTicks());
        if (ticks <= 0) return;
        BoundingBox inside = cabin.plot().inside(cabin.tier());
        double each = ticks * (double) level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING) / 4096;
        RandomSource random = level.getRandom();
        List<BlockPos> crops = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(inside.minX(), inside.minY(), inside.minZ(), inside.maxX(), inside.maxY(), inside.maxZ())) {
            BlockState s = level.getBlockState(p);
            if (s.is(CROPS) && s.isRandomlyTicking()) crops.add(p.immutable());
        }
        // The crops there were when the owner came back: what grows out of them (a melon, a cane on top) does not catch up too.
        for (BlockPos p : crops) {
            int n = (int) each + (random.nextDouble() < each - Math.floor(each) ? 1 : 0);
            for (int i = 0; i < n; i++) {
                BlockState s = level.getBlockState(p);
                if (!s.is(CROPS) || !s.isRandomlyTicking()) break;
                s.randomTick(level, p, random);
            }
        }
        for (Entity e : level.getEntities((Entity) null, AABB.of(inside), e -> e instanceof AgeableMob mob && mob.getAge() < 0)) {
            AgeableMob mob = (AgeableMob) e;
            mob.setAge((int) Math.min(0, mob.getAge() + ticks));
        }
    }

    /**
     * The server has started, nobody online, and every room stands still from now (its tickets were dropped). A cabin
     * that owes no time (its owner was online when the server last went down, a crash) starts owing it from now; the
     * others owe it from when their owners left.
     */
    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        standingStill(event.getServer());
    }

    /** Notes that every cabin owing no time stands still from now: what {@link #onStarted} does, for the GameTests too. */
    public static void standingStill(MinecraftServer server) {
        CabinState state = CabinState.get(server);
        long now = server.overworld().getGameTime();
        for (CabinState.Cabin cabin : state.all()) {
            if (cabin.lastSeen() == CabinState.NEVER) state.seen(cabin, now);
        }
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        CATCHING_UP.clear();
        HOME_BOUND.clear();
    }
}
