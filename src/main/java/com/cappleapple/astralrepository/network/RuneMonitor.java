package com.cappleapple.astralrepository.network;

import com.cappleapple.astralrepository.api.*;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.crafting.CraftingService;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;

/** Sample on the server thread only. Redstone lookups never scan storage or invoke a capability. */
public final class RuneMonitor {
    private static final Map<ServerLevel,Long2IntOpenHashMap> OUTPUTS=new WeakHashMap<>();
    private final Map<ServerLevel,Long2IntOpenHashMap> next=new IdentityHashMap<>();
    private final Map<AstralNetwork,Sample> samples=new IdentityHashMap<>();
    private final Map<AstralNetwork,Set<UUID>> previous=new WeakHashMap<>();
    private static final Direction[] FACES=Direction.values();

    public static boolean powered(ServerLevel level,BlockPos pos,Direction face) {
        if(!level.getServer().isSameThread())return false;
        var outputs=OUTPUTS.get(level);
        return outputs!=null && (outputs.get(pos.asLong()) & 1<<face.ordinal())!=0;
    }

    public static AstralNetwork covering(ServerLevel level,GlobalPos pos){
        var manager=NetworkManager.get(level.getServer());
        var direct=manager.networkAt(pos);
        if(direct!=null)return direct;
        var owner=manager.owner(pos);
        return owner==null?null:manager.networkAt(owner.address());
    }

    public static boolean mayManage(ServerLevel level, GlobalPos pos, UUID author){
        var network=covering(level,pos);
        return network==null || network.allows(author==null?new UUID(0,0):author,"manage");
    }

    /** A single network snapshot is shared by all visible and hidden rules for this sample. */
    private final class Sample {
        private final AstralNetwork network;
        private Map<ItemKey,Long> items;
        private List<ItemKey> recent;
        private Map<String,Long> byId;
        private final Map<ItemKey,long[]> rates=new HashMap<>();
        long stock(String id){
            if(byId==null){
                byId=new HashMap<>();
                stock().forEach((key,q)->byId.merge(key.id().toString(),q,NetworkInventoryIndex::saturatingAdd));
            }
            return byId.getOrDefault(id,0L);
        }
        long flow(FilterRules rule,int slot){
            if(recent==null)recent=network.recentFlow();
            long count=0;
            for(var key:recent)if(rule.matches(key.sample()))
                count=NetworkInventoryIndex.saturatingAdd(count,rates.computeIfAbsent(key,network::rates)[slot]);
            return count;
        }
        private Map<ResourceKey,Long> resources;
        private List<CraftingService.JobStatus> jobs;
        private Set<UUID> finished;
        private long pulse;
        private Long fill,free;
        long freeStations(){
            if(free==null)free=network.workstations().stream()
                .filter(network.crafting()::isProcessingPosition)
                .filter(p->!network.crafting().isProcessorAliasReserved(p)).count();
            return free;
        }
        Sample(AstralNetwork network){this.network=network;}
        Map<ItemKey,Long> stock(){return items==null?items=network.snapshot():items;}
        Map<ResourceKey,Long> fluid(){return resources==null?resources=network.resourceSnapshot():resources;}
        long fill(){
            if(fill==null){
                long max=network.capacity();
                double used=0;
                for(var entry:stock().entrySet()){
                    var unit=ContentHooks.capacityCostExact.apply(entry.getKey().sample());
                    used+=entry.getValue()*unit.numerator().doubleValue()/unit.denominator().doubleValue();
                }
                fill=max<=0?-1L:(long)Math.min(100,100*used/max);
            }
            return fill;
        }
        List<CraftingService.JobStatus> jobs(){
            if(jobs==null){
                jobs=network.crafting().statuses();finished=new HashSet<>();
                for(var job:jobs)if(job.state().equals("COMPLETE"))finished.add(job.id());
                var old=previous.put(network,finished);
                if(old!=null)pulse=finished.stream().filter(id->!old.contains(id)).count();
            }
            return jobs;
        }
    }

    private long value(RuneLayer layer,RuneProgram.Clause row,Sample sample,Supplier<Map<ResourceKey,Long>> local){
        var surface=layer.surface();
        var level=surface.getLevel();var pos=surface.getBlockPos();
        switch(row.metric()){
            case CLOCK:return Math.floorMod(level.getOverworldClockTime(),24000L);
            case POWER:{
                int highest=0;
                for(var side:FACES){
                    var neighbor=pos.relative(side);
                    if(level.hasChunkAt(neighbor))highest=Math.max(highest,level.getSignal(neighbor,side));
                }
                return highest;
            }
            case SIBLING:return surface.layers().stream().anyMatch(other->other!=layer&&other.signal())?1:0;
            default:break;
        }
        if(sample==null && row.metric()!=RuneProgram.Metric.LOCAL)return -1;
        if(row.metric().resource){
            var entries=layer.filter().entries();
            if(row.slot()>=entries.size())return -1;
            var entry=entries.get(row.slot());
            var selector=new FilterRules();
            selector.add(entry.kind(),entry.id(),false,entry.sample());
            boolean fluid=entry.kind()==FilterRules.Kind.FLUID||entry.kind()==FilterRules.Kind.FLUID_TAG;
            boolean hourly=row.metric()==RuneProgram.Metric.IN||row.metric()==RuneProgram.Metric.OUT;
            if(hourly)return fluid?-1:sample.flow(selector,row.metric()==RuneProgram.Metric.IN?0:1);
            if(row.metric()==RuneProgram.Metric.STOCK&&entry.kind()==FilterRules.Kind.ITEM)return sample.stock(entry.id());
            if(row.metric()==RuneProgram.Metric.STOCK&&entry.kind()==FilterRules.Kind.COMPONENTS&&!entry.sample().isEmpty())
                return sample.stock().getOrDefault(new ItemKey(entry.sample()),0L);
            Map<? extends ResourceKey,Long> stock=row.metric()==RuneProgram.Metric.LOCAL?local.get():fluid?sample.fluid():sample.stock();
            if(stock==null)return -1;
            long count=0;
            for(var e:stock.entrySet()){
                if(fluid?e.getKey() instanceof FluidKey key&&selector.matches(key.sample())
                    :e.getKey() instanceof ItemKey item&&selector.matches(item.sample())){
                    long quantity=e.getValue();
                    count=NetworkInventoryIndex.saturatingAdd(count,quantity);
                }
            }
            return count;
        }
        return switch(row.metric()){
            case FILL -> sample.fill();
            case JOBS -> sample.network.activeJobs();
            case MACHINES -> sample.freeStations();
            case STALLED -> sample.jobs().stream().filter(j->j.state().equals("MISSING")||j.state().equals("WAITING")).count();
            case FINISHED -> {sample.jobs();yield sample.pulse;}
            case PROGRESS -> sample.jobs().stream().filter(j->j.total()>0 && !Set.of("CANCELLED","FAILED","COMPLETE").contains(j.state()))
                    .mapToLong(j->100L*j.completed()/j.total()).findFirst().orElse(0);
            default -> -1;
        };
    }

