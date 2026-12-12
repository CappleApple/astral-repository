package com.cappleapple.astralrepository.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Constellations artwork, in whole GUI pixels. All runs share the current GUI batch. */
final class AtlasPixels {
    // Transparent, outline, shadow, midtone, site color, highlight, white.
    private static final String[] NEXUS={
        ".....#.....",
        "....#w#....",
        "...#whc#...",
        ".#.#hcm#.#.",
        "#h##wcm##c#",
        "#wc#hcm#hc#",
        "#cm#cms#cm#",
        ".#m#ms#ms#.",
        ".#shcccms#.",
        "..#msmsm#..",
        "...#####..."};
    private static final String[] RELAY={
        "....c....",
        "....h....",
        "..m.h.m..",
        "...chw...",
        "chhwwwhhc",
        "...whc...",
        "..m.h.m..",
        "....c....",
        "....c...."};
    private static final String[] CRYSTAL={
        "....#....",
        "...#h#...",
        "..#whc#..",
        ".#whccm#.",
        "#cwhccmm#",
        "#hcmccms#",
        ".#csmms#.",
        "..#hms#..",
        "...#c#...",
        "....#...."};
    private static final String[] STORE={
        ".#######.",
        "#whhhhhc#",
        "#cmmcmmm#",
        "####w####",
        "#cmshsmc#",
        "#cmmmmmc#",
        "#msssssm#",
        ".#######."};
    private static final String[] MACHINE={
        "....h....",
        ".whcccch.",
        ".hcmmcmc.",
        ".hm###mm.",
        "ccm#s#chc",
        ".cm###mc.",
        ".mchmmcm.",
        ".cmcchmc.",
        "....m...."};
    private static final String[] BOOK={
        ".##.##.",
        "#wh#wh#",
        "#hc#hc#",
        "#cc#cm#",
        "#hm#cm#",
        ".##m##."};
    private static final String[] BOLT={
        "....hc.",
        "...wh..",
        "..wh...",
        ".hwccc.",
        "...hc..",
        "..hc...",
        ".hm...."};
    private static final String[] BROKEN={
        "c.....c",
        "hh...hc",
        ".wh.hh.",
        "..cwc..",
        ".ch.ch.",
        "ch...hc",
        "c.....c"};
    private final SkyInk ink;
    private final int left,top,right,bottom;

    AtlasPixels(GuiGraphicsExtractor g,int left,int top,int right,int bottom){
        ink=new SkyInk(g,new net.minecraft.client.gui.navigation.ScreenRectangle(left,top,right-left,bottom-top));
        this.left=left;this.top=top;this.right=right;this.bottom=bottom;
    }
    void submit(){ink.submit();}
    private void box(int x,int y,int w,int h,int color){
        if(x<right&&y<bottom&&x+w>left&&y+h>top)ink.rect(x,y,x+w,y+h,color);
    }
    void spark(int x,int y,int r,int color){
        box(x-r,y,2*r+1,1,color);
        if(r==0)return;
        box(x,y-r,1,2*r+1,color);
        if(r>=3)box(x-1,y-1,3,3,color);
    }
    private static int tint(int c,int alpha){return (c&0xffffff)|(alpha<<24);}
    private static int mix(int a,int b){
        return 0xff000000|(((a&0xfefefe)+(b&0xfefefe))>>1);
    }

    // Stepped bands keep the glow on the same grid as the sprites.
    private void disc(int x,int y,int rx,int ry,int step,int color){
        if(x+rx<left||x-rx>=right||y+ry<top||y-ry>=bottom)return;
        for(int dy=0;dy+step*.5<ry;dy+=step){
            double t=(dy+step*.5)/ry;
            int dx=step*(int)Math.round(rx*Math.sqrt(1-t*t)/step);
            if(dx<=0)continue;
            box(x-dx,y+dy,dx*2,step,color);
            box(x-dx,y-dy-step,dx*2,step,color);
        }
    }
    void glow(int x,int y,int r,int color){
        disc(x,y,r,r,2,tint(color,23));
        disc(x,y,r*3/4,r*3/4,2,tint(color,34));
        disc(x,y,r/2,r/2,2,tint(color,48));
    }
    void nebula(int x,int y,int r,int color){
        for(int i=4;i>0;i--){
            int radius=r*i/4;
            disc(x,y,radius,radius*3/4,8,tint(color,13));
        }
    }

