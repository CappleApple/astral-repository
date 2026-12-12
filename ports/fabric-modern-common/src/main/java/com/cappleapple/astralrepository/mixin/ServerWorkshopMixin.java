package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.platform.WorkshopData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Save pins, notifications and supply programs with the server player. */
@Mixin(ServerPlayer.class)
abstract class ServerWorkshopMixin implements WorkshopData {
    @Unique private CompoundTag astral$workshop=new CompoundTag();

    @Override public CompoundTag astral$workshopData() {
        return astral$workshop;
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void astral$save(ValueOutput output, CallbackInfo info) {
        if(!astral$workshop.isEmpty())output.store("AstralWorkshop",CompoundTag.CODEC,astral$workshop);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void astral$load(ValueInput input, CallbackInfo info) {
        astral$workshop=input.read("AstralWorkshop",CompoundTag.CODEC).orElseGet(CompoundTag::new);
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void astral$copyData(ServerPlayer previous, boolean keepAll, CallbackInfo info) {
        var old=WorkshopData.of(previous);
        if(keepAll)astral$workshop=old.copy();
        else if(old.contains(PERSISTED))astral$workshop.put(PERSISTED,old.getCompoundOrEmpty(PERSISTED).copy());
    }
}
