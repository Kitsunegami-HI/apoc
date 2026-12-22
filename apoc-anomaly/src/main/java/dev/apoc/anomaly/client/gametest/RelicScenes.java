package dev.apoc.anomaly.client.gametest;

import dev.apoc.anomaly.client.gametest.AnomalyScenes.Scene;
import dev.apoc.anomaly.marker.Markers;
import dev.apoc.anomaly.relic.RelicItem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Every relic there is: all of them lying in a row by day and by night, in the slots, and each in hand, by day and by night; and the markers. */
final class RelicScenes {
    private RelicScenes() {}

    private static List<Item> relics() {
        return BuiltInRegistries.ITEM.stream().filter(i -> i instanceof RelicItem).toList();
    }

    static List<Scene> all() {
        List<Scene> all = new ArrayList<>();
        all.add(new Scene("lying", level -> {
            List<Item> relics = relics();
            for (int i = 0; i < relics.size(); i++) {
                ItemEntity lies = new ItemEntity(level, AnomalyScenes.X + 0.5 + i - (relics.size() - 1) / 2.0, AnomalyScenes.Y + 0.3, AnomalyScenes.Z + 0.5, new ItemStack(relics.get(i)), 0, 0, 0);
                lies.setNoPickUpDelay();
                lies.setPickUpDelay(32767);
                lies.setNoGravity(true);
                level.addFreshEntity(lies);
            }
            AnomalyScenes.stand(level, 0.5, 0, 0.5 + Math.max(2, relics.size() * 0.55), 180, 24);
        }, 40));
        all.add(new Scene("lying_at_night", level -> level.setDayTime(18000), 40));
        all.add(new Scene("slots", level -> {
            level.setDayTime(6000);
            AnomalyScenes.stand(level, 0.5, 0, 6.5, 180, 0);
            each(level, p -> {
                List<Item> relics = relics();
                for (int i = 0; i < 9 && i < relics.size(); i++) p.getInventory().setItem(i, new ItemStack(relics.get(i)));
            });
            AnomalyScenes.hud(true);
        }, 40));
        for (Item relic : relics()) {
            all.add(new Scene(BuiltInRegistries.ITEM.getKey(relic).getPath() + "_in_hand", level -> each(level, p -> {
                p.getInventory().clearContent();
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(relic));
            }), 30));
            all.add(new Scene(BuiltInRegistries.ITEM.getKey(relic).getPath() + "_in_hand_at_night", level -> level.setDayTime(18000), 40));
            all.add(new Scene(BuiltInRegistries.ITEM.getKey(relic).getPath() + "_put_away", level -> {
                level.setDayTime(6000);
                each(level, p -> p.getInventory().clearContent());
            }, 40));
        }
        all.add(new Scene("markers", level -> {
            level.setBlockAndUpdate(new BlockPos(AnomalyScenes.X - 1, AnomalyScenes.Y, AnomalyScenes.Z + 3), Markers.ANOMALY.get().defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(AnomalyScenes.X + 1, AnomalyScenes.Y, AnomalyScenes.Z + 3), Markers.RELIC.get().defaultBlockState());
            each(level, p -> p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Markers.RELIC_ITEM.get())));
        }, 40));
        all.add(new Scene("hung", level -> {
            each(level, p -> p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
            AnomalyScenes.hud(false);
            AnomalyScenes.stand(level, 1.5, 0, 5.5, 180, 14);
        }, 30));
        return all;
    }

    private static void each(ServerLevel level, java.util.function.Consumer<ServerPlayer> what) {
        level.getServer().getPlayerList().getPlayers().forEach(what);
    }
}
