package com.cappleapple.astralrepository.network;

import org.junit.jupiter.api.Test;
import com.cappleapple.astralrepository.client.AtlasGraph;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AtlasTest {
    @Test void relayPreviewKeepsAlternateRoutesAndOmitsPreviouslyUnreachableSites(){
        var graph=new AtlasGraph(7,new int[]{0,1,1,3,0,2,2,3,3,4,4,5});
        assertEquals(List.of(0,1,3,4,5),graph.path(5));
        assertTrue(graph.path(6).isEmpty());
        assertEquals(BitSet.valueOf(new long[]{48}),graph.disconnected(3));
        assertTrue(graph.disconnected(1).isEmpty());
    }
    @Test void ledgerKeepsGrossMovementsAndExpiresByTime(){
        var flow=new FlowLedger<String>();
        flow.record("ore",3,0);
        flow.record("ore",-2,3);
        flow.record("ore",5,100);
        assertArrayEquals(new long[]{8,2},flow.buckets("ore",100,60,1));
        assertArrayEquals(new long[]{480,120},flow.rates("ore",1180,60));
        assertArrayEquals(new long[]{5,0},flow.buckets("ore",1200,60,1));
        assertArrayEquals(new long[]{0,0},flow.rates("ore",6200,300));
        flow.record("ore",4,6200);
        assertArrayEquals(new long[]{4,0},flow.buckets("ore",6200,300,1));
    }
    @Test void entriesStayBounded(){
        var flow=new FlowLedger<Integer>();
        for(int i=0;i<1400;i++)flow.record(i,1,i);
        assertEquals(512,flow.recent().size());
        assertEquals(1399,flow.recent().getFirst());
        assertArrayEquals(new long[]{0,0},flow.rates(0,0,60));
    }
}
