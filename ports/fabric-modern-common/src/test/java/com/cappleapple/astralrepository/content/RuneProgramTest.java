package com.cappleapple.astralrepository.content;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RuneProgramTest {
    @Test void originalRunesNeedNoConditionOrMigration() {
        var program=RuneProgram.decode("");
        assertFalse(program.passive());
        assertTrue(program.accepts(List.of()));
        assertFalse(program.output().signal);
        assertFalse(program.output().display);
    }

    @Test void allRowsAndInversionStayIndependent() {
        var program=RuneProgram.decode("BOTH|0|STOCK,0,ABOVE,2000,0|LOCAL,1,ABOVE,500,0|STOCK,2,AT_LEAST,1000,1");
        assertTrue(program.accepts(List.of(2001L,501L,999L)));
        assertFalse(program.accepts(List.of(2000L,501L,999L)));
        assertFalse(program.accepts(List.of(2001L,500L,999L)));
        assertFalse(program.accepts(List.of(2001L,501L,1000L)));
        assertFalse(program.accepts(List.of(2001L,501L,-1L)),"No data is not a known shortage");
        assertFalse(program.accepts(List.of()));
        assertEquals(program,RuneProgram.decode(program.encode()));
    }

    @Test void anyCanCombineRedstoneAndNetworkConditions() {
        var program=RuneProgram.decode("NORMAL|1|POWER,0,ABOVE,0,0|FILL,0,AT_LEAST,90,0");
        assertFalse(program.passive());
        assertFalse(program.accepts(List.of(0L,89L)));
        assertTrue(program.accepts(List.of(1L,-1L)));
        assertTrue(program.accepts(List.of(0L,90L)));
    }

    @Test void validProgramsFitThePacketAndPresetBudget() {
        var row=new RuneProgram.Clause(RuneProgram.Metric.PROGRESS,63,RuneProgram.Comparison.AT_LEAST,Long.MAX_VALUE,true);
        for(var output:RuneProgram.Output.values()){
            var program=new RuneProgram(output,true,Collections.nCopies(4,row));
            assertTrue(program.encode().length()<256);
            assertEquals(program,RuneProgram.decode(program.encode()));
        }
    }

    @Test void rejectMalformedInputBeforeChangingPlacedRunes() {
        for(String invalid:List.of("POWER|0","DISPLAY|0|STOCK,64,EXACT,1,0","POWER|0|JOBS,0,BELOW,-3,0",
            "BOTH|1|LOCAL,0,EXACT,4,2","BOTH|1"+"|POWER,0,EXACT,4,1".repeat(5),"X".repeat(260))){
            assertThrows(IllegalArgumentException.class,()->RuneProgram.decode(invalid));
        }
    }
}
