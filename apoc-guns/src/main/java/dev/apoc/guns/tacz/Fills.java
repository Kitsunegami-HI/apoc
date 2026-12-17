package dev.apoc.guns.tacz;

import com.tacz.guns.api.item.IAmmo;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.lib.service.GunRounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Special rounds other mods put into guns and ammunition (lib 1.22.0's {@link GunRounds}): a boss's gun, loaded with
 * armour-piercing rounds each time she reloads, and those she leaves dead. Only a round there is, made in the gun's
 * calibre; others are left ordinary.
 */
public final class Fills implements GunRounds {
    @Override
    public void fill(ItemStack gun, ResourceLocation round) {
        ResourceLocation ammo = Loads.ammo(gun);
        if (ammo != null && madeIn(round, ammo)) Loads.fill(gun, Round.of(round));
    }

    @Override
    public void mark(ItemStack stack, ResourceLocation round) {
        if (!(stack.getItem() instanceof IAmmo type)) return;
        ResourceLocation ammo = type.getAmmoId(stack);
        if (madeIn(round, ammo)) Loads.mark(stack, ammo, Round.of(round));
    }

    private static boolean madeIn(ResourceLocation round, ResourceLocation ammo) {
        return RoundTypes.get(round).filter(type -> type.madeIn(ammo)).isPresent();
    }
}
