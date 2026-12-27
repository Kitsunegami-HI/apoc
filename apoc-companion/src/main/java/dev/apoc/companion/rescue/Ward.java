package dev.apoc.companion.rescue;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.hub.Whereabouts;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.recruit.Roster;
import dev.apoc.companion.squad.Beds;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.Wallet;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Temporary bedside visits use existing beds. No permanent public bed allocation and no combat slot. */
public final class Ward {
    private Ward() {}

    static Component text(String key, Object... args) {
        return Component.translatable("apoc_companion.care." + key, args);
    }

    private static SquadControl.Outcome no(String key) { return SquadControl.Outcome.no(text(key)); }

    // The future cabin can supply another destination here. Do not force-load a hospital or use another room through walls.
    private static Beds.Bed destination(ServerPlayer player) {
        var level = player.serverLevel();
        if (Rescues.inDanger(player)) return null;
        var from = player.getEyePosition();
        var aimed = player.pick(6, 1, false);
        BlockPos target = aimed instanceof net.minecraft.world.phys.BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                ? b.getBlockPos() : null;
        Beds.Bed best = null;
        double closest = 36;
        for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-6, -2, -6), player.blockPosition().offset(6, 2, 6))) {
            if (!level.hasChunkAt(pos) || !pos.equals(target) && !level.getBlockState(pos).is(net.minecraft.tags.BlockTags.BEDS)) continue;
            Beds.Bed bed = Beds.at(level, pos);
            if (bed == null || bed.taken() || !level.hasChunkAt(bed.head()) || !level.hasChunkAt(bed.foot())) continue;
            boolean pointed = bed.head().equals(target) || bed.foot().equals(target);
            if (bed.surgery() && !pointed) continue;
            if (!level.mayInteract(player, bed.head()) || !level.mayInteract(player, bed.foot())
                    || RegionQuery.get().risk(level, bed.head()) || RegionQuery.get().risk(level, bed.foot())) continue;
            if (!level.getBlockState(bed.head().above()).getCollisionShape(level, bed.head().above()).isEmpty()
                    || !level.getBlockState(bed.foot().above()).getCollisionShape(level, bed.foot().above()).isEmpty()) continue;
            Vec3 at = Vec3.atCenterOf(bed.head()).add(0, .45, 0);
            double d = from.distanceToSqr(at);
            if (d > 36 || !pointed && d >= closest) continue;
            if (level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                    .getType() != HitResult.Type.MISS) continue;
            if (pointed) return bed;
            best = bed;
            closest = d;
        }
        return best;
    }

    public static SquadControl.Outcome bed(ServerPlayer owner, Hires.Hire hire, @Nullable CompanionEntity her, boolean summon) {
        Hires hires = Hires.of(owner.server);
        UUID id = hire.companion();
        if (!owner.getUUID().equals(hire.owner()) || !hire.aboard() || hires.care(id) == null
                || !hires.of(id).filter(hire::equals).isPresent() || Rescues.restLeft(hire) == 0) return no("busy");
        if (summon) {
            if (her != null || !hires.parked(id) || Rescues.inDanger(owner)) return no("safe");
            var target = destination(owner);
            if (target == null || !Roster.admitBed(owner, hire, target)) return no("no_bed");
        } else {
            if (her == null || MedicalApi.get().tended(her) || !Roster.dischargeBed(hires, hire, her)) return no("busy");
        }
        Hires.write(owner.server);
        return SquadControl.Outcome.done(text(summon ? "arrived" : "stored"));
    }

    static void tick(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        var hires = Hires.of(server);
        var plan = hires.care(hire.companion());
        if (Rescues.restLeft(hire) == 0) {
            finish(server, hire, her);
            return;
        }
        if (her == null || plan == null) return;
        ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
        if (her.bed() == null || owner == null || owner.level() != her.level() || owner.distanceToSqr(her) > 16 * 16) {
            if ((her.bed() == null || owner == null || ++plan.away >= 30) && !MedicalApi.get().tended(her))
                Roster.dischargeBed(hires, hire, her);
            return;
        }
        plan.away = 0;
        if (plan.attending() && near(owner, her)) {
            if (plan.stage() >= 1 && unstable(her) && !MedicalApi.get().tended(her)) {
                plan.pause();
                owner.displayClientMessage(text("unstable"), true);
                return;
            }
            boolean done = plan.advance(20);
            hires.setDirty();
            if (done && !MedicalApi.get().tended(her) && (plan.stage() == 0 || !unstable(her))) {
                int completed = plan.stage();
                long until = plan.complete(hire.restUntil(), System.currentTimeMillis());
                if (until <= System.currentTimeMillis()) {
                    finish(server, hire, her);
                    owner.sendSystemMessage(text("ready", her.getDisplayName()));
                } else {
                    hires.setPlight(hire.companion(), Plight.RESTING, 0, until, true);
                    owner.sendSystemMessage(text("next", her.getDisplayName(), text("stage." + (completed + 1)),
                            Rescues.clock(Rescues.restLeft(hires.of(hire.companion()).orElseThrow()))));
                }
            } else if (plan.left() % 10 == 0) {
                owner.displayClientMessage(text("progress", plan.stage() + 1, text("stage." + plan.stage()), Rescues.clock(plan.left())), true);
            }
        }
    }

    public static boolean near(ServerPlayer player, CompanionEntity patient) {
        var medical = MedicalApi.get();
        return player.level() == patient.level() && player.isAlive() && !player.isSpectator() && patient.isAlive()
                && player.getUUID().equals(patient.getOwnerUUID()) && patient.bed() != null
                && !medical.isDowned(player) && !medical.isOut(player) && !medical.isHeld(patient)
                && !medical.isDowned(patient) && !medical.isOut(patient)
                && player.distanceToSqr(patient) <= 36 && player.hasLineOfSight(patient);
    }

    public static boolean unstable(CompanionEntity her) {
        var api = MedicalApi.get();
        return api.isHeld(her) || api.isDowned(her) || api.isOut(her)
                || api.treatment(her).filter(t -> t.lethal() || t.disabled() > 0).isPresent();
    }

    public static SquadControl.Outcome nurse(ServerPlayer owner, UUID id, long expected) {
        var hires = Hires.of(owner.server);
        var plan = hires.care(id);
        var hire = hires.of(id).orElse(null);
        var her = Whereabouts.find(owner.server, id);
        if (plan == null || hire == null || !owner.getUUID().equals(hire.owner()) || !hire.aboard()
                || hire.plight() != Plight.RESTING || Rescues.restLeft(hire) == 0
                || expected != 2L * plan.stage() + (plan.attending() ? 1 : 0)) return no("busy");
        if (her == null || !near(owner, her)) return no("closer");
        if (plan.attending()) {
            plan.pause();
            return SquadControl.Outcome.done(text("paused"));
        }
        if (plan.stage() >= 1 && unstable(her)) return no("unstable");
        plan.start();
        return SquadControl.Outcome.done(text("hint." + plan.stage()));
    }

    static void finish(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        var hires = Hires.of(server);
        if (her != null && !MedicalApi.get().tended(her)) Roster.dischargeBed(hires, hire, her);
        Rescues.well(server, hire);
    }

    public static SquadControl.Outcome expedite(ServerPlayer owner, UUID id, long episode, long quote) {
        var hires = Hires.of(owner.server);
        var hire = hires.of(id).orElse(null);
        var plan = hires.care(id);
        if (hire == null || hire.plight() != Plight.RESTING || !hire.aboard() || !hire.owner().equals(owner.getUUID())
                || plan == null || plan.episode != episode) return no("busy");
        var her = Whereabouts.find(owner.server, id);
        if (her == null && !hires.parked(id) || her != null && MedicalApi.get().tended(her)) return no("busy");
        long fee = Rescues.fee(owner);
        if (quote != fee || fee <= 0) return no("quote");
        if (System.currentTimeMillis() >= hire.restUntil()) return no("ended");
        if (!Wallet.get().withdraw(owner.getUUID(), fee, Rescues.REVIVAL))
            return SquadControl.Outcome.no(Component.translatable("apoc_companion.rescue.short",
                    dev.apoc.companion.hub.Who.name(hire.who()), Math.max(1, fee - Wallet.get().balance(owner.getUUID()))));
        finish(owner.server, hire, her);
        Hires.write(owner.server);
        return SquadControl.Outcome.done(text("paid", fee));
    }
}
