package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.recruit.RecruitMenu;
import dev.apoc.companion.shop.Shopfront;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 千两 and her shop, apoc-trade's 千両屋 (design doc: the trader 千两): her screen's "trade" opens it for a player dealing with
 * her at her stall, and nobody else. apoc-trade is not in these tests: a stand-in shop ({@link Recorder}) notes what it is
 * asked; apoc-trade's own GameTests show what the shop does ({@code SenryouShopTests}). A batch of its own, beginning and
 * ending with nobody taken on and the stand-in gone.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class ShopfrontGameTests {
    private static final String ARENA = "gametest/arena";
    private static final long PRICE = 30000;

    private ShopfrontGameTests() {}

    /** A shop that notes for whom it was opened. */
    private static final class Recorder implements Shopfront {
        final List<String> opened = new ArrayList<>();

        @Override
        public boolean present() {
            return true;
        }

        @Override
        public void open(ServerPlayer player, CompanionEntity her) {
            opened.add(player.getUUID() + " " + her.getUUID());
        }
    }

    /**
     * Her screen offers her shop when there is one, and its "trade" opens it for the player at her stall; for one too far
     * off, nothing; with no shop (no apoc-trade), the screen says so and the button does nothing.
     */
    @GameTest(template = ARENA, batch = "shopfront_trade")
    public static void herScreenOpensHerShop(GameTestHelper h) {
        RecruitGameTests.noHires(h);
        Recorder shop = new Recorder();
        Shopfront.use(shop);
        CompanionEntity her = ShopkeeperGameTests.senryou(h, 8.5, 8.5);
        ServerPlayer near = RecruitGameTests.player(h, 8.5, 11.5), far = RecruitGameTests.player(h, 8.5, 11.5);
        try {
            RecruitMenu menu = new RecruitMenu(0, near.getInventory(), her, PRICE, 0, Shopfront.get().present());
            h.assertTrue(menu.trades(), "her screen offers no shop");
            h.assertTrue(menu.clickMenuButton(near, RecruitMenu.TRADE), "trade did nothing");
            h.assertTrue(shop.opened.equals(List.of(near.getUUID() + " " + her.getUUID())), "her shop was opened for " + shop.opened);
            far.moveTo(her.getX() + 20, her.getY(), her.getZ());
            h.assertTrue(!menu.clickMenuButton(far, RecruitMenu.TRADE) && shop.opened.size() == 1, "her shop opened twenty blocks off");

            Shopfront.use(Shopfront.NONE);
            RecruitMenu none = new RecruitMenu(0, near.getInventory(), her, PRICE, 0, Shopfront.get().present());
            h.assertTrue(!none.trades() && !none.clickMenuButton(near, RecruitMenu.TRADE), "with no shop, trade did something");
        } finally {
            Shopfront.use(null);
            RecruitGameTests.leave(near);
            RecruitGameTests.leave(far);
            her.discard();
        }
        h.succeed();
    }
}