    public void sample(RuneLayer layer,Supplier<Map<ResourceKey,Long>> local){
        var program=layer.program();
        if(program.clauses().isEmpty())return;
        var surface=layer.surface();
        boolean before=layer.operating();
        var level=surface.getLevel();
        try {
            var network=covering(level,surface.address().position());
            if(!layer.enabled()||!surface.enabled()||network!=null&&!network.allows(layer.author()==null?new UUID(0,0):layer.author(),"manage")){
                layer.observe(List.of(),false);
            }else{
                var sample=network==null?null:samples.computeIfAbsent(network,Sample::new);
                var values=program.clauses().stream().map(row->value(layer,row,sample,local)).toList();
                layer.observe(values,program.accepts(values));
                if(program.output()==RuneProgram.Output.STOCKKEEP && layer.gate() && sample!=null
                        && level.getServer().getTickCount()%20==0) restock(layer,sample);
                if(layer.signal()){
                    var map=next.computeIfAbsent(level,k->new Long2IntOpenHashMap());
                    var pos=surface.getBlockPos().asLong();
                    map.put(pos,map.get(pos)|1<<surface.facing().ordinal());
                }
            }
        } catch(RuntimeException failed){
            // A disappearing modded provider never turns into a zero-stock trigger.
            layer.observe(List.of(),false);
        }
        if(layer.mode()==RuneLayer.Mode.FILTER && before!=layer.operating())NetworkManager.runeRulesChanged(level,surface.getBlockPos());
    }

    private static void restock(RuneLayer layer,Sample sample){
        var network=sample.network;
        var rules=layer.filter();
        long goal=rules.target();
        if(goal<1||goal>4096||layer.author()==null||rules.entries().isEmpty()||rules.blacklist())return;
        var player=network.level().getServer().getPlayerList().getPlayer(layer.author());
        if(player==null||!network.allows(layer.author(),"craft")||network.nodes().stream().noneMatch(n->n.kind()==NodeKind.NEXUS))return;
        var entry=rules.entries().getFirst();
        if(entry.exclude()||entry.kind()!=FilterRules.Kind.ITEM && entry.kind()!=FilterRules.Kind.COMPONENTS)return;
        var stack=entry.kind()==FilterRules.Kind.COMPONENTS?entry.sample():net.minecraft.core.registries.BuiltInRegistries.ITEM
            .getValue(net.minecraft.resources.Identifier.parse(entry.id())).getDefaultInstance();
        if(stack.isEmpty()||!rules.matches(stack))return;
        var key=new ItemKey(stack);
        if(network.automationFloor(key)==Long.MAX_VALUE)return;
        long available=entry.kind()==FilterRules.Kind.ITEM?sample.stock(entry.id()):sample.stock().getOrDefault(key,0L);
        // Reread pending orders so two glyphs on one tick cannot order the same shortfall.
        long amount=goal-available;
        if(amount>0)amount-=network.crafting().pendingProducts().getOrDefault(key,0L);
        if(amount>0)network.crafting().request(player,stack,(int)amount);
    }

    /** Publish the complete new state before notifying adjacent blocks, including on rune removal. */
    public void finish(Iterable<ServerLevel> worlds) {
        samples.clear();
        for(var level:worlds) {
            var prior=OUTPUTS.get(level);var live=next.get(level);
            if(prior==null&&live==null)continue;
            if(live==null)OUTPUTS.remove(level);else OUTPUTS.put(level,live);
            if(prior!=null)prior.long2IntEntrySet().forEach(e->notifyChange(level,e.getLongKey(),e.getIntValue()^(live==null?0:live.get(e.getLongKey()))));
            if(live!=null)live.long2IntEntrySet().forEach(e->{
                if(prior==null||!prior.containsKey(e.getLongKey()))notifyChange(level,e.getLongKey(),e.getIntValue());
            });
        }
        next.clear();
    }

    private void notifyChange(ServerLevel level,long address,int changed) {
        if(changed==0)return;
        var pos=BlockPos.of(address);
        if(!level.hasChunkAt(pos))return;
        for(var side:FACES)if((changed & 1<<side.ordinal())!=0 && level.hasChunkAt(pos.relative(side)))
            level.neighborChanged(pos.relative(side),level.getBlockState(pos).getBlock(),null);
    }
}
