package dev.apoc.companion.compat.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;

/** TaCZ's guns, for her clips. Only touched with TaCZ there ({@link dev.apoc.companion.GunKinds}). */
public final class TaczGuns {
    private TaczGuns() {}

    /** The spec's kind of a TaCZ gun ({@link dev.apoc.companion.GunKinds#kindOf}); null for no TaCZ gun. */
    public static @Nullable String kind(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return null;
        return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> dev.apoc.companion.GunKinds.kindOf(index.getType())).orElse("rifle");
    }

    /** Whether it is worked by hand between rounds (a bolt-action rifle, a pump shotgun). */
    public static boolean manual(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        if (gun == null) return false;
        return TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(index -> index.getGunData().getBolt() == Bolt.MANUAL_ACTION).orElse(false);
    }
}
