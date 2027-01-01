package dev.apoc.companion.compat.ark.pending;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Temporary read-only bounds lookup for the cabin furniture in #792. No access to inventories or builders. */
public final class LivingRoom {
    private LivingRoom() {}
    private record Query(Method at, Method owner, Method plot, Method tier, Method inside) {
        static Query find() {
            try {
                String pkg = "dev.apoc.ark.cabin.";
                var loader = LivingRoom.class.getClassLoader();
                var cabin = Class.forName(pkg+"CabinState$Cabin",false,loader);
                var cabins = Class.forName(pkg+"Cabins",false,loader);
                var plot = cabin.getMethod("plot");
                var tier = cabin.getMethod("tier");
                return new Query(cabins.getMethod("roomAt",Level.class,BlockPos.class),cabin.getMethod("owner"),
                        plot,tier,plot.getReturnType().getMethod("inside",tier.getReturnType()));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError absent) { return null; }
        }
    }
    private static final Query API = Query.find();

    /** The interior box excludes the lift, bath deck, production wing, roof and other plots. */
    public static BoundingBox of(ServerPlayer player) {
        if (API == null || !player.level().dimension().location().toString().equals("apoc_ark:cabins")) return null;
        try {
            // A seated musician's boot soles may be below the floor. The actual post remains inside the room.
            var anchor=player.isPassenger() && dev.apoc.companion.compat.starbloom_orchestra.Orchestra.source(player)!=null
                    ? player.getVehicle().blockPosition() : player.blockPosition();
            var cabin = ((Optional<?>)API.at.invoke(null,player.level(),anchor)).orElse(null);
            if (cabin == null || !player.getUUID().equals(API.owner.invoke(cabin))) return null;
            var box = (BoundingBox)API.inside.invoke(API.plot.invoke(cabin),API.tier.invoke(cabin));
            if (!box.isInside(anchor) || box.getXSpan()>32 || box.getZSpan()>32 || box.getYSpan()>16) return null;
            return box;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError absent) { return null; }
    }
}
