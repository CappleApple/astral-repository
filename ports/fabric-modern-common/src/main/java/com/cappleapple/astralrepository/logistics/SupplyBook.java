package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.port.NbtCodecs;
import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.network.AnchorAddress;
import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Player-owned instructions. These contain only matching samples, never escrow. */
final class SupplyBook {
    static final int[] COLORS={0x68f9ef,0xb19aff,0xffc967,0xff89bc,0x81e686,0x77acff};
    enum Mode { IDLE, ONCE, MAINTAIN, PULSE, COLLECT, SORT, BALANCE, OVERFLOW, SWEEP }
    static final class Line {
        final ItemKey key;
        final int low,goal,slot;
        int remaining;
        boolean filling;
        Line(ItemKey key,int low,int goal,int slot) {
            this.key=key;
            this.goal=Math.clamp(goal,1,4096);
            this.low=Math.clamp(low,1,this.goal);
            this.slot=slot;
            remaining=this.goal;
        }
        Line copy(){return new Line(key,low,goal,slot);}
    }
    static final class Work {
        GlobalPos origin,site;
        final List<Line> lines=new ArrayList<>();
        Mode mode=Mode.IDLE;
        boolean crafting,returns,signal,armed;
        int cursor;
        Line next(){
            if(lines.isEmpty())return null;
            cursor=Math.floorMod(cursor,lines.size());
            return lines.get(cursor++);
        }
        void start(GlobalPos node,GlobalPos target,Mode type,List<Line> entries) {
            origin=node;
            site=target;
            mode=type;
            signal=false;
            armed=type!=Mode.PULSE;
            lines.clear();
            for(Line line:entries) lines.add(line.copy());
        }
        boolean here(GlobalPos pos){return pos.equals(origin);}
        boolean active(){return mode!=Mode.IDLE && origin!=null && !lines.isEmpty();}
        void togglePulse(boolean powered) {
            if(powered&&!signal&&!armed){
                for(Line line:lines){line.remaining=line.goal;line.filling=false;}
                armed=true;
            }
            signal=powered;
        }
        void finish() {
            if(lines.stream().allMatch(line->line.remaining==0)) {
                if(mode==Mode.PULSE)armed=false;
                else mode=Mode.IDLE;
            }
        }
        CompoundTag save(HolderLookup.Provider lookup) {
            var tag=new CompoundTag();
            if(origin!=null)tag.put("Nexus",new AnchorAddress(origin,null).save());
            if(site!=null)tag.put("Site",new AnchorAddress(site,null).save());
            tag.putString("Mode",mode.name());
            tag.putBoolean("Craft",crafting); tag.putBoolean("Return",returns);
            tag.putBoolean("Signal",signal); tag.putBoolean("Armed",armed);
            tag.put("Lines",encode(lines,lookup));
            return tag;
        }
        void load(CompoundTag tag,HolderLookup.Provider lookup,int limit) {
            if(tag.contains("Nexus"))origin=AnchorAddress.load(tag.getCompoundOrEmpty("Nexus")).position();
            if(tag.contains("Site"))site=AnchorAddress.load(tag.getCompoundOrEmpty("Site")).position();
            if(tag.contains("Mode"))mode=Mode.valueOf(tag.getStringOr("Mode",""));
            crafting=tag.getBooleanOr("Craft",false);returns=tag.getBooleanOr("Return",false);
            signal=tag.getBooleanOr("Signal",false);armed=tag.getBooleanOr("Armed",false);
            lines.addAll(decode(tag.getListOrEmpty("Lines"),lookup,limit));
        }
    }
    final Work stock=new Work(),personal=new Work(),builder=new Work(),dispatch=new Work();
    final List<List<Line>> kits=List.of(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    int tint;
    String status="";
    CompoundTag save(HolderLookup.Provider lookup) {
        var tag=new CompoundTag();
        tag.put("Stock",stock.save(lookup)); tag.put("Personal",personal.save(lookup));
        tag.put("Builder",builder.save(lookup)); tag.put("Dispatch",dispatch.save(lookup));
        for(int i=0;i<kits.size();i++)tag.put("Kit"+i,encode(kits.get(i),lookup));
        tag.putInt("Tint",tint);
        return tag;
    }
    static SupplyBook read(CompoundTag tag,HolderLookup.Provider lookup) {
        var b=new SupplyBook();
        b.stock.load(tag.getCompoundOrEmpty("Stock"),lookup,18); b.personal.load(tag.getCompoundOrEmpty("Personal"),lookup,36);
        b.builder.load(tag.getCompoundOrEmpty("Builder"),lookup,9); b.dispatch.load(tag.getCompoundOrEmpty("Dispatch"),lookup,18);
        for(int i=0;i<b.kits.size();i++)b.kits.get(i).addAll(decode(tag.getListOrEmpty("Kit"+i),lookup,36));
        b.tint=Math.clamp(tag.getIntOr("Tint",0),0,COLORS.length-1);
        return b;
    }
    static ListTag encode(List<Line> lines,HolderLookup.Provider lookup) {
        var out=new ListTag();
        for(Line l:lines) {
            CompoundTag tag=new CompoundTag();
            tag.put("Sample",NbtCodecs.save(l.key.sample(),lookup));
            tag.putInt("Low",l.low); tag.putInt("Goal",l.goal); tag.putInt("Slot",l.slot);
            tag.putInt("Left",l.remaining); tag.putBoolean("Filling",l.filling);
            out.add(tag);
        }
        return out;
    }
    static List<Line> decode(ListTag raw,HolderLookup.Provider lookup,int limit) {
        var lines=new ArrayList<Line>();
        for(int i=0;i<Math.min(limit,raw.size());i++) {
            var tag=raw.getCompoundOrEmpty(i);
            var sample=NbtCodecs.item(lookup,tag.getCompoundOrEmpty("Sample"));
            if(!acceptable(sample,lookup))continue;
            var l=new Line(new ItemKey(sample),tag.getIntOr("Low",0),tag.getIntOr("Goal",0),Math.clamp(tag.getIntOr("Slot",0),-1,35));
            l.remaining=Math.clamp(tag.getIntOr("Left",0),0,l.goal);
            l.filling=tag.getBooleanOr("Filling",false);
            lines.add(l);
        }
        return lines;
    }
    // Bound recursive custom data. A manifest can never contain another manifest.
    static boolean acceptable(ItemStack stack,HolderLookup.Provider lookup){
        return !stack.isEmpty() && !stack.is(AstralContent.ASTRAL_MANIFEST.get()) && NbtCodecs.save(stack.copyWithCount(1),lookup).sizeInBytes()<=2048;
    }
    static List<Line> manifest(ItemStack stack,HolderLookup.Provider lookup){
        var data=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        return decode(data.getListOrEmpty("ManifestLines"),lookup,18);
    }
    static void writeManifest(ItemStack stack,List<Line> lines,HolderLookup.Provider lookup){
        CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.put("ManifestLines",encode(lines,lookup)));
    }
}
