package dev.apoc.mystery;

import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.mystery.Passage.Place;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

/** The clock lives on the marker summoned by the story, so even two copies on a reused plot never share progress. */
@EventBusSubscriber(modid = Mystery.ID)
public final class Night {
    private static final int PERIOD = 5;
    private static final String CLOCK = "apoc_mystery.clock";
    private static final String FINISHED = "apoc_mystery.finished";

    private Night() {}

    static boolean over(ServerPlayer p) {
        return clock(p).filter(m -> m.getTags().contains(FINISHED)).isPresent();
    }

    static Optional<Marker> clock(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        return BuildingQuery.get().at(level, p.blockPosition()).filter(b -> b.type().equals(Mystery.VILLAGE)).flatMap(b -> {
            BlockPos seats = b.home().offset(72, 0, 71);
            AABB bounds = new AABB(seats.getX(), level.getMinBuildHeight(), seats.getZ(),
                    seats.getX()+1, level.getMaxBuildHeight(), seats.getZ()+1);
            return level.getEntitiesOfClass(Marker.class, bounds, m -> m.getTags().contains(CLOCK)).stream().findFirst();
        });
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % PERIOD != 0) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            if (!level.dimension().location().toString().equals("apoc_instance:open_air")) continue;
            Map<Marker, List<ServerPlayer>> groups = new HashMap<>();
            for (ServerPlayer p : List.copyOf(level.players())) {
                if (!p.isAlive() || p.isSpectator()) continue;
                clock(p).ifPresent(m -> groups.computeIfAbsent(m, unused -> new java.util.ArrayList<>()).add(p));
            }
            groups.forEach((marker, players) -> perform(level, marker, players));
        }
    }

    public static void perform(ServerLevel level, Marker marker, List<ServerPlayer> players) {
        if (players.isEmpty() || marker.getTags().contains(FINISHED)) return;
        BlockPos base = marker.blockPosition().offset(-72,-17,-71);
        CompoundTag state = marker.getPersistentData();
        long now = level.getGameTime();
        if (!state.contains("Start")) {
            state.putLong("Start", now);
            state.putUUID("Face", players.getFirst().getUUID());
        }
        long elapsed = Math.max(0, now - state.getLong("Start"));
        if (elapsed >= Passage.LIMIT) {
            marker.addTag(FINISHED);
            for (ServerPlayer p : players) {
                line(p, "lost");
                raid(p, "abandon");
            }
            return;
        }
        int act = Passage.act(elapsed), face = Passage.face(elapsed);
        if (!state.contains("Act") || state.getInt("Act") != act) {
            state.putInt("Act", act);
            for (ServerPlayer p : players) line(p, "act." + act);
            sound(level, marker.blockPosition(), SoundEvents.BELL_BLOCK, .52f);
        }
        if (face != state.getInt("Mask")) {
            state.putInt("Mask", face);
            UUID model = state.getUUID("Face");
            for (Actor a : level.getEntitiesOfClass(Actor.class, new AABB(base).expandTowards(143,43,143))) {
                a.mask(face, model);
            }
            for (ServerPlayer p : players) line(p, "mask." + face);
            sound(level, marker.blockPosition(), SoundEvents.ANVIL_LAND, .55f);
        }
        // A wet trail goes down under the stage; the red lanterns do not have it.
        if (now % 20 == 0) {
            BlockPos hole = base.offset(72,15,40);
            level.sendParticles(ParticleTypes.BUBBLE, hole.getX()+.5, hole.getY(), hole.getZ()+.5, 9, .35,.4,.35,.025);
            if (now % 120 == 0) sound(level, hole, SoundEvents.DROWNED_AMBIENT_WATER, .7f);
        }
        if (state.contains("Prints")) prints(level, base, elapsed - state.getLong("Prints"));
        for (ServerPlayer p : players) {
            String key = p.getStringUUID();
            if (!state.contains(key)) {
                state.put(key, new CompoundTag());
                raid(p, "start");
            }
            update(level, base, p, state, state.getCompound(key), elapsed);
        }
    }

    private static void update(ServerLevel level, BlockPos base, ServerPlayer p, CompoundTag group, CompoundTag one, long elapsed) {
        BlockPos pos = p.blockPosition().subtract(base);
        Place place = Passage.at(pos.getX(), pos.getY(), pos.getZ());
        Guide.visit(level, base, p, group, one, pos, place, elapsed);
        boolean interrupted = elapsed - one.getLong("Last") > PERIOD;
        one.putLong("Last", elapsed);
        if (interrupted || !place.name().equals(one.getString("Where"))) {
            one.putString("Where", place.name());
            one.putLong("Since", elapsed);
            if (place == Place.WALL && (!group.contains("Prints") || elapsed-group.getLong("Prints") > 400)) {
                group.putLong("Prints", elapsed);
            }
            if (place == Place.SHRINE) sound(level, p.blockPosition().north(), SoundEvents.WARDEN_HEARTBEAT, .65f);
            if (place != Place.WATER && place != Place.STREET) line(p, place.name().toLowerCase(Locale.ROOT));
            if (place == Place.BLIND || place == Place.MOUTH || place == Place.TEMPLE) {
                sound(level, p.blockPosition().north(2), SoundEvents.WOODEN_DOOR_OPEN, .54f);
            }
            if (place == Place.FORK || place == Place.AIR) sound(level, p.blockPosition(), SoundEvents.AMBIENT_CAVE.value(), .65f);
        }
        long held = elapsed - one.getLong("Since");
        if (place == Place.GATE) {
            move(p, base.offset(72,17,118));
        } else if (place == Place.RED || place == Place.EAST) {
            if (held == 0) {
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 110, 0, false, false));
                sound(level, p.blockPosition(), SoundEvents.WARDEN_SONIC_CHARGE, .7f);
            }
            // A short chance to turn back before the false landing sends the visitor upstream.
            if (held >= 60) {
                if (move(p, base.offset(72,8,62))) {
                    line(p, "again");
                    String awakened = "Woke" + place;
                    if (!group.getBoolean(awakened)) {
                        group.putBoolean(awakened, true);
                        Drowned shade = EntityType.DROWNED.create(level);
                        if (shade != null) {
                            shade.moveTo(Vec3.atBottomCenterOf(base.offset(72,6,56)));
                            shade.setCustomName(Component.translatable("apoc_mystery.shade"));
                            shade.setTarget(p);
                            level.addFreshEntity(shade);
                        }
                    }
                }
            }
        } else if (place == Place.RAFT && held >= Passage.HOLD) {
            if (PlayerActionEvent.allowed(p, Mystery.id("leave"))) {
                one.remove("Where");
                escape(p);
                return;
            }
        }
        if (elapsed % 20 == 0 || held == 0) {
            long seconds = (Passage.LIMIT - elapsed + 19)/20;
            String time = String.format(Locale.ROOT, "%02d:%02d", seconds/60, seconds%60);
            p.displayClientMessage(place == Place.RAFT
                    ? Component.translatable("apoc_mystery.hold", time, Math.max(0, (Passage.HOLD-held+19)/20))
                    : Component.translatable("apoc_mystery.timer", time).withStyle(seconds <= 60 ? ChatFormatting.RED : ChatFormatting.GOLD), true);
        }
    }

    // A single trail for observers on both sides of the lane. No edits to the player's blocks.
    private static void prints(ServerLevel level, BlockPos base, long age) {
        if (age < 0 || age >= 150) return;
        var dust = new DustParticleOptions(new Vector3f(.68f,.015f,.027f), .65f);
        for (int step = 0; step <= Math.min(8, age / 10); step++) {
            double x = base.getX() + Math.min(60.94, 59.6 + step*.7);
            double y = base.getY() + 17.06 + Math.max(0, step-2)*.64;
            double z = base.getZ() + 48.32 + (step%2)*.36;
            level.sendParticles(dust, x,y,z, 10, step < 2 ? .115 : .015, step < 2 ? .015 : .115,.055,0);
            if (age == step*10) sound(level, BlockPos.containing(x,y,z), SoundEvents.MUD_STEP, .65f);
        }
    }

    /** An optional report at either image. No evidence flags, no group vote, and no partial answer feedback. */
    static boolean report(ServerPlayer p, Actor actor) {
        Marker marker = clock(p).orElse(null);
        if (marker == null || marker.getTags().contains(FINISHED)) return false;
        CompoundTag state = marker.getPersistentData();
        if (!state.contains(p.getStringUUID())) return false;
        CompoundTag one = state.getCompound(p.getStringUUID());
        long now = p.serverLevel().getGameTime();
        if (now-state.getLong("Start") >= Passage.LIMIT) return true;
        int question = one.getLong("Until") > now ? one.getInt("Question") : 0;
        if (question == 0 && !p.isShiftKeyDown()) return false;
        if (!PlayerActionEvent.allowed(p, Mystery.id("report"))) return true;
        if (now < one.getLong("Listen")) {
            line(p,"static");
            return true;
        }
        int answer = question == 0 ? 0 : one.getInt("Answer")*2 + (p.isShiftKeyDown() ? 1 : 0);
        if (question < Passage.QUESTIONS) {
            one.putInt("Answer",answer);
            one.putInt("Question",question+1);
            one.putLong("Until",now+600);
            line(p,"ask."+question);
        } else {
            one.remove("Until");
            if (Passage.trueAccount(answer)) {
                line(p,"truth");
                escape(p);
            } else {
                one.putLong("Listen",now+1200);
                sound(p.serverLevel(),actor.blockPosition(),SoundEvents.WARDEN_SONIC_CHARGE,.55f);
                p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 160, 0, false, false));
                line(p,"wrong");
            }
        }
        return true;
    }

    private static boolean move(ServerPlayer p, BlockPos at) {
        for (BlockPos target : BlockPos.spiralAround(at, 2, net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH)) {
            Vec3 v = Vec3.atBottomCenterOf(target);
            if (p.serverLevel().noCollision(p, p.getBoundingBox().move(v.subtract(p.position())))) {
                p.teleportTo(v.x, v.y, v.z);
                return true;
            }
        }
        return false;
    }

    private static void sound(ServerLevel level, BlockPos pos, SoundEvent event, float pitch) {
        level.playSound(null, pos, event, SoundSource.AMBIENT, 1.4f, pitch);
    }

    private static void line(ServerPlayer p, String key) {
        p.sendSystemMessage(Component.translatable("apoc_mystery." + key));
    }

    private static void raid(ServerPlayer p, String action) {
        if (ModList.get().isLoaded("apoc_raid")) {
            p.server.getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(2).withSuppressedOutput(),
                    "apoc_raid sortie " + action + " @s");
        }
    }

    private static void escape(ServerPlayer p) {
        ServerLevel from = p.serverLevel();
        raid(p, "extract");
        if (p.serverLevel() == from) {
            GlobalPos ark = ArkQuery.get().returnPoint(p, ArkQuery.Return.EXTRACTED).orElse(null);
            ServerLevel level = ark == null ? null : p.server.getLevel(ark.dimension());
            Vec3 dst;
            if (level != null) {
                dst = Vec3.atBottomCenterOf(ark.pos());
            } else {
                DimensionTransition home = p.findRespawnPositionAndUseSpawnBlock(true, DimensionTransition.DO_NOTHING);
                level = home.newLevel();
                dst = home.pos();
            }
            TravelPermit.grant(p, level.dimension(), 100, Mystery.id("raft"));
            p.teleportTo(level, dst.x, dst.y, dst.z, p.getYRot(), p.getXRot());
        }
        if (p.serverLevel() != from) line(p, "free");
    }
}
