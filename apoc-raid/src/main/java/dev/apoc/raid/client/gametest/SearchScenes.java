package dev.apoc.raid.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.Worn;
import dev.apoc.raid.client.SearchScreen;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.sortie.Intel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the search screen (#133). Runs with
 * {@code ./gradlew :apoc-raid:runClient -PraidScenes=search}: in a superflat world, in Chinese, a loot container half
 * searched and then with a find's tooltip, the player's own corpse, and a stranger's half searched; the last and the
 * container again in the smallest window Minecraft allows (320 × 240 GUI pixels). Then with a rig and a backpack on
 * (apoc-gear stood in for, {@link SceneGear}): the container and a stranger's corpse, the corpse in the small window too.
 * Saves {@code screenshots/apoc-raid-search-<shot>.png} and quits.
 */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class SearchScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = "search".equals(System.getProperty("apoc.raid.scenes"));
    private static final int PATIENCE = 1200;

    /** What to do, what to wait for then, how many ticks more, and the picture to take then (null for none). */
    private record Step(Consumer<Minecraft> act, Predicate<Minecraft> ready, int ticks, @Nullable String shot) {}

    private static final List<Step> STEPS = List.of(
            new Step(mc -> {}, mc -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                }
                return mc.screen instanceof TitleScreen && mc.getOverlay() == null;
            }, 0, null),
            new Step(mc -> SummaryScenes.language(mc, "zh_cn"), mc -> mc.getOverlay() == null, 10, null),
            new Step(SummaryScenes::createWorld, mc -> mc.player != null && mc.level != null && mc.getSingleplayerServer() != null, 0, null),
            new Step(mc -> {
                mc.setScreen(null);
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.pauseOnLostFocus = false;
                SummaryScenes.window(mc, SummaryScenes.BIG);
                onServer(mc, SearchScenes::kit);
            }, mc -> mc.screen == null, 60, null),
            new Step(mc -> onServer(mc, SearchScenes::crate), mc -> searching(mc, 12), 6, "crate"),
            new Step(mc -> {}, SearchScenes::searched, 30, null),
            new Step(mc -> hover(mc, 5), mc -> true, 10, "crate-found"),
            new Step(mc -> onServer(mc, p -> corpse(p, p.getUUID())), mc -> mc.screen instanceof SearchScreen, 20, "corpse-own"),
            new Step(mc -> onServer(mc, p -> corpse(p, UUID.randomUUID())), mc -> searching(mc, 12), 6, "corpse"),
            new Step(mc -> {
                SummaryScenes.window(mc, SummaryScenes.SMALL);
                onServer(mc, p -> corpse(p, UUID.randomUUID()));
            }, mc -> searching(mc, 12), 6, "corpse-small"),
            new Step(mc -> onServer(mc, SearchScenes::crate), mc -> searching(mc, 12), 6, "crate-small"),
            new Step(mc -> {
                SummaryScenes.window(mc, SummaryScenes.BIG);
                // Before the menu is made on either side: the integrated server and the client share it.
                Worn.standIn(new SceneGear());
                onServer(mc, SearchScenes::crate);
            }, mc -> searching(mc, 12), 6, "crate-carried"),
            new Step(mc -> onServer(mc, p -> corpse(p, UUID.randomUUID())), mc -> searching(mc, 12), 6, "corpse-carried"),
            new Step(mc -> {
                SummaryScenes.window(mc, SummaryScenes.SMALL);
                onServer(mc, p -> corpse(p, UUID.randomUUID()));
            }, mc -> searching(mc, 12), 6, "corpse-carried-small"));

    private static int step = -1, ticks, ready;
    private static boolean shoot;

    private SearchScenes() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED || shoot || step >= STEPS.size()) return;
        Minecraft mc = Minecraft.getInstance();
        if (step < 0) {
            next(mc);
            return;
        }
        Step now = STEPS.get(step);
        if (++ticks > PATIENCE) {
            LOG.error("apoc-raid search scenes gave up at step {}", step);
            step = STEPS.size();
            mc.stop();
        } else if ((ready > 0 || ticks > 2 && now.ready().test(mc)) && ++ready > now.ticks()) {
            if (now.shot() == null) next(mc);
            else {
                mc.getToasts().clear();
                if (!"crate-found".equals(now.shot())) SummaryScenes.mouseTo(mc, 0, 0);
                shoot = true;
            }
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || !shoot) return;
        Minecraft mc = Minecraft.getInstance();
        String file = "apoc-raid-search-" + STEPS.get(step).shot() + ".png";
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), m -> LOG.info("apoc-raid search scene {} at {}x{}: {}", file,
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(), m.getString()));
        shoot = false;
        next(mc);
    }

    private static void next(Minecraft mc) {
        step++;
        ticks = 0;
        ready = 0;
        if (step < STEPS.size()) STEPS.get(step).act().accept(mc);
        else {
            LOG.info("apoc-raid search scenes done");
            mc.stop();
        }
    }

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> act) {
        mc.getSingleplayerServer().execute(() -> act.accept(SummaryScenes.player(mc.getSingleplayerServer())));
    }

    /** Whether a search is open and on slot {@code slot} or past it. */
    private static boolean searching(Minecraft mc, int slot) {
        return mc.screen instanceof SearchScreen screen && screen.getMenu().searchCursor() >= slot;
    }

    private static boolean searched(Minecraft mc) {
        if (!(mc.screen instanceof SearchScreen screen)) return false;
        for (int i = 0; i < screen.getMenu().rows() * 9; i++) if (screen.getMenu().isHidden(i)) return false;
        return true;
    }

    private static void hover(Minecraft mc, int slot) {
        SearchScreen screen = (SearchScreen) mc.screen;
        Slot at = screen.getMenu().slots.get(slot);
        SummaryScenes.mouseTo(mc, screen.getGuiLeft() + at.x + 8, screen.getGuiTop() + at.y + 8);
    }

    private static void kit(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(Items.IRON_SWORD));
        player.getInventory().add(new ItemStack(Items.BREAD, 6));
        player.getInventory().add(new ItemStack(Items.TORCH, 23));
    }

    private static ItemStack stack(Item item, int count) {
        return new ItemStack(item, count);
    }

    /** Three rows of loot, of every quality. */
    private static void crate(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition().offset(0, 0, 2);
        level.removeBlock(at, false);
        level.setBlockAndUpdate(at, Loot.BLOCK.get().defaultBlockState());
        LootContainerBlockEntity crate = (LootContainerBlockEntity) level.getBlockEntity(at);
        crate.prepare(RegionQuery.get().at(level, at), player);
        List<ItemStack> loot = new ArrayList<>(Collections.nCopies(27, ItemStack.EMPTY));
        loot.set(1, stack(Items.IRON_INGOT, 4));
        loot.set(2, stack(Items.COOKED_BEEF, 3));
        loot.set(5, stack(Items.GOLDEN_APPLE, 1));
        loot.set(8, stack(Intel.FIELD_NOTES.get(), 2));
        loot.set(12, stack(Items.EXPERIENCE_BOTTLE, 5));
        loot.set(13, stack(Items.COBBLESTONE, 32));
        loot.set(19, stack(Items.ENCHANTED_GOLDEN_APPLE, 1));
        loot.set(22, stack(Items.PAPER, 9));
        loot.set(26, stack(Items.STICK, 11));
        crate.search().fill(loot, 1);
        crate.open(player);
    }

    /** A corpse at the player's feet, {@code owner}'s, that anyone may search by now. */
    private static void corpse(ServerPlayer player, UUID owner) {
        ServerLevel level = player.serverLevel();
        SearchState kept = new SearchState();
        kept.fill(Collections.nCopies(SearchState.MAX_SLOTS, ItemStack.EMPTY), 1);
        Item[] kit = {Items.IRON_SWORD, Items.BOW, Items.ARROW, Items.BREAD, Items.TORCH, Items.COOKED_BEEF, Items.GOLDEN_APPLE, Items.IRON_PICKAXE,
                Items.WATER_BUCKET, Items.COBBLESTONE, Items.OAK_PLANKS, Items.IRON_INGOT, Items.EXPERIENCE_BOTTLE, Items.PAPER, Items.STRING};
        for (int i = 0; i < kit.length; i++) kept.place(i < 9 ? i : i + 5, stack(kit[i], i % 3 == 0 ? 1 : Math.min(i + 2, kit[i].getDefaultMaxStackSize())), owner);
        kept.place(36, stack(Items.IRON_BOOTS, 1), owner);
        kept.place(38, stack(Items.IRON_CHESTPLATE, 1), owner);
        kept.place(40, stack(Items.SHIELD, 1), owner);
        CorpseEntity corpse = new CorpseEntity(Corpses.TYPE.get(), level);
        corpse.moveTo(player.position());
        CompoundTag tag = corpse.saveWithoutId(new CompoundTag());
        tag.putUUID("owner", owner);
        tag.putString("owner_name", owner.equals(player.getUUID()) ? player.getGameProfile().getName() : "Alex");
        tag.putLong("died_at", Regions.now(level.getServer()) - 70 * 60 * 20);
        CompoundTag items = new CompoundTag();
        kept.save(items, level.registryAccess());
        tag.put("search", items);
        corpse.load(tag);
        level.addFreshEntity(corpse);
        corpse.interact(player, InteractionHand.MAIN_HAND);
    }

    /** apoc-gear stood in for (raid's client run has none): a rig of 8 slots and a backpack of 18, some of each filled. */
    private static final class SceneGear implements GearQuery {
        private final ItemStackHandler rig = new ItemStackHandler(8), backpack = new ItemStackHandler(18);

        SceneGear() {
            rig.setStackInSlot(0, stack(Items.ARROW, 30));
            rig.setStackInSlot(1, stack(Items.BREAD, 4));
            rig.setStackInSlot(4, stack(Items.TORCH, 12));
            backpack.setStackInSlot(0, stack(Items.IRON_INGOT, 6));
            backpack.setStackInSlot(1, stack(Items.COBBLESTONE, 48));
            backpack.setStackInSlot(9, stack(Items.STRING, 7));
        }

        @Override
        public List<ItemStack> worn(LivingEntity wearer) {
            return Collections.nCopies(SLOTS, ItemStack.EMPTY);
        }

        @Override
        public IItemHandlerModifiable carried(LivingEntity wearer) {
            return new CombinedInvWrapper(rig, backpack);
        }

        @Override
        public List<ItemStack> takeOff(LivingEntity wearer) {
            return worn(wearer);
        }

        @Override
        public ItemStack putOn(LivingEntity wearer, int slot, ItemStack stack) {
            return stack;
        }

        @Override
        public Slot carrierSlot(LivingEntity wearer, int carrier, int cell, int x, int y) {
            ItemStackHandler inside = carrier == RIG ? rig : backpack;
            return cell < inside.getSlots() ? new SlotItemHandler(inside, cell, x, y) : ABSENT.carrierSlot(wearer, carrier, cell, x, y);
        }
    }
}
