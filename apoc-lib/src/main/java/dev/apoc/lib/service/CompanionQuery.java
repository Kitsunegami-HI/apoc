package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;

/**
 * Who owns which companion (design doc: companions count as squad mates, the lead, 2026-12-18). Provided by
 * apoc-companion, whose companions a player takes on; each takes a place in her owner's squad ({@link SquadView}).
 * Without it nobody owns a companion. On the server. Lib 1.24.0; on duty or not, 1.25.0; counted dead, 1.33.0; following
 * him or not, 1.49.0.
 */
public interface CompanionQuery {
    /** The companions {@code player} owns, by UUID, wherever they are: loaded or not, the player online or not. */
    List<UUID> companionsOf(UUID player);

    /** Who owns {@code entity}, if it is a companion someone owns; null for anything else. */
    @Nullable
    UUID ownerOf(Entity entity);

    /**
     * Whether {@code companion}, one someone owns, is on duty (lib 1.25.0): in her owner's squad, taking a place there
     * and going with him. Off duty she takes no place and does not travel with him: recalled by her owner, or he being
     * offline, she is not in the world until she is summoned again; waiting to be rescued, in the infirmary or resting she
     * stays where she is. True for anything this query does not keep (vanilla's pets).
     */
    default boolean onDuty(UUID companion) {
        return true;
    }

    /** The companions {@code player} owns that are on duty ({@link #onDuty}): those that take places in his squad. Lib 1.25.0. */
    default List<UUID> onDutyOf(UUID player) {
        List<UUID> out = new ArrayList<>();
        for (UUID companion : companionsOf(player)) if (onDuty(companion)) out.add(companion);
        return out;
    }

    /**
     * Whether {@code companion} counts as dead (lib 1.33.0; design doc: companions, 倒下、待救和复活): not rescued by the time
     * the map refreshed where she lay, she lies held in the ark's infirmary until her owner pays her revival fee
     * ({@link RevivalFee}), and nothing else is to bring her round (the nun's treatment leaves her be). False for one
     * waiting to be rescued where she fell, for anyone else, and without apoc-companion.
     */
    default boolean countedDead(UUID companion) {
        return false;
    }

    /**
     * Whether {@code companion} is following her player as things stand (lib 1.49.0): not one he has ordered to hold a
     * place, to go to one, or to line up at a door. True for one without orders, and for anything this query does not keep.
     */
    default boolean follows(UUID companion) {
        return true;
    }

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
