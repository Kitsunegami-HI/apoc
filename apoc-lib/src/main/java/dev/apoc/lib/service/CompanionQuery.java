package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;

/**
 * Who owns which companion (design doc: companions count as squad mates, the lead, 2026-12-18). Provided by
 * apoc-companion, whose companions a player takes on; each takes a place in her owner's squad ({@link SquadView}).
 * Without it nobody owns a companion. On the server. Lib 1.24.0.
 */
public interface CompanionQuery {
    /** The companions {@code player} owns, by UUID, wherever they are: loaded or not, the player online or not. */
    List<UUID> companionsOf(UUID player);

    /** Who owns {@code entity}, if it is a companion someone owns; null for anything else. */
    @Nullable
    UUID ownerOf(Entity entity);

    CompanionQuery ABSENT = new CompanionQuery() {
        @Override
        public List<UUID> companionsOf(UUID player) {
            return List.of();
        }

        @Override
        public @Nullable UUID ownerOf(Entity entity) {
            return null;
        }
    };
    ServiceKey<CompanionQuery> KEY = new ServiceKey<>(ApocLib.id("companion"), CompanionQuery.class, ABSENT);

    static CompanionQuery get() {
        return ApocServices.get(KEY);
    }
}
