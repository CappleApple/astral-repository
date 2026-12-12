package com.cappleapple.astralrepository.content;

import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/** An immutable saved snapshot; placed layers receive their own filter and design values. */
public record RunePreset(UUID id,String name,RuneLayer.Mode mode,RuneDesign design,CompoundTag filter,int priority,boolean enabled,RuneCadence cadence,RuneProgram program) {
    public RunePreset(UUID id,String name,RuneLayer.Mode mode,RuneDesign design,CompoundTag filter,int priority,boolean enabled,RuneCadence cadence){this(id,name,mode,design,filter,priority,enabled,cadence,RuneProgram.NONE);}
    public RunePreset(UUID id,String name,RuneLayer.Mode mode,RuneDesign design,CompoundTag filter,int priority,boolean enabled){this(id,name,mode,design,filter,priority,enabled,RuneCadence.DEFAULT);}
    public RunePreset { Objects.requireNonNull(program);Objects.requireNonNull(cadence);Objects.requireNonNull(id);Objects.requireNonNull(mode);Objects.requireNonNull(design);name=name.strip();if(name.isEmpty())name="Rune";if(name.length()>32)name=name.substring(0,32);filter=filter.copy();try{var bytes=new java.io.ByteArrayOutputStream();var bounded=new CompoundTag();bounded.put("Filter",filter);bounded.put("Design",design.save());net.minecraft.nbt.NbtIo.write(bounded,new java.io.DataOutputStream(bytes));if(bytes.size()>95000)throw new IllegalArgumentException("Preset exceeds storage budget");}catch(java.io.IOException impossible){throw new IllegalArgumentException(impossible);}priority=Math.clamp(priority,-999,999); }
    @Override public CompoundTag filter(){return filter.copy();}
    public CompoundTag save(){CompoundTag t=new CompoundTag();t.putString("Program",program.encode());t.put("Cadence",cadence.save());t.store("Id",net.minecraft.core.UUIDUtil.CODEC,id);t.putString("Name",name);t.putString("Mode",mode.name());t.put("Design",design.save());t.put("Filter",filter.copy());t.putInt("Priority",priority);t.putBoolean("Enabled",enabled);return t;}
    public static RunePreset load(CompoundTag t,HolderLookup.Provider registries){FilterRules rules=new FilterRules();rules.load(t.getCompoundOrEmpty("Filter"),registries);return new RunePreset(t.read("Id",net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),t.getStringOr("Name",""),RuneLayer.Mode.valueOf(t.getStringOr("Mode","")),RuneDesign.load(t.getCompoundOrEmpty("Design")),rules.save(registries),t.getIntOr("Priority",0),!t.contains("Enabled")||t.getBooleanOr("Enabled",false),RuneCadence.load(t.getCompoundOrEmpty("Cadence")),RuneProgram.decode(t.getStringOr("Program","")));}
    public static RunePreset initial(RuneLayer.Mode mode){return new RunePreset(UUID.randomUUID(),mode.title(),mode,RuneDesign.initial(mode),new CompoundTag(),0,true);}
    public static RunePreset instrument(boolean signal, HolderLookup.Provider registries){
        var filter=new FilterRules();
        filter.add(FilterRules.Kind.ITEM,"minecraft:iron_ingot",false,net.minecraft.world.item.ItemStack.EMPTY);
        var stock=new RuneProgram.Clause(RuneProgram.Metric.LOCAL,0,RuneProgram.Comparison.AT_LEAST,64,false);
        var program=new RuneProgram(signal?RuneProgram.Output.POWER:RuneProgram.Output.DISPLAY,false,List.of(stock));
        String id=signal?"signal":"projection";
        return new RunePreset(UUID.nameUUIDFromBytes(("astral_repository:"+id).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            signal?"Signal Rune":"Projection Rune",RuneLayer.Mode.PUSH,RuneDesign.instrument(signal),
            filter.save(registries),0,true,RuneCadence.DEFAULT,program);
    }
    public static RunePreset stockkeeper(HolderLookup.Provider registries){
        var filter=new FilterRules();
        filter.add(FilterRules.Kind.ITEM,"minecraft:torch",false,net.minecraft.world.item.ItemStack.EMPTY);
        filter.setTarget(64);
        var stock=new RuneProgram.Clause(RuneProgram.Metric.STOCK,0,RuneProgram.Comparison.BELOW,16,false);
        return new RunePreset(UUID.nameUUIDFromBytes("astral_repository:stockkeeper".getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            "Stockkeeping Rune",RuneLayer.Mode.PUSH,RuneDesign.stockkeeper(),filter.save(registries),0,true,
            RuneCadence.DEFAULT,new RuneProgram(RuneProgram.Output.STOCKKEEP,false,List.of(stock)));
    }
    public static RunePreset blocking(){
        CompoundTag filter=new CompoundTag();filter.putBoolean("EmptyWhitelist",true);
        return new RunePreset(UUID.nameUUIDFromBytes("astral_repository:blocking".getBytes(java.nio.charset.StandardCharsets.UTF_8)),"Blocking Rune",RuneLayer.Mode.FILTER,RuneDesign.blocking(),filter,0,true);
    }

}
