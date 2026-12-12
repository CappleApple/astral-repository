package com.cappleapple.astralrepository.network;

import java.util.*;

/** Confirmed item movements. Discovery, reconciliation and cosmetic flights never count. */
public final class FlowLedger<K> {
    private static final int HISTORY = 300;
    private static final int LIMIT = 512;
    private final Map<K,Window> windows = new LinkedHashMap<>();
    private static final class Window {
        final int[] stamps=new int[HISTORY];
        final long[] incoming=new long[HISTORY], outgoing=new long[HISTORY];
        final int start;
        Window(int second){start=second;Arrays.fill(stamps,Integer.MIN_VALUE);}
    }
    public void record(K key,long delta,int tick){
        if(delta==0)return;
        int second=Math.floorDiv(tick,20), slot=Math.floorMod(second,HISTORY);
        Window data=windows.remove(key);
        if(data==null)data=new Window(second);
        windows.put(key,data);
        if(windows.size()>LIMIT)windows.remove(windows.keySet().iterator().next());
        if(data.stamps[slot]!=second){
            data.stamps[slot]=second;
            data.incoming[slot]=data.outgoing[slot]=0;
        }
        long[] series=delta>0?data.incoming:data.outgoing;
        series[slot]=NetworkInventoryIndex.saturatingAdd(series[slot],delta==Long.MIN_VALUE?Long.MAX_VALUE:Math.abs(delta));
    }
    public List<K> recent(){return com.cappleapple.astralrepository.platform.Backport.reverse(List.copyOf(windows.keySet()));}
    public long[] rates(K key,int tick,int seconds){
        long[] values=buckets(key,tick,seconds,1);
        Window data=windows.get(key);
        if(data==null)return values;
        int duration=com.cappleapple.astralrepository.platform.Backport.clamp(Math.floorDiv(tick,20)-data.start+1,1,com.cappleapple.astralrepository.platform.Backport.clamp(seconds,1,HISTORY));
        for(int i=0;i<2;i++)values[i]=Math.round(values[i]*3600.0/duration);
        return values;
    }
    /** Alternating inbound and outbound buckets, oldest first. */
    public long[] buckets(K key,int tick,int seconds,int count){
        seconds=com.cappleapple.astralrepository.platform.Backport.clamp(seconds,1,HISTORY);
        count=com.cappleapple.astralrepository.platform.Backport.clamp(count,1,seconds);
        long[] totals=new long[count*2];
        var data=windows.get(key);
        if(data==null)return totals;
        int first=Math.floorDiv(tick,20)-seconds+1;
        for(int i=0;i<seconds;i++){
            int slot=Math.floorMod(first+i,HISTORY);
            if(data.stamps[slot]!=first+i)continue;
            int p=2*(i*count/seconds);
            totals[p]=NetworkInventoryIndex.saturatingAdd(totals[p],data.incoming[slot]);
            totals[p+1]=NetworkInventoryIndex.saturatingAdd(totals[p+1],data.outgoing[slot]);
        }
        return totals;
    }
}
