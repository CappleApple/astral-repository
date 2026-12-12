package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.crafting.NativeWorldOutputs;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

/** Retain protection across player logout and vanilla merges, without changing pickup or merge rules. */
public interface DropProvenance {
    boolean astral$hasThrower();
    static boolean protectedDrop(ItemEntity item) {
        return !(item instanceof DropProvenance provenance) || provenance.astral$hasThrower()
                || item.getTarget()!=null || item.getPersistentData().getBooleanOr("AstralPlayerDrop",false);
    }
    static void mark(ItemEntity item){item.getPersistentData().putBoolean("AstralPlayerDrop",true);}
    static void toss(ItemTossEvent event){if(!event.getEntity().level().isClientSide())mark(event.getEntity());}
    static void death(LivingDropsEvent event){
        if(event.getEntity() instanceof Player && !event.getEntity().level().isClientSide())event.getDrops().forEach(DropProvenance::mark);
    }
    static boolean eligible(ItemEntity drop){
        return drop.isAlive() && !drop.hasPickUpDelay() && !drop.getItem().isEmpty()
                && !protectedDrop(drop) && !NativeWorldOutputs.exclusivelyOwned(drop);
    }
}
