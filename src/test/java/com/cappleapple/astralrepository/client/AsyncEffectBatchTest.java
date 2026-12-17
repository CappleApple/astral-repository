package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.network.NetworkPackets;
import com.cappleapple.astralrepository.network.TransferVisuals;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AsyncEffectBatchTest {
    private static final long START = 1L << 40;
    private static final AsyncEffectBatch.Trail[] EMPTY = {};

    @Test void preparedFramesMatchPartialTicksAcrossRelaysArrivalsAndOddKnots() {
        for (int x : new int[]{0, -29_999_000, 29_999_000}) {
            var path = List.of(new BlockPos(x, 0, 4), new BlockPos(x + 9, 0, 4), new BlockPos(x + 8, -40, 16));
            for (int duration : new int[]{TransferVisuals.duration(path), 73, 600}) {
                var packet = new NetworkPackets.Visual(path.getFirst(), path.getLast(), ItemStack.EMPTY, 0xffffff,
                        duration, -2, path, null, null);
                var curve = PreparedTransferPath.create(packet, 42, 2, ResourceArrival.create(packet, 42, .45));
                var input = new AsyncEffectBatch.Path(curve, START, duration);
                int cached = 0;
                for (int age = 0; age < duration; age++) {
                    var frame = new AsyncEffectBatch.Frame(START + age, new AsyncEffectBatch.Path[]{input}, EMPTY);
                    if (!frame.contains(0, input)) continue;
                    cached++;
                    for (int i = 0; i <= 16; i++) {
                        double t = i / 16.0;
                        Vec3 point = frame.position(0, t);
                        assertTrue(frame.bounds.contains(point));
                        assertTrue(point.distanceTo(curve.position((age + t) / duration)) < 1e-7);
                    }
                }
                assertTrue(cached >= duration - 3);
                assertFalse(curve.singlePiece(-1, duration));
                assertFalse(curve.singlePiece(duration, duration));
            }
        }
    }

    @Test void trailsMatchGravityWithoutReusingReplacedSlotsOrOverrunningLifetime() {
        Vec3 start = new Vec3(7, 10, 4);
        var trail = new ResourceTrail(null, start, new Vec3(.04, .03, -.02), START + .5, 12, .05f);
        var input = new AsyncEffectBatch.Trail(start, trail.velocity(), trail.started(), trail.lifetime());
        for (int age = 1; age <= 12; age++) {
            var frame = new AsyncEffectBatch.Frame(START + age, new AsyncEffectBatch.Path[0], new AsyncEffectBatch.Trail[]{input});
            assertNull(frame.trail(0, new Vec3(7, 10, 4), .5));
            if (age == 12) assertNull(frame.trail(0, start, .25));
            else for (double t : new double[]{0, .25, .5, 1})
                assertEquals(0, frame.trail(0, start, t).distanceTo(trail.position(START + age + t)), 1e-12);
        }
    }

    @Test void onlyCurrentSnapshotsMayBeConsumed() throws Exception {
        var worker = new AsyncEffectBatch();
        worker.submit(10, new AsyncEffectBatch.Path[1], EMPTY);
        assertFalse(worker.available());
        long until = System.nanoTime() + 5_000_000_000L;
        while (!worker.available() && System.nanoTime() < until) {
            assertNull(worker.poll(11));
            Thread.sleep(1);
        }
        assertTrue(worker.available());
        assertEquals(0, worker.completed());
        worker.submit(12, new AsyncEffectBatch.Path[1], EMPTY);
        worker.reset();
        assertNull(worker.poll(12));
        assertEquals(0, worker.completed());
    }
}
