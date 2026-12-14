package dev.apoc.raid.extraction;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.HordeService;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.Worn;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.director.Director;
import dev.apoc.raid.director.SpawnPools;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.Sorties;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The ways out of a sortie (design doc: apoc-raid, sortie and extraction); the third, a pickup at the camp or a
 * safehouse, is {@link Pickups}.
 * <ul>
 * <li><b>Fixed points</b> (decided item 28): marker blocks the pack or an admin placed ({@link ExtractionPoints}). A
 *     point may want a key ({@code #apoc_raid:extraction_keys}, one used up) or intel
 *     stamped with the sortie (carried, kept). Standing in the circle for {@code fixedSeconds} extracts; stepping out starts it over. Using a point is
 *     no one else's loss: each sortie may use each point once, which its ending by extraction makes so. A column of
 *     light marks each point for players on a sortie nearby.
 * <li><b>Signal</b>: a flare fired during a sortie under open sky makes a great noise and calls a wave (a horde from
 *     apoc-mobs' {@link HordeService}, or else a few looks of the director), and after {@code signalSeconds} extracts the
 *     firer, if still within {@code signalRadius} of where they fired it.
 * </ul>
 * Either way, as the countdown ends the squadmates on a sortie in the circle (or near the flare) go along, the downed
 * ones too ({@link Sorties#extract} for each). Starting a countdown and firing a flare post the lib's
 * {@link PlayerActionEvent} ({@code apoc_raid:start_extraction}, {@code apoc_raid:fire_signal}), and so does the end
 * of each, for whoever started it: apoc-medical refuses a downed player who is not whitelisted, so the downed are
 * carried out by squadmates rather than getting out by themselves, even if they went down during the countdown.
 * Countdowns live in memory: a restart or a logout drops them.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class Extractions {
    public static final ResourceLocation FIXED_POINT = ApocRaid.id("fixed_point");
    public static final ResourceLocation SIGNAL = ApocRaid.id("signal");
    public static final ResourceLocation START_EXTRACTION = ApocRaid.id("start_extraction");
    public static final ResourceLocation FIRE_SIGNAL = ApocRaid.id("fire_signal");
    /** {@code #apoc_raid:extraction_keys}: what opens a point that wants a key. */
    public static final TagKey<Item> KEYS = TagKey.create(Registries.ITEM, ApocRaid.id("extraction_keys"));
    /** Each player is looked at this often (ticks). */
    private static final int TICK_EVERY = 5;
    /** The light over points is shown this often (ticks), to players on a sortie within {@link #LIGHT_RANGE} blocks. */
    private static final int LIGHT_EVERY = 40;
    private static final double LIGHT_RANGE = 160;
    /** Director looks a flare calls when there is no horde service. */
    private static final int DIRECTOR_WAVE_LOOKS = 3;

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ApocRaid.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocRaid.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ApocRaid.MODID);

    public static final DeferredBlock<ExtractionMarkerBlock> MARKER = BLOCKS.register("extraction_marker",
            () -> new ExtractionMarkerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED).strength(-1, 3_600_000).sound(SoundType.METAL).noLootTable()));
    public static final DeferredItem<BlockItem> MARKER_ITEM = ITEMS.registerSimpleBlockItem(MARKER);
    @SuppressWarnings("DataFlowIssue") // the block entity type's data fixer type is null, as for every modded one
    public static final Supplier<BlockEntityType<ExtractionMarkerBlockEntity>> MARKER_ENTITY = BLOCK_ENTITIES.register("extraction_marker",
            () -> BlockEntityType.Builder.of(ExtractionMarkerBlockEntity::new, MARKER.get()).build(null));
    public static final DeferredBlock<PickupBeaconBlock> PICKUP_BEACON = BLOCKS.register("pickup_beacon",
            () -> new PickupBeaconBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(-1, 3_600_000).sound(SoundType.METAL)
                    .noLootTable()));
    public static final DeferredItem<BlockItem> PICKUP_BEACON_ITEM = ITEMS.registerSimpleBlockItem(PICKUP_BEACON);
    @SuppressWarnings("DataFlowIssue") // as above
    public static final Supplier<BlockEntityType<PickupBeaconBlockEntity>> PICKUP_BEACON_ENTITY = BLOCK_ENTITIES.register("pickup_beacon",
            () -> BlockEntityType.Builder.of(PickupBeaconBlockEntity::new, PICKUP_BEACON.get()).build(null));
    public static final DeferredItem<SignalFlareItem> SIGNAL_FLARE = ITEMS.registerItem("signal_flare", SignalFlareItem::new, new Item.Properties().stacksTo(4));
    public static final DeferredItem<Item> EXTRACTION_KEY = ITEMS.registerSimpleItem("extraction_key", new Item.Properties().rarity(Rarity.UNCOMMON));

    private record Countdown(GlobalPos point, long endsAt, boolean usesKey) {}

    private record Signal(GlobalPos at, long endsAt) {}

    private static final Map<UUID, Countdown> COUNTDOWNS = new HashMap<>();
    private static final Map<UUID, Signal> SIGNALS = new HashMap<>();

    private Extractions() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(Extractions::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.OP_BLOCKS && event.hasPermissions()) {
            event.accept(MARKER_ITEM.get());
            event.accept(PICKUP_BEACON_ITEM.get());
        }
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(SIGNAL_FLARE.get());
            event.accept(EXTRACTION_KEY.get());
        }
    }

    /**
     * The points whose circles may reach {@code pos}: those of every region within the widest circle's reach of it.
     */
    public static List<ExtractionPoint> pointsAround(ServerLevel level, BlockPos pos) {
        List<ExtractionPoint> out = new ArrayList<>();
        int reach = ExtractionPoints.MAX_RADIUS;
        RegionPos low = RegionPos.of(pos.offset(-reach, 0, -reach));
        RegionPos high = RegionPos.of(pos.offset(reach, 0, reach));
        ExtractionPoints markers = ExtractionPoints.of(level.getServer());
        for (int x = low.x(); x <= high.x(); x++) {
            for (int z = low.z(); z <= high.z(); z++) out.addAll(markers.markersIn(level.dimension(), new RegionPos(x, z)));
        }
        return out;
    }

    /** The point whose circle {@code player} stands in; the nearest if circles overlap. */
    public static @Nullable ExtractionPoint pointAt(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        ExtractionPoint best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ExtractionPoint p : pointsAround(level, player.blockPosition())) {
            if (!p.holds(level, player.position())) continue;
            double d = p.centre().distanceToSqr(player.position());
            if (d < bestDistance) {
                best = p;
                bestDistance = d;
            }
        }
        return best;
    }

    /** Whether {@code player} has a fixed point counting down. */
    public static boolean countingDown(ServerPlayer player) {
        return COUNTDOWNS.containsKey(player.getUUID());
    }

    /** Whether {@code player} has a flare burning. */
    public static boolean signalling(ServerPlayer player) {
        return SIGNALS.containsKey(player.getUUID());
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % TICK_EVERY != 0) return;
        tick(player, player.serverLevel().getGameTime());
    }

    /** One look at {@code player}'s countdowns, at game time {@code now}. */
    public static void tick(ServerPlayer player, long now) {
        if (!Sorties.current(player).active() || !player.isAlive()) {
            forget(player.getUUID());
            return;
        }
        tickFixed(player, now);
        tickSignal(player, now);
        if (now % LIGHT_EVERY < TICK_EVERY) showLights(player);
    }

    /**
     * A column of light over each point of the player's region and each pickup beacon that works, sent to them alone; in a
     * disaster that hides it (an ash storm) only from nearer, the beacons' from farther than the rest.
     */
    private static void showLights(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double range = Disasters.beamRange(level, player.getX(), player.getZ(), false, LIGHT_RANGE);
        for (ExtractionPoint p : pointsAround(level, player.blockPosition())) {
            showLight(player, p.centre(), range, ParticleTypes.END_ROD);
        }
        double beaconRange = Disasters.beamRange(level, player.getX(), player.getZ(), true, LIGHT_RANGE);
        PickupBeacons beacons = PickupBeacons.of(level);
        for (BlockPos at : beacons.around(player.blockPosition(), (int) LIGHT_RANGE)) {
            if (beacons.works(level, at)) showLight(player, Vec3.atBottomCenterOf(at.above()), beaconRange, ParticleTypes.HAPPY_VILLAGER);
        }
    }

    private static void showLight(ServerPlayer player, Vec3 foot, double range, ParticleOptions light) {
        if (foot.distanceToSqr(player.position()) > range * range) return;
        for (int y = 0; y < 24; y += 2) {
            player.serverLevel().sendParticles(player, light, true, foot.x, foot.y + y, foot.z, 1, 0.05, 0.2, 0.05, 0);
        }
    }

    private static void forget(UUID player) {
        COUNTDOWNS.remove(player);
        SIGNALS.remove(player);
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("apoc_raid.extraction." + key, args), true);
    }

    private static void tickFixed(ServerPlayer player, long now) {
        ServerLevel level = player.serverLevel();
        ExtractionPoint at = pointAt(player);
        Countdown countdown = COUNTDOWNS.get(player.getUUID());
        if (at == null) {
            if (countdown != null) {
                COUNTDOWNS.remove(player.getUUID());
                tell(player, "left");
            }
            return;
        }
        if (countdown == null || !countdown.point().equals(at.id())) {
            countdown = begin(player, at, now);
            if (countdown == null) {
                COUNTDOWNS.remove(player.getUUID());
                return;
            }
            COUNTDOWNS.put(player.getUUID(), countdown);
        }
        if (now < countdown.endsAt()) {
            tell(player, "counting", (countdown.endsAt() - now + 19) / 20);
            return;
        }
        COUNTDOWNS.remove(player.getUUID());
        // Asked again as it ends: someone downed on the way (apoc-medical) does not get out by themselves.
        if (refused(player, START_EXTRACTION)) return;
        if (countdown.usesKey() && !useKey(player)) {
            tell(player, "locked." + at.requires().getSerializedName());
            return;
        }
        for (ServerPlayer member : group(player, m -> m.level() == level && at.holds(level, m.position()))) {
            forget(member.getUUID());
            Sorties.extract(member, FIXED_POINT);
        }
    }

    /** The countdown {@code player} starts at {@code at}, or null (with a word why) if they cannot. */
    private static @Nullable Countdown begin(ServerPlayer player, ExtractionPoint at, long now) {
        ServerLevel level = player.serverLevel();
        Sortie sortie = Sorties.current(player);
        boolean usesKey = false;
        switch (at.requires()) {
            case NONE -> {}
            case INTEL -> {
                // Intel that came in without a container closing (in a rig picked up and put on) takes the sortie's stamp first.
                Intel.stampInventory(player);
                if (!carriesIntel(player, sortie)) {
                    tell(player, "locked.intel");
                    return null;
                }
            }
            case KEY -> {
                if (!has(player, stack -> stack.is(KEYS))) {
                    tell(player, "locked.key");
                    return null;
                }
                usesKey = true;
            }
        }
        if (refused(player, START_EXTRACTION)) return null;
        return new Countdown(at.id(), now + RaidConfig.fixedSeconds() * 20L, usesKey);
    }

    /** Posts {@code action} for the player; true (and the reason shown) if a mod refused it. */
    private static boolean refused(ServerPlayer player, ResourceLocation action) {
        PlayerActionEvent event = PlayerActionEvent.check(player, action);
        if (!event.isCanceled()) return false;
        if (event.reason() != null) player.displayClientMessage(event.reason(), true);
        return true;
    }

    private static boolean carriesIntel(ServerPlayer player, Sortie sortie) {
        return has(player, stack -> Intel.stampedWith(stack, sortie.id()));
    }

    /** What the player carries: the inventory, and what their chest rig and backpack hold (apoc-gear). */
    private static IItemHandlerModifiable carried(ServerPlayer player) {
        return new CombinedInvWrapper(new InvWrapper(player.getInventory()), Worn.query().carried(player));
    }

    private static boolean has(ServerPlayer player, java.util.function.Predicate<ItemStack> which) {
        IItemHandlerModifiable carried = carried(player);
        for (int i = 0; i < carried.getSlots(); i++) {
            if (which.test(carried.getStackInSlot(i))) return true;
        }
        return false;
    }

    private static boolean useKey(ServerPlayer player) {
        IItemHandlerModifiable carried = carried(player);
        for (int i = 0; i < carried.getSlots(); i++) {
            if (carried.getStackInSlot(i).is(KEYS)) {
                carried.extractItem(i, 1, false);
                return true;
            }
        }
        return false;
    }

    /** {@code player}, and their online squadmates on a sortie for whom {@code with} holds, downed or not. */
    private static List<ServerPlayer> group(ServerPlayer player, Predicate<ServerPlayer> with) {
        List<ServerPlayer> group = new ArrayList<>();
        group.add(player);
        for (ServerPlayer member : SquadView.get().onlineSquad(player)) {
            if (member != player && member.isAlive() && Sorties.current(member).active() && with.test(member)) group.add(member);
        }
        return group;
    }

    /**
     * Fires a flare for {@code player}: only on a sortie, under open sky, one at a time, and if no mod refuses
     * {@code apoc_raid:fire_signal}. Makes the noise, calls the wave and starts the countdown.
     *
     * @return whether it fired (the caller uses the flare up)
     */
    public static boolean fireSignal(ServerPlayer player) {
        if (!Sorties.current(player).active()) {
            tell(player, "signal.no_sortie");
            return false;
        }
        if (SIGNALS.containsKey(player.getUUID())) {
            tell(player, "signal.already");
            return false;
        }
        PlayerActionEvent action = PlayerActionEvent.check(player, FIRE_SIGNAL);
        if (action.isCanceled()) {
            if (action.reason() != null) player.displayClientMessage(action.reason(), true);
            return false;
        }
        ServerLevel level = player.serverLevel();
        BlockPos head = BlockPos.containing(player.getEyePosition());
        // Open sky: nothing that blocks motion above the head (the heightmap, not sky light, which updates late).
        if (head.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ())) {
            tell(player, "signal.no_sky");
            return false;
        }
        long now = level.getGameTime();
        // A disaster that hides the flare (an ash storm) keeps the pickup looking longer.
        int seconds = (int) Math.round(RaidConfig.signalSeconds() * Disasters.signalFactor(level, player.getX(), player.getZ()));
        SIGNALS.put(player.getUUID(), new Signal(GlobalPos.of(level.dimension(), player.blockPosition()), now + seconds * 20L));
        NoiseEvent.post(level, player.position(), (float) RaidConfig.signalLoudness(), SIGNAL, player);
        launch(level, player.getEyePosition());
        callWave(level, player);
        player.displayClientMessage(Component.translatable("apoc_raid.extraction.signal.fired", seconds, RaidConfig.signalRadius()), false);
        return true;
    }

    private static void launch(ServerLevel level, Vec3 at) {
        ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
        rocket.set(DataComponents.FIREWORKS, new Fireworks(3, List.of(
                new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL, IntList.of(0xFF3020), IntList.of(0xFFAA00), true, false))));
        level.addFreshEntity(new FireworkRocketEntity(level, at.x, at.y, at.z, rocket));
    }

    /** A horde from apoc-mobs if it takes the request; otherwise a few looks of the director around the firer. */
    private static void callWave(ServerLevel level, ServerPlayer player) {
        int tier = RegionQuery.get().at(level, player.blockPosition()).tier();
        Optional<UUID> horde = HordeService.get().request(level,
                new HordeService.Request(player.blockPosition(), RaidConfig.signalWaveSize(), tier, Optional.empty(), SIGNAL));
        // The director's own rules: nothing while mob spawning is off or the difficulty is peaceful.
        if (horde.isPresent() || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING) || level.getDifficulty() == Difficulty.PEACEFUL) return;
        for (int i = 0; i < DIRECTOR_WAVE_LOOKS; i++) {
            Director.evaluate(level, List.of(player), RaidConfig.director(), SpawnPools.all(), level.getRandom());
        }
    }

    private static void tickSignal(ServerPlayer player, long now) {
        Signal signal = SIGNALS.get(player.getUUID());
        if (signal == null) return;
        ServerLevel level = player.serverLevel();
        Vec3 centre = Vec3.atBottomCenterOf(signal.at().pos());
        double radius = RaidConfig.signalRadius();
        Predicate<ServerPlayer> near = m -> m.level().dimension().equals(signal.at().dimension()) && m.position().distanceToSqr(centre) <= radius * radius;
        if (now < signal.endsAt()) {
            tell(player, near.test(player) ? "signal.counting" : "signal.far", (signal.endsAt() - now + 19) / 20);
            return;
        }
        SIGNALS.remove(player.getUUID());
        if (!near.test(player)) {
            tell(player, "signal.lost");
            return;
        }
        // Asked again at the pickup: a firer downed meanwhile is carried out by a squadmate, not by their own signal.
        if (refused(player, FIRE_SIGNAL)) return;
        for (ServerPlayer member : group(player, m -> m.level() == level && near.test(m))) {
            forget(member.getUUID());
            Sorties.extract(member, SIGNAL);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        forget(event.getEntity().getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (!event.isCanceled() && event.getEntity() instanceof ServerPlayer player) forget(player.getUUID());
    }
}
