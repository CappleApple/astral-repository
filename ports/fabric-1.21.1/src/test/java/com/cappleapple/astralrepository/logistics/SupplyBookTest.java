package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.api.ItemKey;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.cappleapple.astralrepository.logistics.SupplyBook.*;

class SupplyBookTest {
    @BeforeAll static void bootstrap(){SharedConstants.tryDetectVersion();Bootstrap.bootStrap();}

    @Test void stockUsesHysteresisAndSubtractsPendingWork(){
        assertFalse(SupplyMath.needsStock(16,16,64,false));
        assertTrue(SupplyMath.needsStock(15,16,64,false));
        assertTrue(SupplyMath.needsStock(63,16,64,true));
        assertFalse(SupplyMath.needsStock(64,16,64,true));
        assertEquals(7,SupplyMath.shortfall(64,33,24));
        assertEquals(0,SupplyMath.shortfall(4096,1,Long.MAX_VALUE));
        assertEquals(0,SupplyMath.shortfall(4096,Long.MAX_VALUE,0));
    }
    @Test void balancingConvergesWithoutPingPong(){
        assertEquals(0,SupplyMath.balance(80,79,64));
        assertEquals(0,SupplyMath.balance(20,50,64));
        assertEquals(20,SupplyMath.balance(100,60,64));
        assertEquals(64,SupplyMath.balance(Long.MAX_VALUE,60,64));
    }
    @Test void overflowExcludesTheReceivingStore(){
        assertEquals(27,SupplyMath.overflow(105,14,64,64));
        assertEquals(0,SupplyMath.overflow(105,41,64,64));
        assertEquals(0,SupplyMath.overflow(12,20,4,64));
    }
    @Test void sustainedPulseDoesNotRestartAFinishedManifest(){
        var work=new Work();
        var pos=GlobalPos.of(Level.OVERWORLD,BlockPos.ZERO);
        Line sample=new Line(new ItemKey(new ItemStack(Items.COBBLESTONE)),1,128,-1);
        work.start(pos,pos,Mode.PULSE,List.of(sample));
        assertFalse(work.armed);
        work.togglePulse(true);
        assertTrue(work.armed);
        work.lines.getFirst().remaining=0;
        work.finish();
        assertFalse(work.armed);
        assertEquals(128,sample.remaining);
        work.togglePulse(true);
        assertFalse(work.armed);
        work.togglePulse(false);
        work.togglePulse(true);
        assertTrue(work.armed);
        assertEquals(128,work.lines.getFirst().remaining);
    }
    @Test void singleShipmentFinishesOnlyAfterEveryLine(){
        var work=new Work();
        var first=new Line(new ItemKey(new ItemStack(Items.COBBLESTONE)),1,33,-1);
        var second=new Line(new ItemKey(new ItemStack(Items.TORCH)),1,16,-1);
        var pos=GlobalPos.of(Level.OVERWORLD,BlockPos.ZERO);
        work.start(pos,null,Mode.ONCE,List.of(first,second));
        work.next().remaining=0;
        work.finish();
        assertTrue(work.active());
        work.next().remaining=0;
        work.finish();
        assertFalse(work.active());
        assertEquals(33,first.remaining);
        assertEquals(16,second.remaining);
    }
}
