package com.cappleapple.astralrepository.platform;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Saved per player. Only the persisted section is copied after death. */
public interface WorkshopData {
    String PERSISTED="PlayerPersisted";
    CompoundTag astral$workshopData();

    static CompoundTag of(ServerPlayer player) {
        return ((WorkshopData)player).astral$workshopData();
    }
}
