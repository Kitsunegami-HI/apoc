package dev.apoc.ark.ship;

import com.mojang.logging.LogUtils;
import dev.apoc.ark.ArkConfig;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/**
 * The condition of the ark's modules ({@link HullModule}), 0 to 100 each, and who has repaired how much of them. A new
 * world starts with every module at 100. Kept with the world ({@code data/apoc_ark_modules.dat} beside the overworld); it
 * stays when the hull is placed again. Everyone shares it: repairs are the whole server's, and the board shows who did
 * them.
 *
 * <p>Crossing {@code [modules] disabledBelow} either way is told to everyone online: a module out of action, or working
 * again (and who repaired it back).
 */
public final class HullModules extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String NAME = "apoc_ark_modules";
    private static final Factory<HullModules> FACTORY = new Factory<>(HullModules::new, HullModules::load, null);
    public static final int FULL = 100;

    /** How a module is: whole, damaged (below {@code damagedBelow}), or out of action (below {@code disabledBelow}). */
    public enum State {
        INTACT, DAMAGED, DOWN;

        public Component describe() {
            return Component.translatable("apoc_ark.module.state." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** What one player has repaired, in points of condition, under the name they had when they last did. */
    public record Contribution(String name, int points) {}

    private final Map<HullModule, Integer> condition = new EnumMap<>(HullModule.class);
    private final Map<UUID, Contribution> contributions = new HashMap<>();

    private HullModules() {
        for (HullModule m : HullModule.values()) condition.put(m, FULL);
    }

    public static HullModules get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public int condition(HullModule module) {
        return condition.getOrDefault(module, FULL);
    }

    public State state(HullModule module) {
        return state(condition(module), ArkConfig.modules());
    }

    public static State state(int condition, ArkConfig.Modules config) {
        if (condition < config.disabledBelow()) return State.DOWN;
        return condition < config.damagedBelow() ? State.DAMAGED : State.INTACT;
    }

    /** Whether {@code module} is in working order: at or above {@code disabledBelow}. Whether the hull has it is not asked. */
    public static boolean working(MinecraftServer server, HullModule module) {
        return get(server).state(module) != State.DOWN;
    }

    /**
     * Changes {@code module}'s condition by {@code delta}, kept within 0 to 100; {@code by} repaired it, if anyone. Tells
     * everyone online when it goes out of action or works again.
     *
     * @return the condition now
     */
    public static int change(MinecraftServer server, HullModule module, int delta, @Nullable ServerPlayer by) {
        HullModules modules = get(server);
        int before = modules.condition(module);
        int after = Mth.clamp(before + delta, 0, FULL);
        if (after == before) return after;
        modules.condition.put(module, after);
        modules.setDirty();
        LOG.info("The ark's {} went from {} to {}{}", module.serializedName(), before, after, by == null ? "" : ", repaired by " + by.getGameProfile().getName());
        ArkConfig.Modules config = ArkConfig.modules();
        boolean wasDown = state(before, config) == State.DOWN, isDown = state(after, config) == State.DOWN;
        if (!wasDown && isDown) {
            broadcast(server, Component.translatable("apoc_ark.module.broke", module.displayName(), after, module.whenDown()).withStyle(ChatFormatting.RED));
        } else if (wasDown && !isDown) {
            broadcast(server, (by == null ? Component.translatable("apoc_ark.module.fixed", module.displayName(), after)
                    : Component.translatable("apoc_ark.module.fixed_by", by.getGameProfile().getName(), module.displayName(), after))
                    .withStyle(ChatFormatting.GREEN));
        }
        return after;
    }

    /** Sets {@code module}'s condition, as {@link #change} would get it there. */
    public static int set(MinecraftServer server, HullModule module, int to) {
        return change(server, module, Mth.clamp(to, 0, FULL) - get(server).condition(module), null);
    }

    /** {@code player} repaired {@code points} of some module: it counts for them on the board. */
    public void credit(ServerPlayer player, int points) {
        if (points <= 0) return;
        Contribution had = contributions.get(player.getUUID());
        contributions.put(player.getUUID(), new Contribution(player.getGameProfile().getName(), (had == null ? 0 : had.points()) + points));
        setDirty();
    }

    /** What {@code player} has repaired, in points. */
    public int contributed(UUID player) {
        Contribution c = contributions.get(player);
        return c == null ? 0 : c.points();
    }

    /** Everyone who has repaired anything, most first (equal ones by name). */
    public List<Contribution> board() {
        List<Contribution> all = new ArrayList<>(contributions.values());
        all.sort(Comparator.comparingInt(Contribution::points).reversed().thenComparing(Contribution::name));
        return all;
    }

    private static void broadcast(MinecraftServer server, Component message) {
        server.getPlayerList().broadcastSystemMessage(message, false);
    }

    /** For GameTests: every module back to 100, and nobody has repaired anything. Tells nobody. */
    public void resetForTests() {
        for (HullModule m : HullModule.values()) condition.put(m, FULL);
        contributions.clear();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag modules = new CompoundTag();
        condition.forEach((m, c) -> modules.putInt(m.serializedName(), c));
        tag.put("condition", modules);
        ListTag list = new ListTag();
        contributions.forEach((id, c) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("id", id);
            e.putString("name", c.name());
            e.putInt("points", c.points());
            list.add(e);
        });
        tag.put("contributions", list);
        return tag;
    }

    public static HullModules load(CompoundTag tag, HolderLookup.Provider registries) {
        HullModules state = new HullModules();
        CompoundTag modules = tag.getCompound("condition");
        for (String key : modules.getAllKeys()) {
            HullModule.byName(key).ifPresent(m -> state.condition.put(m, Mth.clamp(modules.getInt(key), 0, FULL)));
        }
        ListTag list = tag.getList("contributions", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag e = list.getCompound(i);
            if (e.hasUUID("id")) state.contributions.put(e.getUUID("id"), new Contribution(e.getString("name"), Math.max(0, e.getInt("points"))));
        }
        return state;
    }
}
