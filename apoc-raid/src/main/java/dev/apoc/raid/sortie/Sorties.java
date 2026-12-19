package dev.apoc.raid.sortie;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.LandingEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.difficulty.StayRules;
import dev.apoc.raid.milestone.RaidMilestones;
import dev.apoc.raid.squad.Squads;
import dev.apoc.raid.surge.Pursuits;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Sorties (design doc: apoc-raid, sortie and extraction; core loop). A player's sortie starts as they are found in a risk
 * zone ({@link RiskZones}): each player is looked at every {@code checkIntervalTicks}, and at once on changing dimension,
 * respawning or logging in. It is kept on the player ({@link #SORTIE}) and ends one of three ways:
 * <ul>
 * <li>{@link #extract}: the intel stamped with it is settled ({@link Settlement}), {@link SortieEvent.Extract} is posted
 *     and the player goes home: to the ark's return point ({@link ArkQuery}: the infirmary for one down, the arrivals hall
 *     else) or, without the ark, their bed or the world spawn; once there, apoc-medical takes their lethal wound and
 *     bleeding and brings one down round (lib 1.31.0 {@code MedicalApi#extracted}; the lead, 2026-12-19). Where the risk
 *     zone is a distance from spawn, walking out over its edge is extracting too, and leaves them where they are, as hurt
 *     as they were;
 * <li>final death ({@link LivingDeathEvent}, lowest priority, not cancelled): {@link SortieEvent.Fail} (died);
 * <li>found anywhere else outside the risk zone (a teleport, another dimension): the sortie is given up, its intel voided,
 *     {@link SortieEvent.Fail} (abandoned).
 * </ul>
 * Each way the player is shown a summary ({@link SortieSummary}): at once as they extract or give up, after they respawn
 * for a death ({@link Debriefs}).
 * What starts it is {@code startOn}: a landing pod coming down ({@link LandingEvent}, from apoc-ark), or being found in
 * a risk zone; by default the first when apoc-ark is installed and the second without it.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Sorties {
    private static final Logger LOG = LogUtils.getLogger();
    /** Whether the log has it that someone came down with the extraction layer off. */
    private static boolean toldOff;
    /** The extraction method of {@code /apoc_raid sortie extract}. */
    public static final ResourceLocation BY_COMMAND = ApocRaid.id("command");
    /** Walking out of the risk zone. */
    public static final ResourceLocation ON_FOOT = ApocRaid.id("on_foot");
    /** Found this far past the risk zone's edge at most, for each tick since the last look, one has not teleported: no one flies faster. */
    private static final int BLOCKS_PER_TICK = 4;
    /** Who grants the travel permit home. */
    public static final ResourceLocation PERMIT_ISSUER = ApocRaid.id("extraction");

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);
    /** On players: their sortie, {@link Sortie#NONE} when they are on none. Saved while one runs; not kept through death. */
    public static final Supplier<AttachmentType<Sortie>> SORTIE = ATTACHMENTS.register("sortie",
            () -> AttachmentType.builder(() -> Sortie.NONE).serialize(Sortie.CODEC, Sortie::active).build());
    /**
     * On players: the sortie they died on, from the death until their client has shown its summary ({@link Debriefs}).
     * Each final death takes the last one off first.
     */
    public static final Supplier<AttachmentType<Debriefs.Fallen>> FALLEN = ATTACHMENTS.register("fallen",
            () -> AttachmentType.builder(() -> new Debriefs.Fallen(Sortie.NONE.id(), 0, 0)).serialize(Debriefs.Fallen.CODEC).copyOnDeath().build());

    private Sorties() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    public static Sortie current(Player player) {
        return player.getData(SORTIE);
    }

    private static void set(Player player, Sortie sortie) {
        if (sortie.active()) player.setData(SORTIE, sortie);
        else player.removeData(SORTIE);
    }

    /** Ends the player's sortie: off the player, into the ledger, the squad no longer out on their account. */
    private static void end(ServerPlayer player, Sortie sortie, SortieLedger.Ending ending) {
        set(player, Sortie.NONE);
        SortieLedger.of(player.server).ended(sortie.id(), ending);
        Squads.of(player.server).setOut(player.getUUID(), false);
    }

    /** Starts a sortie for {@code player} at {@code landing}, unless one runs already; returns the one that runs. */
    public static Sortie start(ServerPlayer player, BlockPos landing) {
        Sortie running = current(player);
        if (running.active()) return running;
        // Everything they take out, worn or not, sets the gear part of their difficulty for the whole sortie (#87).
        float gear = (float) PlayerDifficulty.loadout(player, RaidConfig.difficulty());
        Sortie sortie = new Sortie(UUID.randomUUID(), player.server.overworld().getGameTime(),
                GlobalPos.of(player.level().dimension(), landing.immutable()), 0, 0, gear);
        set(player, sortie);
        Squads.of(player.server).setOut(player.getUUID(), true);
        NeoForge.EVENT_BUS.post(new SortieEvent.Start(player, sortie.id(), landing.immutable()));
        return sortie;
    }

    /** Starts or ends {@code player}'s sortie by where they are. */
    public static void check(ServerPlayer player) {
        check(player, true);
    }

    /** @param onFoot whether they may have walked there: not from another dimension, or just logged in */
    private static void check(ServerPlayer player, boolean onFoot) {
        if (player.isSpectator() || !player.isAlive()) return;
        boolean inRisk = RiskZones.contains(player.serverLevel(), player.blockPosition());
        boolean running = current(player).active();
        if (inRisk && !running && startsOnEntering()) start(player, player.blockPosition());
        else if (!inRisk && running) {
            if (onFoot && RiskZones.justOutside(player.serverLevel(), player.blockPosition(), BLOCKS_PER_TICK * RaidConfig.checkIntervalTicks())) {
                extract(player, ON_FOOT, false);
            } else {
                abandon(player);
            }
        }
    }

    /**
     * Gives the sortie up: its intel on the player is voided, and they are shown the summary at once.
     *
     * @return the summary, or empty if they were on no sortie
     */
    public static Optional<SortieSummary> abandon(ServerPlayer player) {
        Sortie sortie = current(player);
        if (!sortie.active()) return Optional.empty();
        SortieSummary summary = Debriefs.abandoned(player, sortie, Intel.voidAll(player, sortie.id()));
        end(player, sortie, SortieLedger.Ending.ABANDONED);
        NeoForge.EVENT_BUS.post(new SortieEvent.Fail(player, sortie.id(), SortieEvent.Reason.ABANDONED));
        summary.sendTo(player);
        return Optional.of(summary);
    }

    /**
     * Ends {@code player}'s sortie by extracting: settles it, posts {@link SortieEvent.Extract}, sends them home and
     * shows them the summary.
     *
     * @param method how, such as {@code apoc_raid:fixed_point}
     * @return the summary, or empty if they were on no sortie
     */
    public static Optional<SortieSummary> extract(ServerPlayer player, ResourceLocation method) {
        return extract(player, method, true);
    }

    private static Optional<SortieSummary> extract(ServerPlayer player, ResourceLocation method, boolean home) {
        Sortie sortie = current(player);
        if (!sortie.active()) return Optional.empty();
        // Ended first: a reward may send the player anywhere, and where they come out must not end it again.
        end(player, sortie, SortieLedger.Ending.EXTRACTED);
        SortieSummary summary = Settlement.settle(player, sortie, method);
        PlayerDifficulty.extracted(player);
        RaidMilestones.extracted(player, summary);
        NeoForge.EVENT_BUS.post(new SortieEvent.Extract(player, sortie.id(), method));
        if (home) {
            sendHome(player, returnFor(player));
            // Home: no lethal wound, no bleeding; one down is brought round (apoc-medical's call).
            MedicalApi.get().extracted(player);
        }
        summary.sendTo(player);
        return Optional.of(summary);
    }

    /** Why {@code player} comes back aboard: as a casualty if down (the infirmary), else a normal extraction (the arrivals hall). */
    public static ArkQuery.Return returnFor(ServerPlayer player) {
        return MedicalApi.get().isDowned(player) ? ArkQuery.Return.CASUALTY : ArkQuery.Return.EXTRACTED;
    }

    /** To the ark's return point for {@code reason}; without the ark, to the player's bed (or anchor), else the world spawn. */
    static void sendHome(ServerPlayer player, ArkQuery.Return reason) {
        ServerLevel level = null;
        Vec3 to = null;
        float yaw = player.getYRot();
        Optional<GlobalPos> ark = ArkQuery.get().returnPoint(player, reason);
        if (ark.isPresent()) {
            level = player.server.getLevel(ark.get().dimension());
            to = Vec3.atBottomCenterOf(ark.get().pos());
        }
        if (level == null) {
            DimensionTransition respawn = player.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
            level = respawn.newLevel();
            to = respawn.pos();
            yaw = respawn.yRot();
        }
        if (level != player.level()) TravelPermit.grant(player, level.dimension(), 100, PERMIT_ISSUER);
        player.teleportTo(level, to.x, to.y, to.z, yaw, player.getXRot());
    }

    /** Whether being found in a risk zone starts a sortie ({@code startOn}): zone, or auto without apoc-ark. */
    static boolean startsOnEntering() {
        return switch (RaidConfig.sortieStart()) {
            case ZONE -> true;
            case LANDING -> false;
            case AUTO -> !ApocServices.present(ArkQuery.KEY);
        };
    }

    /** A landing pod came down (apoc-ark): the sortie starts here, at the landing, unless {@code startOn} is zone. */
    @SubscribeEvent
    static void onLanding(LandingEvent event) {
        if (RaidConfig.sortieStart() == RaidConfig.SortieStart.ZONE) return;
        ServerPlayer player = event.player();
        if (!RaidConfig.sortieEnabled() && !toldOff) {
            toldOff = true;
            LOG.warn("{} came down, but no sortie starts: the extraction layer is off ([sortie] layer in apoc_raid-server.toml)", player.getScoreboardName());
        }
        if (current(player).active() || !RiskZones.contains(player.serverLevel(), event.landing())) return;
        start(player, event.landing());
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.tickCount % RaidConfig.checkIntervalTicks() == 0) check(player);
        if (player.tickCount % STAY_TICKS == 0) stay(player, STAY_TICKS);
    }

    /** How often the time a player has stayed out is counted on, in ticks. */
    static final int STAY_TICKS = 20;

    /**
     * Counts {@code ticks} more online on the player's sortie, if they are on one: past the grace they are told once, and a
     * pursuit falling due is called ({@link Pursuits}).
     *
     * @return the ticks they have stayed out now; 0 if on no sortie
     */
    public static long stay(ServerPlayer player, long ticks) {
        Sortie sortie = current(player);
        if (!sortie.active() || ticks <= 0) return 0;
        long before = sortie.online();
        long after = before + ticks;
        set(player, sortie.withOnline(after));
        StayRules rules = RaidConfig.stay();
        if (rules.graceEnds(before, after)) player.displayClientMessage(Component.translatable("apoc_raid.stay.long"), true);
        for (int i = rules.pursuitsBetween(before, after); i > 0; i--) Pursuits.call(player);
        return after;
    }

    @SubscribeEvent
    static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) check(player, false);
    }

    /** Back from the dead: the summary of the sortie they died on, if any; then a new sortie if they are in the risk zone. */
    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!event.isEndConquered()) Debriefs.sendWaiting(player);
        check(player, false);
    }

    /** Logged in: a death's summary their client has not shown yet goes again, if they are alive. */
    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Debriefs.sendWaiting(player);
        check(player, false);
    }

    /** Final death ends the dead player's sortie; a kill counts towards the killer's. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        LivingEntity dead = event.getEntity();
        if (event.getSource().getEntity() instanceof ServerPlayer killer && killer != dead && (dead instanceof Enemy || dead instanceof Player)) {
            Sortie sortie = current(killer);
            if (sortie.active()) set(killer, sortie.withKills(sortie.kills() + 1));
        }
        if (dead instanceof ServerPlayer player) {
            // A summary from an earlier death never shown is past: this death's corpse note replaces its own.
            player.removeData(FALLEN);
            died(player);
        }
    }

    /**
     * The player died for good: their sortie fails. Their intel keeps its stamp and goes where their things go. The
     * summary waits for their respawn.
     */
    public static void died(ServerPlayer player) {
        Sortie sortie = current(player);
        if (!sortie.active()) return;
        Debriefs.died(player, sortie);
        end(player, sortie, SortieLedger.Ending.DIED);
        NeoForge.EVENT_BUS.post(new SortieEvent.Fail(player, sortie.id(), SortieEvent.Reason.DIED));
    }
}
