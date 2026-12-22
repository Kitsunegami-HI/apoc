package dev.apoc.lib.service;

import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * What people have on them: for things that do something wherever they are carried (apoc-anomaly's relics, apoc-medical's
 * Geiger counter). People are players and companions ({@code #apoc:companion}). On the server. Lib 1.46.0.
 */
public final class Belongings {
    private Belongings() {}

    /**
     * One stack somebody has: the stack itself, not a copy.
     *
     * @param held in either hand
     */
    public record Thing(LivingEntity who, ItemStack stack, boolean held) {}

    /** All there are who may have something: players alive and in the game (not spectators), and companions alive where the world is loaded. */
    public static List<LivingEntity> people(MinecraftServer server) {
        List<LivingEntity> people = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (p.isAlive() && !p.isSpectator()) people.add(p);
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e instanceof LivingEntity who && who.getType().is(ApocTags.Entities.COMPANION) && who.isAlive()) people.add(who);
            }
        }
        return people;
    }

    /**
     * All {@code who} has on them, empty slots left out: in the hands, worn, in a player's inventory (and on the cursor of
     * the screen they have open), in the rig and the backpack. What is inside another thing is not looked for.
     */
    public static List<Thing> of(LivingEntity who) {
        List<Thing> things = new ArrayList<>();
        if (who instanceof ServerPlayer p) {
            for (int slot = 0; slot < p.getInventory().getContainerSize(); slot++) add(things, p, p.getInventory().getItem(slot));
            add(things, p, p.containerMenu.getCarried());
        } else {
            for (ItemStack stack : who.getAllSlots()) add(things, who, stack);
        }
        IItemHandler carried = GearQuery.get().carried(who);
        for (int slot = 0; slot < carried.getSlots(); slot++) add(things, who, carried.getStackInSlot(slot));
        return things;
    }

    private static void add(List<Thing> things, LivingEntity who, ItemStack stack) {
        if (!stack.isEmpty()) things.add(new Thing(who, stack, stack == who.getMainHandItem() || stack == who.getOffhandItem()));
    }
}
