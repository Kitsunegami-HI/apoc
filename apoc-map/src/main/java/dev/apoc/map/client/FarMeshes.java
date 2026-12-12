package dev.apoc.map.client;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.slf4j.Logger;

/**
 * The far view's meshes on the GPU: one static vertex buffer per node of the quadtree ({@link FarNodes}), in the node's
 * own coordinates and placed with a matrix, so moving the view costs nothing but choosing which nodes to draw.
 *
 * <p>Each frame: walk the quadtree round the eye and draw, for each part of the ground, the node its distance asks for;
 * where that node is not made yet, its parent stands in (or its children, if they are all made), so nothing goes missing
 * while the view moves. Nodes are made on a background thread ({@link #BUILDER}): the main thread only collects the tiles
 * a node needs (asking for the missing ones, within {@link #COLLECT_NANOS} a frame) and uploads what was made (within
 * {@link #UPLOAD_NANOS}). A node waits up to {@link #WAIT_MILLIS} for tiles on their way before it is made with what is
 * there; a made node is checked every so often against its tiles and made again when they changed, the old mesh drawn
 * until the new one is up. Moving, the nodes the eye will need a few seconds ahead ({@link #AHEAD_SECONDS}) are made
 * ready in advance; nodes out of use for a while, or beyond {@link #MAX_BYTES} altogether, are freed, least recently
 * used first.
 */
final class FarMeshes {
    private static final Logger LOG = LogUtils.getLogger();
    /**
     * GPU memory for all buffers together. The nodes round a still eye take about 50 MB at the default radius (a
     * quarter of it within 1 km, under 10 % past 8 km); moving, the nodes made ready ahead come on top.
     */
    static final long MAX_BYTES = 56L << 20;
    /** Main-thread time per frame for collecting the tiles of nodes to make (at least one node). */
    private static final long COLLECT_NANOS = 150_000L;
    /** Main-thread time per frame for uploading made nodes (at least one). */
    private static final long UPLOAD_NANOS = 250_000L;
    /** Nodes handed to the builder and not yet uploaded, at most: few, so the nearest needs go first. */
    private static final int IN_FLIGHT = 6;
    /** Made nodes checked against their tiles each frame, in turn. */
    private static final int RECHECKS_PER_FRAME = 2;
    /** How long a node waits for its tiles on their way before it is made with what is there. */
    private static final long WAIT_MILLIS = 3000;
    /** Frames before a node whose tiles are on their way is looked at again. */
    private static final int RETRY_FRAMES = 10;
    /** Frames a node may go unused before it is freed. */
    private static final int IDLE_FRAMES = 600;
    /** How far ahead along the motion nodes are made ready, in seconds. */
    static final double AHEAD_SECONDS = 4;

