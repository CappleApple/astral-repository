package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.AstralClientConfig;
import com.cappleapple.astralrepository.AstralRepository;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.client.WorldVisuals;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.NetworkPackets;
import com.cappleapple.astralrepository.network.RuneTransitData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/** Integrated client benchmark. Reciprocal barrel pairs circulate the same stock through normal rune transit. */
@EventBusSubscriber(modid = AstralRepository.MOD_ID, value = Dist.CLIENT)
public final class TransferFpsClientSmoke {
    private static final boolean COMPAT = Boolean.getBoolean("astral_repository.transferFpsCompat");
    private static final int STOCK = 22 * 64, WARMUP = COMPAT ? 60 : 80, SAMPLES = COMPAT ? 40 : 160;
    // Block the camera at z=26 without changing any transfer lane (z=-8..7).
    private static final List<BlockPos> WALL = BlockPos.betweenClosedStream(-7, -58, 18, 7, -42, 18)
            .map(BlockPos::immutable).toList();
    private enum View { FRONT, AWAY, WALL }
    private record Load(String name, int runes, int batch, int activeLimit, int modelLimit, View view) {
        Load(String name, int runes, int batch, int activeLimit, int modelLimit) {
            this(name, runes, batch, activeLimit, modelLimit, View.FRONT);
        }
        Load(String name, int runes, int batch) { this(name, runes, batch, 4096, 128); }
    }
    private static final List<Load> LOADS = List.of(
            new Load("idle", 0, 0),
            new Load("stacks", 32, 64),
            new Load("split", 128, 16),
            new Load("busy", 512, 64),
            new Load("looking_away", 512, 64, 4096, 128, View.AWAY),
            new Load("wall", 512, 64, 4096, 128, View.WALL),
            new Load("busy_repeat", 512, 64),
            new Load("icons", 512, 64, 4096, 0),
            new Load("capped", 512, 64, 512, 128),
            new Load("reduced", 512, 64, 512, 16),
            new Load("no_flights", 512, 64, 0, 0),
            new Load("idle_end", 0, 0)).stream()
            .filter(load -> !COMPAT || load.runes == 512 && load.activeLimit == 4096 && load.modelLimit == 128)
            .toList();

    // Only the integrated server reads the inventories, transit journal and delivery counters.
    private record Host(Container inventory, RuneLayer rune, ItemKey key) {}
    private static final List<Host> hosts = new ArrayList<>();
    private static final StringBuilder ticks = new StringBuilder("phase,tick_ns,work_ns,delivered,pending\n");
    private static long pre, previousPost, previousTotal;
    private static int phase, age;
    private static volatile boolean started, finished;
    private static volatile Throwable failure;
    private static final StringBuilder frames = new StringBuilder("phase,frame_ns,visual_ns,active,models,icons\n");
    private static Consumer<NetworkPackets.Visual> receiver;
    private static int activeLimit, models, frameCount, maxDrawn, maxModels, maxIcons, maxActive;
    private static long lastFrame, received, elapsed, startBatches, startParticles;
    private static Load measuring;
    private static final StringBuilder report = new StringBuilder();

