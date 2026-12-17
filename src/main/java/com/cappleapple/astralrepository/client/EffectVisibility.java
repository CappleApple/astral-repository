package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.AstralClientConfig;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Client-thread only. Share wall proofs across nearby effects and frames within one tick. */
final class EffectVisibility {
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final Walls WALLS = new Walls(50_000, EffectVisibility::opaqueAt);
    private static ClientLevel level;
    private static Frustum frustum;
    private static Vec3 eye;
    private static double rangeSquared;

    static void begin(Frustum current, Vec3 camera) {
        var world = Minecraft.getInstance().level;
        if (level != world) reset();
        level = world;
        frustum = current;
        eye = camera;
        double range = AstralClientConfig.transferRenderDistance.get();
        rangeSquared = range * range;
        WALLS.camera(camera);
    }

    static void tick() {
        WALLS.tick();
    }

    static void reset() {
        level = null;
        frustum = null;
        eye = null;
        WALLS.tick();
    }

    static boolean particle(Vec3 point, double radius) {
        return frustum != null && level != null && point.distanceToSqr(eye) <= rangeSquared
                && frustum.isVisible(AABB.ofSize(point, 2 * radius, 2 * radius, 2 * radius))
                && !hidden(point, radius);
    }

    static boolean hidden(Vec3 point, double radius) {
        return level != null && WALLS.hidden(point, radius);
    }

    private static boolean opaqueAt(int x, int y, int z) {
        // ClientLevel.hasChunk always returns true on some versions.
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return false;
        POS.set(x, y, z);
        return opaque(level, POS, chunk.getBlockState(POS));
    }

    static boolean opaque(BlockGetter level, BlockPos pos, BlockState state) {
        return state.canOcclude() && !state.getBlock().hasDynamicShape() && !state.hasBlockEntity()
                && state.getRenderShape() == RenderShape.MODEL
                && state.isSolidRender(level, pos) && state.getLightBlock(level, pos) >= 15;
    }

    @FunctionalInterface
    interface Probe {
        boolean opaque(int x, int y, int z);
    }

    static final class Walls {
        // Half widths of a quarter-block camera cell and a two-block target cell padded by one block.
        private static final double CAMERA = .125, TARGET = 2, EPSILON = 1e-6;
        private final Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap(512);
        private final Probe probe;
        private final int budget;
        private int remaining;
        private double x, y, z;

        Walls(int budget, Probe probe) {
            this.probe = probe;
            this.budget = remaining = budget;
        }

        void tick() {
            cells.clear();
            remaining = budget;
        }

        void camera(Vec3 eye) {
            double cx = Math.floor(eye.x * 4) * .25 + CAMERA;
            double cy = Math.floor(eye.y * 4) * .25 + CAMERA;
            double cz = Math.floor(eye.z * 4) * .25 + CAMERA;
            if (cx != x || cy != y || cz != z) cells.clear();
            x = cx;
            y = cy;
            z = cz;
        }

        boolean hidden(Vec3 point, double radius) {
            // Reject unsupported bounds before packing the cell coordinates into a BlockPos key.
            if (!(radius >= 0 && radius <= 1 && Math.abs(point.x) < 32_000_000
                    && Math.abs(point.y) < 4096 && Math.abs(point.z) < 32_000_000)) return false;
            int i = floor(point.x * .5), j = floor(point.y * .5), k = floor(point.z * .5);
            long key = BlockPos.asLong(i, j, k);
            byte result = cells.get(key);
            if (result != 0) return result > 0;
            if (remaining == 0) return false;
            double tx = 2 * i + 1, ty = 2 * j + 1, tz = 2 * k + 1;
            double dx = Math.abs(tx - x), dy = Math.abs(ty - y), dz = Math.abs(tz - z);
            boolean hidden;
            if (dx >= dy && dx >= dz) hidden = blocked(0, x, y, z, tx, ty, tz);
            else if (dy >= dz) hidden = blocked(1, y, z, x, ty, tz, tx);
            else hidden = blocked(2, z, x, y, tz, tx, ty);
            cells.put(key, (byte) (hidden ? 1 : -1));
            return hidden;
        }

        /** Rotate the dominant axis to depth. Every ray must cross the same opaque block plane. */
        private boolean blocked(int axis, double eye, double u, double v, double target, double tu, double tv) {
            double distance = Math.abs(target - eye);
            int sign = target > eye ? 1 : -1;
            // Skip the camera block and the near clip region, and stop before the padded target.
            int slice = floor(eye + sign * (CAMERA + .125)) + sign;
            for (; remaining > 0; slice += sign) {
                double depth = sign * (slice + .5 - eye);
                if (!(depth + .5 <= distance - TARGET)) return false;
                // Extremal interpolation fractions over all camera and target depths.
                double near = (depth - CAMERA) / (distance + TARGET - CAMERA);
                double far = (depth + CAMERA) / (distance - TARGET + CAMERA);
                int minU = low(u, tu, near, far), maxU = high(u, tu, near, far);
                int minV = low(v, tv, near, far), maxV = high(v, tv, near, far);
                if (covered(axis, slice, minU, maxU, minV, maxV)) return true;
            }
            return false;
        }

        private static int low(double eye, double target, double near, double far) {
            double delta = target - TARGET - (eye - CAMERA);
            return floor(eye - CAMERA + Math.min(near * delta, far * delta) - EPSILON);
        }

        private static int high(double eye, double target, double near, double far) {
            double delta = target + TARGET - (eye + CAMERA);
            return floor(eye + CAMERA + Math.max(near * delta, far * delta) + EPSILON);
        }

        private boolean covered(int axis, int slice, int minU, int maxU, int minV, int maxV) {
            for (int u = minU; u <= maxU; u++) {
                for (int v = minV; v <= maxV; v++) {
                    if (remaining == 0) return false;
                    remaining--;
                    boolean solid = switch (axis) {
                        case 0 -> probe.opaque(slice, u, v);
                        case 1 -> probe.opaque(v, slice, u);
                        default -> probe.opaque(u, v, slice);
                    };
                    if (!solid) return false;
                }
            }
            return true;
        }

        private static int floor(double coordinate) {
            return (int) Math.floor(coordinate);
        }
    }

    private EffectVisibility() {}
}
