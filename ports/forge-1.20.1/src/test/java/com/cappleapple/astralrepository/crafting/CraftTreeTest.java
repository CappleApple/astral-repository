package com.cappleapple.astralrepository.crafting;

import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CraftTreeTest {
    private static CraftRecipe<String> craft(String output,long yield, String input,long count) {
        return new CraftRecipe<>(output,output,yield,"table",List.of(new CraftRecipe.Ingredient<>(List.of(input),count)),0,10);
    }

    @Test void splitStockAndBatchesKeepExactNetQuantities() {
        var plan=new CraftPlanner<>(List.of(craft("panel",16,"glass",6),craft("glass",1,"sand",1)))
                .planAdditional("panel",23,Map.of("glass",3L,"sand",9L,"panel",9L),Set.of("table"));
        var branches=CraftTree.summarize(plan,128);
        assertEquals(List.of("panel","glass","sand"),branches.stream().map(CraftTree.Branch::product).toList());
        assertEquals(List.of(0,1,2),branches.stream().map(CraftTree.Branch::depth).toList());
        assertEquals(32,branches.get(0).produced());
        assertEquals(9,branches.get(0).extra());
        assertEquals(3,branches.get(1).reserved());
        assertEquals(9,branches.get(1).produced());
        assertEquals(90,branches.get(1).ticks());
        assertEquals(9,branches.get(branches.size() - 1).reserved());
        assertEquals(2,CraftTree.summarize(plan,2).size());
    }

    @Test void repeatedSeedIsReservedOnceAndDoesNotInflateOutput(){
        var grow=new CraftRecipe<>("grow","seed",2,"mill",List.of(
                CraftRecipe.Ingredient.of("seed"),CraftRecipe.Ingredient.of("water")),0,20,1);
        var plan=new CraftPlanner<>(List.of(grow)).planAdditional("seed",5,Map.of("seed",5L,"water",3L),Set.of("mill"));
        var rows=CraftTree.summarize(plan,128);
        assertEquals(2,rows.size());
        assertEquals(6,rows.get(0).produced());
        assertEquals(1,rows.get(0).reserved());
        assertEquals(1,rows.get(0).extra());
        assertEquals(3,rows.get(rows.size() - 1).reserved());
    }

    @Test void sharedIngredientAppearsOnlyOnceAcrossSiblingBranches(){
        var output=new CraftRecipe<>("fence","fence",3,"table",List.of(
                new CraftRecipe.Ingredient<>(List.of("plank"),4),
                new CraftRecipe.Ingredient<>(List.of("stick"),2)),0,3);
        var plan=new CraftPlanner<>(List.of(output,craft("plank",4,"log",1),craft("stick",4,"plank",2)))
                .planAdditional("fence",8,Map.of("log",24L,"plank",2L),Set.of("table"));
        var rows=CraftTree.summarize(plan,128);
        assertEquals(4,rows.size());
        assertEquals(List.of("plank","stick"),rows.get(0).inputs());
        assertEquals(List.of("plank"),rows.stream().filter(b->b.product().equals("stick")).findFirst().orElseThrow().inputs());
        var planks=rows.stream().filter(b->b.product().equals("plank")).findFirst().orElseThrow();
        assertEquals(16,planks.produced());
        assertEquals(2,planks.reserved());
        assertEquals(2,planks.extra());
    }

    @Test void maximumRespectsSnapshotsAndBatchYields() throws Exception {
        var worker=new AsyncCraftPlanner<>(List.of(craft("panel",16,"glass",6)));
        Map<String,Long> stock=new HashMap<>(Map.of("glass",17L,"panel",300L));
        var preview=worker.preview("panel",1,true,stock,Set.of("table"));
        stock.clear();
        var result=preview.get(5,TimeUnit.SECONDS);
        assertEquals(32,result.plan().count());
        assertEquals(Map.of("glass",12L),result.plan().reservations());
        assertNull(worker.preview("panel",1,true,Map.of("glass",6L),Set.of()).get(5,TimeUnit.SECONDS).plan());
    }

    @Test void maximumNeverExceedsTheRequestLimit() throws Exception {
        var worker=new AsyncCraftPlanner<>(List.of(craft("panel",64,"glass",1)));
        var result=worker.preview("panel",1,true,Map.of("glass",1000L),Set.of("table")).get(5,TimeUnit.SECONDS);
        assertEquals(4096,result.plan().count());
        assertEquals(64,result.plan().nodes().size());
    }
}
