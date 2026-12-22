package dev.apoc.city.lost;

import com.mojang.logging.LogUtils;
import dev.apoc.city.ApocCity;
import dev.apoc.city.CityConfig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import mcjty.lostcities.config.LostCityProfile;
import mcjty.lostcities.config.ProfileSetup;
import mcjty.lostcities.data.LostData;
import mcjty.lostcities.setup.Config;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * The Lost Cities' profile of our towns: how many, how big, how dense their streets are. It comes with the jar ({@code
 * /apoc_city/apoc_town.json}, in the format of the files in {@code config/lostcities/profiles}), so a pack need not ship
 * a config file; one of that name there is used in its place. The overworld gets it when nobody chose another.
 */
public final class TownProfile {
    public static final String NAME = "apoc_town";
    private static final Logger LOG = LogUtils.getLogger();
    private static final String FILE = "/apoc_city/apoc_town.json";
    /** Kept with a world whose maker wants no towns, as its profile's own settings: of a profile that is not named, The Lost Cities takes no notice of them. */
    private static final String NONE = "{}";
    /** Whether the player making a world left The Lost Cities' screen of profiles on none. */
    private static volatile boolean none;

    private TownProfile() {}

    /** Puts it among those there are, after The Lost Cities has read its own and the config folder's. */
    public static void register() {
        ProfileSetup.STANDARD_PROFILES.computeIfAbsent(NAME, name -> new LostCityProfile(name, shipped()));
    }

    static String shipped() {
        try (InputStream in = TownProfile.class.getResourceAsStream(FILE)) {
            if (in == null) throw new IllegalStateException(FILE + " is not in " + ApocCity.MODID + "'s jar");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(FILE, e);
        }
    }

    /** What the player making a world has that screen on: whether on none, which The Lost Cities itself does not tell from never having looked. */
    public static void none(boolean picked) {
        none = picked;
    }

    /**
     * As the overworld loads, before anything of it is generated and before The Lost Cities asks which profile it has: ours,
     * if neither the world nor the player making it nor the server's config names one. Kept with the world, as one chosen in
     * the game is; so is that its maker chose to have none.
     */
    public static void choose(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !CityConfig.towns()) return;
        LostData kept = LostData.getData(level);
        if (chosen(Config.profileFromClient, kept.getSelectedProfile(), kept.getSelectedJson(), Config.SELECTED_PROFILE.get(), Config.SELECTED_CUSTOM_JSON.get())) return;
        // It was said of the world being made, not of one that was there before.
        boolean without = none && !level.getServer().getWorldData().overworldData().isInitialized();
        kept.setProfile(without ? "" : NAME, without ? NONE : "");
        LOG.info(without ? "The player who made this world wants no Lost Cities in it" : "Nobody chose a Lost Cities profile for this world: it gets " + NAME);
    }

    /** Whether anybody chose one, or none: {@code client} is null unless the player making the world has chosen one. */
    static boolean chosen(String client, String world, String worldJson, String server, String serverJson) {
        return client != null || !world.isEmpty() || !worldJson.isEmpty() || !server.isEmpty() || !serverJson.isEmpty();
    }
}
