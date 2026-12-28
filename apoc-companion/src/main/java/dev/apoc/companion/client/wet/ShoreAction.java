package dev.apoc.companion.client.wet;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.render.Rig;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.util.GsonHelper;

/** A one-shot gesture shared by a character's outfits. Facial cues refer to the current outfit's own parts. */
public record ShoreAction(Clip body, List<Expression> faces, List<Spray> sprays) {
    public record Expression(float time, Clip clip) {}
    // Existing cue numbers 0..4 are ears/hair, right hand, tail and left hand. Keep them stable.
    static final int PONY = 5;
    static final int TIP_COUNT = PONY + 1;
    public record Spray(int tick, int tip) {}

    public static ShoreAction read(JsonObject data, Rig rig, Map<String, Clip> clips) {
        Clip body = Clip.read(data).get("act_shore");
        if (body == null || body.loop() != Clip.Loop.ONCE || !(body.length() > 0 && body.length() <= 10))
            throw new IllegalArgumentException("expected a short, non-looping act_shore");
        for (String bone : body.tracks().keySet()) {
            if (rig.bone(bone) == null || bone.endsWith("Locator") || bone.equals("Root"))
                throw new IllegalArgumentException("invalid shore bone " + bone);
        }
        var faces = new ArrayList<Expression>();
        for (var entry : GsonHelper.getAsJsonArray(data, "expressions")) {
            var cue = entry.getAsJsonObject();
            float time = GsonHelper.getAsFloat(cue, "time");
            String name = GsonHelper.getAsString(cue, "face");
            if (!name.startsWith("face_") || !clips.containsKey(name) || !(time >= 0 && time < body.length())
                    || (faces.isEmpty() ? time != 0 : time <= faces.getLast().time()))
                throw new IllegalArgumentException("invalid shore expression " + name);
            faces.add(new Expression(time, clips.get(name)));
        }
        if (faces.isEmpty()) throw new IllegalArgumentException("missing shore expressions");
        var sprays = new ArrayList<Spray>();
        for (var entry : GsonHelper.getAsJsonArray(data, "sprays")) {
            var cue = entry.getAsJsonObject();
            int tick = GsonHelper.getAsInt(cue, "tick");
            int tip = GsonHelper.getAsInt(cue, "tip");
            if (tip < 0 || tip >= TIP_COUNT || tick < 0 || tick >= body.length() * 20
                    || (tip == PONY && rig.bone("Pony6") == null))
                throw new IllegalArgumentException("invalid shore spray");
            sprays.add(new Spray(tick, tip));
        }
        return new ShoreAction(body, List.copyOf(faces), List.copyOf(sprays));
    }

    public Clip face(float seconds) {
        Clip face = faces.getFirst().clip();
        for (Expression cue : faces) {
            if (seconds < cue.time()) break;
            face = cue.clip();
        }
        return face;
    }

    /** Driven by client ticks, never by the number of renders. Do not resume an interrupted gesture. */
    public static final class Playback {
        private ShoreAction bound;
        private int stable, elapsed = -1;
        private boolean pending;

        public void tick(ShoreAction action, int shore, boolean still, boolean blocked) {
            if (action != bound || shore == 0) {
                cancel();
                bound = action;
                pending = action != null && shore == 0;
            }
            if (blocked || shore >= 1000 || action == null) {
                cancel();
            } else if (elapsed >= 0) {
                if (!still || ++elapsed >= action.body.length() * 20) cancel();
            } else if (pending) {
                stable = still ? stable + 1 : 0;
                if (shore > 55) cancel();
                else if (stable >= 4) {
                    elapsed = 0;
                    pending = false;
                }
            }
        }

        public void cancel() {
            elapsed = -1;
            stable = 0;
            pending = false;
        }

        public boolean playing(ShoreAction action) { return action == bound && elapsed >= 0; }
        public int elapsed() { return elapsed; }
        public float time(float partial) { return (elapsed + partial) / 20; }
    }
}
