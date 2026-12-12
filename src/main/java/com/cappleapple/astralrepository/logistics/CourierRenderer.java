package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.network.NetworkPackets;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;
import com.cappleapple.astralrepository.client.AstralItems;
import com.cappleapple.astralrepository.client.AstralWorldFrame;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix4f;

/** Full-bright twin fins and a faceted heart orbiting the actual parcel. No entity owns a second stack. */
public final class CourierRenderer {
    private static long rendered;
    private static double lastProgress;
    public static long rendered(){return rendered;}
    public static double lastProgress(){return lastProgress;}
    public static void render(AstralWorldFrame event,NetworkPackets.Visual parcel,net.minecraft.world.phys.Vec3 offset,double age){
        Minecraft mc=Minecraft.getInstance();
        var pose=event.getPoseStack();
        var buffers=event.buffers();
        float phase=(float)(age*.31);
        float scale=1.28f*(float)Math.clamp(Math.min(age,parcel.duration()-age)/5,0.05,1);
        pose.pushPose();
        pose.translate(offset.x,offset.y+.032*Math.sin(phase),offset.z);
        pose.scale(scale,scale,scale);
        pose.mulPose(event.getCamera().rotation());
        pose.pushPose();
        pose.translate(0,-.059f,0);
        pose.scale(.39f,.39f,.39f);
        pose.mulPose(Axis.YP.rotationDegrees((float)(age*3)));
        AstralItems.render(parcel.stack(),ItemDisplayContext.GROUND,LightCoordsUtil.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
        pose.popPose();
        VertexConsumer v=buffers.getBuffer(RenderTypes.lightning());
        var m=pose.last().pose();
        halo(v,m,parcel.color());
        for(int s:new int[]{-1,1}){
            float flap=(float)Math.sin(phase*1.8)*.042f;
            shard(v,m,s*.050f,.118f,s*.116f,.176f,s*.271f,.226f+flap,s*.178f,.121f+flap*.4f,parcel.color(),162);
            shard(v,m,s*.107f,.130f,s*.166f,.153f,s*.271f,.226f+flap,s*.160f,.190f+flap*.45f,0xC5EEFF,94);
            shard(v,m,s*.056f,.082f,s*.138f,.102f,s*.224f,.105f+flap,s*.139f,.051f+flap*.2f,0xC6A5FF,188);
            shard(v,m,s*.063f,.111f,s*.097f,.144f,s*.145f,.158f,s*.108f,.110f,0xFFE09B,209);
            diamond(v,m,s*.073f,.125f,.012f,.023f,0xFFF0BA,216);
        }
        float r=.077f+(float)Math.sin(phase)*.006f;
        diamond(v,m,0,.148f,r,r*1.43f,parcel.color(),88);
        diamond(v,m,0,.148f,.050f,.084f,parcel.color(),153);
        diamond(v,m,-.006f,.164f,.017f,.044f,0xFFF7D3,210);
        diamond(v,m,0,.038f,.014f,.026f,0xFFDC86,218);
        diamond(v,m,0,.294f,.010f,.027f,0xFFE9AE,231);
        for(int i=0;i<4;i++) {
            double a=phase*.43+i*Math.PI*.5;
            diamond(v,m,(float)Math.cos(a)*.168f,.032f+(float)Math.sin(a)*.124f,.007f,.014f,i%2==0?0xFFDF83:parcel.color(),197);
        }
        rendered++;
        lastProgress=age/parcel.duration();
        pose.popPose();
    }
    private static void halo(VertexConsumer v,Matrix4f m,int rgb){
        float x=.35f,y=.145f;
        for(int i=1;i<=20;i++){
            double angle=i*Math.PI/10;
            float u=.35f*(float)Math.cos(angle),w=.145f+.207f*(float)Math.sin(angle);
            v.addVertex(m,0,.145f,.072f).setColor(0x73000000|rgb);
            v.addVertex(m,x,y,.072f).setColor(rgb&0xffffff);
            v.addVertex(m,u,w,.072f).setColor(rgb&0xffffff);
            v.addVertex(m,0,.145f,.072f).setColor(0x73000000|rgb);
            x=u;y=w;
        }
    }
    private static void diamond(VertexConsumer v,Matrix4f m,float x,float y,float w,float h,int color,int alpha) {
        shard(v,m,x-w,y,x,y+h,x+w,y,x,y-h,color,alpha);
    }
    private static void shard(VertexConsumer v,Matrix4f m,float a,float b,float c,float d,float e,float f,float g,float h,int rgb,int alpha) {
        int argb=alpha<<24|rgb&0xffffff;
        // Lightning uses culled quads. Keep both mirrored wings and the core camera-facing.
        if((a-e)*(d-h)-(b-f)*(c-g)<0){
            float x=c,y=d;c=g;d=h;g=x;h=y;
        }
        v.addVertex(m,a,b,.073f).setColor(argb);v.addVertex(m,c,d,.073f).setColor(argb);
        v.addVertex(m,e,f,.073f).setColor(argb);v.addVertex(m,g,h,.073f).setColor(argb);
    }
    private CourierRenderer(){}
}
