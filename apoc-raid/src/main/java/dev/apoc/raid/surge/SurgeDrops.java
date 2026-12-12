package dev.apoc.raid.surge;

import dev.apoc.raid.ApocRaid;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/**
 * What only a surge has to give (design doc: corpses and surges): a monster of a surge's waves ({@link Surges#SURGE})
 * drops from the loot table {@link #TABLE} as well as its own, rolled as an entity's death loot is. The table is data:
 * raid's own rolls one item of the item tag {@code #apoc_raid:surge_drops} (other mods' items in it, such as apoc-ark's
 * fuel, are optional), now and then, if a player killed it. Nothing with {@code doMobLoot} off, as for any death loot.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class SurgeDrops {
    public static final ResourceKey<LootTable> TABLE = ResourceKey.create(Registries.LOOT_TABLE, ApocRaid.id("surge/drops"));
    /** For the GameTests: rolled in place of {@link #TABLE} while set. */
    private static volatile @Nullable ResourceKey<LootTable> testTable;

    private SurgeDrops() {}

    /** For the GameTests: surge monsters drop from {@code table} instead; null to go back to {@link #TABLE}. */
    public static void tableForTests(@Nullable ResourceKey<LootTable> table) {
        testTable = table;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onDrops(LivingDropsEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return;
        if (!mob.hasData(Surges.SURGE) || mob.getData(Surges.SURGE) == 0 || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) return;
        ResourceKey<LootTable> key = testTable != null ? testTable : TABLE;
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        DamageSource source = event.getSource();
        LootParams.Builder params = new LootParams.Builder(level)
                .withParameter(LootContextParams.THIS_ENTITY, mob)
                .withParameter(LootContextParams.ORIGIN, mob.position())
                .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, source.getEntity())
                .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, source.getDirectEntity());
        Player killer = killer(mob, source);
        if (event.isRecentlyHit() && killer != null) params.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, killer).withLuck(killer.getLuck());
        table.getRandomItems(params.create(LootContextParamSets.ENTITY),
                stack -> event.getDrops().add(new ItemEntity(level, mob.getX(), mob.getY(), mob.getZ(), stack)));
    }

    /** The player who killed it, if one did: who dealt the blow, or else who last hurt it. */
    private static @Nullable Player killer(Mob mob, DamageSource source) {
        if (source.getEntity() instanceof Player player) return player;
        return mob.getLastHurtByMob() instanceof Player player ? player : null;
    }
}
