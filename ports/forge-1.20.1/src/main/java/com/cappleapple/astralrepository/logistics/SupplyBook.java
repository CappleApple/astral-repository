package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.api.ItemKey;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.network.AnchorAddress;
import java.util.*;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;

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
            this.goal=com.cappleapple.astralrepository.platform.Backport.clamp(goal,1,4096);
            this.low=com.cappleapple.astralrepository.platform.Backport.clamp(low,1,this.goal);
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
            if(tag.contains("Nexus"))origin=AnchorAddress.load(tag.getCompound("Nexus")).position();
            if(tag.contains("Site"))site=AnchorAddress.load(tag.getCompound("Site")).position();
            if(tag.contains("Mode"))mode=Mode.valueOf(tag.getString("Mode"));
            crafting=tag.getBoolean("Craft");returns=tag.getBoolean("Return");
            signal=tag.getBoolean("Signal");armed=tag.getBoolean("Armed");
            lines.addAll(decode(tag.getList("Lines",Tag.TAG_COMPOUND),lookup,limit));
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
        b.stock.load(tag.getCompound("Stock"),lookup,18); b.personal.load(tag.getCompound("Personal"),lookup,36);
        b.builder.load(tag.getCompound("Builder"),lookup,9); b.dispatch.load(tag.getCompound("Dispatch"),lookup,18);
        for(int i=0;i<b.kits.size();i++)b.kits.get(i).addAll(decode(tag.getList("Kit"+i,Tag.TAG_COMPOUND),lookup,36));
        b.tint=com.cappleapple.astralrepository.platform.Backport.clamp(tag.getInt("Tint"),0,COLORS.length-1);
        return b;
    }
    static ListTag encode(List<Line> lines,HolderLookup.Provider lookup) {
        var out=new ListTag();
        for(Line l:lines) {
            CompoundTag tag=new CompoundTag();
            tag.put("Sample",l.key.sample().save(new CompoundTag()));
            tag.putInt("Low",l.low); tag.putInt("Goal",l.goal); tag.putInt("Slot",l.slot);
            tag.putInt("Left",l.remaining); tag.putBoolean("Filling",l.filling);
            out.add(tag);
        }
        return out;
    }
    static List<Line> decode(ListTag raw,HolderLookup.Provider lookup,int limit) {
        var lines=new ArrayList<Line>();
        for(int i=0;i<Math.min(limit,raw.size());i++) {
            var tag=raw.getCompound(i);
            var sample=ItemStack.of(tag.getCompound("Sample"));
            if(!acceptable(sample,lookup))continue;
            var l=new Line(new ItemKey(sample),tag.getInt("Low"),tag.getInt("Goal"),com.cappleapple.astralrepository.platform.Backport.clamp(tag.getInt("Slot"),-1,35));
            l.remaining=com.cappleapple.astralrepository.platform.Backport.clamp(tag.getInt("Left"),0,l.goal);
            l.filling=tag.getBoolean("Filling");
            lines.add(l);
        }
        return lines;
    }
    // Bound recursive custom data. A manifest can never contain another manifest.
    static boolean acceptable(ItemStack stack,HolderLookup.Provider lookup){
        return !stack.isEmpty() && !stack.is(AstralContent.ASTRAL_MANIFEST.get()) && stack.copyWithCount(1).save(new CompoundTag()).sizeInBytes()<=2048;
    }
    static List<Line> manifest(ItemStack stack,HolderLookup.Provider lookup){
        var data=com.cappleapple.astralrepository.platform.Backport.customData(stack);
        return decode(data.getList("ManifestLines",Tag.TAG_COMPOUND),lookup,18);
    }
    static void writeManifest(ItemStack stack,List<Line> lines,HolderLookup.Provider lookup){
        stack.getOrCreateTag().put("ManifestLines",encode(lines,lookup));
    }
}
