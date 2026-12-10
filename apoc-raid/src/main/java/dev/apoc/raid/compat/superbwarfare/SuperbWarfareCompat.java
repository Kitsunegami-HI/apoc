package dev.apoc.raid.compat.superbwarfare;

import com.atsuishio.superbwarfare.api.event.ShootEvent;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.GunType;
import com.atsuishio.superbwarfare.data.gun.value.AttachmentType;
import dev.apoc.raid.compat.GunMods;
import dev.apoc.raid.noise.Gunshots;

/**
 * Superb Warfare (built against 0.8.9.2): its shots are heard, but not its bow, taser and repair tool. Its explosions are
 * explosions like any other ({@code ExplosionEvent.Detonate}). Loaded only when it is installed.
 */
public final class SuperbWarfareCompat {
    /** The barrel attachment that is a silencer, as its {@code GunItem} has it for its sounds. */
    private static final int SILENCER = 2;

    private SuperbWarfareCompat() {}

    public static void init() {
        GunMods.listen("superbwarfare", ShootEvent.Post.class, SuperbWarfareCompat::onShot);
    }

    /** After each shot, however many pellets. */
    private static void onShot(ShootEvent.Post event) {
        GunData gun = event.getData();
        if (event.getShooter() == null || gun.get(GunProp.GUN_TYPE) == GunType.SPECIAL) return;
        Gunshots.shot(event.getShooter(), gun.attachment.get(AttachmentType.BARREL) == SILENCER);
    }
}
