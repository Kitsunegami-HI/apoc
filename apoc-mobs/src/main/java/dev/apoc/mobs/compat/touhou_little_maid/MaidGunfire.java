package dev.apoc.mobs.compat.touhou_little_maid;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidHurtEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.init.ModDamageTypes;
import dev.apoc.mobs.ai.PlayerSide;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ExplosionEvent;

/**
 * Gunfire hurts the maids of Touhou Little Maid (built against 1.5.4) as it hurts players. TLM spares a maid someone owns
 * every TaCZ bullet and the blast of one, whoever fired it, so that her owner and the other maids cannot hurt her; but so
 * bandits and bosses shoot at her and she never takes a scratch. What she is spared of fire from the players' side
 * ({@link PlayerSide}: players, maids, pets) she still is; of anyone else's, she is not. Loaded only when TLM and TaCZ are
 * both installed.
 */
public final class MaidGunfire {
    /** The maids in a blast of gunfire from someone not on the players' side, before TLM takes them out of it. */
    private static final Map<Explosion, List<Entity>> CAUGHT = new WeakHashMap<>();

    private MaidGunfire() {}

    public static void register() {
        // TLM's own listeners are at the default priority: its maid's hurt is called off before this, and its maids are
        // taken out of a blast between these two.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, MaidHurtEvent.class, MaidGunfire::hurt);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ExplosionEvent.Detonate.class, MaidGunfire::caught);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ExplosionEvent.Detonate.class, MaidGunfire::putBack);
    }

    /** A maid's hurt called off that is gunfire not from the players' side goes ahead after all. */
    static void hurt(MaidHurtEvent event) {
        DamageSource source = event.getSource();
        if (event.isCanceled() && gunfire(source) && !PlayerSide.is(source.getEntity())) event.setCanceled(false);
    }

    /** What TLM spares her of: a TaCZ bullet, or the blast of one. */
    private static boolean gunfire(DamageSource source) {
        return source.is(ModDamageTypes.BULLETS_TAG)
                || source.is(DamageTypeTags.IS_EXPLOSION) && source.getDirectEntity() instanceof EntityKineticBullet;
    }

    /** Before TLM: the maids a bullet's blast catches, if whoever fired it is not on the players' side. */
    static void caught(ExplosionEvent.Detonate event) {
        Explosion blast = event.getExplosion();
        if (!(blast.getDirectSourceEntity() instanceof EntityKineticBullet) || PlayerSide.is(blast.getIndirectSourceEntity())) return;
        List<Entity> maids = event.getAffectedEntities().stream().filter(e -> e instanceof EntityMaid).toList();
        if (!maids.isEmpty()) CAUGHT.put(blast, maids);
    }

    /** After TLM: those maids back in the blast. */
    static void putBack(ExplosionEvent.Detonate event) {
        List<Entity> maids = CAUGHT.remove(event.getExplosion());
        if (maids == null) return;
        List<Entity> affected = event.getAffectedEntities();
        for (Entity maid : maids) if (!affected.contains(maid)) affected.add(maid);
    }
}
