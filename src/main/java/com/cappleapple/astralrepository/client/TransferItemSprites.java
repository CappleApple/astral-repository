package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import com.cappleapple.astralrepository.platform.client.ClientHooks;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Cached GUI silhouettes for bulk flights; no item renderer or framebuffer work per draw. */
final class TransferItemSprites extends RenderType {
    private static final int MAX_MESHES = 256, MAX_IDENTITIES = 8192, MAX_QUADS = 8, MAX_NEW_MESHES = 4, MAX_MODEL_RESOLUTIONS = 16;
    private static final Direction[] DIRECTIONS = Direction.values();
    // The icon pass shares a camera and parent transform. Keep frame scratch on the client thread.
    private static final Billboard BILLBOARD = new Billboard();
    private static final class Billboard {
        final Matrix4f parent = new Matrix4f(), basis = new Matrix4f();
        final Quaternionf rotation = new Quaternionf();
        final Vector3f forward = new Vector3f(), center = new Vector3f(), normal = new Vector3f(), offset = new Vector3f();
        boolean ready;
        float scale;
        long revision;

        void place(PoseStack.Pose pose, Quaternionf camera, float size, Vec3 position) {
            if (!ready || scale != size * 2 || !rotation.equals(camera) || !parent.equals(pose.pose())) {
                parent.set(pose.pose());
                rotation.set(camera);
                basis.set(parent).rotate(camera);
                new Matrix3f().rotation(camera).transform(0, 0, 1, forward);
                scale = size * 2;
                revision++;
                ready = true;
            }
            parent.transformPosition((float)position.x, (float)position.y, (float)position.z, center);
            pose.normal().transform(forward.x, forward.y, forward.z, normal);
        }

        // The parent translation belongs to the center only. The offsets are directions.
        void project(float[] coordinates, float[] offsets, int target) {
            for (int i = 0; i < coordinates.length; i += 5) {
                basis.transformDirection(coordinates[i] * scale, coordinates[i + 1] * scale, coordinates[i + 2] * scale, offset);
                offsets[target++] = offset.x;
                offsets[target++] = offset.y;
                offsets[target++] = offset.z;
            }
        }
    }

    private static final class Mesh {
        private final float[] offsets;
        private long revision;
        final float[] coordinates;
        final int[] colors;
        Mesh(float[] coordinates, int[] colors) {
            this.coordinates = coordinates;
            this.colors = colors;
            offsets = new float[colors.length * 3];
        }
        int vertices() { return colors.length; }

