package dev.apoc.companion.reserve;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.shop.Shopfront;
import dev.apoc.companion.squad.SquadConfig;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.SquadView;
import dev.apoc.lib.tag.ApocTags;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What bringing reserve operators home is worth to the reserve (the lead, 2027-01-01): trust, by how long she was out with her
 * captain and by what she had her part in bringing down, whichever of the two comes to less. So going out with her and straight
 * home is worth nothing, and neither is standing about. Her body brought home is worth a share of that, unless her own side did
 * a good part of what killed her.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Merits {
    /** How often her time is counted (ticks); how near her captain she is to be for it, and how near a kill to have had a part in it (blocks). */
    private static final int EVERY = 20;
    private static final double BESIDE = 64, NEAR = 48;
    /** What a kill of another of the squad counts for her, beside her own. */
    private static final double SHARE = 0.4;
    private static final double LEAST = 4, MOST = 200;

    private Merits() {}

    /** Goes over those of {@code player}'s reserve who are out with him and in the world. */
    private static void out(ServerPlayer player, BiConsumer<CompanionEntity, Contract> each) {
        Hires hires = Hires.of(player.server);
        for (UUID id : hires.companionsOf(player.getUUID())) {
            Contract contract = hires.contract(id);
            if (contract == null || !contract.out() || !hires.onDuty(id)) continue;
            CompanionEntity her = Whereabouts.find(player.server, id);
            if (her != null && her.isAlive()) each.accept(her, contract);
        }
    }

    @SubscribeEvent
    static void start(SortieEvent.Start event) {
        Hires hires = Hires.of(event.player().server);
        for (UUID id : hires.companionsOf(event.player().getUUID())) {
            Contract contract = hires.contract(id);
            if (contract == null || !hires.onDuty(id)) continue;
            contract.begin(event.sortieId());
            hires.setDirty();
        }
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            out(player, (her, contract) -> {
                if (her.level() != player.level() || her.distanceToSqr(player) > BESIDE * BESIDE) return;
                contract.served(EVERY);
                Hires.of(server).setDirty();
            });
        }
    }

    /** What bringing {@code victim} down counts for: how much it could take; nothing for what is no enemy. */
    static double worth(LivingEntity victim) {
        if (victim instanceof Player || victim instanceof CompanionEntity || !(victim instanceof Enemy) && !victim.getType().is(ApocTags.Entities.INFECTED)) return 0;
        return Mth.clamp(victim.getMaxHealth(), LEAST, MOST);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void killed(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        MinecraftServer server = victim.getServer();
        if (server == null) return;
        Entity by = event.getSource().getEntity();
        if (victim instanceof CompanionEntity her) {
            Contract contract = Hires.of(server).contract(her.getUUID());
            if (contract != null && by != null && by != her && SquadView.get().sameSquad(by, her)) contract.betray();
            return;
        }
        // What the fire they set or the fall they caused finishes is theirs too.
        LivingEntity killer = by instanceof LivingEntity one ? one : victim.getKillCredit();
        double worth = worth(victim);
        if (killer == null || worth == 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!SquadView.get().sameSquad(player, killer)) continue;
            out(player, (her, contract) -> {
                if (her.level() != victim.level() || her.distanceToSqr(victim) > NEAR * NEAR) return;
                contract.fought(her == killer ? worth : worth * SHARE);
                Hires.of(server).setDirty();
            });
        }
    }

    @SubscribeEvent
    static void hurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof CompanionEntity her) || her.getServer() == null || !her.reserve()) return;
        Contract contract = Hires.of(her.getServer()).contract(her.getUUID());
        if (contract == null || !contract.out()) return;
        Entity by = event.getSource().getEntity();
        contract.hurt(event.getNewDamage(), by != null && by != her && SquadView.get().sameSquad(by, her));
        Hires.of(her.getServer()).setDirty();
    }

    /** What {@code contract}'s sortie is worth, of a whole one's trust. */
    static double share(Contract contract) {
        SquadConfig.Merit m = SquadConfig.merit();
        double minutes = contract.ticks() / 1200.0;
        double time = Mth.clamp((minutes - m.leastMinutes()) / Math.max(0.01, m.fullMinutes() - m.leastMinutes()), 0, 1);
        return Math.min(time, Mth.clamp(contract.score() / m.fullScore(), 0, 1));
    }

    /** He extracted: each who is there with him comes home. */
    @SubscribeEvent
    static void extract(SortieEvent.Extract event) {
        ServerPlayer player = event.player();
        out(player, (her, contract) -> {
            contract.end();
            Hires.of(player.server).setDirty();
            if (her.level() != player.level() || her.distanceToSqr(player) > NEAR * NEAR) return;
            credit(player, her.getName(), contract, true);
        });
    }

    @SubscribeEvent
    static void fail(SortieEvent.Fail event) {
        Hires hires = Hires.of(event.player().server);
        for (UUID id : hires.companionsOf(event.player().getUUID())) {
            Contract contract = hires.contract(id);
            if (contract == null || !contract.out()) continue;
            contract.end();
            hires.setDirty();
        }
    }

    /** {@code player} has carried the body of one home who had served by {@code contract}. */
    public static void carriedHome(ServerPlayer player, Component name, Contract contract) {
        if (contract.betrayed()) {
            player.displayClientMessage(Component.translatable("apoc_companion.reserve.merit.betrayed", name), false);
            return;
        }
        credit(player, name, contract, false);
    }

    private static void credit(ServerPlayer player, Component name, Contract contract, boolean alive) {
        if (!Shopfront.get().present()) return;
        SquadConfig.Merit m = SquadConfig.merit();
        int trust = (int) Math.round(share(contract) * m.trust() * (alive ? 1 : m.bodyShare()));
        int minutes = contract.ticks() / 1200;
        if (trust <= 0) {
            player.displayClientMessage(Component.translatable("apoc_companion.reserve.merit.none", name, minutes), false);
            return;
        }
        player.displayClientMessage(Component.translatable(alive ? "apoc_companion.reserve.merit.home" : "apoc_companion.reserve.merit.body",
                name, minutes, (int) Math.round(contract.score()), trust), false);
        Shopfront.get().broughtHome(player, trust, alive).ifPresent(risen -> player.displayClientMessage(risen, false));
    }
}
