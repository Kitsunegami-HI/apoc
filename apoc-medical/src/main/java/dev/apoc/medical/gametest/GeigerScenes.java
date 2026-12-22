package dev.apoc.medical.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.radiation.Geiger;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import org.slf4j.Logger;

/** What the Geiger counter's pictures ({@link ScreenScenes}) need: radiation to stand in, and a count of the clicks that came. */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
final class GeigerScenes {
    private static final Logger LOG = LogUtils.getLogger();
    /** How long each is stood in, in ticks, once its reading is there. */
    private static final int STAND = 200;
    private static final Map<String, Integer> PLAYED = new TreeMap<>();
    private static int stood = -1;

    private GeigerScenes() {}

    /** On the server: a counter in {@code player}'s hand, or in the inventory, where there is {@code dose} a second. */
    static void set(ServerPlayer player, boolean on, boolean held, double dose) {
        GeigerGameTests.around(player.position(), dose);
        ItemStack counter = new ItemStack(MedicalItems.GEIGER_COUNTER.get());
        if (on) counter.set(Geiger.ON.get(), true);
        player.getInventory().clearContent();
        if (held) player.setItemInHand(InteractionHand.MAIN_HAND, counter);
        else player.getInventory().setItem(20, counter);
        if (!held) player.getInventory().setItem(21, new ItemStack(MedicalItems.GEIGER_COUNTER.get()));
    }

    /** Whether it has been stood in for long enough; says what was heard. */
    static boolean stood(String name, double dose) {
        if (stood < 0) {
            if (Math.abs(Geiger.reading(Minecraft.getInstance().player) - (name.equals("off") ? 0 : dose)) > 0.001) return false;
            PLAYED.clear();
            stood = 0;
        }
        if (stood < STAND) return false;
        int clicks = PLAYED.getOrDefault("geiger.click", 0) + 4 * PLAYED.getOrDefault("geiger.crackle", 0) + 10 * PLAYED.getOrDefault("geiger.roar", 0);
        LOG.info("geiger {} at {} a second: {} clicks a second, from {}", name, dose, clicks * 20.0 / stood, PLAYED);
        stood = -1;
        return true;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (stood >= 0) stood++;
    }

    /** What reached the sound card, not what was asked for. */
    @SubscribeEvent
    static void played(PlaySoundSourceEvent event) {
        if (event.getSound().getLocation().getPath().startsWith("geiger.")) PLAYED.merge(event.getSound().getLocation().getPath(), 1, Integer::sum);
    }
}
