package dev.apoc.meme;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class WaterTest {
    @Test void bands() {
        for (int color : new int[]{0xffc0cb, 0xff69b4, 0xeba3d2, 0xffe5e9, 0xf28383})
            assertEquals(WaterColor.PINK, WaterColor.of(color));
        assertEquals(WaterColor.RED, WaterColor.of(0xe52424));
        assertEquals(WaterColor.AMBER, WaterColor.of(0xffaa00));
        assertEquals(WaterColor.AMBER, WaterColor.of(0xffe014));
        assertEquals(WaterColor.GREEN, WaterColor.of(0x44ac37));
        assertEquals(WaterColor.BLUE, WaterColor.of(0x2872fe));
        assertEquals(WaterColor.PURPLE, WaterColor.of(0x9635cf));
        assertEquals(WaterColor.GREY, WaterColor.of(0xf0f2ef));
        assertEquals(WaterColor.GREY, WaterColor.of(0x777777));
    }

    @Test void onlyVisiblePixelsCount() {
        assertEquals(-1, SkinBlend.mix((x,y) -> 0x00ffffff, true));
        assertEquals(0x888888, SkinBlend.mix((x,y) -> 0xff888888, false));
        assertEquals(0xff0000, SkinBlend.mix((x,y) -> x == 8 && y == 8 ? 0xffff0000 : 0x0000ff00, true));
        assertEquals(0x0000ff, SkinBlend.mix((x,y) -> y == 8 && x == 8 ? 0xffff0000 :
                y == 8 && x == 40 ? 0xff0000ff : 0, false));
        assertEquals(WaterColor.PINK, WaterColor.of(SkinBlend.mix((x,y) -> 0xffff99c9, true)));
    }
}
