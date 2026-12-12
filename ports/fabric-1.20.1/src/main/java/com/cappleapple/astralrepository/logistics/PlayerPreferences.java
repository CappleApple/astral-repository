package com.cappleapple.astralrepository.logistics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Player-owned settings survive logout and are copied on respawn. */
public interface PlayerPreferences {
    CompoundTag astral$preferences();

    static CompoundTag data(ServerPlayer player) {
        return ((PlayerPreferences)player).astral$preferences();
    }
}
