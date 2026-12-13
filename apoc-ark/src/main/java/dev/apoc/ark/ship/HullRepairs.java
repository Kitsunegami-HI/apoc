package dev.apoc.ark.ship;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.landing.PodScreens;
import dev.apoc.lib.data.CodecJsonLoader;
import dev.apoc.lib.data.Cost;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

/**
 * Repairing the ark's modules at the repair station ({@code apoc_ark:repair_station}). What one repair of a module
 * gives back and costs is data, {@code data/<namespace>/apoc_ark/hull_repair/<module>.json}, the file's id the module's
 * ({@code apoc_ark:engine}): {@code {"step": 5, "cost": <a lib cost>}}. apoc-ark's own cost money where apoc-trade is
 * installed and iron otherwise ({@code apoc:fallback}). A module with no file cannot be repaired. Each repair gives back
 * {@code step} points of condition (less where fewer are missing, for the same cost), and counts for whoever paid on the
 * station's board.
 *
 * <p>A station works on the hull only (the ark's own dimension, not the cabins), and not for spectators. What its screen asks for is checked again here, with the
 * player standing at it, as at the cabin lift.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class HullRepairs {
    private static final Logger LOG = LogUtils.getLogger();
    /** Repairing a module, for {@link PlayerActionEvent}: the downed do not. */
    public static final ResourceLocation REPAIR = ApocArk.id("repair_module");

    /** One repair of a module: {@code step} points back, for {@code cost}. */
    public record Repair(int step, Cost cost) {
        public static final Codec<Repair> CODEC = RecordCodecBuilder.create(i -> i.group(
                ExtraCodecs.intRange(1, HullModules.FULL).fieldOf("step").forGetter(Repair::step),
                Cost.CODEC.fieldOf("cost").forGetter(Repair::cost)
        ).apply(i, Repair::new));
    }

    static final CodecJsonLoader<Repair> LOADER = new CodecJsonLoader<>("apoc_ark/hull_repair", Repair.CODEC) {
        @Override
        protected void onLoaded(Map<ResourceLocation, Repair> entries) {
            entries.keySet().stream().filter(id -> HullModule.byId(id).isEmpty())
                    .forEach(id -> LOG.warn("data/*/apoc_ark/hull_repair: {} is no module of the ark's, and is ignored", id));
        }
    };

    private HullRepairs() {}

    /** What one repair of {@code module} is; empty if it cannot be repaired. */
    public static Optional<Repair> of(HullModule module) {
        return LOADER.get(module.id());
    }

    @SubscribeEvent
    static void addLoader(AddReloadListenerEvent event) {
        event.addListener(LOADER);
    }

    // ---- The station.

    /** {@code player} used the station at {@code station}: opens its screen on their client, if it has apoc-ark to show it. */
    public static void open(ServerPlayer player, BlockPos station) {
        if (!onTheHull(player.level())) {
            player.displayClientMessage(Component.translatable("apoc_ark.repair.aboard_only"), true);
            return;
        }
        send(player, station, false);
    }

    private static void send(ServerPlayer player, BlockPos station, boolean reply) {
        if (player.connection == null || !player.connection.hasChannel(HullPayloads.RepairView.TYPE)) return;
        PacketDistributor.sendToPlayer(player, view(player, station, reply));
    }

    /** How the modules stand, as {@code player} sees them at {@code station}; {@code reply}: in answer to their screen. */
    public static HullPayloads.RepairView view(ServerPlayer player, BlockPos station, boolean reply) {
        HullModules modules = HullModules.get(player.server);
        ArkConfig.Modules config = ArkConfig.modules();
        List<HullPayloads.Row> rows = new ArrayList<>();
        for (HullModule m : HullModule.values()) {
            int condition = modules.condition(m);
            Repair repair = of(m).orElse(null);
            Cost cost = repair == null ? null : repair.cost();
            rows.add(new HullPayloads.Row(m.serializedName(), condition, repair == null ? 0 : Math.min(repair.step(), HullModules.FULL - condition),
                    cost == null ? Component.empty() : cost.describe(), cost != null && cost.available() && cost.canPay(player)));
        }
        List<HullPayloads.Contributor> board = modules.board().stream().limit(HullPayloads.RepairView.BOARD)
                .map(c -> new HullPayloads.Contributor(c.name(), c.points())).toList();
        return new HullPayloads.RepairView(station, rows, config.damagedBelow(), config.disabledBelow(), board, modules.contributed(player.getUUID()), reply);
    }

    /** Whether {@code level} is the hull's dimension: a station works there only, not in the cabins. */
    private static boolean onTheHull(Level level) {
        return level.dimension().equals(ArkConfig.ship().dimension());
    }

    /** Whether {@code player} stands at a repair station at {@code station}, looked at only once it is known to be near them. */
    static boolean at(ServerPlayer player, BlockPos station) {
        Level level = player.level();
        return !player.isSpectator() && onTheHull(level) && station.getCenter().closerThan(player.position(), PodScreens.REACH) && level.isLoaded(station)
                && level.getBlockState(station).is(ArkBlocks.REPAIR_STATION.get());
    }

    /**
     * {@code player}, at the station {@code station}, repairs {@code module} once: pays its cost, and it gets back its
     * step. Refused, they are told why on their action bar. Either way their screen is brought up to date.
     *
     * @return why not, or empty when it was done
     */
    public static Optional<Component> act(ServerPlayer player, BlockPos station, String moduleName) {
        if (!at(player, station)) {
            Component far = Component.translatable("apoc_ark.repair.too_far");
            player.displayClientMessage(far, true);
            return Optional.of(far);
        }
        Optional<Component> refused = HullModule.byName(moduleName).map(m -> repair(player, m))
                .orElseGet(() -> Optional.of(Component.translatable("apoc_ark.repair.no_module")));
        refused.ifPresent(why -> player.displayClientMessage(why, true));
        send(player, station, true);
        return refused;
    }

    /** {@code player} repairs {@code module} once, wherever they are: the station's checks are the caller's. */
    public static Optional<Component> repair(ServerPlayer player, HullModule module) {
        HullModules modules = HullModules.get(player.server);
        int condition = modules.condition(module);
        if (condition >= HullModules.FULL) return Optional.of(Component.translatable("apoc_ark.repair.whole", module.displayName()));
        Repair repair = of(module).orElse(null);
        if (repair == null) return Optional.of(Component.translatable("apoc_ark.repair.cannot", module.displayName()));
        PlayerActionEvent check = PlayerActionEvent.check(player, REPAIR);
        if (check.isCanceled()) return Optional.of(check.reason() != null ? check.reason() : Component.translatable("apoc_ark.repair.refused"));
        if (!repair.cost().available() || !repair.cost().pay(player)) {
            return Optional.of(Component.translatable("apoc_ark.repair.cannot_pay", repair.cost().describe()));
        }
        int now = HullModules.change(player.server, module, repair.step(), player);
        modules.credit(player, now - condition);
        player.displayClientMessage(Component.translatable("apoc_ark.repair.done", module.displayName(), now), true);
        player.level().playSound(null, player.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.5f, 1.2f);
        return Optional.empty();
    }
}
