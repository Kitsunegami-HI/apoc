package dev.apoc.guns.client;

import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.init.ModItems;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** What a player sees of special rounds: the next one in the gun, over TaCZ's count of them; tooltips; and a mark on the ammunition. */
@Mod(value = ApocGuns.MODID, dist = Dist.CLIENT)
public final class GunsClient {
    public GunsClient(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent event) -> event.registerAboveAll(ApocGuns.id("next_round"), GunsClient::nextRound));
        modBus.addListener((RegisterItemDecorationsEvent event) -> event.register(ModItems.AMMO.get(), GunsClient::mark));
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GunsClient::looks));
        modBus.addListener((RegisterMenuScreensEvent event) -> event.register(ApocGuns.BENCH_MENU.get(), BenchScreen::new));
        NeoForge.EVENT_BUS.addListener(GunsClient::tooltip);
        Tacz.listen(EventPriority.HIGHEST, false, GunFireEvent.class, Recoil::kick);
        Tacz.listen(EventPriority.LOWEST, true, GunFireEvent.class, Recoil::kicked); // even if it was not fired after all
    }

    private static void nextRound(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator() || !Tacz.known()) return;
        Rounds loaded = Loads.in(mc.player.getMainHandItem());
        if (loaded == null || loaded.runs().isEmpty()) return;
        Component next = run(loaded.runs().getFirst());
        int right = graphics.guiWidth() - 4;
        graphics.drawString(mc.font, next, Math.min(graphics.guiWidth() - 70, right - mc.font.width(next)), graphics.guiHeight() - 54, 0xFFFFFFFF);
    }

    private static MutableComponent run(Rounds.Run run) {
        return Component.translatable("gui.apoc_guns.run", RoundTypes.name(run.round().special()), run.count());
    }

    private static void tooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        ResourceLocation round = stack.get(ApocGuns.ROUND);
        if (round != null) {
            event.getToolTip().add(Component.translatable(Util.makeDescriptionId("round", round) + ".desc").withStyle(ChatFormatting.GRAY));
        }
        String madeBy = stack.get(ApocGuns.MADE_BY);
        if (madeBy != null) event.getToolTip().add(Component.translatable("gui.apoc_guns.made_by", madeBy).withStyle(ChatFormatting.DARK_GREEN));
        Rounds loaded = !stack.has(ApocGuns.LOADED) || !Tacz.known() ? null : stack.getItem() instanceof MagazineItem ? MagazineItem.in(stack) : Loads.in(stack);
        if (stack.getItem() instanceof MagazineItem) {
            event.getToolTip().add(Component.translatable("gui.apoc_guns.holds", MagazineItem.in(stack).size(), MagazineItem.holds(stack)).withStyle(ChatFormatting.GRAY));
        }
        if (loaded == null || loaded.runs().isEmpty()) return;
        MutableComponent all = run(loaded.runs().getFirst());
        loaded.runs().stream().skip(1).forEach(run -> all.append(Component.translatable("gui.apoc_guns.then")).append(run(run)));
        event.getToolTip().add(Component.translatable("gui.apoc_guns.loaded", all).withStyle(ChatFormatting.GRAY));
    }

    /** For the magazine's model: how big it is (0, 0.5 and 1), and how full. */
    private static void looks() {
        ItemProperties.register(ApocGuns.MAGAZINE.get(), ApocGuns.id("size"), (stack, level, entity, seed) -> {
            Magazine which = MagazineItem.which(stack);
            return which == null ? 0 : which.size().ordinal() / 2F;
        });
        ItemProperties.register(ApocGuns.MAGAZINE.get(), ApocGuns.id("fill"), (stack, level, entity, seed) -> MagazineItem.in(stack).size() / (float) Math.max(1, MagazineItem.holds(stack)));
    }

    private static boolean mark(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        ResourceLocation round = stack.get(ApocGuns.ROUND);
        if (round == null) return false;
        int color = 0xFF000000 | RoundTypes.get(round).map(type -> type.color().getValue()).orElse(0xFFFFFF);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200); // over the item
        graphics.fill(x, y, x + 5, y + 5, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + 4, y + 4, color);
        graphics.pose().popPose();
        return true;
    }
}
