package com.cappleapple.astralrepository.content;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;

/** Exact RGB pixels and independent item transforms. No item stacks or flattened item artwork are stored. */
public final class RuneDesign {
    public static final int MAX_SIZE=128, MAX_ICONS=8;
    public record Icon(ResourceLocation item,float x,float y,float scale,float rotation) {
        public Icon {
            Objects.requireNonNull(item);
            if(!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(scale)||!Float.isFinite(rotation)) throw new IllegalArgumentException("Nonfinite icon transform");
            x=com.cappleapple.astralrepository.platform.Backport.clamp(x,0,MAX_SIZE);y=com.cappleapple.astralrepository.platform.Backport.clamp(y,0,MAX_SIZE);scale=com.cappleapple.astralrepository.platform.Backport.clamp(scale,1,MAX_SIZE);rotation=com.cappleapple.astralrepository.platform.Backport.clamp(rotation,-360,360);
        }
    }
    private String key;
    private int averagedResolution=-1,averagedColor;
    private final int size;
    private final int[] pixels;
    private final List<Icon> icons;
    public RuneDesign(int size,byte[] pixels,List<Icon> icons){this(size,decodeLegacy(pixels),icons);}
    public RuneDesign(int size,int[] pixels,List<Icon> icons){
        if(size<1||size>MAX_SIZE||pixels.length!=size*size||icons.size()>MAX_ICONS)throw new IllegalArgumentException("Invalid rune canvas");
        this.size=size;this.pixels=pixels.clone();for(int i=0;i<this.pixels.length;i++)this.pixels[i]=(this.pixels[i]>>>24)==0?0:0xff000000|this.pixels[i]&0xffffff;this.icons=List.copyOf(icons);
    }
    private static int[] decodeLegacy(byte[] pixels){int[] result=new int[pixels.length];for(int i=0;i<pixels.length;i++)result[i]=color(Byte.toUnsignedInt(pixels[i]));return result;}
    public int[] argbPixels(){return pixels.clone();}
    public int argb(int x,int y){return x<0||y<0||x>=size||y>=size?0:pixels[y*size+x];}
    public String key(){if(key==null)key=UUID.nameUUIDFromBytes(save().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();return key;}
    /** Average visible painted pixels, excluding transparency and artwork cropped by the server limit. */
    public int averageColor(int resolution){
        int n=Math.min(size,Math.max(1,resolution));if(averagedResolution==n)return averagedColor;
        long red=0,green=0,blue=0,count=0;
        for(int y=0;y<n;y++)for(int x=0;x<n;x++){int pixel=argb(x,y);if((pixel>>>24)==0)continue;red+=pixel>>16&255;green+=pixel>>8&255;blue+=pixel&255;count++;}
        averagedResolution=n;return averagedColor=count==0?0xA1AFFF:(int)(red/count)<<16|(int)(green/count)<<8|(int)(blue/count);
    }
    public int size(){return size;} public byte[] pixels(){byte[] result=new byte[pixels.length];for(int i=0;i<pixels.length;i++)result[i]=(byte)legacyIndex(pixels[i]);return result;} public List<Icon> icons(){return icons;}
    public int pixel(int x,int y){return legacyIndex(argb(x,y));}
    private static int legacyIndex(int argb){return (argb>>>24)==0?0:Math.max(1,(Math.round((argb>>16&255)*7f/255)<<5)|(Math.round((argb>>8&255)*7f/255)<<2)|Math.round((argb&255)*3f/255));}
    // Legacy RGB332 decoding keeps old instance presets and placed artwork readable.
    public static int color(int index){return index==0?0:0xff000000|((index>>5&7)*255/7)<<16|((index>>2&7)*255/7)<<8|(index&3)*255/3;}
    public static int index(int rgb){return Math.max(1,((rgb>>16&255)*7/255)<<5|((rgb>>8&255)*7/255)<<2|(rgb&255)*3/255);}
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putInt("Size",size);t.putIntArray("PixelsRGB",pixels);ListTag list=new ListTag();for(Icon i:icons){CompoundTag v=new CompoundTag();v.putString("Item",i.item.toString());v.putFloat("X",i.x);v.putFloat("Y",i.y);v.putFloat("Scale",i.scale);v.putFloat("Rotation",i.rotation);list.add(v);}t.put("Icons",list);return t;}
    public static RuneDesign load(CompoundTag t){int n=t.getInt("Size");List<Icon> icons=new ArrayList<>();ListTag list=t.getList("Icons",Tag.TAG_COMPOUND);if(list.size()>MAX_ICONS)throw new IllegalArgumentException("Too many icons");for(int k=0;k<list.size();k++){var v=list.getCompound(k);icons.add(new Icon(new ResourceLocation(v.getString("Item")),v.getFloat("X"),v.getFloat("Y"),v.getFloat("Scale"),v.getFloat("Rotation")));}return t.contains("PixelsRGB",Tag.TAG_INT_ARRAY)?new RuneDesign(n,t.getIntArray("PixelsRGB"),icons):new RuneDesign(n,t.getByteArray("Pixels"),icons);}
    /** Concentric crystal eye and signal trace on the same editable 32-pixel canvas. */
    public static RuneDesign stockkeeper(){
        int[] pixels=new int[32*32];
        for(int y=0;y<32;y++)for(int x=0;x<32;x++){
            int dx=Math.abs(x-15),dy=Math.abs(y-15);
            int edge=dx+dy;
            if(edge==14||edge==15)pixels[y*32+x]=0xffa482ff;
            if(edge>=12&&edge<=16&&Math.min(dx,dy)<=1)pixels[y*32+x]=0xffffdf82;
            // Stacked chevrons mark replenishment even when the floating display is hidden.
            for(int i=0;i<3;i++)if(dx<=7&&Math.abs(y-(7+5*i+dx/2))<=1)
                pixels[y*32+x]=i==0?0xffffedb7:i==1?0xff84f2df:0xff63a4fe;
        }
        return new RuneDesign(32,pixels,List.of());
    }
    public static RuneDesign instrument(boolean signal){
        int[] pixels=new int[32*32];
        int bright=signal?0xffffb269:0xff83f4e1,shade=signal?0xfffd566b:0xff9475ff;
        for(int y=0;y<32;y++)for(int x=0;x<32;x++){
            int dx=Math.abs(x-15),dy=Math.abs(y-15),r=dx*dx+dy*dy;
            int color=0;
            if(r>=146&&r<188&&dx>2&&dy>2)color=shade;
            if(dx+dy==14||dx+dy==15)color=bright;
            if(dx+dy>=11&&dx+dy<=16&&Math.min(dx,dy)<=1)color=0xffffeca9;
            if(!signal){
                if(dx+dy*2>=9&&dx+dy*2<=11)color=shade;
                if(r<=10)color=bright;
                if(dx==0&&dy<3)color=0xff443281;
                if(x==14&&y==14)color=0xffffffff;
            }else{
                int wave=switch(x){
                    case 11,12->13;case 13,14->9;case 15->15;
                    case 16,17->21;case 18,19->17;default->15;
                };
                if(dx<11&&Math.abs(y-wave)<=1)color=bright;
                if(x==15&&dy<=6||dx==3&&dy<=5&&(x<15)==(y<15))color=bright;
            }
            pixels[y*32+x]=color;
        }
        return new RuneDesign(32,pixels,List.of());
    }
    public static RuneDesign initial(RuneLayer.Mode mode){
        int n=32;byte[] pixels=new byte[n*n];String[] glyph=RuneGlyph.pixels(RuneGlyph.id(mode).getPath());byte color=(byte)index(switch(mode){case PUSH->0xffcc88;case PULL->0x88ddff;case FILTER->0xcc88ff;});
        for(int y=0;y<7;y++)for(int x=0;x<7;x++)if(glyph[y].charAt(x)=='#')for(int dy=0;dy<3;dy++)for(int dx=0;dx<3;dx++)pixels[(y*3+dy+5)*n+x*3+dx+5]=color;
        return new RuneDesign(n,pixels,List.of());
    }
    public static RuneDesign blocking(){
        int n=32;int[] pixels=new int[n*n];
        for(int y=5;y<27;y++)for(int x=5;x<27;x++)if(Math.abs(x-y)<=1||Math.abs(x+y-31)<=1)pixels[y*n+x]=0xffff3333;
        return new RuneDesign(n,pixels,List.of());
    }

}
