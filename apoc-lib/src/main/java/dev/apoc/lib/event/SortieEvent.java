package dev.apoc.lib.event;

import com.mojang.serialization.Codec;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.neoforged.bus.api.Event;

/**
 * A player's sortie: from entering a risk zone or landing by pod, to extracting or not. apoc-raid posts these; the
 * others settle on them (insurance, anomaly reshuffles, air raids, traders' lines). Server side, on the game bus.
 * Intel found during a sortie carries its id and is settled only on {@link Extract} of the same sortie.
 */
public abstract class SortieEvent extends Event {
    private final ServerPlayer player;
    private final UUID sortieId;

    protected SortieEvent(ServerPlayer player, UUID sortieId) {
        this.player = player;
        this.sortieId = sortieId;
    }

    public ServerPlayer player() {
        return player;
    }

    public UUID sortieId() {
        return sortieId;
    }

    /** The sortie began: the player entered a risk zone or landed. */
    public static class Start extends SortieEvent {
        private final BlockPos landing;

        public Start(ServerPlayer player, UUID sortieId, BlockPos landing) {
            super(player, sortieId);
            this.landing = landing;
        }

        public BlockPos landing() {
            return landing;
        }
    }

    /** The player extracted; what they carry and the sortie's intel are settled. */
    public static class Extract extends SortieEvent {
        private final ResourceLocation method;

        /** @param method how (such as {@code apoc_raid:fixed_point} or {@code apoc_raid:signal}) */
        public Extract(ServerPlayer player, UUID sortieId, ResourceLocation method) {
            super(player, sortieId);
            this.method = method;
        }

        public ResourceLocation method() {
            return method;
        }
    }

    /** The sortie ended without an extraction. */
    public static class Fail extends SortieEvent {
        private final Reason reason;

        public Fail(ServerPlayer player, UUID sortieId, Reason reason) {
            super(player, sortieId);
            this.reason = reason;
        }

        public Reason reason() {
            return reason;
        }
    }

    public enum Reason implements StringRepresentable {
        /** Died for good (downed and not rescued, or killed outright). */
        DIED("died"),
        /** Left the risk zone another way, such as a teleport: the sortie is given up. */
        ABANDONED("abandoned");

        public static final Codec<Reason> CODEC = StringRepresentable.fromEnum(Reason::values);
        private final String name;

        Reason(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }
}
