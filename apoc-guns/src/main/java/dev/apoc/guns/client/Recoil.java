package dev.apoc.guns.client;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.modifier.ParameterizedCache;
import com.tacz.guns.api.modifier.ParameterizedCachePair;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.attachment.Modifier;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.skill.GunSkills;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.service.Skills;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * How hard a special round kicks ({@code recoil}), and how much of any kick the player's skill with the gun takes off it
 * ({@link GunSkills}). TaCZ works the kick out of what the gun's attachments come to, as it hears the gun fired: for that long
 * they come to as much more, or less.
 */
final class Recoil {
    private static ParameterizedCachePair<Float, Float> was;

    private Recoil() {}

    static void kick(GunFireEvent event) {
        if (!event.getLogicalSide().isClient() || event.getShooter() != Minecraft.getInstance().player) return;
        AttachmentCacheProperty cache = IGunOperator.fromLivingEntity(event.getShooter()).getCacheProperty();
        ResourceLocation ammo = Loads.ammo(event.getGunItemStack());
        if (cache == null || ammo == null) return;
        double skill = GunSkills.times(event.getShooter(), Skills.RECOIL);
        double times = skill * Loads.next(event.getGunItemStack()).flatMap(RoundTypes::get).map(round -> round.change("recoil", ammo, 1.0)).orElse(1.0);
        if (times == 1 && skill == 1) return;
        was = cache.getCache(GunProperties.RECOIL.name());
        set(cache, ParameterizedCachePair.of(List.of(times(was.left(), times)), List.of(times(was.right(), skill)), was.left().getDefaultValue(), was.right().getDefaultValue()));
    }

    static void kicked(GunFireEvent event) {
        if (!event.getLogicalSide().isClient() || was == null) return;
        set(IGunOperator.fromLivingEntity(event.getShooter()).getCacheProperty(), was);
        was = null;
    }

    private static void set(AttachmentCacheProperty cache, ParameterizedCachePair<Float, Float> recoil) {
        cache.setCache(GunProperties.RECOIL, recoil);
    }

    /** The same as {@code recoil}, so many times over. It is a straight line, unless a script bends it, which is past knowing. */
    @SuppressWarnings("deprecation") // the only setters there are
    private static Modifier times(ParameterizedCache<Float> recoil, double times) {
        double none = recoil.eval(0), slope = recoil.eval(1) - none;
        Modifier modifier = new Modifier();
        modifier.setPercent(slope * times - 1);
        modifier.setAddend(slope == 0 ? 0 : none / slope);
        return modifier;
    }
}
