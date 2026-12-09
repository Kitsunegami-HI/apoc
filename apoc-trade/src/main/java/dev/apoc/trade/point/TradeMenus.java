package dev.apoc.trade.point;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.recycler.RecyclerMenu;
import dev.apoc.trade.recycler.RecyclerView;
import dev.apoc.trade.shelf.ShelfMenu;
import dev.apoc.trade.shelf.ShelfView;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The trade points' menu types; the client builds each from the view the server writes when opening it. */
public final class TradeMenus {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ApocTrade.MODID);

    public static final Supplier<MenuType<ShelfMenu>> SHELF = MENUS.register("shelf",
            () -> IMenuTypeExtension.create((id, inventory, buf) -> {
                long serverTime = buf.readLong();
                return new ShelfMenu(id, inventory, ShelfView.STREAM_CODEC.decode(buf), serverTime);
            }));
    public static final Supplier<MenuType<RecyclerMenu>> RECYCLER = MENUS.register("recycler",
            () -> IMenuTypeExtension.create((id, inventory, buf) -> {
                long serverTime = buf.readLong();
                return new RecyclerMenu(id, inventory, RecyclerView.STREAM_CODEC.decode(buf), serverTime);
            }));

    private TradeMenus() {}

    public static void register(IEventBus modBus) {
        MENUS.register(modBus);
    }
}
