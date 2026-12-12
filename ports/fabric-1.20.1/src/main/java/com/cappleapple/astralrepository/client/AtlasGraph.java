package com.cappleapple.astralrepository.client;

import java.util.*;

/** Only actual loaded links participate. A site depends on a relay if all paths to the open Nexus use it. */
public final class AtlasGraph {
    private final List<List<Integer>> edges = new ArrayList<>();
    public AtlasGraph(int size,int[] pairs){
        for(int i=0;i<size;i++)edges.add(new ArrayList<>());
        for(int i=1;i<pairs.length;i+=2){
            int a=pairs[i-1],b=pairs[i];
            if(a>=0&&b>=0&&a<size&&b<size&&a!=b){edges.get(a).add(b);edges.get(b).add(a);}
        }
    }
    public int degree(int id){return edges.get(id).size();}
    private int[] parents(int skip){
        int[] p=new int[edges.size()];Arrays.fill(p,-1);
        if(p.length==0||skip==0)return p;
        var queue=new ArrayDeque<Integer>();queue.add(0);p[0]=0;
        while(!queue.isEmpty()){
            int v=queue.remove();
            for(int next:edges.get(v))if(p[next]<0&&next!=skip){p[next]=v;queue.add(next);}
        }
        return p;
    }
    public List<Integer> path(int target){
        int[] p=parents(-1);
        if(target<0||target>=p.length||p[target]<0)return List.of();
        var result=new ArrayList<Integer>();
        while(target!=0){result.add(target);target=p[target];}
        result.add(0);return com.cappleapple.astralrepository.platform.Backport.reverse(result);
    }
    public BitSet disconnected(int skip){
        var result=new BitSet();var before=parents(-1);var after=parents(skip);
        for(int i=0;i<before.length;i++)if(i!=skip&&before[i]>=0&&after[i]<0)result.set(i);
        return result;
    }
}
