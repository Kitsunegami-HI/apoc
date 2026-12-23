package dev.apoc.city.lost;

import dev.apoc.city.ApocCity;
import javax.annotation.Nullable;
import mcjty.lostcities.setup.CustomRegistries;
import mcjty.lostcities.worldgen.lost.BuildingInfo;
import mcjty.lostcities.worldgen.lost.Transform;
import mcjty.lostcities.worldgen.lost.cityassets.AssetRegistries;
import mcjty.lostcities.worldgen.lost.cityassets.IBuildingPart;
import net.minecraft.resources.ResourceLocation;

/**
 * The wires over a bend or a joining of streets. The Lost Cities has one part for all four ways it may lie and turns it, but
 * along a straight street the poles stand on the same side whichever way it goes on. So such a part has none itself and
 * names those that go over it, {@code lines}: a row, and the sides it is open to as it is drawn, as {@code 2_wen}. What
 * goes over it is the part {@code lines/2_} and the sides it is open to as it lies, which is laid as it is. There need not
 * be one: a street that leads off to the east or south has its last pole in the next chunk.
 */
public final class Lines {
    private static final String SIDES = "wens";

    private Lines() {}

    @Nullable
    public static IBuildingPart of(BuildingInfo info, IBuildingPart street, Transform turn) {
        String lines = street.getMetaString("lines");
        if (lines == null) return null;
        int sides = lines.lastIndexOf('_') + 1;
        ResourceLocation id = ApocCity.id("lines/" + lines.substring(0, sides) + turned(lines.substring(sides), turn));
        if (!info.provider.getWorld().registryAccess().registryOrThrow(CustomRegistries.PART_REGISTRY_KEY).containsKey(id)) return null;
        return AssetRegistries.PARTS.get(info.provider.getWorld(), id);
    }

    /** The sides a part open to {@code sides} is open to once it is turned. */
    static String turned(String sides, Transform turn) {
        StringBuilder found = new StringBuilder();
        for (char to : SIDES.toCharArray()) if (sides.chars().anyMatch(from -> turned((char) from, turn) == to)) found.append(to);
        return found.toString();
    }

    private static char turned(char side, Transform turn) {
        int x = side == 'w' ? 0 : side == 'e' ? 15 : 7, z = side == 'n' ? 0 : side == 's' ? 15 : 7;
        int toX = turn.rotateX(x, z), toZ = turn.rotateZ(x, z);
        return toX == 0 ? 'w' : toX == 15 ? 'e' : toZ == 0 ? 'n' : 's';
    }
}