        float[] offsets() {
            if (revision != BILLBOARD.revision) {
                BILLBOARD.project(coordinates, offsets, 0);
                revision = BILLBOARD.revision;
            }
            return offsets;
        }
    }
    private record Base(BakedModel model, Mesh fallback) {}
    private static final class Lookup {
        final ItemKey key;
        BakedModel model;
        Mesh fallback;
        Lookup(ItemStack stack) { key = new ItemKey(stack); }
    }
    // Packet stacks are immutable snapshots. Avoid hashing/copying components for each frame.
    // Keep only a tiny fallback per live identity; an evicted detailed mesh is never retained here.
    private static final Map<ItemStack, Lookup> IDENTITIES = new IdentityHashMap<>();
    private static final ArrayDeque<ItemStack> IDENTITY_ORDER = new ArrayDeque<>();
    private static final Map<ItemKey, Mesh> MESHES = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<ItemKey, Mesh> eldest) { return size() > MAX_MESHES; }
    };
    private static final Map<ItemKey, Base> BASES = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<ItemKey, Base> eldest) { return size() > MAX_MESHES; }
    };
    private static final RenderType MATERIAL = create("astral_repository:transfer_item_icons", DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS, 262144, false, false, CompositeState.builder()
                    .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                    .setTextureState(new TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setOverlayState(OVERLAY).setOutputState(PARTICLES_TARGET).setWriteMaskState(TransferRenderPass.SPRITE_WRITE).createCompositeState(false));
    private static int buildsRemaining, resolutionsRemaining, modelResolutions, renderedVertices, identitiesRemaining;

    static void beginFrame() {
        BILLBOARD.ready = false;
        identitiesRemaining = 128; buildsRemaining = MAX_NEW_MESHES; resolutionsRemaining = MAX_MODEL_RESOLUTIONS; modelResolutions = 0; renderedVertices = 0;
    }
    static int renderedVertices() { return renderedVertices; }
    static int modelResolutions() { return modelResolutions; }
    static void clearCache() { MESHES.clear(); BASES.clear(); IDENTITIES.clear(); IDENTITY_ORDER.clear(); buildsRemaining = 0; resolutionsRemaining = 0; modelResolutions = 0; }
    static void flush(MultiBufferSource.BufferSource buffers) { buffers.endBatch(MATERIAL); }

    static boolean render(ItemStack stack, Vec3 position, PoseStack poses, MultiBufferSource.BufferSource buffers,
            Quaternionf camera, float size) {
        if (stack.isEmpty()) return false;
        Mesh mesh = mesh(stack); if (mesh == null) return false;
        var vertices = buffers.getBuffer(MATERIAL);
        BILLBOARD.place(poses.last(), camera, size, position);
        float[] offsets = mesh.offsets();
        Vector3f center = BILLBOARD.center, normal = BILLBOARD.normal;
        for (int i = 0; i < mesh.vertices(); i++) {
            int xyz = i * 3, uv = i * 5 + 3;
            vertices.vertex(center.x + offsets[xyz], center.y + offsets[xyz + 1], center.z + offsets[xyz + 2])
                    .color(mesh.colors[i]).uv(mesh.coordinates[uv], mesh.coordinates[uv + 1])
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(normal.x, normal.y, normal.z).endVertex();
        }
        renderedVertices += mesh.vertices();
        return true;
    }

    private static Mesh mesh(ItemStack stack) {
        Lookup lookup = IDENTITIES.get(stack);
        if (lookup == null) {
            if (identitiesRemaining-- <= 0) return null;
            lookup = new Lookup(stack); IDENTITIES.put(stack, lookup); IDENTITY_ORDER.addLast(stack);
            if (IDENTITY_ORDER.size() > MAX_IDENTITIES) IDENTITIES.remove(IDENTITY_ORDER.removeFirst());
        }
        Mesh cached = MESHES.get(lookup.key);
        if (cached != null) return cached;
        if (lookup.model == null) {
            Base base = BASES.get(lookup.key);
            if (base == null) {
                if (resolutionsRemaining <= 0) return null;
                resolutionsRemaining--; modelResolutions++;
                var mc = Minecraft.getInstance(); var model = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
                if (stack.is(Items.TRIDENT) || stack.is(Items.SPYGLASS))
                    model = mc.getModelManager().getModel(new ModelResourceLocation(BuiltInRegistries.ITEM.getKey(stack.getItem()),"inventory"));
                base = new Base(model, fallback(stack, model)); BASES.put(lookup.key, base);
            }
            lookup.model = base.model; lookup.fallback = base.fallback;
        }
        if (buildsRemaining > 0) {
            buildsRemaining--;
            try { cached = flatten(stack, lookup.model); }
            catch (RuntimeException ignored) { /* Nonstandard model implementations retain their particle icon. */ }
            if (cached == null) cached = lookup.fallback;
            MESHES.put(lookup.key, cached);
            return cached;
        }
        return lookup.fallback;
    }

    private static Mesh flatten(ItemStack stack, BakedModel original) {
        if (original.isCustomRenderer()) return null;
        var pose = new PoseStack(); var model = ClientHooks.handleCameraTransforms(pose, original, ItemDisplayContext.GUI, false);
        if (model.isCustomRenderer()) return null;
        pose.translate(-.5, -.5, -.5);
        var quads = new ArrayList<float[]>(); var colors = new ArrayList<int[]>(); var random = RandomSource.create(42);
        int examined = 0;
        for (var pass : java.util.List.of(model)) for (int face = 0; face <= DIRECTIONS.length; face++) {
            random.setSeed(42);
            for (var quad : pass.getQuads(null, face == DIRECTIONS.length ? null : DIRECTIONS[face], random)) {
                if (++examined > 512) return null;
                int[] data = quad.getVertices(); int stride = data.length / 4;
                if (stride < 6) return null;
                var positions = new Vector3f[4];
                for (int vertex = 0; vertex < 4; vertex++) {
                    int offset = vertex * stride;
                    positions[vertex] = pose.last().pose().transformPosition(new Vector3f(Float.intBitsToFloat(data[offset]),
                            Float.intBitsToFloat(data[offset + 1]), Float.intBitsToFloat(data[offset + 2])));
                }
                var normal = new Vector3f(positions[1]).sub(positions[0]).cross(new Vector3f(positions[2]).sub(positions[0]));
                if (normal.z <= 1e-7f) continue;
                if (quads.size() >= MAX_QUADS) return null;
                float[] vertices = new float[20]; int[] tint = new int[4];
                int color = quad.isTinted() ? color(stack,quad.getTintIndex()) : -1;
                float shade = model.isGui3d() && quad.isShade() ? faceShade(quad) : 1;
                for (int vertex = 0; vertex < 4; vertex++) {
                    int offset = vertex * stride, target = vertex * 5;
                    vertices[target] = positions[vertex].x; vertices[target + 1] = positions[vertex].y;
                    vertices[target + 2] = positions[vertex].z * .001f;
                    vertices[target + 3] = Float.intBitsToFloat(data[offset + 4]); vertices[target + 4] = Float.intBitsToFloat(data[offset + 5]);
                    tint[vertex] = tint(data[offset + 3], color, shade);
                }
                quads.add(vertices); colors.add(tint);
            }
        }
        if (quads.isEmpty()) return null;
        // This translucent batch does not write depth. Sort within each cached silhouette once;
        // equal-depth generated layers retain their original order.
        var order = new ArrayList<Integer>(); for (int i = 0; i < quads.size(); i++) order.add(i);
        order.sort(java.util.Comparator.comparingDouble(i -> {
            var quad = quads.get(i); return quad[2] + quad[7] + quad[12] + quad[17];
        }));
        float[] vertices = new float[quads.size() * 20]; int[] tint = new int[quads.size() * 4];
        for (int i = 0; i < quads.size(); i++) {
            int source = order.get(i);
            System.arraycopy(quads.get(source), 0, vertices, i * 20, 20); System.arraycopy(colors.get(source), 0, tint, i * 4, 4);
        }
        return new Mesh(vertices, tint);
    }

    private static float faceShade(BakedQuad quad) {
        return switch (quad.getDirection()) { case UP -> 1; case DOWN -> .5f; case NORTH, SOUTH -> .8f; case EAST, WEST -> .6f; };
    }

    private static int tint(int vertexAbgr, int tintArgb, float shade) {
        int alpha = (vertexAbgr >>> 24) * (tintArgb >>> 24) / 255;
        int red = (int) ((vertexAbgr & 255) * (tintArgb >> 16 & 255) / 255f * shade);
        int green = (int) ((vertexAbgr >> 8 & 255) * (tintArgb >> 8 & 255) / 255f * shade);
        int blue = (int) ((vertexAbgr >> 16 & 255) * (tintArgb & 255) / 255f * shade);
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static Mesh fallback(ItemStack stack, BakedModel model) {
        var mc = Minecraft.getInstance();
        if (model.isCustomRenderer()) {
            // The mod's custom renderers expose their real artwork through these baked geometry models.
            if (stack.is(AstralContent.ASTRAL_GEM.get())) model = mc.getModelManager().getModel(AstralMineralClient.GEM_MODEL);
            else if (stack.is(AstralContent.ATTUNEMENT_WAND.get())) model = mc.getModelManager().getModel(AstralMineralClient.WAND_MODEL);
            else if (stack.is(AstralContent.ASTRAL_NEXUS.get())) model = mc.getModelManager().getModel(AstralMineralClient.REMOTE_MODEL);
            else if (stack.is(AstralContent.RESONANCE_GOGGLES.get())) model = mc.getModelManager().getModel(AstralMineralClient.GOGGLES_ICON_MODEL);
            else if (stack.getItem() instanceof BlockItem block && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("astral_repository"))
                model = mc.getModelManager().getModel(CrystalModelRenderer.modelLocation(block.getBlock()));
        }
        var sprite = model.getParticleIcon(); int color = color(stack,0);
        return new Mesh(new float[]{-.5f,-.5f,0,sprite.getU0(),sprite.getV1(), .5f,-.5f,0,sprite.getU1(),sprite.getV1(),
                .5f,.5f,0,sprite.getU1(),sprite.getV0(), -.5f,.5f,0,sprite.getU0(),sprite.getV0()}, new int[]{color,color,color,color});
    }

    private TransferItemSprites() { super("unused", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {}); }
    private static int color(ItemStack stack,int tint){var provider=net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.ITEM.get(stack.getItem());return provider==null?-1:provider.getColor(stack,tint);}
}