    /** Step only through the visible major axis. Coalesce adjacent pixels into a single quad. */
    void line(int x,int y,int u,int v,int radius,int color){
        boolean steep=Math.abs(v-y)>Math.abs(u-x);
        int a=steep?y:x,b=steep?x:y,c=steep?v:u,d=steep?u:v;
        if(c<a){int t=a;a=c;c=t;t=b;b=d;d=t;}
        int start=Math.max(a,steep?top:left),end=Math.min(c,(steep?bottom:right)-1);
        if(start>end)return;
        double slope=(double)(d-b)/Math.max(1,c-a);
        int run=start,last=b+(int)Math.round((start-a)*slope);
        for(int i=start+1;i<=end+1;i++){
            int next=b+(int)Math.round((i-a)*slope);
            if(i<=end&&next==last)continue;
            if(steep)box(last-radius,run,radius*2+1,i-run,color);
            else box(run,last-radius,i-run,radius*2+1,color);
            run=i;last=next;
        }
    }

    /** Sample each quadrant along its longer tangent so even narrow ellipses stay connected. */
    void orbit(int x,int y,int rx,int ry,int color){
        if(rx<1||ry<1)return;
        int split=(int)Math.round(rx*rx/Math.hypot(rx,ry));
        int edge=0;
        for(int i=0;i<=split;i++){
            edge=(int)Math.round(ry*Math.sqrt(1.0-(double)i*i/(rx*rx)));
            mirror(x,y,i,edge,color);
        }
        for(int j=0;j<edge;j++){
            int dx=(int)Math.round(rx*Math.sqrt(1.0-(double)j*j/(ry*ry)));
            mirror(x,y,dx,j,color);
        }
    }
    private void mirror(int x,int y,int dx,int dy,int color){
        box(x+dx,y+dy,1,1,color);
        if(dx!=0)box(x-dx,y+dy,1,1,color);
        if(dy!=0){
            box(x+dx,y-dy,1,1,color);
            if(dx!=0)box(x-dx,y-dy,1,1,color);
        }
    }

    void site(int x,int y,String kind,int color,boolean compact,boolean selected,boolean busy,double time){
        if(x+24<left||x-24>=right||y+24<top||y-24>=bottom)return;
        int scale=compact?1:2;
        String[] sprite=switch(kind){
            case "NEXUS" -> NEXUS;
            case "RELAY" -> RELAY;
            case "STORE" -> STORE;
            case "MACHINE" -> MACHINE;
            case "LIBRARY" -> BOOK;
            case "POWER" -> BOLT;
            case "OFFLINE" -> BROKEN;
            default -> CRYSTAL;
        };
        int r=Math.max(sprite[0].length(),sprite.length)*scale/2;
        glow(x,y,r*2+2,color);
        if(selected){
            int ring=r+4;
            orbit(x,y,ring,ring,tint(color,184));
            int dx=(int)Math.round(Math.cos(time*.65)*ring),dy=(int)Math.round(Math.sin(time*.65)*ring);
            spark(x+dx,y+dy,2,0xffffe2a2);
            spark(x-dx,y-dy,1,0xfff2f7ff);
        }
        int mid=mix(color,0xff30316b),light=mix(color,0xffffffff);
        for(int row=0;row<sprite.length;row++){
            String band=sprite[row];
            for(int i=0;i<band.length();){
                char pixel=band.charAt(i);
                int start=i++;
                while(i<band.length()&&band.charAt(i)==pixel)i++;
                if(pixel=='.')continue;
                int paint=switch(pixel){
                    case '#' -> 0xff0a0d26;
                    case 's' -> mix(mid,0xff101332);
                    case 'm' -> mid;
                    case 'h' -> light;
                    case 'w' -> 0xfffffcf4;
                    default -> color;
                };
                box(x-sprite[0].length()*scale/2+start*scale,y-sprite.length*scale/2+row*scale,(i-start)*scale,scale,paint);
            }
        }
        if(busy)spark(x+r,y-r,3,0xffffce76);
    }
}
