package dev.apoc.map;

/**
 * What one {@link TerrainSummary#survey} came to.
 *
 * @param chunks       chunks asked for
 * @param fromLoaded   surveyed from loaded chunks (on the main thread)
 * @param fromSaved    surveyed from saved chunk data (read and decoded on a background thread)
 * @param notGenerated never generated (nothing saved); left alone
 * @param notFull      saved part-way through generation; left alone
 * @param otherVersion saved by another game version; left alone (it would need upgrading)
 * @param unreadable   saved data that does not read as a chunk
 * @param nanos        from the call until the last chunk was done
 * @param shards       shards the area touches that hold anything
 * @param bytes        those shards' finest level of detail, compressed as stored and sent (worked out off the main
 *                     thread before the report completes)
 */
public record SurveyReport(int chunks, int fromLoaded, int fromSaved, int notGenerated, int notFull, int otherVersion,
                           int unreadable, long nanos, int shards, long bytes) {
    public int surveyed() {
        return fromLoaded + fromSaved;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT,
                "%d chunks in %.1f ms: %d surveyed (%d loaded, %d saved), %d not generated, %d not full, %d other version, %d unreadable; %d shards, %d bytes",
                chunks, nanos / 1e6, surveyed(), fromLoaded, fromSaved, notGenerated, notFull, otherVersion, unreadable, shards, bytes);
    }
}
