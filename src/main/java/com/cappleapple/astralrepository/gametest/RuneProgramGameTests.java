package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.*;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("astral_repository")
@PrefixGameTestTemplate(false)
public final class RuneProgramGameTests {
    private static RuneLayer place(GameTestHelper h,BlockPos pos,Direction side) {
        h.setBlock(pos,Blocks.BARREL);
        var face=RuneSurfaces.getOrCreate(h.getLevel(),h.absolutePos(pos),side);
        var glyph=face.addLayer(RuneGlyph.id(RuneLayer.Mode.PUSH),RuneLayer.Mode.PUSH);
        glyph.filter().add(FilterRules.Kind.ITEM,"minecraft:iron_ingot",false,ItemStack.EMPTY);
        return glyph;
    }
    @GameTest(templateNamespace="astral_repository",template="empty_workshop",batch="rune_program")
    public static void signalDrivesOneAdjacentLampAndReleasesOnRemoval(GameTestHelper h){
        var pos=new BlockPos(4,3,4);var host=h.absolutePos(pos);
        var glyph=place(h,pos,Direction.SOUTH);
        h.setBlock(pos.south(),Blocks.REDSTONE_LAMP);
        h.setBlock(pos.north(),Blocks.REDSTONE_LAMP);
        var barrel=(BarrelBlockEntity)h.getBlockEntity(pos);
        barrel.setItem(0,new ItemStack(Items.IRON_INGOT,8));
        glyph.program(RuneProgram.decode("BOTH|0|LOCAL,0,AT_LEAST,8,0"));
        h.startSequence().thenWaitUntil(()->{
            h.assertTrue(h.getLevel().getBlockState(host.south()).getValue(RedstoneLampBlock.LIT),"Inscribed face must power lamp");
            h.assertTrue(!h.getLevel().getBlockState(host.north()).getValue(RedstoneLampBlock.LIT),"Inactive face must remain unpowered");
            var sample=RunePackets.snapshot(glyph.surface(),glyph);
            h.assertTrue(sample.signal() && sample.display().getFirst().value()==8,"Projection and output must use the same reading");
            h.assertTrue(!glyph.operating() && barrel.getItem(0).getCount()==8,"A projection is passive");
        }).thenExecute(()->RuneSurfaces.remove(h.getLevel(),host,Direction.SOUTH))
        .thenWaitUntil(()->h.assertTrue(!h.getLevel().getBlockState(host.south()).getValue(RedstoneLampBlock.LIT),"Removed output must release lamp"))
        .thenSucceed();
    }

    @GameTest(templateNamespace="astral_repository",template="empty_workshop",batch="rune_program")
    public static void copyRetainsIndependentIdentityAndConditionPersistence(GameTestHelper h){
        var source=place(h,new BlockPos(3,2,3),Direction.UP);var dest=place(h,new BlockPos(6,2,3),Direction.UP);
        var registries=h.getLevel().registryAccess();var id=dest.id();
        var program=RuneProgram.decode("NORMAL|0|LOCAL,0,BELOW,64,0|POWER,0,EXACT,0,1");
        source.program(program);source.author(UUID.randomUUID());
        var target=new RuneLayer.Target(source.surface().address().position(),Direction.NORTH);
        dest.surface().toggleTarget(id,target.position(),target.face());
        var preset=new RunePreset(UUID.randomUUID(),"Iron",source.mode(),source.design(),source.filter().save(registries),10,true,source.cadence(),program);
        var loaded=RunePreset.load(preset.save(),registries);
        dest.paste(loaded,null,registries);
        h.assertTrue(id.equals(dest.id())&&dest.targets().equals(List.of(target)),"Plain paste preserves destination links and id");
        dest.paste(loaded,List.of(),registries);
        h.assertTrue(dest.targets().isEmpty()&&dest.program().equals(program),"Linked paste replaces all targets");
        var copy=RuneSurface.load(h.getLevel().getServer(),source.surface().save(registries),registries).get(source.id());
        h.assertTrue(copy.author().equals(source.author())&&copy.program().equals(program)&&!copy.operating(),"A restored rule waits for a fresh sample");
        h.succeed();
    }
}
