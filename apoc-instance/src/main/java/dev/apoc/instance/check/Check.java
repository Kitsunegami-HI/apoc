package dev.apoc.instance.check;

import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Drawing;
import dev.apoc.instance.blueprint.Marker;
import dev.apoc.instance.story.Stories;
import dev.apoc.instance.story.Story;
import dev.apoc.instance.world.Plot;
import dev.apoc.instance.world.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/**
 * Looks an instance's kind over without putting it up ({@code /apoc_instance check}): whether its markers are all there,
 * its story's too, whether one gets on foot from the gate to each, and whether its outside holds. Places are given from the building's
 * lowest corner on, as the script that builds it counts them. On any thread.
 */
public final class Check {
    /** @param wrong whether something has to be done about it */
    public record Line(boolean wrong, String what, Object... args) {
        public Component text() {
            return Component.translatable("apoc_instance.check." + what, args).withStyle(wrong ? ChatFormatting.RED : ChatFormatting.GRAY);
        }
    }

    private Check() {}

    public static List<Line> of(ServerLevel level, InstanceKind kind) {
        List<Line> lines = new ArrayList<>();
        Drawing drawing;
        Blueprint building;
        try {
            drawing = Drawing.of(level, kind);
            building = Blueprint.of(drawing);
        } catch (Drawing.Unfit e) {
            lines.add(new Line(true, "unfit", e.getMessage()));
            return lines;
        }
        lines.add(new Line(false, "size", building.wide(), building.high(), building.deep(), building.chunksWide() * building.chunksDeep(), building.blocks(),
                building.blockEntities(), building.entities(), Plot.squares(building.chunksWide()) * Plot.squares(building.chunksDeep())));

        // Its story goes by markers too; those need not be anywhere one can walk to.
        Optional<Story> story = kind.story().flatMap(Stories::of);
        if (kind.story().isPresent() && story.isEmpty()) lines.add(new Line(true, "story_unknown", kind.story().get().toString()));
        Set<String> used = new TreeSet<>(kind.marked());
        story.ifPresent(one -> used.addAll(one.marked()));
        for (String name : used) {
            List<Marker> found = building.markers().stream().filter(m -> m.name().equals(name)).toList();
            if (found.isEmpty()) lines.add(new Line(true, "marker_missing", name));
            if (found.size() > 1) lines.add(new Line(true, "marker_twice", name, found.size()));
        }
        building.markers().stream().map(Marker::name).filter(name -> !used.contains(name)).distinct().sorted().forEach(name -> lines.add(new Line(false, "marker_unused", name)));

        Optional<Marker> gate = building.marker(kind.gate());
        if (gate.isPresent()) {
            BlockPos from = gate.get().pos();
            Inside inside = new Inside(drawing.canvas(), drawing.foot(), drawing.wide(), drawing.high(), drawing.deep());
            Walk walk = new Walk(inside, from);
            // Where a deploy point is, its post stands: one comes down, and gets to it, beside it.
            Set<String> posts = kind.deployPoints().stream().map(InstanceKind.DeployPoint::at).collect(Collectors.toSet());
            for (String name : new TreeSet<>(kind.marked())) building.marker(name).ifPresent(marker -> {
                List<BlockPos> feet = posts.contains(name) ? Direction.Plane.HORIZONTAL.stream().map(marker.pos()::relative).toList() : List.of(marker.pos());
                if (feet.stream().allMatch(pos -> walk.footing(pos).isEmpty())) lines.add(new Line(true, "no_footing", name, at(marker.pos())));
                else if (feet.stream().noneMatch(walk::reaches)) lines.add(new Line(true, "out_of_reach", name, at(marker.pos())));
            });
            // The dream has no outside: its ground goes on for ever, on bedrock.
            if (kind.setting() != Setting.DREAM) walk.out().ifPresent(pos -> lines.add(new Line(true, "walks_out", at(pos))));
            if (kind.setting() != Setting.DREAM) new Dig(inside, from, kind.setting() == Setting.OPEN_AIR).holes.forEach((side, pos) ->
                    lines.add(new Line(true, "digs_out", Component.translatable("apoc_instance.side." + side.getSerializedName()), at(pos))));
        }
        if (lines.stream().noneMatch(Line::wrong)) lines.add(new Line(false, "good"));
        return lines;
    }

    private static String at(BlockPos pos) {
        return pos.toShortString();
    }
}
