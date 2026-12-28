package dev.apoc.guns.skill;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.util.time.GunTime;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.lib.service.Skills;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Skill with guns (lib 1.55.0 {@link Skills}), each kind of gun by itself: practised by the damage a player's or a
 * companion's rounds do to an enemy; a player who has it reloads quicker, and his gun kicks less (the client's {@code
 * Recoil}). A companion reloads and aims by herself (apoc-companion).
 */
public final class GunSkills {
    private GunSkills() {}

    /** The skill with {@code gun}; null for none (no gun, a launcher). Either side. */
    public static @Nullable ResourceLocation of(ItemStack gun) {
        IGun item = IGun.getIGunOrNull(gun);
        return item == null ? null : of(item.getGunId(gun));
    }

    /** The skill with TaCZ's gun {@code id}, by its type; a gun pack's own type is a rifle's. */
    public static @Nullable ResourceLocation of(ResourceLocation id) {
        return TimelessAPI.getCommonGunIndex(id).map(index -> switch (index.getType()) {
            case "pistol" -> Skills.PISTOL;
            case "smg" -> Skills.SMG;
            case "sniper", "dmr" -> Skills.SNIPER;
            case "shotgun" -> Skills.SHOTGUN;
            case "mg" -> Skills.MACHINE_GUN;
            case "rpg" -> null;
            default -> Skills.RIFLE;
        }).orElse(null);
    }

    /** What {@code who}'s skill with the gun in their hand multiplies {@code what} by. Either side. */
    public static double times(LivingEntity who, ResourceLocation what) {
        ResourceLocation skill = of(who.getMainHandItem());
        return skill == null ? 1 : Skills.get().times(who, skill, what);
    }

    public static void listen() {
        Tacz.listen(EventPriority.NORMAL, LivingDamageEvent.Post.class, GunSkills::hit);
        Tacz.listen(EventPriority.NORMAL, PlayerTickEvent.Post.class, event -> {
            if (!event.getEntity().level().isClientSide()) reload(event.getEntity(), GunTime.nowMillis());
        });
    }

    /** What a round did to an enemy: no more than all the health it has, however much too hard it was hit. */
    private static void hit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getDirectEntity() instanceof EntityKineticBullet bullet) || !(event.getEntity() instanceof Enemy)
                || !(event.getSource().getEntity() instanceof LivingEntity shooter)) return;
        ResourceLocation skill = of(bullet.getGunId());
        if (skill != null) Skills.get().did(shooter, skill, Math.min(event.getNewDamage(), event.getEntity().getMaxHealth()));
    }

    /** Of a player reloading: when he was last seen to, by TaCZ's clock, and the part of a millisecond he saved over that. */
    private record Saved(long at, double over) {}

    private static final Map<Player, Saved> RELOADING = new WeakHashMap<>();

    /**
     * {@code player} reloads as quickly as he knows how. TaCZ, and the guns' own scripts, go by how long ago the reload began:
     * that goes back, tick by tick, by what he saves, so that every step of it comes as much sooner. His own client plays what
     * he sees and hears of it as much faster (its {@code Reloads}).
     */
    public static void reload(Player player, long now) {
        ShooterDataHolder data = IGunOperator.fromLivingEntity(player).getDataHolder();
        if (data.reloadTimestamp < 0 || !data.reloadStateType.isReloading()) {
            RELOADING.remove(player);
            return;
        }
        Saved before = RELOADING.getOrDefault(player, new Saved(data.reloadTimestamp, 0));
        double saves = (now - before.at) * (faster(player) - 1) + before.over;
        data.reloadTimestamp -= (long) saves;
        RELOADING.put(player, new Saved(now, saves - (long) saves));
    }

    /** How many times as fast {@code player} reloads the gun in his hand. Either side. */
    public static double faster(Player player) {
        return 1 / Math.max(0.1, times(player, Skills.RELOAD_TIME));
    }
}
