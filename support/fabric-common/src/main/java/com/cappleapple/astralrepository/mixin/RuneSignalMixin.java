package com.cappleapple.astralrepository.mixin;

import com.cappleapple.astralrepository.network.RuneMonitor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Add weak power only on emitting faces. Vanilla output on every other face is preserved. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class RuneSignalMixin {
    @Inject(method="getSignal",at=@At("RETURN"),cancellable=true)
    private void astral$runeOutput(BlockGetter world, BlockPos pos, Direction towardSource, CallbackInfoReturnable<Integer> result) {
        if(world instanceof ServerLevel level && RuneMonitor.powered(level,pos,towardSource.getOpposite())) result.setReturnValue(15);
    }
}
