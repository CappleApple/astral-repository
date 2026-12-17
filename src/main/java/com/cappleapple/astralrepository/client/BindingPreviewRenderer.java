package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.AstralRepository;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.*;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.*;
import org.joml.Vector3f;

/** Cosmetic preview of server-resolved routes. Only the actively held binding wand displays them. */
@EventBusSubscriber(modid=AstralRepository.MOD_ID,value=Dist.CLIENT)
public final class BindingPreviewRenderer {
    private static BindingPreviewPackets.Preview preview=BindingPreviewPackets.Preview.EMPTY;
    private static final double GLOW_WIDTH = .035;
    private static List<Curve> curves=List.of();
    private static Object level;
    private static long received;
    public static int renderedSegments;
    public static long emittedParticles;
    // Cache camera-independent geometry only. A ribbon can cross the view with both endpoints outside it.
    private record Curve(Vec3[] points,Vec3[] tangents,AABB[] segments,AABB bounds) {
        static Curve prepare(NetworkPackets.Visual path) {
            int steps = Math.min(256, Math.max(24, path.path().size() * 12));
            var points = new Vec3[steps + 1];
            var tangents = new Vec3[steps + 1];
            var segments = new AABB[steps];
            for (int i = 0; i <= steps; i++) points[i] = TransferVisuals.position(path, i / (double) steps);
            for (int i = 0; i <= steps; i++)
                tangents[i] = points[Math.min(steps, i + 1)].subtract(points[Math.max(0, i - 1)]);
            AABB bounds = new AABB(points[0], points[0]);
            for (int i = 0; i < steps; i++) {
                segments[i] = new AABB(points[i], points[i + 1]).inflate(GLOW_WIDTH);
                bounds = bounds.minmax(segments[i]);
            }
            return new Curve(points, tangents, segments, bounds);
        }

        Vec3 side(int index,Vec3 relative,Vec3 previous) {
            Vec3 side = relative.cross(tangents[index]).normalize();
            if (side.lengthSqr() < .001) return previous;
            return side.dot(previous) < 0 ? side.scale(-1) : side;
        }
    }

    public static void update(BindingPreviewPackets.Preview value){
        var mc=Minecraft.getInstance();
        if(level!=mc.level||!preview.equals(value))curves=value.paths().stream().map(Curve::prepare).toList();
        preview=value;level=mc.level;received=mc.level==null?0:mc.level.getGameTime();
    }
    public static BindingPreviewPackets.Preview active(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.level!=level||mc.player==null||mc.level.getGameTime()-received>40)return BindingPreviewPackets.Preview.EMPTY;
        var wand=mc.player.getMainHandItem();var selection=RuneProgramming.selection(wand);
        return wand.is(AstralContent.ATTUNEMENT_WAND.get())&&selection!=null&&selection.layer()!=null&&selection.layer().equals(preview.rune())&&selection.address().position().dimension().equals(mc.level.dimension())?preview:BindingPreviewPackets.Preview.EMPTY;
    }
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        var state=active();if(state.rune()==null||state.particleOrigin()==null)return;var mc=Minecraft.getInstance();if(mc.level.getGameTime()%3!=0)return;
        var normal=Vec3.atLowerCornerOf(state.particleFace().getNormal());
        var right=Math.abs(normal.y)>.5?new Vec3(1,0,0):normal.cross(new Vec3(0,1,0)).normalize();var up=normal.cross(right);
        var point=state.particleOrigin().add(normal.scale(.025)).add(right.scale((mc.level.random.nextDouble()-.5)*.08)).add(up.scale((mc.level.random.nextDouble()-.5)*.08));int color=state.color();
        if (!EffectVisibility.particle(point, .15)) return;
        mc.level.addParticle(new DustParticleOptions(new Vector3f((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f),.45f),
                point.x,point.y,point.z,normal.x*.006,normal.y*.006+.008,normal.z*.006);emittedParticles++;
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(!TransferRenderPass.matches(event))return;
        renderedSegments=0;var state=active();if(state.rune()==null)return;
        var mc=Minecraft.getInstance();var buffers=mc.renderBuffers().bufferSource();
        renderedSegments=draw(event,state,buffers,BindingBeamRenderType.BEAM);
        if(Minecraft.useShaderTransparency())draw(event,state,buffers,BindingBeamRenderType.DEPTH);
    }
    private static int draw(RenderLevelStageEvent event,BindingPreviewPackets.Preview state,MultiBufferSource.BufferSource buffers,RenderType type){
        var camera=event.getCamera().getPosition();var vertex=buffers.getBuffer(type);int segments=0;
        var frustum = event.getFrustum();
        for (int path = 0; path < curves.size(); path++) {
            var curve = curves.get(path);
            if (curve.bounds.distanceToSqr(camera) > 256 * 256 || frustum != null && !frustum.isVisible(curve.bounds)) continue;
            int color = state.paths().get(path).color();
            Vec3 end = null, endSide = Vec3.ZERO;
            for (int i = 0; i < curve.segments.length; i++) {
                var bounds = curve.segments[i];
                if (bounds.distanceToSqr(camera) > 256 * 256 || frustum != null && !frustum.isVisible(bounds)) {
                    end = null;
                    continue;
                }
                Vec3 start = end == null ? curve.points[i].subtract(camera) : end;
                Vec3 startSide = end == null ? curve.side(i, start, Vec3.ZERO) : endSide;
                end = curve.points[i + 1].subtract(camera);
                endSide = curve.side(i + 1, end, startSide);
                ribbon(vertex,event.getPoseStack(),start,end,startSide.scale(GLOW_WIDTH),endSide.scale(GLOW_WIDTH),color,45);
                ribbon(vertex,event.getPoseStack(),start,end,startSide.scale(.008),endSide.scale(.008),color,210);
                segments++;
            }
        }
        buffers.endBatch(type);
        return segments;
    }
    private static void ribbon(VertexConsumer vertex,PoseStack pose,Vec3 a,Vec3 b,Vec3 startSide,Vec3 endSide,int color,int alpha){
        for(Vec3 point:List.of(a.add(startSide),b.add(endSide),b.subtract(endSide),a.subtract(startSide)))vertex.vertex(pose.last().pose(),(float)point.x,(float)point.y,(float)point.z).color(color>>16&255,color>>8&255,color&255,alpha).endVertex();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){preview=BindingPreviewPackets.Preview.EMPTY;curves=List.of();level=null;}
    private BindingPreviewRenderer(){}
}
