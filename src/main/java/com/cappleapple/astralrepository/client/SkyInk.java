package com.cappleapple.astralrepository.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/** Small geometry batch in GUI units. The surrounding scissor and pose belong to the screen. */
final class SkyInk {
    private final VertexConsumer vertices;
    private final Matrix4f matrix;
    SkyInk(GuiGraphics graphics){
        matrix=graphics.pose().last().pose();
        vertices=graphics.bufferSource().getBuffer(RenderType.gui());
    }
    private void v(double x,double y,int color){
        vertices.vertex(matrix,(float)x,(float)y,0).color(color).endVertex();
    }
    void rect(int left,int top,int right,int bottom,int color){
        v(left,top,color);v(left,bottom,color);v(right,bottom,color);v(right,top,color);
    }
    void line(double x,double y,double u,double v,double width,int color){
        double f=width*.5/Math.max(.001,Math.hypot(u-x,v-y)),a=(v-y)*f,b=(x-u)*f;
        v(x-a,y-b,color);v(u-a,v-b,color);v(u+a,v+b,color);v(x+a,y+b,color);
    }
    void gem(double x,double y,double w,double h,int a,int b){
        v(x-w,y,a);v(x,y+h,b);v(x+w,y,a);v(x,y-h,b);
    }
    void star(double x,double y,double r,int color){
        gem(x,y,r*.23,r,color,color);
        gem(x,y,r*.85,r*.22,color,color);
    }
    void glow(double x,double y,double radius,int color){
        double a=x+radius,b=y;
        for(int i=1;i<=24;i++){
            double t=i*Math.PI/12,u=x+Math.cos(t)*radius,v=y-Math.sin(t)*radius;
            v(x,y,color);v(a,b,color&0xffffff);v(u,v,color&0xffffff);v(x,y,color);
            a=u;b=v;
        }
    }
    void orbit(double x,double y,double r,double tilt,double start,double arc,int color,double weight){
        int steps=(int)Math.max(8,Math.min(144,r*arc*.4));
        double a=x+r*Math.cos(start),b=y+r*tilt*Math.sin(start);
        for(int i=1;i<=steps;i++){
            double t=start+arc*i/steps,u=x+r*Math.cos(t),v=y+r*tilt*Math.sin(t);
            line(a,b,u,v,weight,color);a=u;b=v;
        }
    }
    void seal(double x,double y,double r,double phase,int color){
        glow(x,y,r*2.3,0x52000000|(color&0xffffff));
        orbit(x,y,r,1,phase,4.9,color,.75);
        star(x+Math.cos(phase)*r,y+Math.sin(phase)*r,r*.37,0xffffe5aa);
        gem(x,y,r*.54,r*.92,color,0xfffaf9ff);
        gem(x,y,r*.33,r*.59,0xff222466,0xff636cc5);
        star(x,y,r*.36,0xffffffff);
    }
    void sigil(int type,int x,int y,int c,double t){
        switch(type){
            case 0 -> seal(x,y,5,t,c);
            case 1 -> {
                for(int i=-1;i<=1;i++){int h=i==0?5:i==1?2:0;line(x+4*i,y+5,x+4*i,y-h,2,c);}
            }
            case 2 -> {
                gem(x,y-3,3,3,c,0xffffffff);
                line(x,y-1,x,y+1,1,c);line(x-4,y+1,x+4,y+1,1,c);
                for(int i:new int[]{-4,4}){line(x+i,y+1,x+i,y+4,1,c);gem(x+i,y+4,2,2,c,c);}
            }
            case 3 -> {
                for(int i:new int[]{-1,1}){
                    line(x,y+5,x+i*5,y+3,1,c);line(x+i*5,y+3,x+i*5,y-5,1,c);line(x+i*5,y-5,x,y-3,1,c);
                }
                line(x,y-3,x,y+5,1,c);
            }
            case 4 -> {orbit(x,y,5,1,0,6.28,c,1);line(x,y,x,y-3,1,c);line(x,y,x+3,y+1,1,c);}
            case 5 -> {
                for(int i:new int[]{-1,1}){
                    line(x,y-5,x+5*i,y-2,1,c);line(x,y+1,x+5*i,y-2,1,c);
                    line(x+5*i,y-2,x+5*i,y+3,1,c);line(x,y+6,x+5*i,y+3,1,c);
                }
                line(x,y,x,y+6,1,c);
            }
            case 6 -> {for(int i:new int[]{-1,1}){line(x+4*i,y-5,x+4*i,y+5,1,c);line(x+4*i,y+5,x,y+2,1,c);}line(x-4,y-5,x+4,y-5,1,c);}
            case 7 -> {line(x,y-6,x,y+2,1.5,c);for(int i:new int[]{-1,1})line(x,y+2,x+i*4,y-2,1.5,c);line(x-5,y+5,x+5,y+5,1,c);}
            default -> {orbit(x,y-2,3,1,0,6.28,c,1);line(x-4,y+1,x+4,y+1,1,c);line(x,y+1,x,y+5,2,c);}
        }
    }
}
