package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The ark's modules (design: ark, hull modules and air raids). Each has a condition from 0 to 100 ({@link HullModules});
 * below {@code [modules] disabledBelow} it is out of action. The blocks of the hull are never broken: damage is only this
 * number. What being out of action takes away:
 *
 * <ul>
 *   <li>{@link #ENGINE}: no voyage can be ordered or voted for. One under way goes on.</li>
 *   <li>{@link #POD_BAY}: people go down only to the camp: no standard pods, no ferry to a safehouse.</li>
 *   <li>{@link #INFIRMARY}: no respawning aboard there (the arrivals hall instead), its beds set no respawn point, and
 *   what needs it ({@code #apoc_ark:needs_infirmary}, the surgery beds) cannot be used aboard.</li>
 * </ul>
 *
 * A module with a room ({@link #room}) works only if the hull has that room. Other mods ask
 * {@code ArkQuery#moduleAvailable} with {@link #id}.
 */
public enum HullModule {
    ENGINE("engine", null),
    POD_BAY("pod_bay", ArkPoint.POD_BAY),
    INFIRMARY("infirmary", ArkPoint.INFIRMARY);

    private final String name;
    private final ResourceLocation id;
    private final @Nullable ArkPoint room;

    HullModule(String name, @Nullable ArkPoint room) {
        this.name = name;
        this.id = ApocArk.id(name);
        this.room = room;
    }

    public String serializedName() {
        return name;
    }

    /** {@code apoc_ark:<name>}, the key {@code ArkQuery#moduleAvailable} is asked with. */
    public ResourceLocation id() {
        return id;
    }

    /** The room of the hull it is, if it has one: without it in the hull, the module does not work. */
    public Optional<ArkPoint> room() {
        return Optional.ofNullable(room);
    }

    /** Its name, as players read it. */
    public Component displayName() {
        return Component.translatable("apoc_ark.module." + name);
    }

    /** What is lost while it is out of action, as players read it. */
    public Component whenDown() {
        return Component.translatable("apoc_ark.module." + name + ".down");
    }

    public static Optional<HullModule> byId(ResourceLocation id) {
        for (HullModule m : values()) {
            if (m.id.equals(id)) return Optional.of(m);
        }
        return Optional.empty();
    }

    public static Optional<HullModule> byName(String name) {
        for (HullModule m : values()) {
            if (m.name.equals(name)) return Optional.of(m);
        }
        return Optional.empty();
    }
}
