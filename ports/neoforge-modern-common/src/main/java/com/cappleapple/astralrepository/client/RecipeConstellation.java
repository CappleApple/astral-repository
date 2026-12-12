package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.network.CraftDeskPackets.Kind;
import com.cappleapple.astralrepository.network.CraftDeskPackets.Page;
import com.cappleapple.astralrepository.network.CraftDeskPackets.Row;
import java.util.*;
import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** A compact view of actual selected inputs. Shared intermediates connect to each consumer. */
record RecipeConstellation(List<Row> nodes, int[] depth, int[] columnSize, int[] rank, int[] x, int[] y) {
    static RecipeConstellation create(Page page){
        if(page.amount()<=0)return null;
        var nodes=page.rows().stream().filter(row->row.kind()==Kind.PROCESS||row.kind()==Kind.STOCK).toList();
        int n=nodes.size();
        if(n<2||n>10)return null;
        int[] depth=new int[n],rank=new int[n];
        for(int pass=0;pass<n;pass++){
            boolean changed=false;
            for(int i=0;i<n;i++)for(int child:nodes.get(i).inputs()){
                if(child<0||child>=n)return null;
                if(depth[child]<=depth[i]){depth[child]=depth[i]+1;changed=true;}
            }
            if(!changed)break;
            if(pass==n-1)return null;
        }
        int[] sizes=new int[Arrays.stream(depth).max().orElse(0)+1];
        if(sizes.length<2)return null;
        for(int i=0;i<n;i++)rank[i]=sizes[depth[i]]++;
        return new RecipeConstellation(nodes,depth,sizes,rank,new int[n],new int[n]);
    }
    Row draw(GuiGraphicsExtractor g,Font font,int left,int top,int width,int height,int mx,int my){
        int columns=columnSize.length;
        if((width-66)/(columns-1)<34)return null;
        for(int size:columnSize)if(size*31>height-14)return null;
        int right=left+width,bottom=top+height;
        g.fillGradient(left,top,right,bottom,0xa00c1029,0x821b2048);
        g.fill(left,top,right,top+1,0xff414676);
        GuiText.text(g,font,"Inputs",left+7,top+5,0xff90dbd5,false);
        GuiText.text(g,font,"Output",right-7-font.width("Output"),top+5,0xfff8d69b,false);
        double time=Util.getMillis()*.00062;
        var ink=new SkyInk(g);
        Row hovered=null;
        int focus=-1;
        for(int i=0;i<nodes.size();i++){
            x[i]=right-33-depth[i]*(width-66)/(columns-1);
            y[i]=top+13+(2*rank[i]+1)*(height-15)/(2*columnSize[depth[i]]);
            if(Math.abs(x[i]-mx)<13&&Math.abs(y[i]-my)<13){hovered=nodes.get(i);focus=i;}
        }
        for(int i=0;i<36;i++){
            int px=left+5+(i*97+11)%(width-10),py=top+16+(i*i*13+2*i)%(height-20);
            ink.star(px,py,.7+.4*Math.sin(time*2+i),0x8d96afff);
        }
        for(int i=0;i<nodes.size();i++)for(int child:nodes.get(i).inputs()){
            double bend=depth[child]-depth[i]>1?-Math.min(40,height*.32):0;
            double prevX=x[child],prevY=y[child];
            int line=focus==i||focus==child?0xff8ff5e5:0xff6a71b7;
            for(int step=1;step<=18;step++){
                double t=step/18d;
                double px=x[child]+t*(x[i]-x[child]),py=y[child]+t*(y[i]-y[child])+bend*Math.sin(t*Math.PI);
                ink.line(prevX,prevY,px,py,1,line);prevX=px;prevY=py;
            }
            double t=(time+.29*i+.37*child)%1;
            double px=x[child]+t*(x[i]-x[child]),py=y[child]+t*(y[i]-y[child])+bend*Math.sin(t*Math.PI);
            ink.glow(px,py,6,0x8c4bfce7);ink.star(px,py,2.4,0xffbafff8);
        }
        for(int i=0;i<nodes.size();i++){
            int tint=i==0?0xffffd487:nodes.get(i).kind()==Kind.STOCK?0xff73ebdd:0xffb9adff;
            ink.glow(x[i],y[i],focus==i?25:19,0x66000000|(tint&0xffffff));
            ink.gem(x[i],y[i],15,15,0xff141933,0xff272153);
            ink.orbit(x[i],y[i],12,1,time+i,5.55,tint,focus==i?1.5:.75);
            ink.star(x[i]+Math.cos(time+i)*12,y[i]+Math.sin(time+i)*12,2.1,tint);
        }
        ink.submit();
        for(int i=0;i<nodes.size();i++)g.item(nodes.get(i).icon(),x[i]-8,y[i]-8);
        return hovered;
    }
}
