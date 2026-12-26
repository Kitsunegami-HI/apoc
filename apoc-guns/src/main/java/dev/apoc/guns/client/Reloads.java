package dev.apoc.guns.client;

import dev.apoc.guns.skill.GunSkills;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * What the player sees and hears of his own reload, as much faster as he reloads ({@link GunSkills#reload}). TaCZ plays the
 * gun's animation by a clock, and the sounds in it as the clock comes to them: for a reload's, the clock runs faster, so that
 * hands, magazine and sounds stay together. A gun whose reload is one long sound has that played as much faster.
 */
public final class Reloads {
    private Reloads() {}

    /** What of {@code elapsed} an animation called {@code name} is to go on by. */
    public static long elapsed(String name, long elapsed) {
        return name.startsWith("reload") ? Math.round(elapsed * faster()) : elapsed;
    }

    /** The pitch of {@code whose} reload in one sound. */
    public static float pitch(Entity whose, float pitch) {
        return whose == Minecraft.getInstance().player ? (float) (pitch * faster()) : pitch;
    }

    private static double faster() {
        return Tacz.known() && Minecraft.getInstance().player != null ? GunSkills.faster(Minecraft.getInstance().player) : 1;
    }
}
