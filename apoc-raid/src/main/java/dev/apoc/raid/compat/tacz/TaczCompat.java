package dev.apoc.raid.compat.tacz;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import dev.apoc.lib.service.GunshotLoudness;
import dev.apoc.raid.compat.GunMods;
import dev.apoc.raid.noise.Gunshots;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.world.entity.LivingEntity;

/** Timeless and Classics Zero (built against 1.2.0-hotfix2): its shots are heard, and its guns found. Loaded only when it is installed. */
public final class TaczCompat {
    private TaczCompat() {}

    public static void init() {
        GunMods.listen("tacz", GunFirePostEvent.class, TaczCompat::onShot);
        GunMods.loot("tacz", new TaczLoot());
    }

    /** After each shot, however many pellets: as loud as its round makes it (apoc-guns tells it, lib 1.21.0). */
    private static void onShot(GunFirePostEvent event) {
        if (event.getLogicalSide().isServer()) {
            Gunshots.shot(event.getShooter(), silenced(event.getShooter()), GunshotLoudness.get().of(event.getShooter()));
        }
    }

    /** Whether the gun {@code shooter} holds is silenced, as TaCZ itself keeps it for its sounds: how far one is heard, and that. */
    private static boolean silenced(LivingEntity shooter) {
        AttachmentCacheProperty gun = IGunOperator.fromLivingEntity(shooter).getCacheProperty();
        Pair<Integer, Boolean> silence = gun == null ? null : gun.getCache(GunProperties.SILENCE);
        return silence != null && silence.right();
    }
}
