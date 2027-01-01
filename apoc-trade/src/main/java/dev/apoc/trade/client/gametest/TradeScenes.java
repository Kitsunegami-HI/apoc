package dev.apoc.trade.client.gametest;

import com.mojang.blaze3d.platform.Window;
import com.mojang.logging.LogUtils;
import dev.apoc.lib.data.Condition;
import dev.apoc.lib.data.Conditions;
import dev.apoc.lib.data.Costs;
import dev.apoc.lib.data.Rewards;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.TradeConfig;
import dev.apoc.trade.commission.Commissions;
import dev.apoc.trade.gametest.TestCompanions;
import dev.apoc.trade.gametest.TestGear;
import dev.apoc.trade.gametest.TestGuns;
import dev.apoc.trade.gametest.TestMedical;
import dev.apoc.trade.merchant.Merchant;
import dev.apoc.trade.point.PlayerSlots;
import dev.apoc.trade.point.TradePoints;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.research.Unlocks;
import dev.apoc.trade.shelf.Shelf;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.trust.Trust;
import dev.apoc.trade.wallet.Accounts;
import dev.apoc.ui.client.ItemGrid;
import dev.apoc.ui.client.NumberInput;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.ScrollList;
import dev.apoc.ui.client.TabBar;
import dev.apoc.ui.client.UiButton;
import dev.apoc.ui.client.UiDrag;
import dev.apoc.ui.client.UiScreen;
import dev.apoc.ui.client.UiSkin;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.FileUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): photographs the trade point screens, so a change to them can be checked by eye.
 * Runs when the client starts with {@code -Dapoc.trade.scenes} set ({@code ./gradlew :apoc-trade:runClient
 * -PtradeScenes}): it creates a superflat world, and for each scene places a trade point on the integrated server,
 * fills the player's inventory and account, opens the point as using its block would, does on the screen what a player
 * would (picks a row, a tab, a quantity, items for the bin, a drag), rests the cursor somewhere, and saves
 * {@code screenshots/apoc-trade-<scene>-<language>-<width>x<height>-s<scale>.png} in the run directory: in English and
 * Chinese, at the smallest GUI sizes (427 × 240 and 320 × 240) and at 640 × 360. Then it quits. {@code -PtradeScenes=<name>}
 * takes only the scenes whose names start with it ({@code merchant_treatment}), or with one of several, by commas. The data is the
 * GameTests' ({@code gametest/scrap}, {@code gametest/rations}) and a market shelf made up here. The scenes ending in
 * {@code _carried} put a rig of 8 and a backpack of 27 on the player (apoc-gear stood in for, {@link TestGear}).
 */
@EventBusSubscriber(modid = ApocTrade.MODID, value = Dist.CLIENT)
public final class TradeScenes {
    private static final Logger LOG = LogUtils.getLogger();
    private static final boolean ENABLED = System.getProperty("apoc.trade.scenes") != null
            && !Set.of(SenryouScenes.MODE, CommissionScenes.MODE, PlaceSurvey.MODE).contains(System.getProperty("apoc.trade.scenes"));
    private static final int WARM_UP_TICKS = 60;
    /** Ticks for a window resize to land. */
    private static final int RESIZE_TICKS = 40;
    /** Ticks from asking the server to open the point to the script, and to the picture. */
    private static final int SCRIPT_TICK = 12, SHOOT_TICK = 20;
    /** The block the points are placed on, in front of the player; the superflat ground is at y = -61. */
    private static final BlockPos BLOCK = new BlockPos(0, -60, 2);
    private static final ResourceLocation SCRAP = ApocTrade.id("gametest/scrap");
    private static final ResourceLocation RATIONS = ApocTrade.id("gametest/rations");
    private static final ResourceLocation MARKET = ApocTrade.id("gametest/scenes_market");
    private static final String[] LANGUAGES = {"en_us", "zh_cn"};
    /** Window size and GUI scale: 427 × 240, 320 × 240 and 640 × 360 GUI pixels. */
    private static final int[][] SIZES = {{854, 480, 2}, {960, 720, 3}, {1280, 720, 2}};

    /**
     * @param fill   what to do on the server before the point opens (the inventory, the account)
     * @param script what to do on the open screen, as the player would
     * @param cursor where the cursor rests, in GUI pixels, from the open screen
     */
    record Scene(String name, TradePoints.Kind kind, ResourceLocation id, Consumer<ServerPlayer> fill, Consumer<UiScreen> script,
                 Function<UiScreen, double[]> cursor) {}

