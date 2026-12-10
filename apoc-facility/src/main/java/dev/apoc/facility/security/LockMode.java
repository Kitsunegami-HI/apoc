package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;

import java.util.function.IntFunction;

/** Which credential track(s) a lock accepts. */
public enum LockMode implements StringRepresentable {
    /** Physical durable keys only (direct click on mechanical lock doors). */
    KEY_ONLY(0, "key"),
    /** Electronic reusable keycards only (swiped at a keycard reader). */
    KEYCARD_ONLY(1, "keycard"),
    /** Either a physical key or an electronic keycard matching the lock. */
    EITHER(2, "either");

    public static final Codec<LockMode> CODEC = StringRepresentable.fromEnum(LockMode::values);
    private static final IntFunction<LockMode> BY_ID = ByIdMap.continuous(LockMode::id, values(), ByIdMap.OutOfBoundsStrategy.CLAMP);
    public static final StreamCodec<ByteBuf, LockMode> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, LockMode::id);

    private final int id;
    private final String serializedName;

    LockMode(int id, String serializedName) {
        this.id = id;
        this.serializedName = serializedName;
    }

    public int id() {
        return id;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public boolean accepts(boolean isKey, boolean isKeycard) {
        return switch (this) {
            case KEY_ONLY -> isKey;
            case KEYCARD_ONLY -> isKeycard;
            case EITHER -> isKey || isKeycard;
        };
    }
}
