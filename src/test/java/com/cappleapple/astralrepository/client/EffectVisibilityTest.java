package com.cappleapple.astralrepository.client;

import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EffectVisibilityTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void glassEvenWhenLightBlockingAndIncompleteShapesCannotProveOcclusion() {
        var world = EmptyBlockGetter.INSTANCE;
        assertTrue(EffectVisibility.opaque(world, BlockPos.ZERO, Blocks.STONE.defaultBlockState()));
        for (var block : List.of(Blocks.GLASS, Blocks.TINTED_GLASS, Blocks.WHITE_STAINED_GLASS,
                Blocks.OAK_LEAVES, Blocks.BARRIER, Blocks.STONE_SLAB, Blocks.OAK_TRAPDOOR, Blocks.CHEST, Blocks.AIR)) {
            assertFalse(EffectVisibility.opaque(world, BlockPos.ZERO, block.defaultBlockState()), block.toString());
        }
    }

    @Test void oneWallHidesBothBanksAndTheWholeFlightFieldWithinOneTickBudget() {
        var walls = new EffectVisibility.Walls(50_000,
                (x, y, z) -> z == 18 && x >= -7 && x <= 7 && y >= -58 && y <= -42);
        walls.camera(new Vec3(.5, -50.38, 26));
        for (int x = -4; x <= 4; x++)
            for (int y = -58; y < -42; y++)
                for (int z = -8; z < 8; z++)
                    assertTrue(walls.hidden(new Vec3(x + .5, y + .5, z + .5), 1));
        assertFalse(walls.hidden(new Vec3(.5, -50, 21), .5));
        assertFalse(walls.hidden(new Vec3(.5, -50, 18.5), .5));
    }

    @Test void wallsWorkInAllSixDirectionsIncludingNegativeCoordinates() {
        for (int sign : new int[]{-1, 1}) {
            var eye = new Vec3(-7.25, -12.75, -24.5);
            var xWall = new EffectVisibility.Walls(200, (x, y, z) -> x == -8 + sign * 6);
            var yWall = new EffectVisibility.Walls(200, (x, y, z) -> y == -13 + sign * 6);
            var zWall = new EffectVisibility.Walls(200, (x, y, z) -> z == -25 + sign * 6);
            for (var walls : List.of(xWall, yWall, zWall)) walls.camera(eye);
            assertTrue(xWall.hidden(eye.add(sign * 16, 3, -5), .5));
            assertTrue(yWall.hidden(eye.add(-5, sign * 16, 3), .5));
            assertTrue(zWall.hidden(eye.add(3, -5, sign * 16), .5));
        }
    }

    @Test void anOpeningAnywhereInTheProjectedVolumeInvalidatesTheWholeCell() {
        var random = new Random(7461);
        for (int origin : new int[]{0, -29_999_000, 29_999_000}) {
            for (int i = 0; i < 100; i++) {
                var eye = new Vec3(origin + random.nextDouble(), -3 + random.nextDouble(), random.nextDouble());
                var point = new Vec3(origin - 6 + random.nextDouble() * 12, -7 + random.nextDouble() * 8,
                        12 + random.nextDouble() * 5);
                // Place a hole on a ray through a corner of the largest supported effect.
                var corner = point.add(i % 2 == 0 ? 1 : -1, i % 3 == 0 ? 1 : -1, i % 5 == 0 ? 1 : -1);
                var opening = BlockPos.containing(eye.lerp(corner, (5.5 - eye.z) / (corner.z - eye.z)));
                var walls = new EffectVisibility.Walls(500,
                        (x, y, z) -> z == 5 && (x != opening.getX() || y != opening.getY()));
                walls.camera(eye);
                assertFalse(walls.hidden(point, 1));
            }
        }
    }

    @Test void reuseRequiresTheSameCameraCellAndTickAndCoversEverySupportedRadius() {
        int[] calls = {0};
        boolean[] wall = {true};
        var walls = new EffectVisibility.Walls(200, (x, y, z) -> {
            calls[0]++;
            return wall[0] && z == 5;
        });
        var target = new Vec3(.1, .1, 12.1);
        walls.camera(new Vec3(.01, .01, .01));
        assertTrue(walls.hidden(target, .01));
        int probes = calls[0];
        walls.camera(new Vec3(.24, .24, .24));
        assertTrue(walls.hidden(target.add(1.8, 1.8, 1.8), 1));
        assertFalse(walls.hidden(target, 1.01));
        assertEquals(probes, calls[0]);
        wall[0] = false;
        walls.camera(new Vec3(.25, .24, .24));
        assertFalse(walls.hidden(target, .5));
        assertTrue(calls[0] > probes);
        wall[0] = true;
        walls.tick();
        assertTrue(walls.hidden(target, .5));
    }

    @Test void runningOutOfProbesCannotCompleteAPartialWallOrReplenishOnCameraMotion() {
        int[] calls = {0};
        var walls = new EffectVisibility.Walls(5, (x, y, z) -> {
            calls[0]++;
            return z == 5;
        });
        var target = new Vec3(.1, .1, 12.1);
        walls.camera(Vec3.ZERO);
        assertFalse(walls.hidden(target, .5));
        walls.camera(new Vec3(1, 1, 1));
        assertFalse(walls.hidden(target, .5));
        assertEquals(5, calls[0]);
        walls.tick();
        assertFalse(walls.hidden(target, .5));
        assertEquals(10, calls[0]);
    }
}
