package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.content.RuneLayout;
import com.cappleapple.astralrepository.network.RunePackets;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** The ring represents progress toward the comparison threshold. Each row owns one turn in the orbit. */
final class RuneProjectionRenderer {
    private static final RenderType HALO=RenderTypes.entityTranslucentEmissive(Identifier.withDefaultNamespace("textures/block/white_concrete.png"));
    private static final int SEGMENTS=48;
    private static final float[] X=new float[SEGMENTS+1],Y=new float[SEGMENTS+1];
    static {
        for(int i=0;i<=SEGMENTS;i++){
            X[i]=(float)Math.sin(i*Math.TAU/SEGMENTS);
            Y[i]=(float)Math.cos(i*Math.TAU/SEGMENTS);
        }
    }
    private RuneProjectionRenderer(){}
    static void render(AstralWorldFrame event,RuneLayout.Cell cell,RunePackets.Layer layer,boolean single){
        var mc=Minecraft.getInstance();
        var pose=event.getPoseStack();
        var buffers=event.buffers();
        var camera=event.getCamera().position();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var rows=layer.display();
        var origin=cell.center().subtract(camera);
        if(rows.isEmpty()||origin.lengthSqr()>576||origin.dot(cell.normal())>0)return;
        double time=mc.level.getGameTime()%24000+partial;
        int index=(int)(time/70)%rows.size();
        var row=rows.get(index);
        int color=row.value()<0?0xffaca7df:row.active()?0xff7afff6:0xffffc56c;
        double target=row.metric().unit.equals("%")?100:Math.max(1,row.threshold());
        int lit=(int)Math.round(SEGMENTS*Math.clamp(row.value()/target,0,1));
        double phase=time*.055+(layer.id().hashCode()&63);
        double radius=single?.239:cell.size()*.31;
        var anchor=origin.add(cell.normal().scale(radius*1.10)).add(0,radius*(single?.43:.10)+Math.sin(phase)*radius*.047,0);
        pose.pushPose();
        pose.translate(anchor.x,anchor.y,anchor.z);
        pose.mulPose(event.getCamera().rotation());
        float r=(float)radius;
        pose.scale(r,r,r);
        var v=buffers.getBuffer(HALO);
        for(int i=0;i<SEGMENTS;i++){
            arc(v,pose,i,0,.67f,-.14f,0xff20234c);
            arc(v,pose,i,.67f,.91f,-.14f,0xff101530);
            arc(v,pose,i,.91f,.968f,-.14f,0xff35305c);
            arc(v,pose,i,.96f,1.045f,-.10f,i<lit?color:0xff7389d4);
            if(i<lit)arc(v,pose,i,.98f,1.01f,-.07f,0xfffffff7);
            int rim=i<lit?color:0xff9994fd;
            arc(v,pose,i,1.045f,1.10f,-.11f,0x79000000|(rim&0xffffff));
            arc(v,pose,i,1.10f,1.17f,-.11f,0x44000000|(rim&0xffffff));
            arc(v,pose,i,1.17f,1.25f,-.11f,0x24000000|(rim&0xffffff));
            if(i%4==0)arc(v,pose,i,.79f,.89f,-.09f,0xff89a2e2);
            if(i%4==0)arc(v,pose,i,1.124f,1.154f,-.08f,0xddbba8ff);
        }
        for(int i=0;i<4;i++){
            double angle=time*.014+i*Math.PI*.5;
            float x=(float)Math.sin(angle)*1.15f,y=(float)Math.cos(angle)*1.15f;
            float size=.12f+(float)Math.cos(phase+i)*.04f;
            rect(v,pose,x,y,.026f,size,-.02f,0xffffefb0);
            rect(v,pose,x,y,size,.026f,-.02f,0xffffefb0);
        }
        if(rows.size()>1)for(int i=0;i<rows.size();i++){
            float x=(i-(rows.size()-1)*.5f)*.18f;
            rect(v,pose,x,1.30f,.055f,.03f,.01f,i==index?color:0xff6e75a8);
        }
        buffers.endBatch(HALO);
        var stack=new ItemStack(BuiltInRegistries.ITEM.getValue(row.icon()));
        pose.pushPose();
        pose.translate(0,.04f,.12f);pose.mulPose(Axis.YP.rotationDegrees((float)(38*Math.sin(phase*.42))));
        pose.scale(1.06f,1.06f,1.06f);
        AstralItems.render(stack,ItemDisplayContext.FIXED,LightCoordsUtil.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);
        pose.popPose();
        String unit=row.metric().unit;
        if(row.fluid())unit=" mB";
        String value=row.value()<0?"Offline":compact(row.value())+unit;
        label(pose,buffers,value,-1.21f,.053f,color);
        if(single)label(pose,buffers,row.metric().text,1.68f,.036f,0xffe0daff);
        pose.popPose();
    }
    static String compact(long value){
        if(value<10000)return Long.toString(value);
        for(int i=0;i<6;i++){
            if(value<1000000||i==5)return String.format(Locale.ROOT,"%.1f%c",value/1000d,"kMGTPE".charAt(i));
            value/=1000;
        }
        return Long.toString(value);
    }
    private static void label(PoseStack pose,AstralBufferSource buffers,String text,float y,float scale,int color){
        var mc=Minecraft.getInstance();var font=mc.font;
        float half=Math.max(.46f,(font.width(text)+6)*.5f*scale);
        var panel=buffers.getBuffer(HALO);
        rect(panel,pose,0,y,half+.038f,5.65f*scale+.034f,.09f,0xf3576398);
        rect(panel,pose,0,y,half,5.65f*scale,.12f,0xff0b0e2b);
        rect(panel,pose,half+.035f,y,.026f,.063f,.14f,color);
        rect(panel,pose,-half-.035f,y,.026f,.063f,.14f,color);
        buffers.endBatch(HALO);
        pose.pushPose();pose.translate(0,y,.23f);pose.scale(scale,-scale,scale);
        AstralText.draw(text,-font.width(text)*.5f,-4,color,false,pose,buffers,Font.DisplayMode.NORMAL,0,LightCoordsUtil.FULL_BRIGHT);
        pose.popPose();
    }
    private static void arc(VertexConsumer v,PoseStack p,int i,float inner,float outer,float z,int color){
        point(v,p,X[i]*inner,Y[i]*inner,z,color);point(v,p,X[i+1]*inner,Y[i+1]*inner,z,color);
        point(v,p,X[i+1]*outer,Y[i+1]*outer,z,color);point(v,p,X[i]*outer,Y[i]*outer,z,color);
    }
    private static void rect(VertexConsumer v,PoseStack p,float x,float y,float dx,float dy,float z,int color){
        point(v,p,x-dx,y-dy,z,color);point(v,p,x+dx,y-dy,z,color);
        point(v,p,x+dx,y+dy,z,color);point(v,p,x-dx,y+dy,z,color);
    }
    private static void point(VertexConsumer v,PoseStack pose,float x,float y,float z,int color){
        v.addVertex(pose.last().pose(),x,y,z).setColor(color).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY)
            .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose.last(),0,0,1);
    }
}
