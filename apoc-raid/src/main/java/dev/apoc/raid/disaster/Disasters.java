package dev.apoc.raid.disaster;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.body.Cold;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.event.DisasterEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.region.SurgePhase;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.RaidSounds;
import dev.apoc.raid.Worn;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.region.RegionProfile;
import dev.apoc.raid.region.RegionProfiles;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.surge.SurgeRules;
import dev.apoc.raid.surge.Surges;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * The map's disasters besides the surge (design doc: apoc-raid, M2 disasters; decision 38). One schedule for the server, in
 * the world's active time: each surge calm rolls once for a disaster, which comes within the calm and is over well before
 * the next warning, so it never meets the surge; a surge called early makes it clear at once. A disaster gathers over an eye
 * region near a player, spreads to the rings around it and draws back ({@link Storm}). Its kinds are data
 * ({@code apoc_raid/disaster}), each with the effects it has ({@link DisasterEffect}), which the director, noise heat,
 * extraction and loot ask for here. Each whole phase is posted as the lib's {@link DisasterEvent.PhaseChanged}, always in
 * order (the lib runs its function hooks), and {@code RegionQuery.disasters} reports the phase and strength at a place.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Disasters {
    private static final Logger LOG = LogUtils.getLogger();

    public static final ResourceLocation ASH_STORM = ApocRaid.id("ash_storm"), COLD_WAVE = ApocRaid.id("cold_wave"),
            ACID_RAIN = ApocRaid.id("acid_rain");
    /** How often regions reached, players' notices and the cost of the open sky are looked at, in server ticks. */
    static final int CHECK_EVERY = 20;
    /** How often the director's monsters' follow range is brought in line with where they stand. */
    static final int FOLLOW_EVERY = 40;
    static final ResourceLocation FOLLOW_RANGE = ApocRaid.id("disaster_follow_range");
    /** {@code #apoc_raid:ash_masks}: worn on the head, they keep the ash out (the ash storm's sample exposure). */
    public static final TagKey<Item> ASH_MASKS = TagKey.create(Registries.ITEM, ApocRaid.id("ash_masks"));

    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocRaid.MODID);

    /** What an ash storm leaves: in containers opened in it, and on the director's monsters killed in it. */
    public static final DeferredItem<Item> ASH_CRYSTAL = ITEMS.registerSimpleItem("ash_crystal");
    public static final DeferredHolder<SoundEvent, SoundEvent> ASH_STORM_WARNING = sound("disaster.ash_storm.warning");
    public static final DeferredHolder<SoundEvent, SoundEvent> ASH_STORM_WIND = sound("disaster.ash_storm.wind");
    public static final DeferredHolder<SoundEvent, SoundEvent> COLD_WAVE_WARNING = sound("disaster.cold_wave.warning");
    public static final DeferredHolder<SoundEvent, SoundEvent> COLD_WAVE_WIND = sound("disaster.cold_wave.wind");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACID_RAIN_WARNING = sound("disaster.acid_rain.warning");
    public static final DeferredHolder<SoundEvent, SoundEvent> ACID_RAIN_RAIN = sound("disaster.acid_rain.rain");

    public static final CodecJsonLoader<DisasterKind> LOADER = new CodecJsonLoader<>("apoc_raid/disaster", DisasterKind.CODEC) {};

    private static volatile @Nullable DisasterClock clock;

    private Disasters() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocRaid.id(name)));
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        SOUNDS.register(modBus);
        DisasterSky.register(modBus);
        modBus.addListener(Disasters::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) event.accept(ASH_CRYSTAL.get());
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    /** The kinds the data packs carry. */
    public static Map<ResourceLocation, DisasterKind> kinds() {
        return LOADER.entries();
    }

    public static Optional<DisasterKind> kind(ResourceLocation id) {
        return Optional.ofNullable(LOADER.entries().get(id));
    }

    static @Nullable DisasterClock clock(MinecraftServer server) {
        DisasterClock c = clock;
        if (c != null || !server.isSameThread()) return c;
        c = DisasterClock.of(server);
        clock = c;
        return c;
    }

    /** The schedule, for commands and tests; null before the server has started. */
    public static @Nullable DisasterClock schedule(MinecraftServer server) {
        return clock(server);
    }

    /** The disaster under way, whether or not the schedule is switched on; null if none. */
    public static @Nullable Storm current(MinecraftServer server) {
        DisasterClock c = clock(server);
        return c == null ? null : c.storm;
    }

    // ---- the schedule ----

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % FOLLOW_EVERY == 0) follow(server);
        if (tick % DisasterSky.EVERY == 0) DisasterSky.look(server);
        DisasterRules rules = RaidConfig.disasters();
        DisasterClock c = clock(server);
        if (!rules.enabled() || c == null) return; // it stands still; resume() takes the gap as a pause
        long now = Regions.now(server);
        c.resume(now);
        plan(server, c, rules, now);
        advance(server, c, now);
        if (tick % CHECK_EVERY == 0) tend(server, c, now);
    }

    /** Does at once what the next ticks would: moves the disaster along, and looks at regions and players (for tests). */
    public static void update(MinecraftServer server) {
        DisasterClock c = clock(server);
        if (c == null) return;
        long now = Regions.now(server);
        advance(server, c, now);
        tend(server, c, now);
        follow(server);
    }

    /** The calm the schedule stands in: the surge's, or one of its own while the surge is off ({@link DisasterClock#calm}). */
    private static Optional<DisasterClock.Calm> calm(MinecraftServer server, DisasterClock c, long now) {
        SurgeRules surge = RaidConfig.surge();
        Storm s = c.storm;
        long notBefore = s == null ? now : Math.max(now, s.end());
        return c.calm(now, surge.enabled(), surge.enabled() ? Surges.calm(server) : Optional.empty(),
                () -> surge.length(SurgePhase.CALM, 0, server.overworld().getRandom()), notBefore);
    }

    /** When what is under way in {@code calm} has to be over: before the next surge, so never while the surge is off. */
    private static long deadline(DisasterRules rules, DisasterClock.Calm calm) {
        return RaidConfig.surge().enabled() ? calm.end() - DisasterKind.ticks(rules.beforeSurgeMinutes()) : Long.MAX_VALUE;
    }

    /**
     * What is under way is over at least {@code beforeSurgeMinutes} before the next surge, whatever started it: one an admin
     * started late, or one pushed back by a pause of the schedule, begins clearing in time.
     */
    private static void fit(DisasterClock c, DisasterRules rules, DisasterClock.Calm calm, long now) {
        Storm s = c.storm;
        if (s != null && s.fit(deadline(rules, calm), now)) {
            c.setDirty();
            LOG.info("Disaster {} ({}): clears in time for the next surge", s.index(), s.kind());
        }
    }

    /**
     * Rolls once for each calm; brings what was planned when its time comes and a player is out to meet it; keeps what is
     * under way clear of the next surge; while a surge is on, drops the plan and makes what is under way clear.
     */
    static void plan(MinecraftServer server, DisasterClock c, DisasterRules rules, long now) {
        Optional<DisasterClock.Calm> calm = calm(server, c, now);
        if (calm.isEmpty()) {
            c.dropPlan();
            Storm s = c.storm;
            if (s != null && s.stage(now).ordinal() < Storm.Stage.EASING.ordinal()) {
                s.easeNow(now);
                c.setDirty();
                LOG.info("Disaster {} ({}): a surge is coming, it clears now", s.index(), s.kind());
            }
            return;
        }
        DisasterClock.Calm k = calm.get();
        fit(c, rules, k, now);
        RandomSource random = server.overworld().getRandom();
        if (!k.rolled()) {
            c.markRolled();
            c.dropPlan();
            if (random.nextDouble() < rules.chance()) {
                pick(random).ifPresent(id -> kind(id).flatMap(kind -> rules.window(k.start(), k.end(), kind.longestTicks())).ifPresent(w -> {
                    c.plannedKind = id;
                    c.plannedAt = Math.max(now, w.at(random.nextDouble()));
                    c.plannedLatest = w.to();
                    LOG.info("Disaster planned: {} in {} active ticks", id, c.plannedAt - now);
                }));
            }
        }
        ResourceLocation planned = c.plannedKind;
        if (planned == null) return;
        Optional<DisasterKind> kind = kind(planned);
        Optional<DisasterRules.Window> window = kind.flatMap(kd -> rules.window(k.start(), k.end(), kd.longestTicks()));
        if (window.isEmpty()) {
            c.dropPlan(); // gone from the data, or the calm was cut short
            return;
        }
        c.plannedLatest = Math.min(c.plannedLatest, window.get().to());
        if (now > c.plannedLatest) {
            LOG.info("Disaster {} not come: nobody was out for it in time", planned);
            c.dropPlan();
            return;
        }
        if (now < c.plannedAt || c.storm != null) return;
        Optional<ServerPlayer> who = eyePlayer(server, kind.get(), random);
        if (who.isEmpty()) return; // waits for someone, until its latest
        ServerPlayer player = who.get();
        RegionPos eye = RegionPos.of(player.blockPosition()).offset(random.nextInt(3) - 1, random.nextInt(3) - 1);
        c.dropPlan();
        start(server, planned, player.serverLevel(), eye);
    }

    /** A kind by the data's weights (0 never comes by itself). */
    public static Optional<ResourceLocation> pick(RandomSource random) {
        int total = 0;
        for (DisasterKind k : kinds().values()) total += Math.max(0, k.weight());
        if (total <= 0) return Optional.empty();
        int roll = random.nextInt(total);
        for (Map.Entry<ResourceLocation, DisasterKind> e : kinds().entrySet()) {
            roll -= Math.max(0, e.getValue().weight());
            if (roll < 0) return Optional.of(e.getKey());
        }
        return Optional.empty();
    }

    /** Someone out where {@code kind} comes (a dimension cut into regions), not watching as a spectator. */
    private static Optional<ServerPlayer> eyePlayer(MinecraftServer server, DisasterKind kind, RandomSource random) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isSpectator() && Regions.tracks(p.serverLevel()) && kind.comesIn(p.serverLevel().dimension().location())) out.add(p);
        }
        return out.isEmpty() ? Optional.empty() : Optional.of(out.get(random.nextInt(out.size())));
    }

    /**
     * Starts {@code id} now by an admin's hand: as {@link #start}, and it is this calm's disaster, so what was planned is
     * dropped and the calm counts as rolled for, unless {@code keepPlan} (then the plan still comes once this is over, if it
     * still fits). It clears in time for the next surge like any other.
     */
    public static CommandStart startByCommand(MinecraftServer server, ResourceLocation id, ServerLevel level, RegionPos eye,
                                              boolean keepPlan) {
        DisasterClock c = clock(server);
        Optional<DisasterKind> found = kind(id);
        if (c == null || found.isEmpty() || !Regions.tracks(level) || !found.get().comesIn(level.dimension().location())) {
            return CommandStart.refused(Component.translatable("commands.apoc_raid.disaster.not_there", id.toString()));
        }
        DisasterKind kind = found.get();
        long now = Regions.now(server);
        Optional<DisasterClock.Calm> calm = calm(server, c, now);
        if (calm.isEmpty()) return CommandStart.refused(Component.translatable("commands.apoc_raid.disaster.surge_on"));
        // Fitted to the calm before anything is said, as the schedule would fit it the next tick: one that could not
        // reach its eye before it had to clear is refused, one cut short is started and said to be.
        Storm storm = create(server, c, id, kind, level, eye, now);
        long natural = storm.end();
        long deadline = deadline(RaidConfig.disasters(), calm.get());
        storm.fit(deadline, now);
        if (!storm.reaches(0)) {
            return CommandStart.refused(Component.translatable("commands.apoc_raid.disaster.too_late", name(id),
                    Math.max(0, (deadline - now) / DisasterKind.TICKS_PER_MINUTE), Math.round(Math.ceil(kind.warning() + kind.easing()))));
        }
        launch(server, c, level, storm, kind);
        if (!keepPlan) {
            c.dropPlan();
            c.markRolled();
        }
        return new CommandStart(storm, storm.end() < natural, null);
    }

    /**
     * What an admin's start came to: the disaster begun (and whether it clears early, to be over in time for the next
     * surge), or why it was not.
     */
    public record CommandStart(@Nullable Storm storm, boolean shortened, @Nullable Component refusal) {
        static CommandStart refused(Component why) {
            return new CommandStart(null, false, why);
        }
    }

    /**
     * Starts {@code id} now with its eye at {@code eye}, in place of any under way (which is stopped first). Fails if the kind
     * is not in the data, or does not come in {@code level}.
     */
    public static Optional<Storm> start(MinecraftServer server, ResourceLocation id, ServerLevel level, RegionPos eye) {
        DisasterClock c = clock(server);
        Optional<DisasterKind> found = kind(id);
        if (c == null || found.isEmpty() || !Regions.tracks(level) || !found.get().comesIn(level.dimension().location())) return Optional.empty();
        Storm storm = create(server, c, id, found.get(), level, eye, Regions.now(server));
        launch(server, c, level, storm, found.get());
        return Optional.of(storm);
    }

    /** A disaster of {@code kind} gathering from {@code now} over {@code eye}, not yet under way: nothing is told or kept. */
    private static Storm create(MinecraftServer server, DisasterClock c, ResourceLocation id, DisasterKind kind, ServerLevel level,
                                RegionPos eye, long now) {
        RandomSource random = server.overworld().getRandom();
        Long2FloatOpenHashMap strengths = new Long2FloatOpenHashMap();
        for (int dx = -kind.reach(); dx <= kind.reach(); dx++) {
            for (int dz = -kind.reach(); dz <= kind.reach(); dz++) {
                RegionPos r = eye.offset(dx, dz);
                strengths.put(r.asLong(), kind.intensity(RegionProfiles.of(level, r).map(RegionProfile::regionType)));
            }
        }
        long active = DisasterKind.ticks(kind.activeMin() + random.nextDouble() * (kind.activeMax() - kind.activeMin()));
        return new Storm(id, level.dimension(), eye, kind.reach(), now, now + DisasterKind.ticks(kind.warning()), active,
                DisasterKind.ticks(kind.spread()), DisasterKind.ticks(kind.ramp()), DisasterKind.ticks(kind.easing()), strengths,
                random.nextFloat() * 360, c.count + 1);
    }

    /** Puts {@code storm} under way, in place of any (which is stopped first): it is kept, the players warned, the warning posted. */
    private static void launch(MinecraftServer server, DisasterClock c, ServerLevel level, Storm storm, DisasterKind kind) {
        if (c.storm != null) stop(server);
        c.count = storm.index();
        c.storm = storm;
        c.setDirty();
        warn(level, storm, kind);
        LOG.info("Disaster {} ({}): warning, eye at region {},{} in {}", storm.index(), storm.kind(), storm.eye().x(), storm.eye().z(),
                level.dimension().location());
        post(server, storm, DisasterEvent.Phase.CALM, DisasterEvent.Phase.WARNING);
    }

    /** Ends what is under way now, without what its end would do; its phases still come out in order. */
    public static boolean stop(MinecraftServer server) {
        DisasterClock c = clock(server);
        if (c == null || c.storm == null) return false;
        c.storm.stopped = true;
        c.storm.endNow();
        advance(server, c, Regions.now(server));
        return true;
    }

    /** The next phase now: the warning ends, or everything begins to clear, or it is over. */
    public static boolean next(MinecraftServer server) {
        DisasterClock c = clock(server);
        if (c == null || c.storm == null) return false;
        Storm s = c.storm;
        long now = Regions.now(server);
        switch (s.stage(now)) {
            case WARNING -> s.arriveNow(now);
            case ACTIVE -> s.easeNow(now);
            case EASING, OVER -> s.endNow();
        }
        c.setDirty();
        advance(server, c, now);
        return true;
    }

    /** Tells everyone each whole phase it has entered, in order, doing first what the end means. */
    static void advance(MinecraftServer server, DisasterClock c, long now) {
        Storm s = c.storm;
        if (s == null) return;
        Storm.Stage target = s.stage(now);
        while (s.posted.ordinal() < target.ordinal()) {
            Storm.Stage from = s.posted;
            Storm.Stage to = Storm.Stage.values()[from.ordinal() + 1];
            s.posted = to;
            c.setDirty();
            if (to == Storm.Stage.OVER) finish(server, c, s);
            LOG.info("Disaster {} ({}): {} -> {}", s.index(), s.kind(), from.phase.getSerializedName(), to.phase.getSerializedName());
            post(server, s, from.phase, to.phase);
        }
    }

    private static void finish(MinecraftServer server, DisasterClock c, Storm s) {
        ServerLevel level = server.getLevel(s.dimension());
        Optional<DisasterKind> kind = kind(s.kind());
        if (!s.stopped && level != null && s.reaches(0)
                && kind.flatMap(k -> k.effect(DisasterEffect.Region.class)).map(DisasterEffect.Region::eyeEpoch).orElse(false)) {
            Regions.refresh(level, s.eye());
        }
        c.storm = null;
        c.setDirty();
    }

    private static void post(MinecraftServer server, Storm s, DisasterEvent.Phase from, DisasterEvent.Phase to) {
        NeoForge.EVENT_BUS.post(new DisasterEvent.PhaseChanged(server, s.kind(), from, to, s.index()));
    }

    // ---- what it does, region by region and player by player ----

    /** The regions it has reached take what it leaves; players it has reached are told; the open sky costs. */
    static void tend(MinecraftServer server, DisasterClock c, long now) {
        Storm s = c.storm;
        if (s == null) return;
        ServerLevel level = server.getLevel(s.dimension());
        if (level == null) return;
        Optional<DisasterKind> kind = kind(s.kind());
        float miasma = kind.flatMap(k -> k.effect(DisasterEffect.Region.class)).map(DisasterEffect.Region::miasma).orElse(0f);
        for (long packed : s.strengths.keySet().toLongArray()) {
            RegionPos region = RegionPos.fromLong(packed);
            int ring = s.ring(region);
            if (s.arrived.contains(packed) || !s.reaches(ring) || now < s.arrival(ring)) continue;
            s.arrived.add(packed);
            c.setDirty();
            float add = miasma * s.strength(region);
            if (add > 0) Regions.add(level, region, add, 0);
        }
        if (kind.isEmpty()) return;
        Optional<DisasterEffect.Exposure> exposure = kind.get().effect(DisasterEffect.Exposure.class);
        Optional<DisasterEffect.Corrosion> corrosion = kind.get().effect(DisasterEffect.Corrosion.class);
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            Storm.Here h = s.here(player.getX(), player.getZ(), now, RegionPos.sizeBlocks());
            if (h == null || h.intensity() <= 0) continue;
            if (h.phase() == DisasterEvent.Phase.ACTIVE && s.heard.add(player.getUUID())) {
                c.setDirty();
                playWarning(player, kind.get());
            }
            if (exposure.isPresent() && exposed(player, exposure.get())) {
                double through = 1 - protection(player, exposure.get());
                if (through > 0) player.causeFoodExhaustion((float) (exposure.get().exhaustion() * h.intensity() * through * CHECK_EVERY / 20.0));
            }
            // Without body temperature it freezes only out in the open; under a roof the cold is for ClimateEvent alone.
            if (openAbove(player) && !player.isCreative()) Cold.second(player, climate(kind.get(), h.intensity(), player));
            corrosion.ifPresent(effect -> Corrosion.second(player, effect, h.intensity()));
        }
    }

    /** What a disaster of {@code kind} at {@code intensity} adds to what {@code entity} feels, in degrees Celsius: less under a roof. */
    static float climate(DisasterKind kind, float intensity, LivingEntity entity) {
        if (intensity <= 0) return 0;
        return kind.effect(DisasterEffect.Climate.class).map(c -> c.celsius() * intensity * (openAbove(entity) ? 1 : c.indoor())).orElse(0f);
    }

    /** The disaster's cold, where someone works out how warm they are (apoc-medical); the term is named for the disaster. */
    @SubscribeEvent
    static void onClimate(ClimateEvent event) {
        if (!(event.entity().level() instanceof ServerLevel level)) return;
        here(level, event.entity().getX(), event.entity().getZ()).filter(h -> h.kind() != null).ifPresent(h -> {
            float climate = climate(h.kind(), h.intensity(), event.entity());
            if (climate != 0) event.add(h.storm().kind(), climate);
        });
    }

    /** Nothing that blocks motion above the head: out in the open. */
    static boolean openAbove(LivingEntity entity) {
        BlockPos head = BlockPos.containing(entity.getEyePosition());
        return head.getY() >= entity.level().getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ());
    }

    /** Out under the open sky (nothing that blocks motion above the head), in survival. */
    static boolean exposed(ServerPlayer player, DisasterEffect.Exposure exposure) {
        return !player.isCreative() && !player.isSpectator() && exposure.exhaustion() > 0 && openAbove(player);
    }

    /**
     * How much of the exposure {@code entity} keeps out, 0–1: the best of what is on the head and on the face (apoc-gear's
     * face slot), each by {@link AshProtection} where the exposure is graded so ({@code "ash_protection": true}), else
     * all of it for what is in its protection tag.
     */
    public static double protection(LivingEntity entity, DisasterEffect.Exposure exposure) {
        double head = AshProtection.of(entity.getItemBySlot(EquipmentSlot.HEAD), exposure);
        double face = AshProtection.of(Worn.query().worn(entity).get(GearQuery.FACE), exposure);
        return Math.max(head, face);
    }

    /** The warning, to everyone within a ring of it, with where it is: a message and a distant sound. */
    private static void warn(ServerLevel level, Storm s, DisasterKind kind) {
        BlockPos centre = s.eye().center(0);
        long minutes = Math.max(1, Math.round(kind.warning()));
        Component name = name(s.kind());
        for (ServerPlayer player : level.players()) {
            RegionPos at = RegionPos.of(player.blockPosition());
            if (s.ring(at) > s.reach() + 1) continue;
            Component message = at.equals(s.eye())
                    ? Component.translatable("apoc_raid.disaster.warning.overhead", name, minutes)
                    : Component.translatable("apoc_raid.disaster.warning", name,
                    Component.translatable("apoc_raid.direction." + direction(centre.getX() - player.getX(), centre.getZ() - player.getZ())), minutes);
            player.sendSystemMessage(message);
            playWarning(player, kind);
        }
    }

    /**
     * The kind's warning sound, to this player. One only a resource pack's {@code sounds.json} names (a data pack's disaster)
     * is not in the registry: it goes as a direct sound, which the client plays by its id all the same.
     */
    private static void playWarning(ServerPlayer player, DisasterKind kind) {
        kind.sounds().warning().map(RaidSounds::event)
                .ifPresent(sound -> player.playNotifySound(sound, SoundSource.WEATHER, 1, 1));
    }

    private static final String[] DIRECTIONS = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};

    /** One of the eight directions towards {@code dx, dz} (north is towards -z). */
    public static String direction(double dx, double dz) {
        double degrees = Math.toDegrees(Math.atan2(dx, -dz));
        int i = Math.floorMod((int) Math.round(degrees / 45), 8);
        return DIRECTIONS[i];
    }

    /** A disaster's name: {@code disaster.<namespace>.<path>} in the language files. */
    public static Component name(ResourceLocation id) {
        return Component.translatableWithFallback("disaster." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.toString());
    }

    // ---- what others ask ----

    /** The disaster at a place: its kind (absent if the data dropped it), the phase there and its strength there now. */
    public record Here(Storm storm, @Nullable DisasterKind kind, DisasterEvent.Phase phase, float intensity) {
        public <T extends DisasterEffect> Optional<T> effect(Class<T> type) {
            return kind == null ? Optional.empty() : kind.effect(type);
        }
    }

    /** The disaster on at block column {@code x, z} of {@code level}, if any (none while the schedule is off). */
    public static Optional<Here> here(ServerLevel level, double x, double z) {
        if (!RaidConfig.disasters().enabled()) return Optional.empty();
        MinecraftServer server = level.getServer();
        DisasterClock c = clock(server);
        Storm s = c == null ? null : c.storm;
        if (s == null || s.dimension() != level.dimension() || !Double.isFinite(x) || !Double.isFinite(z)) return Optional.empty();
        Storm.Here h = s.here(x, z, Regions.now(server), RegionPos.sizeBlocks());
        if (h == null) return Optional.empty();
        return Optional.of(new Here(s, kind(s.kind()).orElse(null), h.phase(), h.intensity()));
    }

    /** {@code RegionQuery.disasters}: what is on at {@code pos}. */
    public static List<RegionQuery.ActiveDisaster> at(ServerLevel level, BlockPos pos) {
        return here(level, pos.getX() + 0.5, pos.getZ() + 0.5)
                .map(h -> List.of(new RegionQuery.ActiveDisaster(h.storm().kind(), h.phase(), h.intensity())))
                .orElse(List.of());
    }

    /** How far a noise at {@code x, z} carries, as a share of its loudness. */
    public static double noiseFactor(ServerLevel level, double x, double z) {
        return here(level, x, z).flatMap(h -> h.effect(DisasterEffect.Noise.class)
                .map(n -> DisasterEffect.lerp(h.intensity(), 1, n.factor()))).orElse(1.0);
    }

    /** How far a player at {@code x, z} sees the light over an extraction point (the camp's, or another's). */
    public static double beamRange(ServerLevel level, double x, double z, boolean camp, double clear) {
        return here(level, x, z).flatMap(h -> h.effect(DisasterEffect.Extraction.class)
                .flatMap(e -> camp ? e.campBeam() : e.beam())
                .map(range -> DisasterEffect.lerp(h.intensity(), clear, range))).orElse(clear);
    }

    /** A signal flare's wait at {@code x, z}, as a multiple of the usual. */
    public static double signalFactor(ServerLevel level, double x, double z) {
        return here(level, x, z).flatMap(h -> h.effect(DisasterEffect.Extraction.class)
                .map(e -> DisasterEffect.lerp(h.intensity(), 1, e.signalFactor()))).orElse(1.0);
    }

    /** The director's effect and the strength at {@code x, z}, if a disaster with one is on there. */
    public static Optional<Applied<DisasterEffect.Director>> director(ServerLevel level, double x, double z) {
        return here(level, x, z).flatMap(h -> h.intensity() <= 0 ? Optional.empty()
                : h.effect(DisasterEffect.Director.class).map(d -> new Applied<>(d, h.intensity())));
    }

    /** An effect and how strong the disaster is where it is asked about. */
    public record Applied<T extends DisasterEffect>(T effect, float intensity) {}

    // ---- the director's monsters ----

    /** Their follow range, shortened where a disaster says so and back to normal elsewhere. */
    static void follow(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            for (Mob mob : List.copyOf(DirectorIndex.in(level.dimension()))) {
                AttributeInstance range = mob.getAttribute(Attributes.FOLLOW_RANGE);
                if (range == null) continue;
                double want = director(level, mob.getX(), mob.getZ())
                        .map(a -> DisasterEffect.lerp(a.intensity(), 1, a.effect().followRange())).orElse(1.0) - 1;
                AttributeModifier had = range.getModifier(FOLLOW_RANGE);
                if (Math.abs(want) < 1e-3) {
                    if (had != null) range.removeModifier(FOLLOW_RANGE);
                } else if (had == null || Math.abs(had.amount() - want) > 0.02) {
                    range.addOrUpdateTransientModifier(new AttributeModifier(FOLLOW_RANGE, want, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
            }
        }
    }

    /** A director monster a player killed in a disaster may drop what the disaster leaves. */
    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level) || !event.isRecentlyHit()
                || !DirectorIndex.isDirectors(mob)) {
            return;
        }
        here(level, mob.getX(), mob.getZ()).ifPresent(h -> h.effect(DisasterEffect.Drops.class).ifPresent(d -> {
            if (h.intensity() <= 0 || h.intensity() < d.minIntensity() || mob.getRandom().nextDouble() >= d.chance()) return;
            event.getDrops().add(new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), new ItemStack(d.item())));
        }));
    }

    // ---- the server ----

    @SubscribeEvent
    static void onServerStarted(ServerStartedEvent event) {
        clock(event.getServer());
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        clock = null;
    }

    /**
     * For tests: one tick of the schedule now (a new calm's roll, a plan coming due, a surge making what is on clear),
     * whatever the server's own ticks are doing.
     */
    public static void runSchedule(MinecraftServer server) {
        DisasterClock c = clock(server);
        DisasterRules rules = RaidConfig.disasters();
        if (c == null || !rules.enabled()) return;
        long now = Regions.now(server);
        c.resume(now);
        plan(server, c, rules, now);
        advance(server, c, now);
    }

    /** For tests: {@code kind} is planned to come now, in the calm already rolled for. */
    public static void planNow(MinecraftServer server, ResourceLocation kind) {
        DisasterClock c = clock(server);
        if (c == null) return;
        c.plannedKind = kind;
        c.plannedAt = Regions.now(server);
        c.plannedLatest = Long.MAX_VALUE;
        c.setDirty();
    }

    /** For tests: makes {@code ticks} of the disaster's time pass at once. */
    public static void elapse(MinecraftServer server, long ticks) {
        DisasterClock c = clock(server);
        if (c == null || c.storm == null) return;
        c.storm.shift(-ticks);
        c.setDirty();
    }

    /** A strength as a percentage, for commands. */
    public static int percent(float intensity) {
        return Mth.clamp(Math.round(intensity * 100), 0, 100);
    }
}
