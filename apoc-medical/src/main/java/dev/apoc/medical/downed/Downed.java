package dev.apoc.medical.downed;

import dev.apoc.lib.event.DownedEvent;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The downed mark (M0). A player is downed when their chest gives out, or by a death apoc-medical did not decide; they
 * stay down until they die or are got up. The full downed state (crawling, the 90-second clock, rescue, the lethal wound
 * after) comes in M1 (design doc, medical: downed and lethal wounds).
 */
public final class Downed {
    /** What a revived player's chest comes back to at least: a tenth. */
    static final float REVIVED_CHEST = 0.1f;

    private Downed() {}

    /**
     * Downs the player: the chest at zero, the mark set and sent to clients, whatever they were using dropped (eating,
     * drawing a bow, raising a shield) and any open container shut, {@link DownedEvent.Down} posted. Nothing if already
     * down. Does not write vanilla health; the caller does.
     */
    public static void enter(ServerPlayer player, Body body, DamageSource cause) {
        if (body.downed()) return;
        body.set(Part.CHEST, 0);
        body.setDowned(true);
        Bodies.sync(player);
        player.stopUsingItem();
        if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        NeoForge.EVENT_BUS.post(new DownedEvent.Down(player, cause));
    }

    /**
     * Gets the player up, with at least a tenth of the chest back; posts {@link DownedEvent.Revive}. M0 has no rescue
     * yet: this is for the command and tests.
     *
     * @param rescuer who helped them up; null for on their own
     */
    public static void revive(ServerPlayer player, @Nullable Entity rescuer) {
        Body body = Bodies.of(player);
        if (!body.downed()) return;
        body.setDowned(false);
        body.set(Part.CHEST, Math.max(body.hp(Part.CHEST), body.max(Part.CHEST) * REVIVED_CHEST));
        Bodies.apply(player, body);
        Bodies.sync(player);
        NeoForge.EVENT_BUS.post(new DownedEvent.Revive(player, rescuer));
    }

    /** Whether the player is downed. Either side. */
    public static boolean is(Player player) {
        Body body = Bodies.peek(player);
        return body != null && body.downed();
    }
}
