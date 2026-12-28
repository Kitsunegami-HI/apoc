package dev.apoc.companion.rescue;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.body.Meals;
import dev.apoc.companion.bond.Bond;
import dev.apoc.companion.bond.Disposition;
import dev.apoc.companion.hub.HubActions;
import dev.apoc.companion.speech.Speech;
import dev.apoc.lib.event.PlayerActionEvent;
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
import net.minecraft.tags.BlockTags;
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

    /** Point at either half to choose. Otherwise prefer a visible recovery pod, leaving ordinary surgery beds alone. */
    private static @Nullable Beds.Bed destination(ServerPlayer player) {
        var level = player.serverLevel();
        var from = player.getEyePosition();
        var aimed = player.pick(6, 1, false);
        BlockPos target = aimed instanceof net.minecraft.world.phys.BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                ? b.getBlockPos() : null;
        Beds.Bed best = null;
        boolean bestPod = false;
        double closest = Double.POSITIVE_INFINITY;
        for (BlockPos pos : BlockPos.betweenClosed(player.blockPosition().offset(-6, -2, -6), player.blockPosition().offset(6, 2, 6))) {
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            boolean pod = Beds.pod(state);
            if (pod ? !Beds.loadedPodHead(level, pos, state) : !pos.equals(target) && !state.is(BlockTags.BEDS)) continue;
            Beds.Bed bed = Beds.at(level, pos.immutable());
            if (bed == null || bed.taken() || !level.hasChunkAt(bed.head()) || !level.hasChunkAt(bed.foot())) continue;
            boolean pointed = bed.head().equals(target) || bed.foot().equals(target);
            if (bed.surgery() && !pod && !pointed) continue;
            Vec3 at = Vec3.atCenterOf(bed.head()).add(0, .45, 0);
            double d = from.distanceToSqr(at);
            if (d > 36 || !pointed && (bestPod && !pod || pod == bestPod && d >= closest)) continue;
            if (!pod && (!level.mayInteract(player, bed.head()) || !level.mayInteract(player, bed.foot()))) continue;
            if (!Beds.operational(player, bed) || RegionQuery.get().risk(level, bed.head()) || RegionQuery.get().risk(level, bed.foot())) continue;
            if (!Beds.clear(level, bed.head(), pod) || !Beds.clear(level, bed.foot(), pod)) continue;
            if (level.clip(new ClipContext(from, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
                    .getType() != HitResult.Type.MISS) continue;
            if (pointed) return bed;
            best = bed;
            bestPod = pod;
            closest = d;
        }
        return best;
    }

    public static SquadControl.Outcome bed(ServerPlayer owner, Hires.Hire hire, @Nullable CompanionEntity her, boolean summon) {
        Hires hires = Hires.of(owner.server);
        UUID id = hire.companion();
        if (!owner.getUUID().equals(hire.owner()) || !hire.aboard() || hires.care(id) == null
                || !hires.of(id).filter(hire::equals).isPresent() || Rescues.restLeft(hire) == 0) return no("busy");
        String message = "stored";
        if (summon) {
            if (her != null || !hires.parked(id) || Rescues.inDanger(owner)) return no("safe");
            var target = destination(owner);
            if (target == null || !Roster.admitBed(owner, hire, target)) return no("no_bed");
            message = Beds.pod(owner.level().getBlockState(target.head())) ? "pod" : "arrived";
        } else {
            if (her == null || MedicalApi.get().tended(her) || MedicalApi.get().isDowned(her) || MedicalApi.get().isOut(her) || !Roster.dischargeBed(hires, hire, her)) return no("busy");
        }
        Hires.write(owner.server);
        return SquadControl.Outcome.done(text(message));
    }

    static void tick(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        var hires = Hires.of(server);
        var plan = hires.care(hire.companion());
        if (Rescues.restLeft(hire) == 0) {
            finish(server, hire, her);
            return;
        }
        if (her == null || plan == null) return;
        if (her.bed() == null && (MedicalApi.get().isDowned(her) || MedicalApi.get().isOut(her))) {
            plan.pause();
            her.bedside(0);
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(hire.owner());
        if (her.bed() == null || owner == null || owner.level() != her.level() || owner.distanceToSqr(her) > 16 * 16) {
            if ((her.bed() == null || owner == null || ++plan.away >= 30) && !MedicalApi.get().tended(her))
                Roster.dischargeBed(hires, hire, her);
            return;
        }
        plan.away = 0;
        boolean present = near(owner, her);
        boolean active = plan.attending() && present;
        her.bedside((plan.stage() + 1) | (active ? 8 : 0) | (plan.assisted() ? 16 : 0) | plan.direction());
        if (active) {
            if (plan.stage() == 2 && !plan.assisted()) {
                boolean quiet = owner.isShiftKeyDown() && owner.getDeltaMovement().horizontalDistanceSqr() < .004;
                plan.quietSeconds = quiet ? plan.quietSeconds + 1 : 0;
                if (plan.quietSeconds >= 5) aid(owner, her, plan);
            }
            if (plan.stage() == 1 && MedicalApi.get().tended(her) && !plan.assisted()) aid(owner, her, plan);
            if (plan.stage() >= 1 && unstable(her) && !MedicalApi.get().tended(her)) {
                plan.pause();
                owner.displayClientMessage(text("unstable"), true);
                return;
            }
            boolean done = plan.advance(20);
            hires.setDirty();
            if (done && !MedicalApi.get().tended(her) && (plan.stage() == 0 || !unstable(her))) {
                int completed = plan.stage();
                boolean returnToDuty = completed == 3 && plan.assisted() && !Rescues.inDanger(owner)
                        && !Rescues.inDanger(server, hire, her) && dev.apoc.lib.service.SquadView.get().room(owner) > 0;
                if (completed == 3) remember(owner, her, plan);
                remark(her, completed == 3 ? "done" : "step" + (completed + 1));
                long until = plan.complete(hire.restUntil(), System.currentTimeMillis());
                if (until <= System.currentTimeMillis()) {
                    if (returnToDuty) {
                        her.bedside(0);
                        her.getUpFromBed();
                        hires.setOnDuty(hire.companion(), true);
                        Rescues.well(server, hires.of(hire.companion()).orElseThrow());
                        dev.apoc.companion.squad.Squads.returned(owner, hire.companion());
                        her.act("act_thanks", 42);
                        owner.sendSystemMessage(text("returned", her.getDisplayName()));
                    } else {
                        finish(server, hire, her);
                        owner.sendSystemMessage(text("ready", her.getDisplayName()));
                    }
                } else {
                    hires.setPlight(hire.companion(), Plight.RESTING, 0, until, true);
                    her.bedside(1 + plan.stage());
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
        her.bedside((9 + plan.stage()) | (plan.assisted() ? 16 : 0) | plan.direction());
        remark(her, "step" + plan.stage());
        return SquadControl.Outcome.done(text("hint." + plan.stage()));
    }

    private static void remark(CompanionEntity her, String line) {
        String key = her.character().getPath();
        if (switch (key) {
            case "senryou", "nekoyashiki", "kotoba", "kosaka_akane", "uzuki_akari", "makino_haru", "haibara_yui" -> true;
            default -> false;
        }) Speech.aside(her, "apoc_companion.care." + key + "." + line);
    }

    private static void remember(ServerPlayer owner, CompanionEntity her, CarePlan plan) {
        var hires = Hires.of(owner.server);
        var history = hires.bond(owner.getUUID(), her.getUUID());
        boolean injuredByOwner = history.recent(Bond.Event.HIT, her.level().getGameTime(), 24000);
        if (plan.abandoned || injuredByOwner) {
            // Record the visit without rewarding abandonment or injury inflicted by the owner.
            hires.remember(her, owner.getUUID(), Bond.Event.RECOVERY,
                    new Disposition.Response(0, 0, 0, dev.apoc.companion.face.Face.CONTENT));
        } else her.rapport().record(owner, Bond.Event.RECOVERY);
    }

    private static void aid(ServerPlayer owner, CompanionEntity her, CarePlan plan) {
        int before = plan.left();
        plan.assist();
        Hires.of(owner.server).setDirty();
        her.bedside((25 + plan.stage()) | plan.direction());
        owner.displayClientMessage(text("helped", her.getDisplayName(), before - plan.left()), true);
    }

    /** Empty hand or a ping on the patient starts one stage. Pausing is explicit on the roster. */
    public static void interact(ServerPlayer owner, CompanionEntity her) {
        var id = her.getUUID();
        var plan = Hires.of(owner.server).care(id);
        if (plan == null || !near(owner, her)) return;
        if (!plan.attending()) {
            var result = HubActions.act(owner, HubActions.Kind.NURSE, java.util.Optional.of(id),
                    java.util.Optional.empty(), plan.episode, 2L * plan.stage());
            owner.displayClientMessage(result.message(), true);
        } else {
            owner.displayClientMessage(text("progress", plan.stage() + 1, text("stage." + plan.stage()),
                    Rescues.clock(plan.left())), true);
        }
    }

    public static void offer(ServerPlayer owner, CompanionEntity her) {
        if (!near(owner, her) || PlayerActionEvent.check(owner, HubActions.Kind.NURSE.action()).isCanceled()) return;
        var plan = Hires.of(owner.server).care(her.getUUID());
        var ration = owner.getMainHandItem();
        int points = Meals.points(ration);
        if (plan == null || plan.stage() != 2 || !plan.attending() || plan.assisted() || points <= 0
                || her.satiety() >= 100 || unstable(her)) {
            owner.displayClientMessage(text("no_food"), true);
            return;
        }
        if (!owner.getAbilities().instabuild) ration.shrink(1);
        her.setSatiety(her.satiety() + points);
        her.enjoyedMeal();
        aid(owner, her, plan);
    }

    /** An intentional nearby mark lets recovering companions do the exercise together. */
    public static boolean point(ServerPlayer owner, Vec3 at) {
        if (!owner.isShiftKeyDown() || owner.distanceToSqr(at) > 64) return false;
        var hires = Hires.of(owner.server);
        boolean used = false;
        for (UUID id : hires.companionsOf(owner.getUUID())) {
            var plan = hires.care(id);
            if (plan == null || plan.stage() != 3 || !plan.attending() || plan.assisted()) continue;
            var her = Whereabouts.find(owner.server, id);
            if (her == null || !near(owner, her) || her.distanceToSqr(at) > 64 || unstable(her)) continue;
            if (PlayerActionEvent.check(owner, HubActions.Kind.NURSE.action()).isCanceled()) return used;
            var side = her.bed().toHead().getClockWise();
            plan.look((at.x - her.getX()) * side.getStepX() + (at.z - her.getZ()) * side.getStepZ() > 0);
            aid(owner, her, plan);
            used = true;
        }
        return used;
    }

    static void finish(MinecraftServer server, Hires.Hire hire, @Nullable CompanionEntity her) {
        var hires = Hires.of(server);
        if (her != null) {
            her.bedside(0);
            if (!MedicalApi.get().tended(her)) Roster.dischargeBed(hires, hire, her);
        }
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
        if (her != null && unstable(her)) return no("unstable");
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
