package dev.apoc.trade.insurance;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.data.Contents;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.compat.GunMods;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Insurance (design doc: trade, 保险). Before a sortie a player has a merchant insure things for a share of their worth
 * ({@code service.Insure}). What he insures since his last policy ended is one policy, which ends when he extracts, or
 * dies for good and leaves a corpse. Insured things lie on that corpse as everything else does, to be fetched or looted.
 * When the corpse is gone with some still on it, each comes back or not by its chance ({@link Insured#chance}, set by the
 * trust he had when he insured it): what comes back is handed to him once he is aboard the ark ({@link ArkQuery#aboard};
 * without an ark, once he is on no sortie) and has room, and he is told of each either way.
 *
 * <p>Only what is on his own corpse is covered: not what someone else carried, nor what a companion of his died with. A
 * box, a rig or a backpack comes back empty, and what was in it only if insured itself.
 *
 * <p>Kept in {@code data/apoc_trade_insurance.dat} beside the overworld.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class Insurance extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "apoc_trade_insurance";
    private static final Factory<Insurance> FACTORY = new Factory<>(Insurance::new, Insurance::load, null);
    /** Ticks between two looks for something to hand over, and between two reminders that there is no room for it. */
    private static final int LOOK = 20, REMIND = 400;

    /**
     * What insurance costs and gives: the premium as a share of a thing's worth, how many things one policy covers and how
     * likely each comes back, by level of trust from 1 up, the last for every level past it.
     */
    public record Terms(double premium, List<Integer> most, List<Double> chances) {
        public int most(int level) {
            return at(most, level, 0);
        }

        public double chance(int level) {
            return Math.clamp(at(chances, level, 0.0), 0, 1);
        }

        private static <T> T at(List<T> levels, int level, T none) {
            return levels.isEmpty() ? none : levels.get(Math.clamp(level, 1, levels.size()) - 1);
        }
    }

    private static volatile @Nullable Terms override;

    /** The terms as the config has them, or as a GameTest put in their place. */
    public static Terms terms() {
        Terms o = override;
        return o != null ? o : TradeConfig.insurance();
    }

    /** For GameTests: go by {@code terms} instead of the config until called again with null. */
    public static void override(@Nullable Terms terms) {
        override = terms;
    }

    /** A thing that was still on a corpse when it went: back, or gone for good. */
    private record Due(ItemStack stack, boolean found) {
        static final Codec<Due> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemStack.CODEC.fieldOf("stack").forGetter(Due::stack), Codec.BOOL.fieldOf("found").forGetter(Due::found)).apply(i, Due::new));
    }

    /** One player's. */
    private static final class File {
        static final Codec<File> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("period").forGetter(f -> f.period),
                Codec.INT.fieldOf("insured").forGetter(f -> f.insured),
                Codec.BOOL.fieldOf("sortie").forGetter(f -> f.sortie),
                Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).fieldOf("corpses").forGetter(f -> f.corpses),
                Due.CODEC.listOf().fieldOf("due").forGetter(f -> f.due)
        ).apply(i, (period, insured, sortie, corpses, due) -> {
            File f = new File();
            f.period = period;
            f.insured = insured;
            f.sortie = sortie;
            f.corpses.putAll(corpses);
            f.due.addAll(due);
            return f;
        }));

        /** The policy he has now, and how many things it covers. */
        int period = 1, insured;
        boolean sortie;
        /** The corpses he left with insured things about him, and the policy each was under. */
        final Map<UUID, Integer> corpses = new HashMap<>();
        final List<Due> due = new ArrayList<>();
    }

    private final Map<UUID, File> files = new HashMap<>();

    public static Insurance get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code player}'s, about to be changed. */
    private File change(UUID player) {
        setDirty();
        return files.computeIfAbsent(player, p -> new File());
    }

    /** The number of {@code player}'s policy now, as {@link Insured#period} has it. */
    public int period(UUID player) {
        File f = files.get(player);
        return f == null ? 1 : f.period;
    }

    /** How many things {@code player}'s policy covers so far. */
    public int insured(UUID player) {
        File f = files.get(player);
        return f == null ? 0 : f.insured;
    }

    /** Whether {@code player}'s policy covers {@code stack}. */
    public boolean covers(UUID player, ItemStack stack) {
        Insured i = stack.get(Insured.TYPE);
        return i != null && i.covers(player, period(player));
    }

    /** Has {@code player}'s policy cover {@code stack}, to come back by {@code chance}. */
    public void insure(ServerPlayer player, ItemStack stack, double chance) {
        File f = change(player.getUUID());
        f.insured++;
        stack.set(Insured.TYPE, new Insured(player.getUUID(), f.period, chance));
    }

    /** {@code player}'s policy is over: what he insures from now on is another. */
    private void end(MinecraftServer server, UUID player) {
        if (insured(player) == 0) return;
        File f = change(player);
        f.period++;
        f.insured = 0;
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) InsurancePeriod.tell(online);
    }

    @SubscribeEvent
    static void onStart(SortieEvent.Start event) {
        get(event.player().server).change(event.player().getUUID()).sortie = true;
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        Insurance data = get(event.player().server);
        data.change(event.player().getUUID()).sortie = false;
        data.end(event.player().server, event.player().getUUID());
    }

    @SubscribeEvent
    static void onFail(SortieEvent.Fail event) {
        get(event.player().server).change(event.player().getUUID()).sortie = false;
    }

    /** He died for good. What he insured is on his corpse. */
    @SubscribeEvent
    static void onCorpse(CorpseEvent.Created event) {
        MinecraftServer server = event.level().getServer();
        Insurance data = get(server);
        if (data.insured(event.owner()) == 0) return;
        File f = data.change(event.owner());
        // Those emptied since went without a word.
        f.corpses.keySet().retainAll(CorpseQuery.get().lying(server).stream().map(CorpseQuery.Corpse::corpse).collect(Collectors.toSet()));
        f.corpses.put(event.corpseId(), f.period);
        data.end(server, event.owner());
    }

    @SubscribeEvent
    static void onGone(CorpseEvent.Expired event) {
        Insurance data = get(event.level().getServer());
        File f = data.files.get(event.owner());
        Integer period = f == null ? null : f.corpses.remove(event.corpseId());
        if (period == null) return;
        data.setDirty();
        RandomSource random = event.level().getRandom();
        for (ItemStack stack : event.left()) {
            covered(stack, event.owner(), period, s -> {
                boolean found = random.nextDouble() < s.get(Insured.TYPE).chance();
                s.remove(Insured.TYPE);
                f.due.add(new Due(s, found));
            });
        }
    }

    /** Each thing in {@code stack}, and that itself, which {@code owner}'s policy {@code period} covers: a copy with nothing in it. */
    private static void covered(ItemStack stack, UUID owner, int period, Consumer<ItemStack> each) {
        Insured i = stack.get(Insured.TYPE);
        if (i != null && i.covers(owner, period)) {
            ItemStack empty = stack.copy();
            Contents.clear(empty);
            each.accept(empty);
        }
        Contents.of(stack).forEach(s -> covered(s, owner, period, each));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % LOOK != 0) return;
        Insurance data = get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            File f = data.files.get(player.getUUID());
            if (f != null && !f.due.isEmpty() && player.isAlive() && home(player, f)) data.handOver(player, f, server.getTickCount() % REMIND == 0);
        }
    }

    private static boolean home(ServerPlayer player, File f) {
        return ApocServices.present(ArkQuery.KEY) ? ArkQuery.get().aboard(player.level()) : !f.sortie;
    }

    /** Hands over what there is room for, and tells {@code player} of that and of what is gone; the rest waits. */
    private void handOver(ServerPlayer player, File f, boolean remind) {
        List<Component> news = new ArrayList<>();
        for (Iterator<Due> it = f.due.iterator(); it.hasNext(); ) {
            Due d = it.next();
            Component name = GunMods.name(d.stack());
            if (d.found() && !player.getInventory().add(d.stack().copy())) continue;
            it.remove();
            news.add(Component.translatable(d.found() ? "apoc_trade.insurance.found" : "apoc_trade.insurance.lost", name)
                    .withStyle(d.found() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
        }
        if (!news.isEmpty()) {
            setDirty();
            player.sendSystemMessage(Component.translatable("apoc_trade.insurance.news").withStyle(ChatFormatting.GOLD));
            news.forEach(player::sendSystemMessage);
        }
        if (remind && !f.due.isEmpty()) player.displayClientMessage(Component.translatable("apoc_trade.insurance.no_room", f.due.size()), true);
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) InsurancePeriod.tell(player);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<net.minecraft.nbt.Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        files.forEach((player, f) -> File.CODEC.encodeStart(ops, f).resultOrPartial(m -> LOG.warn("Could not save the insurance of {}: {}", player, m))
                .ifPresent(t -> tag.put(player.toString(), t)));
        return tag;
    }

    public static Insurance load(CompoundTag tag, HolderLookup.Provider registries) {
        RegistryOps<net.minecraft.nbt.Tag> ops = registries.createSerializationContext(NbtOps.INSTANCE);
        Insurance data = new Insurance();
        for (String key : tag.getAllKeys()) {
            try {
                UUID player = UUID.fromString(key);
                File.CODEC.parse(ops, tag.get(key)).resultOrPartial(m -> LOG.warn("Could not read the insurance of {}: {}", key, m)).ifPresent(f -> data.files.put(player, f));
            } catch (IllegalArgumentException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
