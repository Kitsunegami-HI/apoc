package dev.apoc.facility.site;

import dev.apoc.facility.ApocFacility;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * One building the world generated, with a name of its own (K7R-42): its locked rooms want its own keys ({@link SiteKeys}).
 * Its name comes of the world's seed and where it stands, so nothing is stored, and it never changes.
 *
 * @param id   what its keys know it by ({@code facility_id} of their credentials)
 * @param name random letters and digits
 * @param kind the structure it is
 * @param box  the blocks it takes up
 */
public record Site(ResourceLocation id, String name, ResourceLocation kind, BoundingBox box) {
    private static final String PREFIX = "site/";
    /** Not those taken for a digit. */
    private static final String LETTERS = "ABCDEFGHJKLMNPRSTUVWXYZ";

    /** The site of the {@code kind} that starts in the chunk at {@code x}, {@code z} of {@code dimension}. */
    static Site of(long seed, ResourceLocation dimension, ResourceLocation kind, int x, int z, BoundingBox box) {
        ResourceLocation id = ApocFacility.id(PREFIX + flat(dimension) + "/" + flat(kind) + "/" + x + "_" + z);
        return new Site(id, name(seed, id), kind, box);
    }

    private static String flat(ResourceLocation id) {
        return id.getNamespace() + "." + id.getPath();
    }

    /** Whether {@code facilityId} is a building's, rather than one a lock was given by hand. */
    public static boolean isId(ResourceLocation facilityId) {
        return facilityId.getNamespace().equals(ApocFacility.MODID) && facilityId.getPath().startsWith(PREFIX);
    }

    static String name(long seed, ResourceLocation id) {
        RandomSource random = RandomSource.create(seed * 31 + id.toString().hashCode());
        random.nextLong(); // like seeds begin alike
        return "" + letter(random) + random.nextInt(10) + letter(random) + '-' + random.nextInt(10) + random.nextInt(10);
    }

    private static char letter(RandomSource random) {
        return LETTERS.charAt(random.nextInt(LETTERS.length()));
    }

    /** What sort of building it is, as players call it: its variants (a desert's) go by one name. */
    public Component kindName() {
        String path = kind.getPath().replaceFirst("_(woodland|desert)$", "");
        return Component.translatableWithFallback("structure." + kind.getNamespace() + "." + path, path);
    }

    /** How far {@code pos} is from it, squared; 0 inside. */
    double distanceSqr(Vec3i pos) {
        double dx = beyond(pos.getX(), box.minX(), box.maxX());
        double dy = beyond(pos.getY(), box.minY(), box.maxY());
        double dz = beyond(pos.getZ(), box.minZ(), box.maxZ());
        return dx * dx + dy * dy + dz * dz;
    }

    private static int beyond(int at, int min, int max) {
        return Math.max(0, Math.max(min - at, at - max));
    }
}
