package dev.apoc.optics.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.apoc.fx.client.beam.LightBeams;
import dev.apoc.optics.ApocOptics;
import dev.apoc.optics.device.DeviceItem;
import dev.apoc.optics.device.Devices;
import dev.apoc.optics.device.Kind;
import dev.apoc.optics.device.Mounted;
import dev.apoc.optics.device.Switches;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The client's part: the keys, how devices look on one's head, and their place in the tooltip of what they are mounted on. */
@Mod(value = ApocOptics.MODID, dist = Dist.CLIENT)
public final class OpticsClient {
    /** For the lamp not B: with Control, which one sprints with, that is vanilla's key for its narrator. */
    static final KeyMapping GOGGLES = key("goggles", GLFW.GLFW_KEY_N), LAMP = key("lamp", GLFW.GLFW_KEY_Y);

    public OpticsClient(IEventBus modBus) {
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(GOGGLES);
            event.register(LAMP);
        });
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            LightBeams.register(LampBeams::collect);
            // For models: 1 while it is on, and goggles are down.
            ApocOptics.DEVICES.forEach(device -> ItemProperties.register(device.get(), ApocOptics.id("on"), (stack, level, entity, seed) -> Devices.on(stack) ? 1 : 0));
        }));
        modBus.addListener(OpticsClient::addLayers);
        NeoForge.EVENT_BUS.addListener(OpticsClient::tooltip);
        NeoForge.EVENT_BUS.addListener(OpticsClient::tick);
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.apoc_optics." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, "key.categories.apoc_optics");
    }

    private static void tick(ClientTickEvent.Post event) {
        pressed(GOGGLES, Kind.GOGGLES);
        pressed(LAMP, Kind.LAMP);
        Sight.tick();
    }

    private static void pressed(KeyMapping key, Kind kind) {
        while (key.consumeClick()) if (Minecraft.getInstance().player != null) PacketDistributor.sendToServer(new Switches.Payload(kind));
    }

    private static void addLayers(EntityRenderersEvent.AddLayers event) {
        ItemInHandRenderer items = event.getContext().getItemInHandRenderer();
        event.getSkins().forEach(skin -> {
            if (event.getSkin(skin) instanceof PlayerRenderer player) player.addLayer(new MountedLayer<>(player, items));
        });
        ArmorStandRenderer stand = event.getRenderer(EntityType.ARMOR_STAND);
        if (stand != null) stand.addLayer(new MountedLayer<>(stand, items));
    }

    /** Under the name of a helmet or a gun: what is mounted on it. */
    private static void tooltip(ItemTooltipEvent event) {
        Mounted mounted = event.getItemStack().get(ApocOptics.MOUNTED);
        if (mounted == null || !(mounted.device().getItem() instanceof DeviceItem)) return;
        List<Component> lines = event.getToolTip();
        lines.addAll(Math.min(1, lines.size()), List.of(
                Component.translatable("gui.apoc_optics.mounted", mounted.device().getHoverName()).withStyle(ChatFormatting.GRAY),
                DeviceItem.chargeLeft(mounted.device())));
    }
}
