package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.AstralRepository;
import java.util.concurrent.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * One immutable motion snapshot per client tick. Only math crosses the worker boundary.
 * The client can sample the original spline immediately if preparation misses a frame.
 */
final class AsyncEffectBatch {
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(0, 1, 5, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), task -> {
                Thread thread = new Thread(task, "Astral effect preparation");
                thread.setDaemon(true);
                return thread;
            });
    private CompletableFuture<Frame> pending;
    private Frame ready;
    private boolean failed;
    private long completed;

    long completed() { return completed; }

    void reset() {
        // An old job can finish, but no client will ever observe its result.
        if (pending != null) pending.cancel(false);
        pending = null;
        ready = null;
        failed = false;
        completed = 0;
    }

    Frame poll(long tick) {
        if (pending != null && pending.isDone()) {
            try {
                var result = pending.getNow(null);
                if (result != null && result.tick == tick) {
                    ready = result;
                    completed++;
                }
            } catch (CompletionException | CancellationException error) {
                failed = true;
                AstralRepository.LOGGER.warn("Using direct effect sampling for this world", error);
            }
            pending = null;
        }
        if (ready != null && ready.tick != tick) ready = null;
        return ready;
    }

    boolean available() { return !failed && pending == null; }

    // The caller hands over ownership of the arrays. Never queue ticks behind a slow job.
    void submit(long tick, Path[] paths, Trail[] trails) {
        ready = null;
        if (!available() || paths.length + trails.length == 0) return;
        try {
            pending = CompletableFuture.supplyAsync(() -> new Frame(tick, paths, trails), worker);
        } catch (RejectedExecutionException ignored) {
            // A world change can race a retiring task. Retry on the next tick.
        }
    }

    record Path(PreparedTransferPath curve, long started, int duration) {}
    record Trail(Vec3 origin, Vec3 velocity, double started, int lifetime) {}

    static final class Frame {
        private final long tick;
        private final Path[] paths;
        private final Trail[] trails;
        private final double[] coefficients;
        private final double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        final AABB bounds;

        Frame(long tick, Path[] paths, Trail[] trails) {
            this.tick = tick;
            this.paths = paths;
            this.trails = trails;
            coefficients = new double[12 * (paths.length + trails.length)];
            for (int i = 0; i < paths.length; i++) {
                Path path = paths[i];
                if (path == null) continue;
                long age = tick - path.started;
                if (!path.curve.singlePiece(age, path.duration)) {
                    paths[i] = null;
                    continue;
                }
                double duration = path.duration;
                Vec3 p = path.curve.position(age / duration);
                Vec3 q = path.curve.position((age + 1.0 / 3) / duration);
                Vec3 r = path.curve.position((age + 2.0 / 3) / duration);
                Vec3 s = path.curve.position((age + 1) / duration);
                cubic(i, 0, p.x, q.x, r.x, s.x);
                cubic(i, 1, p.y, q.y, r.y, s.y);
                cubic(i, 2, p.z, q.z, r.z, s.z);
            }
            for (int i = 0; i < trails.length; i++) {
                Trail trail = trails[i];
                double age = tick - trail.started;
                if (age < 0 || age + 1 > trail.lifetime) {
                    trails[i] = null;
                    continue;
                }
                int row = paths.length + i;
                var v = trail.velocity;
                var p = trail.origin;
                store(row, 0, p.x + v.x * age, v.x, 0, 0);
                store(row, 1, p.y + v.y * age - .002 * age * age, v.y - .004 * age, -.002, 0);
                store(row, 2, p.z + v.z * age, v.z, 0, 0);
            }
            bounds = min[0] > max[0] ? null : new AABB(min[0], min[1], min[2], max[0], max[1], max[2]).inflate(1.001);
        }

        // Hermite motion, variation and the landing blend are cubic within each half leg.
        private void cubic(int row, int axis, double p, double q, double r, double s) {
            double d1 = q - p, d2 = r - q, d3 = s - r;
            double c = 4.5 * (d3 - 2 * d2 + d1);
            double b = 4.5 * (d2 - d1) - c;
            store(row, axis, p, s - p - b - c, b, c);
        }

        private void store(int row, int axis, double p, double a, double b, double c) {
            int at = row * 12 + axis;
            coefficients[at] = p;
            coefficients[at + 3] = a;
            coefficients[at + 6] = b;
            coefficients[at + 9] = c;
            // A cubic stays inside the convex hull of its four Bezier control points.
            double q = p + a / 3, r = p + (2 * a + b) / 3, s = p + a + b + c;
            min[axis] = Math.min(min[axis], Math.min(Math.min(p, q), Math.min(r, s)));
            max[axis] = Math.max(max[axis], Math.max(Math.max(p, q), Math.max(r, s)));
        }

        boolean contains(int row, Path path) {
            return path != null && row >= 0 && row < paths.length && paths[row] == path;
        }

        Vec3 trail(int row, Vec3 origin, double partial) {
            return row < trails.length && trails[row] != null && trails[row].origin == origin
                    ? position(paths.length + row, partial) : null;
        }

        Vec3 position(int row, double t) {
            int at = row * 12;
            return new Vec3(axis(at, t), axis(at + 1, t), axis(at + 2, t));
        }

        private double axis(int at, double t) {
            return ((coefficients[at + 9] * t + coefficients[at + 6]) * t + coefficients[at + 3]) * t + coefficients[at];
        }
    }
}