    static void setup(ServerPlayer player) {
        var level = player.serverLevel();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, player.server);
        player.getInventory().clearContent();
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.connection.teleport(.5, -52, 26, 180, 0);
        var items = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.OAK_STAIRS,
                Items.COPPER_INGOT, Items.REDSTONE, Items.CHEST, Items.APPLE);
        for (int pair = 0; pair < 256; pair++) {
            // Spread even small loads across the field of view. Every eight-block lane is unobstructed.
            int lane = pair * 73 % 256;
            var a = new BlockPos(-4, -58 + lane % 16, -8 + lane / 16);
            var b = a.east(8);
            var stack = new ItemStack(items.get(pair % items.size()), 64);
            for (var pos : List.of(a, b)) {
                level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
                var inventory = (Container) level.getBlockEntity(pos);
                for (int slot = 0; slot < STOCK / 64; slot++) inventory.setItem(slot, stack.copy());
            }
            for (var pos : List.of(a, b)) {
                Direction side = pos.equals(a) ? Direction.EAST : Direction.WEST;
                var surface = RuneSurfaces.getOrCreate(level, pos, side);
                var rune = surface.addLayer(RuneGlyph.id(RuneLayer.Mode.PUSH), RuneLayer.Mode.PUSH);
                rune.setEnabled(false);
                var result = surface.toggleTarget(rune.id(), GlobalPos.of(level.dimension(), pos.relative(side, 8)), side.getOpposite());
                check(result.assigned(), result.message());
                hosts.add(new Host((Container) level.getBlockEntity(pos), rune, new ItemKey(stack)));
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(ServerTickEvent.Pre event) {
        if (started && !finished) pre = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(ServerTickEvent.Post event) {
        if (!started || phase >= LOADS.size() || failure != null) return;
        long now = System.nanoTime();
        try {
            var load = LOADS.get(phase);
            var mc = Minecraft.getInstance();
            if (age == 0) {
                var previousView = phase == 0 ? View.FRONT : LOADS.get(phase - 1).view;
                if (previousView != load.view) {
                    var player = event.getServer().getPlayerList().getPlayers().getFirst();
                    player.connection.teleport(.5, -52, 26, load.view == View.AWAY ? 0 : 180, 0);
                    if (previousView == View.WALL || load.view == View.WALL) {
                        var block = load.view == View.WALL ? Blocks.STONE : Blocks.AIR;
                        for (var pos : WALL) player.serverLevel().setBlockAndUpdate(pos, block.defaultBlockState());
                    }
                }
                var cadence = RuneCadence.DEFAULT;
                for (var kind : RuneCadence.Kind.values())
                    cadence = cadence.with(kind, new RuneCadence.Rate(kind == RuneCadence.Kind.ITEMS ? load.batch : 0, 1));
                for (int i = 0; i < hosts.size(); i++) {
                    var rune = hosts.get(i).rune;
                    rune.setCadence(cadence);
                    rune.setEnabled(i < load.runes);
                }
                mc.execute(() -> {
                    // A zero limit is a diagnostic bypass after packet decoding, outside the config range.
                    if (load.activeLimit > 0) AstralClientConfig.maxActiveTransfers.set(load.activeLimit);
                    AstralClientConfig.maxItemTransferModels.set(load.modelLimit);
                    NetworkPackets.visualReceiver = packet -> {
                        received++;
                        if (load.activeLimit > 0) receiver.accept(packet);
                    };
                });
            }
            long total = 0;
            for (var host : hosts) total += host.rune.transferredItems();
            if (age == WARMUP) mc.execute(() -> {
                // Check the actual view after server updates, chunk rebuilds and old flights have settled.
                var camera = mc.gameRenderer.getMainCamera();
                var expected = load.view == View.WALL ? Blocks.STONE : Blocks.AIR;
                if (camera.getLookVector().z() * (load.view == View.AWAY ? 1 : -1) < .99f
                        || WALL.stream().anyMatch(pos -> !mc.level.getBlockState(pos).is(expected))) {
                    failure = new AssertionError("Client view did not settle for " + load.name);
                    return;
                }
                measuring = load;
                frameCount = maxDrawn = maxModels = maxIcons = maxActive = 0;
                received = elapsed = lastFrame = 0;
                startBatches = WorldVisuals.asyncBatches();
                startParticles = WorldVisuals.particlesEmitted();
            });
            if (age > WARMUP) {
                var transit = RuneTransitData.get(event.getServer());
                long pending = 0;
                for (var host : hosts) pending += transit.pendingAmount(host.rune.id(), host.key);
                long delivered = total - previousTotal;
                ticks.append(load.name).append(',').append(now - previousPost).append(',').append(now - pre)
                        .append(',').append(delivered).append(',').append(pending).append('\n');
                if (delivered != (long) load.runes * load.batch || pending != 20 * delivered)
                    throw new AssertionError(load.name + " delivered=" + delivered + " pending=" + pending + " first=" + hosts.getFirst().rune.status());
                if (age == WARMUP + SAMPLES) {
                    mc.execute(() -> stopFrames(load));
                    long stored = 0;
                    for (var host : hosts) for (int slot = 0; slot < host.inventory.getContainerSize(); slot++) {
                        var stack = host.inventory.getItem(slot);
                        if (!stack.isEmpty()) {
                            check(host.key.matches(stack), "Changed item identity");
                            stored += stack.getCount();
                        }
                    }
                    check(stored + pending == (long) hosts.size() * STOCK, "Lost or duplicated items");
                    if (++phase == LOADS.size()) mc.execute(() -> finished = true);
                    age = -1;
                }
            }
            previousTotal = total;
            previousPost = now;
            age++;
        } catch (Throwable error) {
            failure = error;
        }
    }

    @SubscribeEvent
    public static void frame(RenderFrameEvent.Post event) {
        if (measuring == null) return;
        // Post-to-post includes client ticks, frame presentation and time between renders.
        long now = System.nanoTime();
        var stats = WorldVisuals.performance();
        maxActive = Math.max(maxActive, stats.active());
        maxDrawn = Math.max(maxDrawn, stats.itemsDrawn() + stats.iconsDrawn());
        maxModels = Math.max(maxModels, stats.itemsDrawn());
        maxIcons = Math.max(maxIcons, stats.iconsDrawn());
        if (lastFrame != 0) {
            frames.append(measuring.name).append(',').append(now - lastFrame).append(',').append(stats.renderNanos())
                    .append(',').append(stats.active()).append(',').append(stats.itemsDrawn()).append(',').append(stats.iconsDrawn()).append('\n');
            elapsed += now - lastFrame;
            frameCount++;
        }
        lastFrame = now;
    }

    private static void stopFrames(Load load) {
        measuring = null;
        long batches = WorldVisuals.asyncBatches() - startBatches;
        long particles = WorldVisuals.particlesEmitted() - startParticles;
        boolean moving = load.runes > 0 && load.activeLimit > 0;
        boolean visible = moving && load.view == View.FRONT;
        String result = String.format(Locale.ROOT,
                "%s frames=%d fps=%.2f received=%d max_drawn=%d max_models=%d max_icons=%d max_active=%d async_batches=%d particles_emitted=%d%n",
                load.name, frameCount, frameCount * 1e9 / elapsed, received, maxDrawn, maxModels, maxIcons, maxActive, batches, particles);
        report.append(result);
        AstralRepository.LOGGER.info("Transfer FPS {}", result);
        var mc = Minecraft.getInstance();
        if (COMPAT) {
            try (var image = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(Path.of("../build/transfer-fps/latest/" + load.name + ".png"));
            } catch (Exception error) {
                failure = error;
            }
        }
        if (frameCount == 0 || (received > 0) != (load.runes > 0)
                || (maxIcons > 0) != visible || (maxModels > 0) != (visible && load.modelLimit > 0)
                || (visible ? particles <= 0 : particles != 0)
                || (maxActive > 0) != moving || (moving && batches <= 0)
                || maxActive > load.activeLimit || maxDrawn > load.activeLimit || maxModels > load.modelLimit
                || mc.isPaused() || mc.screen != null || mc.mouseHandler.isMouseGrabbed()
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) != 0
                || GLFW.glfwGetWindowAttrib(mc.getWindow().getWindow(), GLFW.GLFW_VISIBLE) != GLFW.GLFW_FALSE)
            failure = new AssertionError("Invalid transfer FPS capture " + result);
    }

    static boolean tick(Path out) throws Exception {
        var mc = Minecraft.getInstance();
        if (!started) {
            receiver = NetworkPackets.visualReceiver;
            activeLimit = AstralClientConfig.maxActiveTransfers.get();
            models = AstralClientConfig.maxItemTransferModels.get();
            mc.options.enableVsync().set(false);
            mc.options.framerateLimit().set(Options.UNLIMITED_FRAMERATE_CUTOFF);
            var target = mc.getMainRenderTarget();
            report.append("GPU=").append(GL11.glGetString(GL11.GL_RENDERER)).append(" framebuffer=")
                    .append(target.width).append('x').append(target.height).append(" vsync=").append(mc.options.enableVsync().get())
                    .append(" limit=").append(mc.getWindow().getFramerateLimit())
                    .append(" renderDistance=").append(mc.options.renderDistance().get()).append('\n');
            started = true;
        }
        if (!finished && failure == null) return false;
        NetworkPackets.visualReceiver = receiver;
        AstralClientConfig.maxActiveTransfers.set(activeLimit);
        AstralClientConfig.maxItemTransferModels.set(models);
        Files.createDirectories(out);
        Files.writeString(out.resolve("frames.csv"), frames);
        Files.writeString(out.resolve("ticks.csv"), ticks);
        if (failure != null) throw new AssertionError("Transfer FPS", failure);
        if (COMPAT) {
            var mods = net.neoforged.fml.ModList.get();
            check(mods.isLoaded("sodium"), "Sodium missing from compatibility run");
            report.append("sodium=true asyncparticles=").append(mods.isLoaded("asyncparticles")).append('\n');
            if (mods.isLoaded("iris")) {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var instance = api.getMethod("getInstance").invoke(null);
                check(Boolean.TRUE.equals(api.getMethod("isShaderPackInUse").invoke(instance)), "Iris pack inactive");
                report.append("iris=true shader_pack_active=true\n");
            }
        }
        Files.writeString(out.resolve("result.txt"), "PASS: real deliveries, conserved stock, async transfers, camera and wall culling, visible return, hidden muted client.\n" + report);
        return true;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