    record Shot(Scene scene, String language, int width, int height, int scale) {}

    private enum Stage { TITLE, LOADING, WARMING, RESIZING, OPENING, SHOOT, DONE }

    private static Stage stage = Stage.TITLE;
    private static int ticks, index = -1;
    private static final List<Shot> SHOTS = new ArrayList<>();

    static {
        List<Scene> scenes = List.of(
                new Scene("shelf", TradePoints.Kind.SHELF, MARKET, p -> money(p, 1234), s -> selectRow(s, 0), s -> rowCentre(s, 2)),
                new Scene("shelf_tab", TradePoints.Kind.SHELF, MARKET, p -> money(p, 1234), s -> {
                    clickTab(s, 3);
                    selectRow(s, 0);
                    quantity(s, 3);
                }, s -> centre(widget(s, UiButton.class, 1))),
                new Scene("shelf_short", TradePoints.Kind.SHELF, RATIONS, p -> {
                    money(p, 30);
                    p.getInventory().add(new ItemStack(Items.IRON_INGOT, 1));
                }, s -> selectRow(s, 1), s -> centre(widget(s, UiButton.class, 1))),
                new Scene("shelf_missing", TradePoints.Kind.SHELF, ApocTrade.id("gametest/no_such_shelf"), p -> money(p, 50), s -> {},
                        s -> new double[] {0, 0}),
                new Scene("recycler", TradePoints.Kind.RECYCLER, SCRAP, TradeScenes::scrap, s -> {
                    pick(s, 9);
                    pick(s, 10);
                    pick(s, 12);
                    pick(s, 1);
                }, s -> rowCentre(s, 1)),
                new Scene("recycler_drag", TradePoints.Kind.RECYCLER, SCRAP, TradeScenes::scrap, s -> {
                    pick(s, 9);
                    drag(s, 13);
                }, s -> centre(widget(s, ScrollList.class, 0))),
                new Scene("recycler_tooltip", TradePoints.Kind.RECYCLER, SCRAP, TradeScenes::scrap, s -> pick(s, 9),
                        s -> centre(grid(s).cellRect(1))),
                // The merchants themselves (no screen), and what using one opens.
                new Scene("merchants", TradePoints.Kind.SHELF, ApocTrade.id("farm"), p -> {}, s -> {}, s -> new double[] {0, 0}),
                new Scene("merchant", TradePoints.Kind.SHELF, ApocTrade.id("mages"), p -> money(p, 120), s -> {}, s -> rowCentre(s, 2)),
                new Scene("merchant_trusted", TradePoints.Kind.SHELF, ApocTrade.id("farm"), p -> {
                    money(p, 900);
                    Trust trust = Trust.get(p.server);
                    trust.add(p.getUUID(), ApocTrade.id("farm"), 230 - trust.traded(p.getUUID(), ApocTrade.id("farm")));
                }, s -> buy(s), s -> new double[] {0, 0}),
                new Scene("merchant_commissions", TradePoints.Kind.SHELF, ApocTrade.id("farm"), p -> {
                    money(p, 900);
                    Trust trust = Trust.get(p.server);
                    trust.add(p.getUUID(), ApocTrade.id("farm"), 300 - trust.traded(p.getUUID(), ApocTrade.id("farm")));
                    // One under way, one ready.
                    for (String id : new String[] {"farm_melons", "farm_breed"}) {
                        if (!Commissions.accepted(p, ApocTrade.id(id))) Commissions.act(p, ApocTrade.id("farm"), ApocTrade.id(id));
                    }
                    p.getInventory().add(new ItemStack(Items.MELON, 6));
                }, s -> {
                    clickTab(s, 1);
                    // Once the tab is laid out: the second one's button (the melons the first time, an order after).
                    Minecraft.getInstance().tell(() -> {
                        selectRow(s, 1);
                        buy(s);
                    });
                }, s -> new double[] {0, 0}),
                // The storekeeper's parts, and what the reserve (kept by apoc-companion's) asks for.
                new Scene("merchant_sundries", TradePoints.Kind.SHELF, ApocTrade.id("sundries"), p -> money(p, 900), s -> {}, s -> new double[] {0, 0}),
                new Scene("merchant_reserve", TradePoints.Kind.SHELF, ApocTrade.id("reserve"), p -> money(p, 900), s -> clickTab(s, 1), s -> new double[] {0, 0}),
                new Scene("merchant_research", TradePoints.Kind.SHELF, ApocTrade.id("mages"), p -> {
                    money(p, 900);
                    Unlocks.take(p, ApocTrade.id("bottled_experience"));
                    Unlocks.setNotes(p, 3);
                    p.getInventory().add(new ItemStack(Items.LAPIS_LAZULI, 5));
                }, s -> clickTab(s, 2), s -> new double[] {0, 0}),
                new Scene("merchant_researching", TradePoints.Kind.SHELF, ApocTrade.id("mages"), p -> {
                    money(p, 900);
                    Unlocks.take(p, ApocTrade.id("bottled_experience"));
                    Unlocks.setNotes(p, 3);
                    p.getInventory().add(new ItemStack(Items.LAPIS_LAZULI, 16));
                    Unlocks.research(p, ApocTrade.id("mages"), ApocTrade.id("bottled_experience"));
                }, s -> clickTab(s, 2), s -> new double[] {0, 0}),
                new Scene("merchant_research_locked", TradePoints.Kind.SHELF, ApocTrade.id("military"), p -> {
                    money(p, 900);
                    Unlocks.take(p, ApocTrade.id("chainmail"));
                    Unlocks.setNotes(p, 5);
                    p.getInventory().add(new ItemStack(Items.CHAIN, 8));
                }, s -> clickTab(s, 3), s -> new double[] {0, 0}),
                new Scene("merchant_services", TradePoints.Kind.SHELF, ApocTrade.id("smith"), p -> {
                    money(p, 900);
                    ItemStack pickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
                    pickaxe.setDamageValue(1200);
                    pickaxe.set(DataComponents.REPAIR_COST, 7);
                    p.getInventory().add(pickaxe);
                    ItemStack chestplate = new ItemStack(Items.IRON_CHESTPLATE);
                    chestplate.setDamageValue(90);
                    p.setItemSlot(EquipmentSlot.CHEST, chestplate);
                }, s -> {
                    clickTab(s, 6);
                    Minecraft.getInstance().tell(() -> {
                        selectRow(s, 1);
                        buy(s);
                    });
                }, s -> new double[] {0, 0}),
                new Scene("merchant_insurance", TradePoints.Kind.SHELF, ApocTrade.id("scavengers"), p -> {
                    money(p, 900);
                    p.getInventory().add(new ItemStack(Items.DIAMOND_SWORD));
                    ItemStack bow = new ItemStack(Items.CROSSBOW);
                    bow.setDamageValue(200);
                    p.getInventory().add(bow);
                    p.getInventory().add(new ItemStack(Items.SHULKER_BOX));
                    p.getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 3));
                    p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                }, s -> {
                    clickTab(s, Integer.MAX_VALUE);
                    Minecraft.getInstance().tell(() -> {
                        selectRow(s, 1);
                        buy(s);
                    });
                }, s -> new double[] {0, 0}),
                new Scene("merchant_treatment", TradePoints.Kind.SHELF, ApocTrade.id("clinic"), TradeScenes::wounded, s -> {
                    clickTab(s, Integer.MAX_VALUE);
                    Minecraft.getInstance().tell(() -> selectRow(s, 1));
                }, s -> new double[] {0, 0}),
                new Scene("locked_recipe", TradePoints.Kind.SHELF, MARKET, p -> {
                    Unlocks.take(p, ApocTrade.id("chainmail"));
                    Unlocks.givePieces(p, ApocTrade.id("chainmail"), 1);
                }, s -> {}, s -> new double[] {0, 0}),
                new Scene("merchant_buyback", TradePoints.Kind.SHELF, ApocTrade.id("smith"), p -> {
                    money(p, 900);
                    p.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 40));
                    p.getInventory().setItem(10, new ItemStack(Items.IRON_INGOT, 64));
                    p.getInventory().setItem(11, new ItemStack(Items.STRING, 12));
                    p.getInventory().setItem(12, new ItemStack(Items.DIRT, 12));
                }, s -> {
                    clickTab(s, 5);
                    Minecraft.getInstance().tell(() -> {
                        double[] at = centre(grid(s).cellRect(2));
                        click(s, at[0], at[1]);
                        at = centre(grid(s).cellRect(0));
                        click(s, at[0], at[1]);
                    });
                }, s -> new double[] {0, 0}),
                new Scene("recycler_carried", TradePoints.Kind.RECYCLER, SCRAP, p -> {
                    scrap(p);
                    carrying(p);
                }, s -> {
                    pick(s, 9);
                    pickSlot(s, PlayerSlots.RIG + 4);
                    pickSlot(s, PlayerSlots.BACKPACK + 2);
                }, s -> rowCentre(s, 1)),
                new Scene("merchant_buyback_carried", TradePoints.Kind.SHELF, ApocTrade.id("smith"), p -> {
                    money(p, 900);
                    p.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 40));
                    carrying(p);
                }, s -> {
                    clickTab(s, 5);
                    Minecraft.getInstance().tell(() -> {
                        pickSlot(s, PlayerSlots.BACKPACK + 10);
                        pickSlot(s, PlayerSlots.RIG + 3);
                    });
                }, s -> new double[] {0, 0}));
        if (ModList.get().isLoaded("tacz")) {
            scenes = new ArrayList<>(scenes);
            scenes.add(new Scene("gun_table", TradePoints.Kind.SHELF, MARKET, p -> {
                Unlocks.take(p, ApocTrade.id("minigun"));
                Unlocks.givePieces(p, ApocTrade.id("minigun"), 3);
            }, s -> {}, s -> new double[] {0, 0}));
            for (int tab = 1; tab <= 3; tab++) {
                int which = tab;
                scenes.add(new Scene("merchant_guns_" + tab, TradePoints.Kind.SHELF, ApocTrade.id("military"), p -> money(p, 900), s -> {
                    clickTab(s, which);
                    selectRow(s, 1);
                    buy(s);
                }, s -> new double[] {0, 0}));
            }
            scenes.add(new Scene("merchant_guns_sold", TradePoints.Kind.SHELF, ApocTrade.id("military"), TradeScenes::guns, s -> {
                clickTab(s, 7);
                Minecraft.getInstance().tell(() -> pick(s, 0));
            }, s -> new double[] {0, 0}));
            scenes.add(new Scene("merchant_guns_repaired", TradePoints.Kind.SHELF, ApocTrade.id("military"), TradeScenes::guns, s -> clickTab(s, 8), s -> new double[] {0, 0}));
            scenes.add(new Scene("merchant_smith_guns", TradePoints.Kind.SHELF, ApocTrade.id("smith"), TradeScenes::guns, s -> {
                clickTab(s, 6);
                Minecraft.getInstance().tell(() -> {
                    selectRow(s, 1);
                    buy(s);
                });
            }, s -> new double[] {0, 0}));
        }
        String only = System.getProperty("apoc.trade.scenes", "all");
        for (String language : LANGUAGES) {
            for (int[] size : SIZES) {
                for (Scene scene : scenes) {
                    if (only.equals("all") || java.util.Arrays.stream(only.split(",")).anyMatch(scene.name()::startsWith)) SHOTS.add(new Shot(scene, language, size[0], size[1], size[2]));
                }
            }
        }
    }

    private TradeScenes() {}

    // --- what the scenes do

    /** Buys one, as pressing the button would. */
    private static void buy(UiScreen s) {
        double[] at = centre(widget(s, UiButton.class, 1));
        s.mouseClicked(at[0], at[1], 0);
    }

    private static void money(ServerPlayer player, long amount) {
        Accounts accounts = Accounts.get(player.server);
        accounts.adjust(player.getUUID(), amount - accounts.total(player.getUUID()));
    }

    /** Hurt, and a hurt sheep of his beside him (his companion, as the GameTests' stand-ins have it), for the nun's treatment. */
    private static void wounded(ServerPlayer player) {
        money(player, 900);
        ServerLevel level = player.serverLevel();
        level.getEntities(EntityType.SHEEP, e -> true).forEach(Entity::discard);
        TestMedical.hurt(player, new MedicalApi.Treatment(10.5f, 2, 0, false, List.of(
                Component.literal("Right arm 4.0/9.0: Heavy bleeding, Light bleeding"), Component.literal("Head 3.5/7.0"))));
        Sheep sheep = EntityType.SHEEP.create(level);
        if (sheep == null) return;
        sheep.setNoAi(true);
        sheep.moveTo(BLOCK.getX() + 1.5, BLOCK.getY(), BLOCK.getZ() + 0.5, 200, 0);
        level.addFreshEntity(sheep);
        TestCompanions.own(sheep, player.getUUID());
        TestMedical.hurt(sheep, new MedicalApi.Treatment(4, 1, 1, true, List.of(
                Component.literal("Left leg 0.0/4.0: Disabled, Fracture"), Component.literal("Chest 2.0/5.6: Lethal wound"))));
    }

    /** Guns, worn and not, and a chestplate. */
    private static void guns(ServerPlayer player) {
        money(player, 900);
        player.getInventory().setItem(0, TestGuns.worn(gun("m16a1"), 0.41, 0.9));
        player.getInventory().setItem(1, TestGuns.worn(gun("ak47"), 0, 1));
        player.getInventory().setItem(2, TestGuns.worn(gun("kar98"), 1, 1));
        ItemStack chestplate = new ItemStack(Items.IRON_CHESTPLATE);
        chestplate.setDamageValue(90);
        player.setItemSlot(EquipmentSlot.CHEST, chestplate);
    }

    private static ItemStack gun(String id) {
        ItemStack gun = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:modern_kinetic_gun")));
        CustomData.update(DataComponents.CUSTOM_DATA, gun, tag -> tag.putString("GunId", "tacz:" + id));
        return gun;
    }

    private static void scrap(ServerPlayer player) {
        money(player, 520);
        Inventory inv = player.getInventory();
        inv.setItem(0, new ItemStack(Items.IRON_SWORD));
        ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
        worn.setDamageValue(worn.getMaxDamage() / 3);
        inv.setItem(1, worn);
        inv.setItem(2, new ItemStack(Items.BREAD, 5));
        inv.setItem(9, new ItemStack(Items.BRICK, 14));
        inv.setItem(10, new ItemStack(Items.COBBLESTONE, 64));
        inv.setItem(11, new ItemStack(Items.DIRT, 32));
        inv.setItem(12, new ItemStack(Items.CLAY_BALL, 9));
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.DIAMOND))));
        inv.setItem(13, box);
        inv.setItem(18, new ItemStack(Items.ROTTEN_FLESH, 21));
        inv.setItem(27, new ItemStack(Items.STRING, 6));
    }

    @SuppressWarnings("unchecked")
    private static <T> T widget(UiScreen s, Class<T> type, int nth) {
        int n = 0;
        for (GuiEventListener w : s.children()) {
            if (type.isInstance(w) && n++ == nth) return (T) w;
        }
        throw new IllegalStateException("no " + type.getSimpleName() + " #" + nth + " on " + s);
    }

    private static ItemGrid grid(UiScreen s) {
        return widget(s, ItemGrid.class, 0);
    }

    private static double[] centre(Rect r) {
        return new double[] {r.centreX(), r.centreY()};
    }

    private static double[] centre(AbstractWidget w) {
        return new double[] {w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0};
    }

    private static double[] rowCentre(UiScreen s, int row) {
        ScrollList<?> list = widget(s, ScrollList.class, 0);
        UiSkin skin = UiSkin.get();
        return new double[] {list.getX() + list.getWidth() / 3.0, list.getY() + skin.metric(UiSkin.HEADER_HEIGHT) + skin.rowHeight() * (row + 0.5)};
    }

    private static void selectRow(UiScreen s, int row) {
        double[] at = rowCentre(s, row);
        click(s, at[0], at[1]);
    }

    /** Clicks along the tab row until tab {@code tab} is selected (tabs are as wide as their names). */
    private static void clickTab(UiScreen s, int tab) {
        TabBar bar = widget(s, TabBar.class, 0);
        for (int x = bar.getX() + 10; x < bar.getRight() - 10 && bar.selected() != tab; x += 4) bar.mouseClicked(x, bar.getY() + 4, 0);
    }

    private static void quantity(UiScreen s, long n) {
        widget(s, NumberInput.class, 0).value(n);
    }

    /** A rig of 8 and a backpack of 27 on (apoc-gear stood in for), with scrap, iron and food in them. */
    private static void carrying(ServerPlayer player) {
        TestGear.carrying(player, 8, 27);
        ItemStackHandler rig = TestGear.inside(player, GearQuery.RIG), pack = TestGear.inside(player, GearQuery.BACKPACK);
        rig.setStackInSlot(0, new ItemStack(Items.BREAD, 6));
        rig.setStackInSlot(3, new ItemStack(Items.IRON_INGOT, 12));
        rig.setStackInSlot(4, new ItemStack(Items.BRICK, 20));
        pack.setStackInSlot(0, new ItemStack(Items.COBBLESTONE, 64));
        pack.setStackInSlot(2, new ItemStack(Items.CLAY_BALL, 16));
        pack.setStackInSlot(10, new ItemStack(Items.IRON_INGOT, 64));
        pack.setStackInSlot(13, new ItemStack(Items.STRING, 9));
        pack.setStackInSlot(26, new ItemStack(Items.DIRT, 30));
    }

    /**
     * Clicks the player's slot {@code slot} ({@link PlayerSlots}) in whichever grid has it: the inventory's, rig's or
     * backpack's.
     */
    private static void pickSlot(UiScreen s, int slot) {
        for (GuiEventListener w : s.children()) {
            if (!(w instanceof ItemGrid grid)) continue;
            for (int cell = 0; cell < grid.cells(); cell++) {
                if (grid.slotOf(cell) != slot) continue;
                Rect r = grid.cellRect(cell);
                click(s, r.centreX(), r.centreY());
                return;
            }
        }
        throw new IllegalStateException("no slot " + slot + " on " + s);
    }

    /** Clicks inventory slot {@code slot} in the grid, as the player would to put it in the bin. */
    private static void pick(UiScreen s, int slot) {
        Rect r = grid(s).cellRect(slot < 9 ? slot + 27 : slot - 9);
        click(s, r.centreX(), r.centreY());
    }

    private static void click(UiScreen s, double x, double y) {
        s.mouseClicked(x, y, 0);
        s.mouseReleased(x, y, 0);
    }

    /** Starts dragging inventory slot {@code slot} towards the bin. */
    private static void drag(UiScreen s, int slot) {
        ItemGrid inv = grid(s);
        int cell = slot < 9 ? slot + 27 : slot - 9;
        Rect from = inv.cellRect(cell);
        ScrollList<?> bin = widget(s, ScrollList.class, 0);
        s.ui().press(new UiDrag(inv.stackAt(cell).copy(), slot, inv), from.centreX(), from.centreY(), null);
        s.ui().mouseDragged(bin.getX() + bin.getWidth() / 2.0, bin.getY() + bin.getHeight() / 2.0, 0);
    }

    // --- the run

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!ENABLED) return;
        Minecraft mc = Minecraft.getInstance();
        switch (stage) {
            case TITLE -> {
                if (mc.screen instanceof AccessibilityOnboardingScreen) {
                    mc.options.onboardAccessibility = false;
                    mc.options.save();
                    mc.setScreen(new TitleScreen());
                } else if (mc.screen instanceof TitleScreen) {
                    createWorld(mc);
                    stage = Stage.LOADING;
                }
            }
            case LOADING -> {
                if (mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                    mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                    mc.options.hideGui = true;
                    // The window is usually not in front while the scenes run; a paused server would freeze them.
                    mc.options.pauseOnLostFocus = false;
                    stage = Stage.WARMING;
                    ticks = 0;
                }
            }
            case WARMING -> {
                if (++ticks >= WARM_UP_TICKS) next(mc);
            }
            case RESIZING -> {
                Shot shot = SHOTS.get(index);
                Window window = mc.getWindow();
                if (window.getWidth() == shot.width() && window.getHeight() == shot.height() || ++ticks >= RESIZE_TICKS) open(mc, shot);
            }
            case OPENING -> {
                ticks++;
                Shot shot = SHOTS.get(index);
                if (ticks == SCRIPT_TICK) {
                    if (mc.screen instanceof UiScreen screen) {
                        try {
                            shot.scene().script().accept(screen);
                            cursor(mc, shot.scene().cursor().apply(screen));
                        } catch (RuntimeException e) {
                            LOG.warn("apoc-trade scene {}: the script failed", shot.scene().name(), e);
                        }
                    } else if (shot.scene().name().equals("gun_table")) {
                        cursor(mc, GunTableScene.pick(mc));
                    } else if (mc.screen instanceof CraftingScreen screen) {
                        cursor(mc, new double[] {screen.getGuiLeft() + 132, screen.getGuiTop() + 43});
                    } else {
                        LOG.warn("apoc-trade scene {}: no trade screen open ({})", shot.scene().name(), mc.screen);
                    }
                }
                if (ticks >= SHOOT_TICK) stage = Stage.SHOOT;
            }
            default -> {}
        }
    }

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (!ENABLED || stage != Stage.SHOOT) return;
        Minecraft mc = Minecraft.getInstance();
        Shot shot = SHOTS.get(index);
        Window window = mc.getWindow();
        String name = String.format("apoc-trade-%s-%s-%dx%d-s%d.png", shot.scene().name(), shot.language(), window.getWidth(), window.getHeight(),
                (int) window.getGuiScale());
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> {});
        LOG.info("apoc-trade scene {} (GUI {} x {})", name, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        next(mc);
    }

    private static void next(Minecraft mc) {
        index++;
        ticks = 0;
        if (index >= SHOTS.size()) {
            stage = Stage.DONE;
            LOG.info("apoc-trade scenes done: {} pictures in {}", SHOTS.size(), mc.gameDirectory.toPath().resolve("screenshots"));
            mc.stop();
            return;
        }
        Shot shot = SHOTS.get(index);
        if (mc.player != null) mc.player.closeContainer();
        if (!mc.getLanguageManager().getSelected().equals(shot.language())) {
            mc.options.languageCode = shot.language();
            mc.getLanguageManager().setSelected(shot.language());
            mc.getLanguageManager().onResourceManagerReload(mc.getResourceManager());
        }
        Window window = mc.getWindow();
        if (window.getWidth() != shot.width() || window.getHeight() != shot.height()) {
            GLFW.glfwSetWindowSize(window.getWindow(), shot.width(), shot.height());
        }
        stage = Stage.RESIZING;
    }

    private static void open(Minecraft mc, Shot shot) {
        mc.options.guiScale().set(shot.scale());
        mc.resizeDisplay();
        Scene scene = shot.scene();
        MinecraftServer server = mc.getSingleplayerServer();
        server.execute(() -> {
            ServerLevel level = server.overworld();
            ServerPlayer player = server.getPlayerList().getPlayers().get(0);
            player.closeContainer();
            player.getInventory().clearContent();
            TestGear.carrying(player, 0, 0);
            level.setDayTime(6000);
            level.setBlockAndUpdate(BLOCK, Blocks.CHISELED_TUFF_BRICKS.defaultBlockState());
            GlobalPos at = GlobalPos.of(level.dimension(), BLOCK);
            TradePoints.Point point = new TradePoints.Point(scene.kind(), scene.id());
            TradePoints.get(server).set(at, point);
            player.teleportTo(level, BLOCK.getX() + 0.5, BLOCK.getY(), BLOCK.getZ() - 1.5, 0, scene.name().startsWith("merchant") ? 10 : 30);
            scene.fill().accept(player);
            level.getEntities(Merchant.TYPE.get(), m -> true).forEach(Merchant::discard);
            if (scene.name().startsWith("merchant")) {
                level.setBlockAndUpdate(BLOCK, Blocks.AIR.defaultBlockState());
                int x = -4;
                for (String id : new String[] {"mechanic", "military", "outfitter", "sundries", "mages", "clinic", "scavengers", "farm", "smith"}) {
                    Merchant merchant = new Merchant(Merchant.TYPE.get(), level);
                    merchant.setMerchant(ApocTrade.id(id));
                    merchant.moveTo(BLOCK.getX() + 0.5 + x++, BLOCK.getY(), BLOCK.getZ() + 1.5, 180, 0);
                    merchant.setYHeadRot(180);
                    merchant.setYBodyRot(180);
                    level.addFreshEntity(merchant);
                    if (!scene.name().equals("merchants") && scene.id().getPath().equals(id)) player.interactOn(merchant, InteractionHand.MAIN_HAND);
                }
                if (scene.name().equals("merchant_reserve")) dev.apoc.trade.merchant.Stand.open(player, scene.id(), Component.translatable("apoc_trade.merchant.reserve.name"), dev.apoc.trade.shelf.Restock.CLOCK, p -> true);
                return;
            }
            if (scene.name().equals("locked_recipe")) {
                level.setBlockAndUpdate(BLOCK, Blocks.CRAFTING_TABLE.defaultBlockState());
                player.openMenu(Blocks.CRAFTING_TABLE.defaultBlockState().getMenuProvider(level, BLOCK));
                for (int slot : new int[] {1, 2, 3, 4, 6}) player.containerMenu.getSlot(slot).set(new ItemStack(Items.CHAIN));
                return;
            }
            if (scene.name().equals("gun_table")) {
                level.setBlockAndUpdate(BLOCK, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("tacz:gun_smith_table")).defaultBlockState());
                level.getBlockState(BLOCK).useWithoutItem(level, player, new BlockHitResult(BLOCK.getCenter(), Direction.UP, BLOCK, false));
                return;
            }
            if (scene.kind() == TradePoints.Kind.RECYCLER) RecyclerMenu.open(player, at, point);
            else ShelfMenu.open(player, at, point);
        });
        ticks = 0;
        stage = Stage.OPENING;
    }

    /** Rests the cursor at x,y in GUI pixels. */
    private static void cursor(Minecraft mc, double[] at) {
        Window window = mc.getWindow();
        double x = at[0] * window.getGuiScale(), y = at[1] * window.getGuiScale();
        GLFW.glfwSetCursorPos(window.getWindow(), x, y);
        // The cursor callback does not always follow a programmatic move; set what the screen reads directly.
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, x, "xpos");
        ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, y, "ypos");
    }

    private static void createWorld(Minecraft mc) {
        Path saves = mc.getLevelSource().getBaseDir();
        String name;
        try {
            name = FileUtil.findAvailableName(saves, "apoc-trade-scenes", "");
        } catch (IOException e) {
            throw new IllegalStateException("no folder for the scene world in " + saves, e);
        }
        // The scene world's own data, gone with the client.
        Shelf.LOADER.replace(MARKET, market());
        TradeConfig.override(TradeConfig.Rules.DEFAULT.withRecyclerDailyCap(150).withGunsByBlueprint());
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1L, false, false),
                access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                new TitleScreen());
    }

    /** A market of offers in categories: some limited, two locked with a reason, one paid in items. */
    private static Shelf market() {
        List<Shelf.Offer> offers = new ArrayList<>();
        offers.add(offer("bandage", Items.PAPER, 2, 15, Optional.of(4), "medical", null));
        offers.add(offer("honey", Items.HONEY_BOTTLE, 1, 25, Optional.of(3), "medical", null));
        offers.add(offer("golden_apple", Items.GOLDEN_APPLE, 1, 1500, Optional.of(1), "medical", null));
        offers.add(offer("bread", Items.BREAD, 3, 12, Optional.empty(), "food", null));
        offers.add(offer("porkchop", Items.COOKED_PORKCHOP, 2, 30, Optional.of(2), "food", null));
        offers.add(offer("stew", Items.MUSHROOM_STEW, 1, 18, Optional.empty(), "food", null));
        offers.add(offer("pickaxe", Items.IRON_PICKAXE, 1, 120, Optional.of(2), "tools", null));
        offers.add(offer("torch", Items.TORCH, 16, 8, Optional.empty(), "tools", null));
        offers.add(offer("spyglass", Items.SPYGLASS, 1, 90, Optional.of(1), "tools", Component.literal("Needs the quartermaster's trust (level 2)")));
        offers.add(offer("arrows", Items.ARROW, 32, 40, Optional.of(5), "ammo", null));
        offers.add(offer("tnt", Items.TNT, 1, 250, Optional.of(1), "ammo", Component.literal("Needs the quartermaster's trust (level 3)")));
        offers.add(new Shelf.Offer(Optional.of("shield"), Optional.empty(), List.of(new Costs.Items(Ingredient.of(Items.IRON_INGOT), 6)),
                new Rewards.Give(new ItemStack(Items.SHIELD)), Optional.empty(), Optional.empty(), Optional.of("tools"), Optional.empty()));
        return new Shelf(Optional.of(Component.literal("Ration office")), 180, offers);
    }

    private static Shelf.Offer offer(String id, Item item, int count, long price, Optional<Integer> limit, String category, @Nullable Component locked) {
        Optional<Condition> never = locked == null ? Optional.empty()
                : Optional.of(new Conditions.Advancement(ResourceLocation.withDefaultNamespace("story/mine_diamond")));
        return new Shelf.Offer(Optional.of(id), Optional.empty(), List.of(new Costs.Money(price)), new Rewards.Give(new ItemStack(item, count)),
                limit, never, Optional.of(category), Optional.ofNullable(locked));
    }
}
