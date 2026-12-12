package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.client.CraftDeskScreen;
import com.cappleapple.astralrepository.client.NexusScreen;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.menu.NexusMenu;
import com.cappleapple.astralrepository.network.CraftDeskPackets.Kind;
import com.cappleapple.astralrepository.network.NetworkManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;

/** Integrated client exercise running over the live Nexus in the disposable workshop. */
public final class CraftGallerySmoke {
    private static final Path OUT=Path.of("../build/client-smoke/atlas");
    private static final BlockPos ROOT=new BlockPos(1,-59,0);
    private static CompletableFuture<Void> fixture;
    private static int phase,ticks,readyFrames;
    private static NexusScreen original;
    private static int branches;
    private static BlockPos barrelPos;
    private CraftGallerySmoke(){}
    public static boolean tick() throws Exception {
        var mc=Minecraft.getInstance();
        if(++ticks>800)throw new AssertionError("Craft gallery stalled at "+phase+" on "+mc.screen);
        if(phase==0 && mc.screen instanceof NexusScreen screen){
            Files.createDirectories(OUT);
            original=screen;
            var server=mc.getSingleplayerServer();
            fixture=CompletableFuture.runAsync(()->prepare(server.getPlayerList().getPlayers().getFirst()),server);
            advance();
        }else if(phase==1 && fixture.isDone() && ticks>40 && mc.screen==original){
            fixture.join();
            if(original.getMenu().entries.stream().noneMatch(e->e.stack().is(Items.OAK_FENCE)&&e.craftable()))return false;
            CraftDeskScreen.open(original,new ItemStack(Items.OAK_FENCE),8,0);
            advance();
        }else if(phase==2 && mc.screen instanceof CraftDeskScreen desk && desk.ready() && ++readyFrames>10){
            var page=desk.displayedPage();
            shot(mc,"craft-plan.png");
            check(page.amount()==8 && page.ticks()>0,"Expected real eight-item plan, got "+page);
            check(page.rows().stream().anyMatch(r->r.icon().is(Items.OAK_FENCE)&&r.extra()==1),"Expected fence batch surplus");
            check(page.rows().stream().anyMatch(r->r.kind()==Kind.STOCK&&r.icon().is(Items.OAK_LOG)),"Missing log reservation");
            check(page.rows().stream().anyMatch(r->r.kind()==Kind.PROCESS&&r.icon().is(Items.STICK)),"Missing stick branch");
            branches=page.rows().size();
            int width=Math.min(desk.width-8,450), top=(desk.height-(Math.clamp((desk.height-124)/26,3,10)*26+116))/2;
            check(desk.mouseClicked((desk.width+width)/2-120,top+12,0),"Library tab missed");
            advance();
        }else if(phase==3 && mc.screen instanceof CraftDeskScreen desk && desk.ready() && ++readyFrames>10){
            var page=desk.displayedPage();
            shot(mc,"astral-library.png");
            check(page.rows().stream().anyMatch(r->r.icon().is(Items.OAK_FENCE)&&r.detail().contains("Timber")),"No physical shelf data: "+page);
            check(page.rows().stream().anyMatch(r->r.kind()==Kind.DUPLICATE&&r.icon().is(Items.CHEST)),"No duplicate marker");
            desk.onClose();advance();
        }else if(phase==4 && ticks>5){
            var server=mc.getSingleplayerServer();
            fixture=CompletableFuture.runAsync(()->{
                var player=server.getPlayerList().getPlayers().getFirst();
                var face=RuneSurfaces.getOrCreate(player.serverLevel(),barrelPos,net.minecraft.core.Direction.SOUTH);
                for(int i=0;i<2;i++){
                    var layer=face.addLayer(RuneGlyph.id(RuneLayer.Mode.PUSH),RuneLayer.Mode.PUSH);
                    layer.preset(RunePreset.stockkeeper(player.registryAccess()),player.registryAccess());
                    layer.author(player.getUUID());
                    layer.filter().clearPredicates();
                    layer.filter().add(FilterRules.Kind.ITEM,"minecraft:oak_fence",false,ItemStack.EMPTY);
                    layer.filter().setTarget(8);
                    layer.changed();
                }
            },server);
            advance();
        }else if(phase==5 && fixture.isDone() && ticks>35){
            fixture.join();
            var server=mc.getSingleplayerServer();
            fixture=CompletableFuture.runAsync(()->{
                var level=server.getPlayerList().getPlayers().getFirst().serverLevel();
                var network=NetworkManager.get(server).networkAt(net.minecraft.core.GlobalPos.of(level.dimension(),ROOT));
                var orders=network.crafting().statuses().stream().filter(j->j.target().is(Items.OAK_FENCE)).toList();
                check(orders.size()==1&&orders.getFirst().count()==8,"Stock glyphs must share one order for 8 fences: "+orders);
                for(var layer:RuneSurfaces.get(level,barrelPos,net.minecraft.core.Direction.SOUTH).layers())layer.program(RuneProgram.NONE);
            },server);
            advance();
        }else if(phase==6 && fixture.isDone()){
            fixture.join();
            check(mc.screen==original&&mc.player.containerMenu==original.getMenu(),"Lost the original Nexus menu");
            check(!mc.mouseHandler.isMouseGrabbed()&&mc.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER)==0,
                    "Muted, uncaptured client required");
            Files.writeString(OUT.resolve("craft-result.txt"),"PASS: server-backed plan for 8 oak fences, 1 surplus, "+branches
                    +" product rows including logs and sticks, physical library with duplicate chest tomes, two stock runes issued one order for 8 fences, Nexus restored.\n");
            return true;
        }
        return false;
    }
    private static void prepare(ServerPlayer player){
        check(player.containerMenu instanceof NexusMenu,"A live Nexus is required");
        var world=player.serverLevel();
        var positions=new ArrayList<BlockPos>();
        for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
            var pos=ROOT.offset(x,1,z);
            if(world.isEmptyBlock(pos))positions.add(pos);
        }
        check(positions.size()>=3,"No shelf space around Nexus");
        var table=positions.get(0);var shelf=positions.get(1);var barrel=positions.get(2);barrelPos=barrel;
        world.setBlockAndUpdate(table,Blocks.CRAFTING_TABLE.defaultBlockState());
        world.setBlockAndUpdate(shelf,Blocks.CHISELED_BOOKSHELF.defaultBlockState());
        world.setBlockAndUpdate(barrel,Blocks.BARREL.defaultBlockState());
        var supply=(Container)world.getBlockEntity(barrel);
        supply.setItem(0,new ItemStack(Items.OAK_LOG,24));
        supply.setItem(1,new ItemStack(Items.OAK_PLANKS,2));
        Item[] products={Items.OAK_FENCE,Items.LADDER,Items.CHEST,Items.CHEST,Items.BARREL,Items.OAK_DOOR};
        for(int i=0;i<products.length;i++){
            var tome=new ItemStack(AstralContent.RECIPE_TOME.get());
            var data=new CompoundTag();
            var id=BuiltInRegistries.ITEM.getKey(products[i]).toString();
            data.put("Output",new ItemStack(products[i]).save(player.registryAccess()));
            data.putString("Recipe",id);data.putString("OutputId",id);
            data.putString("Collection",i==2||i==3||i==4?"Storage":"Timber");
            data.putBoolean("PreferRecipe",i==0);
            tome.set(DataComponents.CUSTOM_DATA,CustomData.of(data));
            ((Container)world.getBlockEntity(shelf)).setItem(i,tome);
        }
        NetworkManager.changed(world,table);NetworkManager.changed(world,shelf);NetworkManager.changed(world,barrel);
    }
    private static void advance(){phase++;ticks=0;readyFrames=0;}
    private static void shot(Minecraft mc,String name)throws Exception{
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(OUT.resolve(name));}
    }
    private static void check(boolean okay,String detail){if(!okay)throw new AssertionError(detail);}
}
