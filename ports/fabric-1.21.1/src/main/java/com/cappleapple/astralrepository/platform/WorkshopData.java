package com.cappleapple.astralrepository.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Personal pins and supplies, stored with the player and copied on respawn. */
public interface WorkshopData {
    CompoundTag astral$workshop();
    static CompoundTag get(Player player){return ((WorkshopData)player).astral$workshop();}
}