    private static final ExecutorService BUILDER = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "apoc-map far mesh");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    static final class Node {
        final long key;
        final int lod, nx, nz;
        @Nullable
        VertexBuffer buffer;
        long bytes;
        int quads, minY, maxY;
        /** Has a mesh (maybe empty): drawable. */
        boolean made;
        /**
         * Its mesh was made with every tile of its own shards there (or known to have nothing). One made without some
         * (they were slow) is drawn only where nothing coarser and whole can stand in, and made again as they come.
         */
        boolean complete;
        boolean building, stale;
        /** The tiles its mesh was made from. */
        @Nullable
        FarField.Tiles tiles;
        /** {@code usedFrame}: kept until then (the look ahead keeps nodes a little longer). {@code wantedFrame}: last asked for. */
        long usedFrame, wantedFrame = -1, retryFrame, firstWanted;

        Node(long key) {
            this.key = key;
            this.lod = FarNodes.lod(key);
            this.nx = FarNodes.nx(key);
            this.nz = FarNodes.nz(key);
        }
    }

    private record Made(Node node, int generation, FarField.Tiles tiles, @Nullable MeshData mesh, @Nullable ByteBufferBuilder memory,
                        int quads, int minY, int maxY) {
        void free() {
            if (mesh != null) mesh.close();
            if (memory != null) memory.close();
        }
    }

    private final Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
    private final ConcurrentLinkedQueue<Made> made = new ConcurrentLinkedQueue<>();
    private final List<Node> draw = new ArrayList<>(), candidates = new ArrayList<>();
    private int inFlight, generation, recheck;
    /** Nodes wanted this frame without a current mesh. */
    private int unready;
    private long bytes;
    @Nullable
    private FarTerrain.TileSource source;
    // Measured, for the scenes.
    int lastNodes, lastQuads, lastUploads;
    long madeNodes, uploadedNodes;
    /** Blocks from the eye to the nearest node chosen last frame, seen or not (for the near plane); none: MAX_VALUE. */
    double nearest = Double.MAX_VALUE;

    // The frame being drawn.
    private long frame;
    private double eyeX, eyeY, eyeZ, radius;
    private FarTerrain.FarView view;
    /** Milliseconds, for how long a node has waited for its tiles (a test passes its own). */
    private final java.util.function.LongSupplier clock;

    FarMeshes() {
        this(System::currentTimeMillis);
    }

    FarMeshes(java.util.function.LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Picks this frame's nodes, takes in what was made, starts making what is missing, and draws into the bound
     * framebuffer.
     *
     * @param radius blocks round the eye that are drawn
     * @param camera the camera in this world
     * @param offset the view's offset this frame (moved along its velocity since it was last set)
     * @param ahead  where, in the summary's coordinates, the eye will be {@link #AHEAD_SECONDS} from now; null if not moving
     */
    void draw(FarTerrain.FarView view, double radius, Vec3 camera, Vec3 offset, @Nullable Vec3 ahead, Matrix4f modelView, Matrix4f projection,
              ShaderInstance shader, long frame) {
        this.frame = frame;
        this.view = view;
        this.radius = radius;
        if (source != null && !source.equals(view.tiles())) clear();
        source = view.tiles();
        upload();
        plan(view, radius, camera.x - offset.x, camera.y - offset.y, camera.z - offset.z, ahead, frame);
        recheck();
        startMaking();

        drawNodes(camera, offset, modelView, projection, shader);
        trim();
    }

    /**
     * Picks this frame's nodes for an eye at {@code x, y, z} (the summary's coordinates): what to draw ({@link #draw})
     * and what to make ({@link #candidates}), and what to keep made ahead. No GL: tested on its own.
     */
    void plan(FarTerrain.FarView view, double radius, double x, double y, double z, @Nullable Vec3 ahead, long frame) {
        this.frame = frame;
        this.view = view;
        this.radius = radius;
        eyeX = x;
        eyeY = y;
        eyeZ = z;
        draw.clear();
        candidates.clear();
        unready = 0;
        int top = FarNodes.size(FarNodes.TOP);
        int fromX = (int) Math.floor(Math.max(view.minX(), eyeX - radius) / top), toX = (int) Math.floor(Math.min(view.maxX(), eyeX + radius) / top);
        int fromZ = (int) Math.floor(Math.max(view.minZ(), eyeZ - radius) / top), toZ = (int) Math.floor(Math.min(view.maxZ(), eyeZ + radius) / top);
        for (int nz = fromZ; nz <= toZ; nz++) for (int nx = fromX; nx <= toX; nx++) cover(FarNodes.TOP, nx, nz);
        if (ahead != null && frame % RETRY_FRAMES == 0) {
            FarNodes.select(ahead.x, ahead.y, ahead.z, radius, view.minX(), view.minZ(), view.maxX(), view.maxZ(), (lod, nx, nz, leaf) -> {
                // Kept until the next look ahead, so they are not freed in between; asked for again then if not made.
                if (leaf) {
                    Node n = want(lod, nx, nz);
                    n.usedFrame = Math.max(n.usedFrame, frame + RETRY_FRAMES);
                }
                return true;
            });
        }
    }

    /** How much of a node's ground {@link #cover} put a mesh on. */
    private static final int NOTHING = 0, PARTLY = 1, WHOLE = 2;

    /**
     * Puts meshes on a node's ground and says how much: {@link #WHOLE} (all of it, by meshes made with all their tiles),
     * {@link #PARTLY} (all of it, some by meshes made before their tiles all came), {@link #NOTHING} (some of it not at
     * all). A whole mesh beats one that is not, at whatever level. A node the eye wants at its level draws its own mesh
     * if whole; else its four children if they are made and cover better (they were drawn when the eye was nearer);
     * else its own mesh if made at all. A node the eye wants finer draws its children's; where they are not all whole,
     * its own mesh stands in for all four if it is whole (or if they left a hole), else they draw what they have and this
     * node is made too, coarse and quick, to stand in next time. Nothing out of the view's area or radius needs covering.
     */
    private int cover(int lod, int nx, int nz) {
        long size = FarNodes.size(lod);
        if (nx * size + size <= view.minX() || nx * size > view.maxX() || nz * size + size <= view.minZ() || nz * size > view.maxZ()) return WHOLE;
        if (FarNodes.across(lod, nx, nz, eyeX, eyeZ) > radius) return WHOLE;
        if (FarNodes.leaf(lod, nx, nz, eyeX, eyeY, eyeZ)) {
            Node own = want(lod, nx, nz);
            if (own.made && own.complete) {
                draw.add(own);
                return WHOLE;
            }
            int children = lod > 0 ? childCover(lod, nx, nz) : NOTHING;
            if (children == WHOLE || children == PARTLY && !own.made) {
                drawChildren(lod, nx, nz);
                return children;
            }
            if (own.made) {
                draw.add(own);
                return PARTLY;
            }
            return NOTHING;
        }
        Node own = nodes.get(FarNodes.key(lod, nx, nz));
        int mark = draw.size(), least = WHOLE;
        for (int k = 0; k < 4; k++) least = Math.min(least, cover(lod - 1, 2 * nx + (k & 1), 2 * nz + (k >> 1)));
        if (least == WHOLE) return WHOLE;
        if (own != null && own.made && (own.complete || least == NOTHING)) {
            while (draw.size() > mark) draw.remove(draw.size() - 1);
            draw.add(want(lod, nx, nz));
            return own.complete ? WHOLE : PARTLY;
        }
        if (own == null || !own.made) want(lod, nx, nz);
        return least;
    }

    /** How a node's four children would cover it: whole if all four are made whole, partly if all are made, else not. */
    private int childCover(int lod, int nx, int nz) {
        int cover = WHOLE;
        for (int k = 0; k < 4; k++) {
            Node c = nodes.get(FarNodes.key(lod - 1, 2 * nx + (k & 1), 2 * nz + (k >> 1)));
            if (c == null || !c.made) return NOTHING;
            if (!c.complete) cover = PARTLY;
        }
        return cover;
    }

    /** Draws a node's four (made) children instead of it. */
    private void drawChildren(int lod, int nx, int nz) {
        for (int k = 0; k < 4; k++) {
            Node c = nodes.get(FarNodes.key(lod - 1, 2 * nx + (k & 1), 2 * nz + (k >> 1)));
            c.usedFrame = Math.max(c.usedFrame, frame);
            draw.add(c);
        }
    }

    /**
     * Marks a node as in use this frame and, the first time this frame, counts it and puts it up to be made if it has no
     * current, whole mesh and none on the way (and is not waiting to try again).
     */
    private Node want(int lod, int nx, int nz) {
        long key = FarNodes.key(lod, nx, nz);
        Node n = nodes.get(key);
        if (n == null) {
            n = new Node(key);
            n.firstWanted = clock.getAsLong();
            nodes.put(key, n);
        }
        if (n.wantedFrame != frame) {
            n.wantedFrame = frame;
            if (!n.made || n.stale || !n.complete) {
                unready++;
                if (!n.building && n.retryFrame <= frame) candidates.add(n);
            }
        }
        n.usedFrame = Math.max(n.usedFrame, frame);
        return n;
    }

    /** Checks a few made nodes in turn against the tiles they were made from. */
    private void recheck() {
        if (draw.isEmpty()) return;
        for (int k = 0; k < RECHECKS_PER_FRAME; k++) {
            Node n = draw.get(Math.floorMod(recheck++, draw.size()));
            if (n.building || n.stale || n.retryFrame > frame) continue;
            if (!FarField.Tiles.collect(source, n.lod, n.nx, n.nz).same(n.tiles)) {
                n.stale = true;
                candidates.add(n);
            }
        }
    }

    /** Coarse before fine (a coarse node covers much, and is made quickly), near before far; a first mesh before a new one. */
    private final Comparator<Node> order = Comparator.<Node>comparingInt(n -> n.made ? 1 : 0)
            .thenComparingInt(n -> -n.lod)
            .thenComparingDouble(n -> FarNodes.across(n.lod, n.nx, n.nz, eyeX, eyeZ));

    /** Collects the tiles of the most needed nodes and hands them to the builder, within the frame's budget. */
    private void startMaking() {
        if (candidates.isEmpty() || inFlight >= IN_FLIGHT) return;
        candidates.sort(order);
        long deadline = System.nanoTime() + COLLECT_NANOS;
        boolean first = true;
        for (Node n : candidates) {
            if (inFlight >= IN_FLIGHT || !first && System.nanoTime() > deadline) break;
            if (n.building) continue;
            first = false;
            FarField.Tiles tiles = FarField.Tiles.collect(source, n.lod, n.nx, n.nz);
            if (n.made && tiles.same(n.tiles)) {
                // Nothing new: whole once nothing is on its way any more; else look again in a while.
                n.stale = false;
                if (!tiles.waiting) n.complete = true;
                n.retryFrame = frame + (n.complete ? RETRY_FRAMES : 3 * RETRY_FRAMES);
                continue;
            }
            if (tiles.waiting && !n.made && clock.getAsLong() - n.firstWanted < WAIT_MILLIS) {
                n.retryFrame = frame + RETRY_FRAMES;
                continue;
            }
            n.building = true;
            inFlight++;
            int gen = generation;
            BUILDER.execute(() -> made.add(make(n, gen, tiles)));
        }
    }

    /** Makes a node's mesh from its tiles: on the builder thread. */
    private static Made make(Node n, int generation, FarField.Tiles tiles) {
        try {
            FarField field = FarField.of(tiles);
            if (field.cells == 0) return new Made(n, generation, tiles, null, null, 0, 0, 0);
            ByteBufferBuilder memory = new ByteBufferBuilder(256 * 1024);
            BufferBuilder builder = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            // Alpha one short of full marks estimated ground (see FarTerrain.markEstimated); it is drawn opaque either way.
            FarMesh.Result r = FarMesh.emit(field, (x, y, z, rgb) -> builder.addVertex(x, y, z)
                    .setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, (rgb & FarMesh.ESTIMATED) != 0 ? 254 : 255));
            MeshData mesh = builder.build();
            if (mesh == null) {
                memory.close();
                return new Made(n, generation, tiles, null, null, 0, 0, 0);
            }
            return new Made(n, generation, tiles, mesh, memory, r.quads(), r.minY(), r.maxY());
        } catch (RuntimeException e) {
            LOG.warn("apoc-map: far view node {},{} at level {} could not be made", n.nx, n.nz, n.lod, e);
            return new Made(n, generation, tiles, null, null, 0, 0, 0);
        }
    }

    /** Uploads what the builder made, within the frame's budget. */
    private void upload() {
        lastUploads = 0;
        long deadline = System.nanoTime() + UPLOAD_NANOS;
        for (Made m; (lastUploads == 0 || System.nanoTime() < deadline) && (m = made.poll()) != null; ) {
            if (m.generation != generation) {
                m.free();
                continue;
            }
            inFlight--;
            Node n = m.node;
            n.building = false;
            madeNodes++;
            if (nodes.get(n.key) != n) {
                m.free();
                continue;
            }
            if (m.mesh == null) {
                freeBuffer(n);
            } else {
                if (n.buffer == null) n.buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                long size = (long) m.mesh.drawState().vertexCount() * DefaultVertexFormat.POSITION_COLOR.getVertexSize();
                n.buffer.bind();
                n.buffer.upload(m.mesh);
                VertexBuffer.unbind();
                m.memory.close();
                bytes += size - n.bytes;
                n.bytes = size;
                lastUploads++;
                uploadedNodes++;
            }
            n.made = true;
            n.complete = !m.tiles.waiting;
            n.stale = false;
            n.tiles = m.tiles;
            n.quads = m.quads;
            n.minY = m.minY;
            n.maxY = m.maxY;
            n.retryFrame = frame + RETRY_FRAMES;
        }
    }

    // Reused every frame.
    private final Matrix4f viewProjection = new Matrix4f(), model = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Comparator<Node> nearestFirst = Comparator.comparingDouble(n -> FarNodes.across(n.lod, n.nx, n.nz, eyeX, eyeZ));

    private void drawNodes(Vec3 camera, Vec3 offset, Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
        draw.sort(nearestFirst);
        frustum.set(viewProjection.set(projection).mul(modelView), false);
        Uniform cellOrigin = shader.getUniform("CellOrigin"), cellSize = shader.getUniform("CellSize");
        boolean applied = false;
        int drawn = 0, quads = 0;
        double near = Double.MAX_VALUE;
        for (Node n : draw) {
            if (n.buffer == null || n.quads == 0) continue;
            int size = FarNodes.size(n.lod);
            // Where the node's corner is from the camera: in doubles first, so it stays exact far from the origin.
            float x0 = (float) ((double) n.nx * size + offset.x - camera.x), z0 = (float) ((double) n.nz * size + offset.z - camera.z),
                    y0 = (float) (offset.y - camera.y);
            // Every node, seen or not, so the near plane stays put as the camera turns.
            double dx = Math.max(Math.max(x0, 0), -(x0 + size)), dz = Math.max(Math.max(z0, 0), -(z0 + size)),
                    dy = Math.max(Math.max(y0 + n.minY, 0), -(y0 + n.maxY));
            near = Math.min(near, Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (!frustum.testAab(x0, y0 + n.minY, z0, x0 + size, y0 + n.maxY, z0 + size)) continue;
            if (!applied) {
                // The program and its uniforms once; per node only where it goes and its cells.
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
                shader.apply();
                applied = true;
            }
            model.set(modelView).translate(x0, y0, z0);
            if (shader.MODEL_VIEW_MATRIX != null) {
                shader.MODEL_VIEW_MATRIX.set(model);
                shader.MODEL_VIEW_MATRIX.upload();
            }
            if (cellOrigin != null) {
                cellOrigin.set(n.nx * FarNodes.CELLS, n.nz * FarNodes.CELLS);
                cellOrigin.upload();
            }
            if (cellSize != null) {
                cellSize.set((float) FarNodes.cell(n.lod));
                cellSize.upload();
            }
            n.buffer.bind();
            n.buffer.draw();
            drawn++;
            quads += n.quads;
        }
        VertexBuffer.unbind();
        if (applied) shader.clear();
        lastNodes = drawn;
        lastQuads = quads;
        nearest = near;
    }

    /**
     * Frees nodes unused for a while, then the least recently used while over budget; never one in use this frame (or
     * kept for the look ahead): were the nodes in use over budget, that would make them again every frame.
     */
    private void trim() {
        if (frame % (bytes > MAX_BYTES ? 10 : 60) != 0) return;
        for (Iterator<Node> it = nodes.values().iterator(); it.hasNext(); ) {
            Node n = it.next();
            if (n.usedFrame >= frame || n.building) continue;
            if (frame - n.usedFrame > IDLE_FRAMES) {
                freeBuffer(n);
                it.remove();
            }
        }
        if (bytes <= MAX_BYTES) return;
        List<Node> idle = new ArrayList<>();
        for (Node n : nodes.values()) if (n.usedFrame < frame && !n.building && n.buffer != null) idle.add(n);
        idle.sort(Comparator.comparingLong(n -> n.usedFrame));
        for (Node n : idle) {
            if (bytes <= MAX_BYTES) break;
            freeBuffer(n);
            nodes.remove(n.key);
        }
    }

    private void freeBuffer(Node n) {
        if (n.buffer != null) {
            n.buffer.close();
            n.buffer = null;
        }
        bytes -= n.bytes;
        n.bytes = 0;
    }

    /** Frees everything (render thread); what the builder is still making is dropped when it arrives. */
    void clear() {
        for (Node n : nodes.values()) freeBuffer(n);
        nodes.clear();
        draw.clear();
        candidates.clear();
        unready = 0;
        generation++;
        inFlight = 0;
        for (Made m; (m = made.poll()) != null; ) m.free();
        bytes = 0;
        lastNodes = lastQuads = 0;
        nearest = Double.MAX_VALUE;
        source = null;
    }

    long bytes() {
        return bytes;
    }

    /**
     * For the scenes: of the ground point below the eye and points on two rings round it ({@code radius} and half of it,
     * eight each), how many no node drawn last frame covers with ground of its own.
     */
    int uncovered(double radius) {
        int missing = 0;
        for (int i = 0; i < 17; i++) {
            double r = i == 0 ? 0 : i <= 8 ? radius / 2 : radius, a = i * Math.PI / 4;
            double x = eyeX + r * Math.cos(a), z = eyeZ + r * Math.sin(a);
            boolean covered = false;
            for (Node n : draw) {
                int size = FarNodes.size(n.lod);
                if (n.quads > 0 && x >= (double) n.nx * size && x < (double) (n.nx + 1) * size && z >= (double) n.nz * size && z < (double) (n.nz + 1) * size) {
                    covered = true;
                    break;
                }
            }
            if (!covered) missing++;
        }
        return missing;
    }

    // For tests: a node (made if there is none), and what the last plan drew and put up to be made.
    Node node(int lod, int nx, int nz) {
        return nodes.computeIfAbsent(FarNodes.key(lod, nx, nz), Node::new);
    }

    List<Node> drawn() {
        return draw;
    }

    List<Node> toMake() {
        return candidates;
    }

    /** Per level: nodes held, quads, kilobytes; for the scenes' log. */
    String stats() {
        int[] count = new int[FarNodes.TOP + 1];
        long[] quads = new long[FarNodes.TOP + 1], kb = new long[FarNodes.TOP + 1];
        for (Node n : nodes.values()) {
            if (n.buffer == null) continue;
            count[n.lod]++;
            quads[n.lod] += n.quads;
            kb[n.lod] += n.bytes / 1024;
        }
        StringBuilder b = new StringBuilder();
        for (int l = 0; l <= FarNodes.TOP; l++) b.append(l).append(": ").append(count[l]).append(" nodes ").append(quads[l]).append(" quads ").append(kb[l]).append(" KB; ");
        return b.toString();
    }

    /** Nodes wanted last frame without a current mesh, or being made: none once the view has settled. */
    int pending() {
        return unready + inFlight;
    }
}
