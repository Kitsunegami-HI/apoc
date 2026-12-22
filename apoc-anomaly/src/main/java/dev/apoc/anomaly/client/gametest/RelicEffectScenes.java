package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.anomaly.relic.Beacon;
import dev.apoc.anomaly.relic.RelicItem;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.anomaly.relic.SealingCaseItem;
import dev.apoc.fx.client.view.Views;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * What relics do that is to be seen: the seeking cone (指北锥) at an anomaly in front, to the side and up close, lying round
 * one, and with none; the sealing case (封印匣) empty and full; who carries the prism (恒温棱镜), beside who does not, to the
 * eye, through goggles and a thermal imager; the thunder core (雷核) at who struck.
 */
final class RelicEffectScenes {
    private static AnomalyEntity one;
    private static LivingEntity struck;

    private RelicEffectScenes() {}

    private static void each(ServerLevel level, Consumer<ServerPlayer> what) {
        level.getServer().getPlayerList().getPlayers().forEach(what);
    }

    private static void camera(CameraType type) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> mc.options.setCameraType(type));
    }

    private static void through(String view) {
        Minecraft.getInstance().execute(() -> {
            if (view == null) Views.hide();
            else Views.show(ResourceLocation.fromNamespaceAndPath("apoc_fx", view));
        });
    }

    private static ItemStack full(Item relic) {
        ItemStack box = new ItemStack(RelicItems.SEALING_CASE.get());
        SealingCaseItem.seal(box, new ItemStack(relic));
        return box;
    }

    static List<Scene> all() {
        List<Scene> all = new ArrayList<>();
        all.add(new Scene("cone_with_none", level -> {
            AnomalyScenes.stand(level, 0.5, 0, 6.5, 180, 6);
            AnomalyScenes.hud(true);
            each(level, p -> p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RelicItems.SEEKING_CONE.get())));
        }, 40));
        all.add(new Scene("cone_ahead", level -> {
            one = AnomalyEntity.of(level, ApocAnomaly.id("crusher"), new Vec3(AnomalyScenes.X + 0.5, AnomalyScenes.Y + 1.5, AnomalyScenes.Z - 3.5), Placement.NONE, null);
            level.addFreshEntity(one);
        }, 60));
        all.add(new Scene("cone_to_the_left", level -> AnomalyScenes.stand(level, 0.5, 0, 6.5, 215, 6), 40));
        all.add(new Scene("cone_to_the_right", level -> AnomalyScenes.stand(level, 0.5, 0, 6.5, 145, 6), 40));
        all.add(new Scene("cone_behind", level -> AnomalyScenes.stand(level, 0.5, 0, 6.5, 0, 6), 40));
        all.add(new Scene("cone_close_at_night", level -> {
            level.setDayTime(18000);
            AnomalyScenes.stand(level, -3.5, 0, -0.5, 200, 4);
        }, 40));
        all.add(new Scene("cone_over_the_shoulder", level -> {
            level.setDayTime(6000);
            AnomalyScenes.stand(level, 3.5, 0, 2.5, 180, 12);
            camera(CameraType.THIRD_PERSON_BACK);
        }, 40));
        all.add(new Scene("cones_lying", level -> {
            camera(CameraType.FIRST_PERSON);
            AnomalyScenes.hud(false);
            each(level, p -> p.getInventory().clearContent());
            for (int i = 0; i < 7; i++) {
                double a = Math.PI * i / 6;
                ItemEntity lies = new ItemEntity(level, AnomalyScenes.X + 0.5 + Math.cos(a) * 3.6, AnomalyScenes.Y + 0.4, AnomalyScenes.Z - 3.5 + Math.sin(a) * 3.6, new ItemStack(RelicItems.SEEKING_CONE.get()), 0, 0, 0);
                lies.setPickUpDelay(32767);
                lies.setNoGravity(true);
                level.addFreshEntity(lies);
            }
            AnomalyScenes.stand(level, 0.5, 3, 3.5, 180, 42);
        }, 40));
        all.add(new Scene("case_empty", level -> {
            AnomalyScenes.clear(level);
            AnomalyScenes.stand(level, 0.5, 0, 6.5, 180, 0);
            AnomalyScenes.hud(true);
            each(level, p -> p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RelicItems.SEALING_CASE.get())));
        }, 40));
        all.add(new Scene("case_full", level -> each(level, p -> {
            List<Item> relics = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof RelicItem).toList();
            for (int i = 0; i < 8 && i < relics.size(); i++) p.getInventory().setItem(i, full(relics.get(i)));
            p.getInventory().setItem(8, new ItemStack(RelicItems.SEALING_CASE.get()));
        }), 40));
        all.add(new Scene("prism_to_the_eye", level -> {
            each(level, p -> p.getInventory().clearContent());
            AnomalyScenes.hud(false);
            level.setDayTime(18000);
            for (int i = 0; i < 2; i++) {
                LivingEntity who = EntityType.WANDERING_TRADER.spawn(level, new BlockPos(AnomalyScenes.X - 2 + i * 4, AnomalyScenes.Y, AnomalyScenes.Z), MobSpawnType.COMMAND);
                who.setYRot(0);
                who.setYBodyRot(0);
                who.setYHeadRot(0);
                ((net.minecraft.world.entity.Mob) who).setNoAi(true);
                if (i == 0) new Beacon().begin(who, ApocAnomaly.id("scene"));
            }
            AnomalyScenes.stand(level, 0.5, 0, 6.5, 180, 2);
        }, 50));
        all.add(new Scene("prism_through_goggles", level -> through("quad"), 40));
        all.add(new Scene("prism_through_a_thermal_imager", level -> through("thermal"), 40));
        all.add(new Scene("core_at_who_struck", level -> {
            through(null);
            level.setDayTime(18000);
            level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(AnomalyScenes.X - 10, AnomalyScenes.Y - 2, AnomalyScenes.Z - 10, AnomalyScenes.X + 10, AnomalyScenes.Y + 9, AnomalyScenes.Z + 10), e -> !(e instanceof ServerPlayer)).forEach(Entity::discard);
            AnomalyScenes.stand(level, 0.5, 0, 3.5, 180, 8);
            AnomalyScenes.hud(true);
            struck = EntityType.IRON_GOLEM.spawn(level, new BlockPos(AnomalyScenes.X, AnomalyScenes.Y, AnomalyScenes.Z - 1), MobSpawnType.COMMAND);
            ((net.minecraft.world.entity.Mob) struck).setNoAi(true);
            each(level, p -> {
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RelicItems.THUNDER_CORE.get()));
                p.setGameMode(GameType.SURVIVAL);
            });
        }, 50));
        all.add(new Scene("core_strikes", level -> {
            // In a peaceful world nobody's blows hurt.
            level.getServer().setDifficulty(Difficulty.NORMAL, true);
            each(level, p -> p.hurt(level.damageSources().mobAttack(struck), 1));
        }, 3));
        all.add(new Scene("core_done", level -> {
            level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
            each(level, p -> p.setGameMode(GameType.CREATIVE));
        }, 20));
        return all;
    }
}
