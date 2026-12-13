package dev.apoc.ark.raid;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.HullModule;
import dev.apoc.ark.ship.HullModules;
import dev.apoc.ark.voyage.Voyages;
import dev.apoc.lib.service.RegionQuery;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * Air raids on the ark (design: ark, hull modules and air raids). While the ark is moored (not under way), pressure
 * builds up: {@code [raids] pressureMinutes} over a calm tier-1 region, faster for each tier above (a quarter each),
 * for miasma (up to twice at 100), for depletion (up to half again at 100), and twice as fast in a surge; it reads the
 * region under the anchor ({@code RegionQuery}, neutral without apoc-raid). When it is full:
 *
 * <ul>
 *   <li>With somebody aboard (alive, not a spectator, in the hull's dimension), everyone online is warned, and those
 *   aboard hear a horn and see a bar counting down; {@code warningSecondsMin} to {@code warningSecondsMax} later the
 *   raid comes, if somebody is still aboard (otherwise it waits again, the pressure still full). Raiders
 *   ({@link Raider}) come in round the hull, a few more over harder regions, the pressure goes back to 0, and the bar
 *   counts them. The raid is over when none is left, or after {@code raidMinutes}, when those still alive fly off.</li>
 *   <li>With nobody aboard, or on peaceful (no monsters), no raid comes: a module, picked at random among those above {@code corrodeFloor}, wears down
 *   a point every {@code corrodeEveryMinutes} instead, so a server nobody is on never puts the ark out of action.</li>
 * </ul>
 *
 * Raiders are counted by id, from before they join; one that is not on the raid's list (a raider made by hand, or loaded
 * after its raid is over) is refused as it joins. Each dive at a module takes {@code diveDamage} off it, at most {@code maxDamagePerRaid} a raid for each. Kept with
 * the world ({@code data/apoc_ark_raids.dat}); a raid under way goes on after a restart.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class ArkRaids extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "apoc_ark_raids";
    private static final Factory<ArkRaids> FACTORY = new Factory<>(ArkRaids::new, ArkRaids::load, null);

    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocArk.MODID);
    public static final Supplier<EntityType<Raider>> RAIDER = TYPES.register("raider", () -> EntityType.Builder.<Raider>of(Raider::new, MobCategory.MONSTER)
            .sized(0.9f, 0.5f).eyeHeight(0.175f).clientTrackingRange(16).build("apoc_ark:raider"));

    /** Where things stand. */
    public enum Phase { CALM, WARNING, RAID }

    private double pressure;
    private Phase phase = Phase.CALM;
    /** The game time the warning or the raid ends at. */
    private long ends;
    private int number, raiders;
    private long nextWearing;
    private final Map<HullModule, Integer> taken = new EnumMap<>(HullModule.class);
    /**
     * The raid's raiders still about, by id: one leaves this when it is killed or discarded, not when its chunk unloads,
     * so raiders out of reach (where nothing ticks) still count.
     */
    private final Set<UUID> left = new HashSet<>();

    private static @Nullable ServerBossEvent bar;

    private ArkRaids() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(ArkRaids::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(RAIDER.get(), Raider.attributes().build());
    }

    public static ArkRaids get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Phase phase() {
        return phase;
    }

    /** The pressure, in ticks of the {@code pressureMinutes} it takes. */
    public double pressure() {
        return pressure;
    }

    /** The raid now or last: raiders belong to it by this number. */
    public int number() {
        return number;
    }

    /** Game ticks until the warning or the raid ends; 0 when calm. */
    public long left(MinecraftServer server) {
        return phase == Phase.CALM ? 0 : Math.max(0, ends - now(server));
    }

    /** How many of the raid's raiders are still about. */
    public int raidersLeft() {
        return left.size();
    }

    /** A raider of raid {@code raid} was killed or discarded. */
    static void gone(MinecraftServer server, int raid, UUID raider) {
        ArkRaids raids = get(server);
        if (raids.number == raid && raids.left.remove(raider)) raids.setDirty();
    }

    /** What the raid has taken off {@code module} so far. */
    public int taken(HullModule module) {
        return taken.getOrDefault(module, 0);
    }

    private static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    // ---- For the raiders.

    /** Whether raid {@code number} is under way. */
    public static boolean raiding(MinecraftServer server, int number) {
        ArkRaids raids = get(server);
        return raids.phase == Phase.RAID && raids.number == number;
    }

    /** Over the hull's middle, above everything on it: what raiders circle round. Empty without a hull. */
    public static Optional<Vec3> over(MinecraftServer server) {
        ArkState state = ArkState.get(server);
        if (!state.placedIn(ArkDimension.key())) return Optional.empty();
        return state.box().map(b -> new Vec3(b.getCenter().getX() + 0.5, b.maxY() + 4, b.getCenter().getZ() + 0.5));
    }

    /**
     * What a dive at {@code module} aims at: the top of what stands over its room (its roof), or over the hull's middle
     * for the engine. Empty if the hull has not that room, or the place is not loaded.
     */
    public static Optional<Vec3> target(ServerLevel level, HullModule module) {
        ArkState state = ArkState.get(level.getServer());
        if (!level.dimension().equals(ArkDimension.key()) || !state.placedIn(level.dimension())) return Optional.empty();
        Optional<BlockPos> at = module.room().isPresent()
                ? state.spot(module.room().get()).map(ArkState.Spot::pos)
                : state.box().map(BoundingBox::getCenter);
        return at.filter(level::isLoaded).map(p -> {
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ());
            return new Vec3(p.getX() + 0.5, top + 0.5, p.getZ() + 0.5);
        });
    }

    /** Whether a dive at {@code module} would take anything off it now. */
    public static boolean mayStrike(MinecraftServer server, HullModule module) {
        ArkRaids raids = get(server);
        return raids.phase == Phase.RAID && raids.taken(module) < ArkConfig.raids().maxDamagePerRaid() && HullModules.get(server).condition(module) > 0;
    }

    /** A raider hit {@code module} at {@code at}: it takes its dive's damage, up to the raid's limit; those aboard see it. */
    public static void strike(ServerLevel level, HullModule module, Vec3 at) {
        MinecraftServer server = level.getServer();
        ArkRaids raids = get(server);
        level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y, at.z, 3, 0.6, 0.3, 0.6, 0);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.5f, 0.9f + level.random.nextFloat() * 0.2f);
        if (!mayStrike(server, module)) return;
        ArkConfig.Raids config = ArkConfig.raids();
        int amount = Math.min(config.diveDamage(), config.maxDamagePerRaid() - raids.taken(module));
        if (amount <= 0) return;
        raids.taken.merge(module, amount, Integer::sum);
        raids.setDirty();
        int now = HullModules.change(server, module, -amount, null);
        Component hit = Component.translatable("apoc_ark.raid.hit", module.displayName(), now).withStyle(ChatFormatting.RED);
        for (ServerPlayer p : aboard(server)) p.displayClientMessage(hit, true);
    }

    /** Who is aboard: alive, not spectating, in the hull's dimension. */
    public static List<ServerPlayer> aboard(MinecraftServer server) {
        ServerLevel ark = ArkDimension.level(server);
        return ark == null ? List.of() : ark.getPlayers(p -> p.isAlive() && !p.isSpectator());
    }

    // ---- The clock.

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        get(server).second(server);
    }

    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        bar = null;
    }

    /**
     * A raider joins the world (made or loaded) only as one of the raid under way, in the hull's dimension: one loaded
     * after its raid is over is gone at once, before anything (an AA gun, say) can kill it for its drop.
     */
    @SubscribeEvent
    static void join(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Raider raider) || !(event.getLevel() instanceof ServerLevel level)) return;
        ArkRaids raids = get(level.getServer());
        if (!level.dimension().equals(ArkDimension.key()) || raids.phase != Phase.RAID || raids.number != raider.raid()
                || !raids.left.contains(raider.getUUID())) {
            event.setCanceled(true);
        }
    }

    /** A second of the clock: the pressure, the warning, the raid. */
    void second(MinecraftServer server) {
        ArkConfig.Raids config = ArkConfig.raids();
        ServerLevel ark = ArkDimension.level(server);
        if (!config.enabled() || ark == null || !ArkState.get(server).placedIn(ArkDimension.key())) {
            if (phase != Phase.CALM) end(server, null);
            showBar(server, List.of());
            return;
        }
        long now = now(server);
        List<ServerPlayer> aboard = aboard(server);
        switch (phase) {
            case CALM -> {
                if (!Voyages.underWay(server)) {
                    pressure = Math.min(config.pressureTicks(), pressure + 20 * rate(server));
                    setDirty();
                }
                if (pressure < config.pressureTicks()) break;
                // On peaceful there are no monsters to come, as with nobody aboard.
                if (!aboard.isEmpty() && server.getWorldData().getDifficulty() != Difficulty.PEACEFUL) {
                    warn(server, config.warningTicksMin() + ark.random.nextInt(config.warningTicksMax() - config.warningTicksMin() + 1));
                } else if (config.corrodeEveryTicks() > 0 && now >= nextWearing) {
                    wearDown(server, ark.random);
                    nextWearing = now + config.corrodeEveryTicks();
                    setDirty();
                }
            }
            case WARNING -> {
                if (now < ends) break;
                if (aboard.isEmpty() || server.getWorldData().getDifficulty() == Difficulty.PEACEFUL) {
                    // Nobody to meet it: it waits, the pressure still full.
                    phase = Phase.CALM;
                    setDirty();
                    LOG.info("The air raid on the ark waits: nobody is aboard");
                } else {
                    start(server);
                }
            }
            case RAID -> {
                if (left.isEmpty()) end(server, Component.translatable("apoc_ark.raid.repelled").withStyle(ChatFormatting.GREEN));
                else if (now >= ends) end(server, Component.translatable("apoc_ark.raid.over"));
            }
        }
        showBar(server, aboard);
    }

    /**
     * How fast the pressure builds over where the ark is moored: 1 over a calm tier-1 region with no miasma or depletion.
     */
    public static double rate(MinecraftServer server) {
        Optional<LandingArea> area = LandingArea.current(server);
        if (area.isEmpty()) return 1;
        ServerLevel surface = server.getLevel(area.get().surface());
        if (surface == null) return 1;
        RegionQuery.Info info = RegionQuery.get().at(surface, new BlockPos(area.get().centerX(), surface.getSeaLevel(), area.get().centerZ()));
        return rate(info);
    }

    /** The rate for a region as {@code info} says it is. */
    public static double rate(RegionQuery.Info info) {
        double r = 1 + 0.25 * Math.max(0, info.tier() - 1);
        r *= 1 + Mth.clamp(info.miasma(), 0, 100) / 100.0;
        r *= 1 + Mth.clamp(info.depletion(), 0, 100) / 200.0;
        if (info.surge() != dev.apoc.lib.region.SurgePhase.CALM) r *= 2;
        return r;
    }

    /** The warning: a raid in {@code ticks}. */
    public void warn(MinecraftServer server, int ticks) {
        phase = Phase.WARNING;
        ends = now(server) + Math.max(1, ticks);
        setDirty();
        LOG.info("Air raid warning on the ark: the raid comes in {} s", ticks / 20);
        broadcast(server, Component.translatable("apoc_ark.raid.warning", Math.max(1, ticks / 20)).withStyle(ChatFormatting.GOLD));
        for (ServerPlayer p : aboard(server)) {
            p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4, 1);
        }
    }

    /** The raid comes now: raiders round the hull, the pressure back to 0. */
    public void start(MinecraftServer server) {
        ServerLevel ark = ArkDimension.level(server);
        Optional<Vec3> middle = over(server);
        if (ark == null || middle.isEmpty()) return;
        ArkConfig.Raids config = ArkConfig.raids();
        number++;
        phase = Phase.RAID;
        ends = now(server) + config.raidTicks();
        pressure = 0;
        taken.clear();
        left.clear();
        int tier = tier(server);
        raiders = Mth.clamp(config.raidersMin() + tier - 1, 1, config.raidersMax());
        RandomSource random = ark.random;
        List<ServerPlayer> aboard = aboard(server);
        for (int i = 0; i < raiders; i++) {
            Raider raider = RAIDER.get().create(ark);
            if (raider == null) continue;
            double angle = random.nextDouble() * Math.PI * 2, far = 40 + random.nextDouble() * 16;
            Vec3 at = middle.get().add(Math.cos(angle) * far, 12 + random.nextDouble() * 8, Math.sin(angle) * far);
            // Out where nothing ticks it would not be there to fight: over somebody aboard instead.
            if (!ark.isPositionEntityTicking(BlockPos.containing(at)) && !aboard.isEmpty()) {
                Vec3 over = aboard.get(random.nextInt(aboard.size())).position();
                at = over.add(random.nextDouble() * 16 - 8, 16 + random.nextDouble() * 8, random.nextDouble() * 16 - 8);
            }
            raider.moveTo(at.x, at.y, at.z, (float) (angle * Mth.RAD_TO_DEG), 0);
            raider.joinRaid(number);
            // On the list before it joins: joining checks it is there.
            left.add(raider.getUUID());
            if (!ark.addFreshEntity(raider)) left.remove(raider.getUUID());
        }
        raiders = left.size();
        setDirty();
        LOG.info("Air raid {} on the ark: {} raiders", number, raiders);
        broadcast(server, Component.translatable("apoc_ark.raid.started", raiders).withStyle(ChatFormatting.RED));
        for (ServerPlayer p : aboard(server)) p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 4, 0.8f);
    }

    /** The warning or raid is over ({@code why} told to everyone, if anything): raiders still alive fly off. */
    public void end(MinecraftServer server, @Nullable Component why) {
        ServerLevel ark = ArkDimension.level(server);
        if (phase == Phase.RAID) LOG.info("Air raid {} on the ark is over; it took {}", number, taken);
        // Calm first: the raiders discarded here (and any that load later) find no raid of theirs.
        phase = Phase.CALM;
        if (ark != null) alive(ark).forEach(Raider::discard);
        left.clear();
        ends = 0;
        setDirty();
        if (why != null) broadcast(server, why);
    }

    /** The raiders of the raid under way, among the loaded. */
    public List<Raider> alive(ServerLevel ark) {
        List<Raider> list = new ArrayList<>();
        for (Raider r : ark.getEntities(RAIDER.get(), r -> r.isAlive() && r.raid() == number)) list.add(r);
        return list;
    }

    /** A module above {@code corrodeFloor}, picked at random, wears down a point. */
    void wearDown(MinecraftServer server, RandomSource random) {
        // Never into being out of action, whatever the floor is set to.
        int floor = Math.max(ArkConfig.raids().corrodeFloor(), ArkConfig.modules().disabledBelow());
        HullModules modules = HullModules.get(server);
        List<HullModule> worn = new ArrayList<>();
        for (HullModule m : HullModule.values()) {
            if (modules.condition(m) > floor) worn.add(m);
        }
        if (worn.isEmpty()) return;
        HullModule m = worn.get(random.nextInt(worn.size()));
        HullModules.change(server, m, -1, null);
    }

    /** Sets the pressure, in ticks, kept within 0 and full. */
    public void setPressure(double ticks) {
        pressure = Mth.clamp(ticks, 0, ArkConfig.raids().pressureTicks());
        setDirty();
    }

    private static int tier(MinecraftServer server) {
        Optional<LandingArea> area = LandingArea.current(server);
        ServerLevel surface = area.map(a -> server.getLevel(a.surface())).orElse(null);
        if (surface == null) return 1;
        return RegionQuery.get().at(surface, new BlockPos(area.get().centerX(), surface.getSeaLevel(), area.get().centerZ())).tier();
    }

    private static void broadcast(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    /** The bar over those aboard: the warning counting down, or the raiders left. Nobody sees it when calm. */
    private void showBar(MinecraftServer server, List<ServerPlayer> aboard) {
        if (phase == Phase.CALM) {
            if (bar != null) bar.removeAllPlayers();
            return;
        }
        if (bar == null) bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
        if (phase == Phase.WARNING) {
            long left = left(server);
            bar.setColor(BossEvent.BossBarColor.YELLOW);
            bar.setName(Component.translatable("apoc_ark.raid.bar.warning", (left + 19) / 20));
            bar.setProgress(Mth.clamp(left / (float) Math.max(1, ArkConfig.raids().warningTicksMax()), 0, 1));
        } else {
            int alive = left.size();
            bar.setColor(BossEvent.BossBarColor.RED);
            bar.setName(Component.translatable("apoc_ark.raid.bar.raid", alive));
            bar.setProgress(Mth.clamp(alive / (float) Math.max(1, raiders), 0, 1));
        }
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) {
            if (!aboard.contains(p)) bar.removePlayer(p);
        }
        for (ServerPlayer p : aboard) bar.addPlayer(p);
    }

    /** For GameTests: calm, no pressure, no raid; raiders gone. */
    public void resetForTests(MinecraftServer server) {
        end(server, null);
        pressure = 0;
        nextWearing = 0;
        taken.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putDouble("pressure", pressure);
        tag.putString("phase", phase.name());
        tag.putLong("ends", ends);
        tag.putInt("number", number);
        tag.putInt("raiders", raiders);
        tag.putLong("next_wearing", nextWearing);
        CompoundTag t = new CompoundTag();
        taken.forEach((m, v) -> t.putInt(m.serializedName(), v));
        tag.put("taken", t);
        ListTag ids = new ListTag();
        left.forEach(id -> ids.add(NbtUtils.createUUID(id)));
        tag.put("left", ids);
        return tag;
    }

    public static ArkRaids load(CompoundTag tag, HolderLookup.Provider registries) {
        ArkRaids raids = new ArkRaids();
        raids.pressure = Math.max(0, tag.getDouble("pressure"));
        try {
            raids.phase = Phase.valueOf(tag.getString("phase"));
        } catch (IllegalArgumentException e) {
            raids.phase = Phase.CALM;
        }
        raids.ends = tag.getLong("ends");
        raids.number = tag.getInt("number");
        raids.raiders = tag.getInt("raiders");
        raids.nextWearing = tag.getLong("next_wearing");
        CompoundTag t = tag.getCompound("taken");
        for (String key : t.getAllKeys()) HullModule.byName(key).ifPresent(m -> raids.taken.put(m, t.getInt(key)));
        ListTag ids = tag.getList("left", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < ids.size(); i++) raids.left.add(NbtUtils.loadUUID(ids.get(i)));
        return raids;
    }
}
