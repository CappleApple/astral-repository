package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.crafting.NativeWorldOutputs;
import net.minecraft.world.entity.item.ItemEntity;

/** Retain protection across player logout and vanilla merges, without changing pickup or merge rules. */
public interface DropProvenance {
    boolean astral$hasThrower();
    void astral$markPlayerDrop();

    static boolean protectedDrop(ItemEntity item) {
        return !(item instanceof DropProvenance provenance) || provenance.astral$hasThrower();
    }
    static void mark(ItemEntity item) {
        if (item instanceof DropProvenance provenance) provenance.astral$markPlayerDrop();
    }
    static boolean eligible(ItemEntity drop){
        return drop.isAlive() && !drop.hasPickUpDelay() && !drop.getItem().isEmpty()
                && !protectedDrop(drop) && !NativeWorldOutputs.exclusivelyOwned(drop);
    }
}
