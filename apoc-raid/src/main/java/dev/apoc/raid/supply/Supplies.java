package dev.apoc.raid.supply;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.fx.SmokeColumns;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.director.SpawnSquads;
import dev.apoc.raid.director.Waves;
import dev.apoc.raid.loot.LootByValue;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.sortie.Sorties;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.slf4j.Logger;

/**
 * Supply drops (design doc: apoc-raid, supply drops): the ark's pods, which its flares call for ({@link #fireArkFlare},
 * {@link SupplyKit}), and survivors' supplies, which come by themselves ({@link DropSchedule})
 * or to a survivors' flare. A plane is heard, a crate comes down under a parachute, loud enough to draw the infected, and
 * red smoke stands over it until it is opened. Left alone, bandits come to it, and later have emptied it.
 *
 * <p>Each drop is a record of its own ({@link Drop}), looked at once a second whether or not its chunk is loaded; what it
 * says is put into the world (the squad, the crate's emptiness) once the chunk is. A refresh of the map ends them all.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Supplies {
    private static final Logger LOG = LogUtils.getLogger();
    /** The cause of a crate's landing, and of the wave it calls. */
    public static final ResourceLocation LANDED = ApocRaid.id("supply_drop");
    public static final ResourceLocation FIRE_FLARE = ApocRaid.id("fire_survivor_flare");
    /** The cause of an ark pod's landing. */
    public static final ResourceLocation POD_LANDED = ApocRaid.id("supply_pod");
    public static final ResourceLocation FIRE_ARK_FLARE = ApocRaid.id("fire_supply_flare");
    /** The spawn pool the bandits by a crate are from; without it, or its mobs, none come. */
    public static final ResourceLocation GUARDS = ApocRaid.id("supply_guards");
    /** Drops on the ground are looked at this often (ticks); those in the air every tick. */
    private static final int EVERY = 20;
    /** The chunk a crate comes down into is kept loaded: this long after it was last asked for. */
    private static final TicketType<ChunkPos> TICKET = TicketType.create("apoc_raid_supply", Comparator.comparingLong(ChunkPos::toLong), 100);
    /** How far from the crate its squad stands, each way. */
    private static final int BY_IT = 6;
    /** Longer than this over its time in the air, a crate is put down by hand. */
    private static final int LATE = 200;
    private static final int SMOKE = 0xB8281F;
    private static final float SMOKE_RADIUS = 9;
    private static final int WHITE_SMOKE = 0xDADDE0;
    private static final float POD_SMOKE_RADIUS = 5;
    /** The smoke where an ark flare was fired. */
    private static final float FLARE_SMOKE_HEIGHT = 24, FLARE_SMOKE_RADIUS = 3;

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocRaid.MODID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocRaid.MODID);

    public static final Supplier<EntityType<SupplyCrate>> CRATE = ENTITIES.register("supply_crate",
            () -> EntityType.Builder.<SupplyCrate>of(SupplyCrate::new, MobCategory.MISC)
                    .sized(1.5f, 1.25f).clientTrackingRange(16).updateInterval(20).fireImmune().build("supply_crate"));
    public static final DeferredItem<SurvivorFlareItem> SURVIVOR_FLARE = ITEMS.registerItem("survivor_flare", SurvivorFlareItem::new,
            new Item.Properties().stacksTo(4).rarity(Rarity.RARE));
    /** The ark's flares, from the least to the most. */
    public static final List<DeferredItem<SupplyFlareItem>> ARK_FLARES = List.of(arkFlare("green", Rarity.UNCOMMON), arkFlare("blue", Rarity.RARE),
            arkFlare("gold", Rarity.EPIC));
    public static final DeferredHolder<SoundEvent, SoundEvent> PLANE = sound("supply.plane");
    public static final DeferredHolder<SoundEvent, SoundEvent> LAND = sound("supply.land");
    public static final DeferredHolder<SoundEvent, SoundEvent> OPEN = sound("supply.open");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_FALL = sound("supply.pod_fall");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_LAND = sound("supply.pod_land");
    public static final DeferredHolder<SoundEvent, SoundEvent> POD_OPEN = sound("supply.pod_open");
    /** On the bandits by a crate: its drop's number. Saved with them. */
    public static final Supplier<AttachmentType<Integer>> GUARD = ATTACHMENTS.register("supply_guard",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build());

    /** For the GameTests: nothing comes by itself while they run, and the bandits are of a pool of theirs. */
    public static boolean paused;
    public static ResourceLocation guards = GUARDS;

    private Supplies() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocRaid.id(name)));
    }

    private static DeferredItem<SupplyFlareItem> arkFlare(String kit, Rarity rarity) {
        return ITEMS.registerItem("supply_flare_" + kit, properties -> new SupplyFlareItem(ApocRaid.id(kit), properties), new Item.Properties().stacksTo(4).rarity(rarity));
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        SOUNDS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(Flyover::register);
        modBus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() != CreativeModeTabs.TOOLS_AND_UTILITIES) return;
            ARK_FLARES.forEach(flare -> event.accept(flare.get()));
            event.accept(SURVIVOR_FLARE.get());
        });
    }

    // ---- when

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        SupplyRules rules = RaidConfig.supplies();
        if (server.getTickCount() % EVERY == 0) {
            refresh(server, all, rules);
            if (rules.scheduled() && !paused) roll(server, all, rules);
            for (Drop drop : all.all()) advance(server, all, drop, rules);
        } else if (all.any(d -> d.phase() != Drop.Phase.LANDED)) {
            for (Drop drop : all.all()) if (drop.phase() != Drop.Phase.LANDED) advance(server, all, drop, rules);
        }
    }

    /** Begins a new round if the map has been refreshed: what the last one left is gone, but for what was called for and is still to come down. */
    public static void refresh(MinecraftServer server, SupplyDrops all, SupplyRules rules) {
        if (!all.schedule().look(Regions.now(server), Regions.surgeEpochs(server), RaidConfig.surge().enabled(), rules, server.overworld().getRandom())) return;
        all.setDirty();
        for (Drop drop : all.all()) {
            if (drop.round() == all.schedule().round()) continue;
            if (drop.called() && drop.phase() != Drop.Phase.LANDED) drop.carryInto(all.schedule().round());
            else end(server, all, drop);
        }
    }

    /** Makes the roll that is due, if anybody is outside: one at a time, so two crates do not come down together. */
    public static Optional<Drop> roll(MinecraftServer server, SupplyDrops all, SupplyRules rules) {
        OptionalInt due = all.schedule().due(Regions.now(server));
        if (due.isEmpty() || all.any(d -> d.kind() == SupplyCrate.Kind.SURVIVORS && d.phase() != Drop.Phase.LANDED)) return Optional.empty();
        List<ServerPlayer> outside = outside(server);
        if (outside.isEmpty()) return Optional.empty();
        RandomSource random = server.overworld().getRandom();
        all.setDirty();
        if (!all.schedule().roll(due.getAsInt(), rules, random)) return Optional.empty();
        return send(server, all, around(outside.get(random.nextInt(outside.size())), rules), Optional.empty(), random);
    }

    /** Those a drop may be for, where the map has regions, so in no instance: on a sortie; without sorties, anywhere it is not safe. */
    public static List<ServerPlayer> outside(MinecraftServer server) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive() || p.isSpectator() || !Regions.tracks(p.serverLevel())) continue;
            if (RaidConfig.sortieEnabled() ? Sorties.current(p).active() : !SpawnSquads.keptFree(p.serverLevel(), p.blockPosition())) out.add(p);
        }
        return out;
    }

    // ---- where

    /** The square a drop comes down in: its middle, and how far from it, along x and along z. */
    public record Area(ServerLevel level, BlockPos centre, int reach) {}

    /** Round the ark's anchorage, where its pods come down too; without one, or for someone in another dimension, round them. */
    public static Area area(ServerLevel level, BlockPos one, SupplyRules rules) {
        Optional<GlobalPos> anchorage = ArkQuery.get().anchorage(level.getServer()).filter(at -> at.dimension().equals(level.dimension()));
        return new Area(level, anchorage.map(GlobalPos::pos).orElse(one), rules.siteRadius());
    }

    private static Area around(ServerPlayer player, SupplyRules rules) {
        return area(player.serverLevel(), player.blockPosition(), rules);
    }

    /** Sends a crate to somewhere in {@code area}; of {@code theme}, or of one drawn. Empty if there are no themes. */
    public static Optional<Drop> send(MinecraftServer server, SupplyDrops all, Area area, Optional<ResourceLocation> theme, RandomSource random) {
        Optional<ResourceLocation> what = theme.or(() -> SupplyTheme.pick(random));
        return what.map(t -> all.add(SupplyCrate.Kind.SURVIVORS, area.level().dimension(), area.centre(), area.reach(), t));
    }

    /**
     * Fires a survivors' flare for {@code player}: only outside ({@link #outside}), under open sky, and if no mod refuses
     * {@code apoc_raid:fire_survivor_flare}. A crate comes down nearby.
     *
     * @return whether it fired (the caller uses the flare up)
     */
    public static boolean fireFlare(ServerPlayer player) {
        if (!mayFire(player, FIRE_FLARE)) return false;
        MinecraftServer server = player.server;
        ServerLevel level = player.serverLevel();
        SupplyRules rules = RaidConfig.supplies();
        SupplyDrops all = SupplyDrops.of(server);
        refresh(server, all, rules);
        Optional<Drop> sent = send(server, all, new Area(level, player.blockPosition(), rules.flareRadius()), Optional.empty(), level.getRandom());
        if (sent.isEmpty()) return false;
        sent.get().call();
        NoiseEvent.post(level, player.position(), (float) rules.flareLoudness(), FIRE_FLARE, player);
        launch(level, player.getEyePosition(), 0xFF4A20, 0xFFC060);
        tell(player, "fired");
        return true;
    }

    /** Whether {@code player} may fire a flare now; tells them if not. */
    private static boolean mayFire(ServerPlayer player, ResourceLocation what) {
        if (!outside(player.server).contains(player)) {
            tell(player, Regions.tracks(player.serverLevel()) ? "no_sortie" : "not_here");
            return false;
        }
        PlayerActionEvent action = PlayerActionEvent.check(player, what);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return false;
        }
        if (openSky(player)) return true;
        tell(player, "no_sky");
        return false;
    }

    /**
     * Fires one of the ark's flares for {@code player}, under the same rules ({@code apoc_raid:fire_supply_flare}): a pod
     * with {@code kit} comes down nearby, packed for their squad by what each of them carries now.
     *
     * @return whether it fired (the caller uses the flare up)
     */
    public static boolean fireArkFlare(ServerPlayer player, ResourceLocation kit) {
        SupplyKit of = SupplyKit.LOADER.entries().get(kit);
        if (of == null || !mayFire(player, FIRE_ARK_FLARE)) return false;
        ServerLevel level = player.serverLevel();
        PodRules rules = RaidConfig.pods();
        callPod(player, kit, of, rules);
        NoiseEvent.post(level, player.position(), (float) rules.flareLoudness(), FIRE_ARK_FLARE, player);
        launch(level, player.getEyePosition(), of.colour().getValue(), 0xFFFFFF);
        markFlare(level, player.position(), of, rules);
        tell(player, "ark_fired");
        return true;
    }

    /** The smoke in the kit's colour where its flare was fired, until its pod is down. */
    public static void markFlare(ServerLevel level, Vec3 at, SupplyKit kit, PodRules rules) {
        long now = level.getGameTime();
        SmokeColumns.light(level, at, FLARE_SMOKE_HEIGHT, FLARE_SMOKE_RADIUS, kit.colour().getValue(), now, now + Math.round(20 * rules.delaySeconds()));
    }

    /** Has a pod with {@code kit} sent to {@code player}, for their squad. */
    public static Drop callPod(ServerPlayer player, ResourceLocation kit, SupplyKit of, PodRules rules) {
        SupplyDrops all = SupplyDrops.of(player.server);
        refresh(player.server, all, RaidConfig.supplies());
        Drop drop = all.add(SupplyCrate.Kind.ARK, player.level().dimension(), player.blockPosition(), rules.radius(), kit);
        drop.call();
        drop.cargo().addAll(of.pack(SupplyAmmo.squad(player), rules.spread(), player.getRandom(), drop.manifest));
        all.setDirty();
        return drop;
    }

    /** What is in one of {@code kind}, in words. */
    public static Component contentsName(SupplyCrate.Kind kind, ResourceLocation id) {
        return kind == SupplyCrate.Kind.ARK ? SupplyKit.name(id) : SupplyTheme.name(id);
    }

    /** Nothing that stops movement over their head (the heightmap, not sky light, which updates late). */
    static boolean openSky(ServerPlayer player) {
        BlockPos head = BlockPos.containing(player.getEyePosition());
        return head.getY() >= player.level().getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ());
    }

    static void launch(ServerLevel level, Vec3 at, int colour, int fade) {
        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new Fireworks(3, List.of(
                new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL, IntList.of(colour), IntList.of(fade), true, false))));
        level.addFreshEntity(new FireworkRocketEntity(level, at.x, at.y, at.z, rocket));
    }

    private static void tell(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("apoc_raid.supply.flare." + key), true);
    }

    // ---- on its way

    /** One look at {@code drop}. */
    public static void advance(MinecraftServer server, SupplyDrops all, Drop drop, SupplyRules rules) {
        ServerLevel level = server.getLevel(drop.dimension());
        if (level == null) return;
        long now = Regions.now(server);
        switch (drop.phase()) {
            case SEEKING -> seek(level, all, drop, rules, now);
            case INBOUND -> {
                hold(level, new ChunkPos(drop.pos()));
                if (now < drop.until() || !running(level, drop.pos())) return;
                release(level, drop, rules, now);
                all.setDirty();
            }
            case FALLING -> {
                hold(level, new ChunkPos(drop.pos()));
                if (now >= drop.until() && running(level, drop.pos())) putDown(level, all, drop, rules);
            }
            case LANDED -> tend(level, all, drop, rules, now);
        }
    }

    /** Whether the chunk at {@code pos} runs, with what was saved in it: a crate not to be found there is not anywhere. */
    private static boolean running(ServerLevel level, BlockPos pos) {
        return level.isPositionEntityTicking(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos));
    }

    /** Keeps {@code chunk} loaded and running for a while. */
    private static void hold(ServerLevel level, ChunkPos chunk) {
        level.getChunkSource().addRegionTicket(TICKET, chunk, 2, chunk);
    }

    /** Looks at one chunk after another for a place, each as soon as it is loaded: nothing waits for it. */
    private static void seek(ServerLevel level, SupplyDrops all, Drop drop, SupplyRules rules, long now) {
        RandomSource random = level.getRandom();
        if (drop.looking == null) {
            if (drop.looked >= DropSites.MOST) {
                if (drop.called()) {
                    // Where they fired: there is open sky over that. As soon as it is loaded.
                    ChunkPos there = new ChunkPos(drop.centre());
                    hold(level, there);
                    if (level.getChunkSource().getChunkNow(there.x, there.z) != null) comeHere(level, drop, drop.centre(), rules);
                    return;
                }
                LOG.warn("No place for a supply drop within {} blocks of {} in {}: it does not come", drop.reach(), drop.centre().toShortString(), drop.dimension().location());
                end(level.getServer(), all, drop);
                return;
            }
            drop.looking = DropSites.next(drop.centre(), drop.reach(), random);
        }
        ChunkPos chunk = drop.looking;
        if (level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null) {
            level.getChunkSource().addRegionTicket(TICKET, chunk, 0, chunk);
            return;
        }
        Optional<BlockPos> site = DropSites.in(level, chunk, drop.centre(), drop.reach(), drop.looked, random);
        drop.looking = null;
        drop.looked++;
        site.ifPresent(at -> {
            comeTo(level, drop, at, rules, now);
            all.setDirty();
        });
    }

    /** The plane sets out for {@code site}. */
    static void comeTo(ServerLevel level, Drop drop, BlockPos site, SupplyRules rules, long now) {
        if (drop.kind() == SupplyCrate.Kind.ARK) {
            drop.inbound(site, now + RaidConfig.pods().inboundTicks());
            return;
        }
        List<Vec3> people = outside(level.getServer()).stream().filter(p -> p.level() == level).map(Entity::position).toList();
        Flight flight = Flight.over(people, Vec3.atBottomCenterOf(site), rules.planeSpeed(), level.getRandom());
        drop.inbound(site, now + flight.site());
        for (ServerPlayer player : level.players()) if (player.connection.hasChannel(Flyover.TYPE)) PacketDistributor.sendToPlayer(player, new Flyover(flight));
        LOG.debug("Supply drop {} ({}) comes down at {} in {} ticks", drop.id(), drop.theme(), site.toShortString(), flight.site());
    }

    /** {@code drop} comes down to the top of {@code at}'s column, whatever is there. */
    public static void comeHere(ServerLevel level, Drop drop, BlockPos at, SupplyRules rules) {
        comeTo(level, drop, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at), rules, Regions.now(level.getServer()));
        SupplyDrops.of(level.getServer()).setDirty();
    }

    /** The plane is over the site: the crate is under its parachute. */
    private static void release(ServerLevel level, Drop drop, SupplyRules rules, long now) {
        SupplyCrate crate = pack(level, drop, rules);
        boolean ark = drop.kind() == SupplyCrate.Kind.ARK;
        crate.setPos(Vec3.atBottomCenterOf(drop.pos()).add(0, ark ? RaidConfig.pods().fallHeight() : rules.fallHeight(), 0));
        level.addFreshEntity(crate);
        if (ark) level.playSound(null, drop.pos().getX() + 0.5, drop.pos().getY() + 24, drop.pos().getZ() + 0.5, POD_FALL.get(), SoundSource.NEUTRAL, 1, 1);
        drop.falling(crate.getUUID(), now + (ark ? RaidConfig.pods().fallTicks() : Math.round(20 * rules.fallHeight() / rules.fallSpeed())) + LATE);
    }

    /** Its crate, full. */
    private static SupplyCrate pack(ServerLevel level, Drop drop, SupplyRules rules) {
        RandomSource random = level.getRandom();
        if (drop.kind() == SupplyCrate.Kind.ARK) {
            SupplyKit kit = SupplyKit.LOADER.entries().get(drop.theme());
            return SupplyCrate.pod(level, drop, drop.cargo(), kit == null ? 0xFFFFFF : kit.colour().getValue(), RaidConfig.pods().fallSpeed(), random);
        }
        SupplyTheme theme = SupplyTheme.LOADER.entries().get(drop.theme());
        return SupplyCrate.of(level, drop, theme == null ? List.of() : theme.fill(rules.jackpot(), random), theme == null ? 1 : theme.rows(),
                theme == null ? 1 : theme.searchTime(), rules.fallSpeed(), random);
    }

    /** It should have been down long ago (the server stopped with it in the air, and it was not saved): it is, now. */
    private static void putDown(ServerLevel level, SupplyDrops all, Drop drop, SupplyRules rules) {
        SupplyCrate crate = crate(level, drop).orElse(null);
        boolean lost = crate == null;
        if (lost) crate = pack(level, drop, rules);
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, drop.pos());
        crate.setPos(Vec3.atBottomCenterOf(at));
        if (lost) level.addFreshEntity(crate);
        crate.land(level);
    }

    /** {@code crate} has come down. */
    static void landed(ServerLevel level, SupplyCrate crate) {
        MinecraftServer server = level.getServer();
        SupplyDrops all = SupplyDrops.of(server);
        Drop drop = all.get(crate.drop()).orElse(null);
        if (drop == null) return;
        SupplyRules rules = RaidConfig.supplies();
        boolean ark = drop.kind() == SupplyCrate.Kind.ARK;
        drop.landed(crate.getUUID(), crate.blockPosition(), Regions.now(server), level.getGameTime());
        drop.cargo().clear();
        all.setDirty();
        level.playSound(null, crate, ark ? POD_LAND.get() : LAND.get(), SoundSource.BLOCKS, 1, 1);
        BlockState ground = level.getBlockState(crate.blockPosition().below());
        if (ground.getRenderShape() != RenderShape.INVISIBLE) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), crate.getX(), crate.getY() + 0.1, crate.getZ(), 60, 0.9, 0.1, 0.9, 0.15);
        }
        NoiseEvent.post(level, crate.position(), (float) (ark ? RaidConfig.pods().loudness() : rules.loudness()), ark ? POD_LANDED : LANDED, null);
        smoke(level, drop, rules);
        tend(level, all, drop, rules, Regions.now(server));
    }

    // ---- on the ground

    private static void tend(ServerLevel level, SupplyDrops all, Drop drop, SupplyRules rules, long now) {
        // Opened, and the server went down before that was written; its chunk was, with the crate open.
        if (!drop.opened() && !drop.stripped() && crate(level, drop).filter(c -> c.state() == SupplyCrate.State.OPEN).isPresent()) {
            drop.open();
            all.setDirty();
        }
        List<ServerPlayer> near = near(level, drop.pos(), rules.aloneRange());
        Drop.Due due = drop.look(now, !near.isEmpty(), SpawnSquads.any(level, guards), rules);
        // The infected its landing drew: there once somebody is.
        if (drop.waveOwed() && !near.isEmpty()) {
            drop.waveCame();
            Waves.call(level, drop.pos(), near, rules.waveSize(), LANDED);
            all.setDirty();
        }
        // Being alone starts over each second somebody is near: that is kept as often as the world is saved, too.
        if (due != Drop.Due.NOTHING || !near.isEmpty()) all.setDirty();
        if (settle(level, drop, rules)) all.setDirty();
        smoke(level, drop, rules);
    }

    private static List<ServerPlayer> near(ServerLevel level, BlockPos pos, double range) {
        Vec3 at = Vec3.atBottomCenterOf(pos);
        return level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && p.position().closerThan(at, range)).toList();
    }

    /** Puts into the world what {@code drop} says is so, if its chunk is loaded: the squad, and the crate as they left it. */
    private static boolean settle(ServerLevel level, Drop drop, SupplyRules rules) {
        boolean squad = drop.guarded() && !drop.guardsCame() && !drop.opened(), strip = drop.emptied() && !drop.stripped();
        if (!squad && !strip) return false;
        if (!running(level, drop.pos())) return false;
        Optional<SupplyCrate> crate = crate(level, drop);
        if (crate.isEmpty()) return false;
        if (squad) {
            List<Mob> came = SpawnSquads.bring(level, drop.pos(), BY_IT, guards, level.getRandom());
            for (Mob mob : came) mob.setData(GUARD, drop.id());
            drop.guardsCame(came.stream().map(Entity::getUUID).toList());
        }
        if (drop.emptied() && !drop.stripped()) {
            drop.strip(take(crate.get().search(), rules.taken()));
            crate.get().setState(SupplyCrate.State.OPEN);
        }
        return true;
    }

    /** Empties {@code of}; returns the {@code most} dearest things that were in it. */
    static List<ItemStack> take(SearchState of, int most) {
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < of.size(); i++) if (!of.item(i).isEmpty()) all.add(of.item(i));
        of.clear();
        all.sort(Comparator.comparingDouble((ItemStack stack) -> LootByValue.worth(stack)).reversed());
        return all.stream().limit(most).toList();
    }

    /** Smoke over it while there should be, none once there should not. */
    private static void smoke(ServerLevel level, Drop drop, SupplyRules rules) {
        boolean ark = drop.kind() == SupplyCrate.Kind.ARK;
        PodRules pods = RaidConfig.pods();
        long until = drop.smokesUntil(pods);
        boolean smokes = drop.smokes() && level.getGameTime() < until;
        if (smokes && !SmokeColumns.burning(drop.smoke)) {
            // Lit again after a restart, it stands there as high as it was.
            Vec3 foot = crate(level, drop).map(Entity::position).orElse(Vec3.atBottomCenterOf(drop.pos()));
            drop.smoke = SmokeColumns.light(level, foot.add(0, 1.1, 0), ark ? pods.smokeHeight() : rules.smokeHeight(),
                    ark ? POD_SMOKE_RADIUS : SMOKE_RADIUS, ark ? WHITE_SMOKE : SMOKE, drop.landedAt(), until);
        } else if (!smokes && drop.smoke != 0) {
            SmokeColumns.putOut(drop.smoke);
            drop.smoke = 0;
        }
    }

    private static Optional<SupplyCrate> crate(ServerLevel level, Drop drop) {
        return drop.crate().map(level::getEntity).filter(SupplyCrate.class::isInstance).map(SupplyCrate.class::cast);
    }

    /** Whether {@code crate}'s drop is still going, and it is that drop's. */
    static boolean knows(ServerLevel level, SupplyCrate crate) {
        return SupplyDrops.of(level.getServer()).get(crate.drop()).flatMap(Drop::crate).filter(crate.getUUID()::equals).isPresent();
    }

    /** Somebody opens {@code crate}: as they find it, with what was due before they came done. */
    public static void open(SupplyCrate crate) {
        if (!(crate.level() instanceof ServerLevel level) || crate.state() != SupplyCrate.State.SHUT) return;
        SupplyDrops all = SupplyDrops.of(level.getServer());
        SupplyRules rules = RaidConfig.supplies();
        Drop drop = all.get(crate.drop()).orElse(null);
        if (drop != null) settle(level, drop, rules);
        // Unless the squad has been at it.
        if (crate.state() == SupplyCrate.State.SHUT) {
            crate.setState(SupplyCrate.State.OPEN);
            level.playSound(null, crate, crate.kind() == SupplyCrate.Kind.ARK ? POD_OPEN.get() : OPEN.get(), SoundSource.BLOCKS, 1, 0.95f + level.getRandom().nextFloat() * 0.1f);
            if (drop != null) drop.open();
        }
        if (drop == null) return;
        smoke(level, drop, rules);
        all.setDirty();
    }

    /** {@code crate} was taken away by hand: its drop is over. */
    static void lost(ServerLevel level, SupplyCrate crate) {
        SupplyDrops all = SupplyDrops.of(level.getServer());
        all.get(crate.drop()).filter(d -> d.crate().filter(crate.getUUID()::equals).isPresent()).ifPresent(drop -> end(level.getServer(), all, drop));
    }

    /** It is over with {@code drop}: its smoke, its crate and its squad are gone, what is not loaded as it is loaded next. */
    public static void end(MinecraftServer server, SupplyDrops all, Drop drop) {
        all.remove(drop);
        if (drop.smoke != 0) SmokeColumns.putOut(drop.smoke);
        ServerLevel level = server.getLevel(drop.dimension());
        if (level == null) return;
        crate(level, drop).ifPresent(Entity::discard);
        for (UUID guard : List.copyOf(drop.guards())) {
            Entity mob = level.getEntity(guard);
            if (mob != null) mob.discard();
        }
    }

    // ---- the squad

    /** One of a drop's squad that is over does not come back with its chunk; discarded, as {@code SpawnMarkers} does its own. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !event.loadedFromDisk() || !event.getEntity().hasData(GUARD)) return;
        if (SupplyDrops.of(level.getServer()).get(event.getEntity().getData(GUARD)).isPresent()) return;
        event.getEntity().discard();
        event.setCanceled(true);
    }

    private static @Nullable Drop guarding(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.hasData(GUARD)) return null;
        return SupplyDrops.of(level.getServer()).get(entity.getData(GUARD)).orElse(null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        Drop drop = event.isCanceled() ? null : guarding(event.getEntity());
        if (drop != null && drop.guardDied(event.getEntity().getUUID())) SupplyDrops.of(event.getEntity().getServer()).setDirty();
    }

    /** What they took out of the crate is on their leader; on the next to die, if the leader was dead before. */
    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        Drop drop = guarding(event.getEntity());
        if (drop == null || drop.loot().isEmpty() || !drop.leaderless()) return;
        Entity dead = event.getEntity();
        for (ItemStack stack : drop.loot()) event.getDrops().add(new ItemEntity(dead.level(), dead.getX(), dead.getY() + 0.3, dead.getZ(), stack.copy()));
        drop.loot().clear();
        SupplyDrops.of(dead.getServer()).setDirty();
    }
}
