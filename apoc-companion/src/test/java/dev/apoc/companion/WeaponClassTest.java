package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.apoc.companion.brain.WeaponClass;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * The class of a gun from TaCZ's type and its scope's power (the squad AI plan, 三): each TaCZ type its class, a sniper
 * or marksman rifle a marksman's, any gun but a launcher with a scope of 4x or more a marksman's; and the pack's table of
 * TaCZ's scopes.
 */
class WeaponClassTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    @Test
    void eachTypeIsItsClass() {
        assertEquals(WeaponClass.SHOTGUN, WeaponClass.ofGun("shotgun", 1));
        assertEquals(WeaponClass.SMG, WeaponClass.ofGun("smg", 1));
        assertEquals(WeaponClass.PISTOL, WeaponClass.ofGun("pistol", 1));
        assertEquals(WeaponClass.RIFLE, WeaponClass.ofGun("rifle", 1));
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("sniper", 1), "a sniper rifle with iron sights is still a marksman's");
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("dmr", 1.5F));
        assertEquals(WeaponClass.MG, WeaponClass.ofGun("mg", 1));
        assertEquals(WeaponClass.LAUNCHER, WeaponClass.ofGun("rpg", 1));
        assertEquals(WeaponClass.RIFLE, WeaponClass.ofGun("some_pack_type", 1), "a gun pack's own type is a rifle");
    }

    @Test
    void aScopeOfFourOrMoreMakesAMarksman() {
        assertEquals(WeaponClass.RIFLE, WeaponClass.ofGun("rifle", 3.99F));
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("rifle", 4F));
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("smg", 6F));
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("pistol", 4.25F));
        assertEquals(WeaponClass.MARKSMAN, WeaponClass.ofGun("mg", 4.25F));
        assertEquals(WeaponClass.LAUNCHER, WeaponClass.ofGun("rpg", 8F), "a launcher stays a launcher, scoped or not");
    }

    @Test
    void eachClassHasItsBand() {
        assertEquals(15, WeaponClass.SHOTGUN.far);
        assertEquals(25, WeaponClass.SMG.far);
        assertTrue(WeaponClass.RIFLE.near == 15 && WeaponClass.RIFLE.far == 50);
        assertTrue(WeaponClass.MARKSMAN.near == 40);
        assertTrue(WeaponClass.MG.near == 15 && WeaponClass.MG.far == 60);
        for (WeaponClass c : WeaponClass.values()) assertTrue(c.near < c.far, c + " has no band");
    }

    /** The pack's table: TaCZ's 4x-and-more scopes reach a marksman's power, its red dots do not. */
    @Test
    void theScopeTableHasTaczsScopes() throws Exception {
        JsonObject zoom;
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("data/apoc_companion/apoc_companion/scopes/tacz.json"))) {
            zoom = GsonHelper.parse(r).getAsJsonObject("zoom");
        }
        assertTrue(zoom.get("tacz:scope_98k").getAsFloat() >= WeaponClass.MARKSMAN_ZOOM);
        assertTrue(zoom.get("tacz:scope_elcan_4x").getAsFloat() >= WeaponClass.MARKSMAN_ZOOM);
        assertTrue(zoom.get("tacz:scope_pso_1").getAsFloat() >= WeaponClass.MARKSMAN_ZOOM);
        assertTrue(zoom.get("tacz:sight_t2").getAsFloat() < WeaponClass.MARKSMAN_ZOOM);
        for (String id : zoom.keySet()) assertTrue(zoom.get(id).getAsFloat() >= 1, id + " magnifies less than nothing");
    }
}
