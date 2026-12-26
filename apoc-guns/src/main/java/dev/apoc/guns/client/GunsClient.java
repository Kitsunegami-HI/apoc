package dev.apoc.guns.client;

import com.tacz.guns.api.client.animation.ObjectAnimationRunner;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.client.gameplay.LocalPlayerUnload;
import com.tacz.guns.client.resource.GunDisplayInstance;
import com.tacz.guns.client.sound.SoundPlayManager;
import com.tacz.guns.init.ModItems;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.armour.Armours;
import dev.apoc.guns.armour.Pattern;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Tacz;
import dev.apoc.guns.wear.Wear;
import dev.apoc.lib.body.BodyPart;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** What a player sees of special rounds, magazines and armour: tooltips, a mark on the ammunition, wear, and {@link GunHud}. */
@Mod(value = ApocGuns.MODID, dist = Dist.CLIENT)
public final class GunsClient {
    public GunsClient(IEventBus modBus) {
        GunHud.register(modBus);
        BenchRenderer.register(modBus);
        modBus.addListener(ArmourModels::registerLayers);
        modBus.addListener(ArmourModels::registerExtensions);
        modBus.addListener((RegisterItemDecorationsEvent event) -> event.register(ModItems.AMMO.get(), GunsClient::mark));
        modBus.addListener((RegisterItemDecorationsEvent event) -> event.register(ModItems.MODERN_KINETIC_GUN.get(), GunsClient::bar));
        // Anything else that wears as guns do (armour of the data, of any mod) shows it too: the bar is drawn only where it is worn.
        modBus.addListener((RegisterItemDecorationsEvent event) -> BuiltInRegistries.ITEM.forEach(item -> {
            if (item != ModItems.MODERN_KINETIC_GUN.get()) event.register(item, GunsClient::bar);
        }));
        modBus.addListener((FMLClientSetupEvent event) -> Tacz.client(() -> LocalPlayerUnload.class.getDeclaredMethod("unloadAmmo"), "client.LocalPlayerUnloadMixin"));
        modBus.addListener((FMLClientSetupEvent event) -> {
            Tacz.client(() -> ObjectAnimationRunner.class.getDeclaredMethod("elapsedSinceLastUpdate"), "client.ObjectAnimationRunnerMixin");
            Tacz.client(() -> SoundPlayManager.class.getDeclaredMethod("playReloadSound", LivingEntity.class, GunDisplayInstance.class, boolean.class), "client.SoundPlayManagerMixin");
        });
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(GunsClient::looks));
        modBus.addListener((RegisterMenuScreensEvent event) -> event.register(ApocGuns.BENCH_MENU.get(), BenchScreen::new));
        modBus.addListener((RegisterClientReloadListenersEvent event) -> {
            event.registerReloadListener(CalibreColours.LISTENER);
            event.registerReloadListener(ArmourPatterns.INSTANCE);
        });
        modBus.addListener((RegisterColorHandlersEvent.Item event) -> event.register(GunsClient::band, ApocGuns.MAGAZINE.get()));
        NeoForge.EVENT_BUS.addListener(GunsClient::tooltip);
        Tacz.listen(EventPriority.HIGHEST, false, GunFireEvent.class, Recoil::kick);
        Tacz.listen(EventPriority.LOWEST, true, GunFireEvent.class, Recoil::kicked); // even if it was not fired after all
    }

    /** Which parts, in a few words: head, chest and abdomen, arms, legs. */
    private static Component covers(Set<BodyPart> parts) {
        List<String> names = new ArrayList<>();
        if (parts.contains(BodyPart.HEAD)) names.add("head");
        if (parts.contains(BodyPart.CHEST) && parts.contains(BodyPart.ABDOMEN)) names.add("torso");
        else if (parts.contains(BodyPart.CHEST)) names.add("chest");
        else if (parts.contains(BodyPart.ABDOMEN)) names.add("abdomen");
        pair(parts, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, "arms", "left_arm", "right_arm", names);
        pair(parts, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, "legs", "left_leg", "right_leg", names);
        MutableComponent all = Component.empty();
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) all.append(Component.translatable("gui.apoc_guns.armor.and"));
            all.append(Component.translatable("gui.apoc_guns.armor." + names.get(i)));
        }
        return all;
    }

    /** Both sides as one, or the one side. */
    private static void pair(Set<BodyPart> parts, BodyPart left, BodyPart right, String both, String leftName, String rightName, List<String> names) {
        if (parts.contains(left) && parts.contains(right)) names.add(both);
        else if (parts.contains(left)) names.add(leftName);
        else if (parts.contains(right)) names.add(rightName);
    }

    private static String percent(double share) {
        return Math.round(share * 100) + "%";
    }

    /** How worn a gun is, as vanilla shows it of tools; and dark, what it cannot have again. */
    private static boolean bar(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        Wear wear = stack.get(ApocGuns.WEAR);
        if (wear == null) return false;
        int left = (int) Math.round(13 * wear.left()), most = (int) Math.round(13 * wear.most());
        graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 15, y + 15, 0xFF000000);
        graphics.fill(RenderType.guiOverlay(), x + 2 + most, y + 13, x + 15, y + 14, 0xFF4A2A2A);
        graphics.fill(RenderType.guiOverlay(), x + 2, y + 13, x + 2 + left, y + 14, 0xFF000000 | Mth.hsvToRgb((float) wear.left() / 3, 1, 1));
        return false;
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
        EquipmentSlot slot = Armours.slotOf(stack);
        if (slot != null) {
            Armours.worn(stack, slot).ifPresent(protection -> event.getToolTip().add(
                    Component.translatable("gui.apoc_guns.armor", protection.level(), covers(protection.covers(slot))).withStyle(ChatFormatting.GRAY)));
        }
        Wear wear = stack.get(ApocGuns.WEAR);
        if (wear != null) {
            String said = Armours.wears(stack) ? "gui.apoc_guns.armor.wear" : "gui.apoc_guns.wear";
            event.getToolTip().add((wear.most() < 1 ? Component.translatable(said + ".most", percent(wear.left()), percent(wear.most())) : Component.translatable(said, percent(wear.left())))
                    .withStyle(ChatFormatting.GRAY));
        }
        Rounds loaded = !stack.has(ApocGuns.LOADED) || !Tacz.known() ? null : stack.getItem() instanceof MagazineItem ? MagazineItem.in(stack) : Loads.in(stack);
        if (stack.getItem() instanceof MagazineItem) {
            event.getToolTip().add(Component.translatable("gui.apoc_guns.holds", MagazineItem.in(stack).size(), MagazineItem.holds(stack)).withStyle(ChatFormatting.GRAY));
        }
        if (loaded == null || loaded.runs().isEmpty()) return;
        MutableComponent all = run(loaded.runs().getFirst());
        loaded.runs().stream().skip(1).forEach(run -> all.append(Component.translatable("gui.apoc_guns.then")).append(run(run)));
        event.getToolTip().add(Component.translatable("gui.apoc_guns.loaded", all).withStyle(ChatFormatting.GRAY));
    }

    /** The shapes magazines' icons come in, by kind of gun; any other is a rifle's. */
    private static final Map<String, Integer> SHAPES = Map.of("pistol", 0, "smg", 1, "rifle", 2, "dmr", 3, "sniper", 3, "shotgun", 4, "mg", 5);

    /** For the magazine's model: its shape (a tenth for each before it), how big it is (0, 0.5 and 1), and how full. */
    private static void looks() {
        ItemProperties.register(ApocGuns.MAGAZINE.get(), ApocGuns.id("shape"), (stack, level, entity, seed) -> {
            Magazine which = MagazineItem.which(stack);
            return SHAPES.getOrDefault(which == null ? "" : which.family().kind(), 2) / 10F;
        });
        ItemProperties.register(ApocGuns.MAGAZINE.get(), ApocGuns.id("size"), (stack, level, entity, seed) -> {
            Magazine which = MagazineItem.which(stack);
            return which == null ? 0 : which.size().ordinal() / 2F;
        });
        ItemProperties.register(ApocGuns.MAGAZINE.get(), ApocGuns.id("fill"), (stack, level, entity, seed) -> MagazineItem.in(stack).size() / (float) Math.max(1, MagazineItem.holds(stack)));
        ResourceLocation pattern = ApocGuns.id("pattern");
        ApocGuns.ARMOUR.forEach(item -> ItemProperties.register(item.get(), pattern, (stack, level, entity, seed) -> Pattern.index(stack)));
    }

    /** The band on a magazine is its calibre's colour. */
    private static int band(ItemStack stack, int layer) {
        Magazine which = MagazineItem.which(stack);
        return layer == 1 && which != null ? CalibreColours.color(which.family().ammo()) : -1;
    }

    private static boolean mark(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        ResourceLocation round = stack.get(ApocGuns.ROUND);
        if (round == null) return false;
        ResourceLocation sprite = round.withPrefix("round/");
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200); // over the item
        if (Minecraft.getInstance().getGuiSprites().getSprite(sprite).contents().name().equals(sprite)) {
            graphics.blitSprite(sprite, x, y, 7, 9);
        } else { // one that has no picture: its colour
            graphics.fill(x, y, x + 5, y + 5, 0xFF000000);
            graphics.fill(x + 1, y + 1, x + 4, y + 4, 0xFF000000 | RoundTypes.get(round).map(type -> type.color().getValue()).orElse(0xFFFFFF));
        }
        graphics.pose().popPose();
        return true;
    }
}
