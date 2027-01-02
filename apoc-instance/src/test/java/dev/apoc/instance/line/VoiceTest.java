package dev.apoc.instance.line;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class VoiceTest {
    /** How long the loudspeaker takes for something is how long its file is: one drawn anew and longer would be cut into. */
    @ParameterizedTest
    @EnumSource(Voice.Line.class)
    void itIsHeardOut(Voice.Line line) throws IOException {
        String name = "/assets/apoc_instance/sounds/line/" + line.name().toLowerCase(Locale.ROOT) + ".ogg";
        byte[] file;
        try (InputStream in = VoiceTest.class.getResourceAsStream(name)) {
            file = in.readAllBytes();
        }
        String text = new String(file, StandardCharsets.ISO_8859_1);
        ByteBuffer bytes = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        // The sample rate from the head, and from the last page how many samples there are up to there.
        int rate = bytes.getInt(text.indexOf("\u0001vorbis") + 12);
        double ticks = bytes.getLong(text.lastIndexOf("OggS") + 6) * 20.0 / rate;
        assertTrue(ticks > 20 && ticks <= line.lasts && ticks > line.lasts - 20, name + " lasts " + ticks + " ticks, not " + line.lasts);
    }
}
