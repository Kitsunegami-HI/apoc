package dev.apoc.lib.data;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;

/**
 * Milestones: the firsts of a player's, each a vanilla advancement (design: coupling rule 5), which quests, guide books
 * and {@link Conditions.Advancement} can wait on. One that vanilla has a trigger for needs no code; one that only a mod
 * knows of has {@code minecraft:impossible} for its criterion, and is granted here. They hang from the lib's
 * {@code apoc:root}, so all the mods' are on one tab. Lib 1.6.0.
 */
public final class Milestones {
    private Milestones() {}

    /**
     * Grants {@code player} the advancement {@code id}, all of it.
     *
     * @return whether they had not got it yet; false too if no data pack has it
     */
    public static boolean grant(ServerPlayer player, ResourceLocation id) {
        AdvancementHolder advancement = player.server.getAdvancements().get(id);
        if (advancement == null) return false;
        PlayerAdvancements advancements = player.getAdvancements();
        boolean granted = false;
        for (String criterion : advancements.getOrStartProgress(advancement).getRemainingCriteria()) granted |= advancements.award(advancement, criterion);
        return granted;
    }
}
