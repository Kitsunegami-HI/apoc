package dev.apoc.trade.trust;

import dev.apoc.lib.data.Milestones;
import dev.apoc.trade.TradeMilestones;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.wallet.Mailbox;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ResourceLocationException;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How much money each player has traded with each {@link Faction}'s merchants, which is how far it trusts them
 * ({@code data/apoc_trade_trust.dat} beside the overworld).
 */
public final class Trust extends SavedData {
    private static final String NAME = "apoc_trade_trust";
    private static final Factory<Trust> FACTORY = new Factory<>(Trust::new, Trust::load, null);

    private final Map<UUID, Map<ResourceLocation, Long>> traded = new HashMap<>();

    public static Trust get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public long traded(UUID player, ResourceLocation faction) {
        return traded.getOrDefault(player, Map.of()).getOrDefault(faction, 0L);
    }

    /** {@code money} more, or what counts as money (a commission's trust). */
    public void add(UUID player, ResourceLocation faction, long money) {
        traded.computeIfAbsent(player, p -> new HashMap<>()).merge(faction, money, Long::sum);
        setDirty();
    }

    /** How far {@code faction} trusts {@code player}: level 1 and up (1 for a faction the data packs do not have). */
    public static int level(ServerPlayer player, ResourceLocation faction) {
        List<Long> trust = Faction.LOADER.get(faction).map(Faction::trust).orElse(List.of());
        long traded = get(player.server).traded(player.getUUID(), faction);
        int level = 1;
        while (level <= trust.size() && traded >= trust.get(level - 1) && Commissions.promoted(player, faction, level + 1)) level++;
        return level;
    }

    /** The level {@code player} traded enough for and needs only the promotion to; 0 if none. */
    public static int due(ServerPlayer player, ResourceLocation faction) {
        List<Long> trust = Faction.LOADER.get(faction).map(Faction::trust).orElse(List.of());
        int level = level(player, faction);
        return level <= trust.size() && get(player.server).traded(player.getUUID(), faction) >= trust.get(level - 1) ? level + 1 : 0;
    }

    /** To be called when {@code player} earned trust, that was {@code before}: {@code text}, and that it rose, if it did. */
    public static Component risen(ServerPlayer player, ResourceLocation faction, int before, Component text) {
        int now = level(player, faction);
        if (now <= before) return text;
        Milestones.grant(player, TradeMilestones.TRUST);
        return text.copy().append("\n").append(Component.translatable("apoc_trade.trust.up", name(faction), now));
    }

    /** The faction's name, or its id. */
    public static Component name(ResourceLocation faction) {
        return Faction.LOADER.get(faction).map(Faction::name).orElse(Component.literal(faction.toString()));
    }

    /** How far {@code faction} trusts {@code player} and what is wanting for the next level, in words. */
    public static Optional<Component> line(ServerPlayer player, ResourceLocation faction) {
        return Faction.LOADER.get(faction).map(f -> {
            long traded = get(player.server).traded(player.getUUID(), faction);
            int level = level(player, faction);
            if (due(player, faction) > 0) return Component.translatable("apoc_trade.trust.promotion", f.name(), level);
            if (level > f.trust().size()) return Component.translatable("apoc_trade.trust.top", f.name(), level);
            return Component.translatable("apoc_trade.trust.next", f.name(), level, Mailbox.money(f.trust().get(level - 1) - traded));
        });
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        traded.forEach((player, factions) -> {
            CompoundTag t = new CompoundTag();
            factions.forEach((faction, money) -> t.putLong(faction.toString(), money));
            tag.put(player.toString(), t);
        });
        return tag;
    }

    public static Trust load(CompoundTag tag, HolderLookup.Provider registries) {
        Trust data = new Trust();
        for (String player : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(player);
            try {
                Map<ResourceLocation, Long> factions = new HashMap<>();
                for (String faction : t.getAllKeys()) factions.put(ResourceLocation.parse(faction), t.getLong(faction));
                data.traded.put(UUID.fromString(player), factions);
            } catch (IllegalArgumentException | ResourceLocationException edited) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
