package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.client.*;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.*;
import java.nio.file.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;

/** Final scene of the atlas smoke. Uses real filter, logic, redstone, and rendering paths. */
public final class RuneGallerySmoke {
    private static final BlockPos CENTER=new BlockPos(14,-58,13);
    private static final Path OUT=Path.of("../build/client-smoke/atlas");
    private static int phase,ticks;
    private static boolean oldHud;
    private static volatile Throwable error;
    private static volatile boolean done;
    private static void server(Consumer<ServerPlayer> action){
        var server=Minecraft.getInstance().getSingleplayerServer();
        server.execute(()->{try{action.accept(server.getPlayerList().getPlayers().getFirst());}catch(Throwable ex){error=ex;}});
    }
    private static void scene(ServerPlayer p){
        p.closeContainer();var level=p.serverLevel();
        p.getInventory().selected=1;
        p.connection.teleport(14.5,-59,16.45,180,0);
        for(int x=-5;x<=5;x++)for(int y=-2;y<=4;y++){
            var tile=Math.abs(x)==2?Blocks.POLISHED_BASALT:y==0?Blocks.AMETHYST_BLOCK:Blocks.DEEPSLATE_TILES;
            if(y==2||y==-2)tile=Blocks.CHISELED_DEEPSLATE;
            level.setBlockAndUpdate(CENTER.offset(x,y,0),tile.defaultBlockState());
        }
        for(int sign:new int[]{-1,1}){
            level.setBlockAndUpdate(CENTER.offset(sign*2,-1,1),Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
            level.setBlockAndUpdate(CENTER.offset(sign*2,0,1),Blocks.SOUL_LANTERN.defaultBlockState());
        }
        for(int i=0;i<3;i++){
            var pos=CENTER.offset(i-1,0,0);
            level.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.SOUTH));
            var barrel=(BarrelBlockEntity)level.getBlockEntity(pos);
            var face=RuneSurfaces.getOrCreate(level,pos,Direction.SOUTH);
            var glyph=face.addLayer(RuneGlyph.id(RuneLayer.Mode.PUSH),RuneLayer.Mode.PUSH);
            var item=i==0?Items.GOLD_INGOT:i==1?Items.DIAMOND:Items.AMETHYST_SHARD;
            barrel.setItem(0,new ItemStack(item,i==0?21:i==1?48:32));
            glyph.author(p.getUUID());
            glyph.filter().add(FilterRules.Kind.ITEM,net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(),false,ItemStack.EMPTY);
            glyph.program(RuneProgram.decode(i==1?"BOTH|0|LOCAL,0,AT_LEAST,32,0|POWER,0,ABOVE,0,1":"DISPLAY|0|LOCAL,0,AT_LEAST,64,0"));
        }
    }
    private static void shot(String name)throws Exception {
        Files.createDirectories(OUT);
        try(var pixels=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){pixels.writeToFile(OUT.resolve(name+".png"));}
    }
    private static void advance(){phase++;ticks=0;}
    public static boolean tick() throws Exception {
        if(error!=null)throw new AssertionError(error);
        if(++ticks>350)throw new AssertionError("Rune gallery phase "+phase);
        var mc=Minecraft.getInstance();
        if(phase==0){
            oldHud=mc.options.hideGui;mc.options.hideGui=true;
            server(RuneGallerySmoke::scene);advance();
        }else if(phase==1 && ticks>50 && mc.screen==null && RuneRenderer.renderedGlyphs()>=3){
            shot("rune-projection");mc.options.hideGui=oldHud;
            server(p->{
                var face=RuneSurfaces.get(p.serverLevel(),CENTER,Direction.SOUTH);
                var glyph=face.layers().getFirst();
                if(glyph.readings().isEmpty()||glyph.readings().getFirst()!=48L||!glyph.signal()
                    ||p.serverLevel().getSignal(CENTER,Direction.NORTH)!=15)throw new AssertionError("Projection or signal not live "+glyph.readings());
                RuneSettingsPackets.open(p,face,glyph);
            });advance();
        }else if(phase==2&&ticks>10&&mc.screen instanceof RuneSettingsScreen screen&&screen.currentPage().program().passive()){
            shot("rune-editor");screen.openLogic();advance();
        }else if(phase==3&&ticks>10&&mc.screen instanceof RuneSettingsScreen screen){
            shot("rune-logic");
            screen.mouseClicked((screen.width-304)/2+232,(screen.height-222)/2+199,0);
            advance();
        }else if(phase==4&&ticks>12&&mc.screen instanceof RuneSettingsScreen screen&&!screen.pendingChanges()){
            screen.openCatalogue();screen.charTyped('#',0);advance();
        }else if(phase==5&&ticks>10&&mc.screen instanceof RuneSettingsScreen screen){
            shot("rune-catalogue");
            screen.keyPressed(256,0,0);screen.onClose();advance();
        }else if(phase==6&&ticks>10&&mc.screen==null){
            server(p->{
                var barrel=(BarrelBlockEntity)p.serverLevel().getBlockEntity(CENTER);
                barrel.setItem(0,new ItemStack(Items.DIAMOND,12));barrel.setChanged();
            });advance();
        }else if(phase==7&&ticks>25){
            server(p->{
                var glyph=RuneSurfaces.get(p.serverLevel(),CENTER,Direction.SOUTH).layers().getFirst();
                if(glyph.readings().getFirst()!=12L||glyph.signal()||p.serverLevel().getSignal(CENTER,Direction.NORTH)!=0)
                    throw new AssertionError("Signal did not turn off after withdrawal "+glyph.readings());
                done=true;
            });advance();
        }else if(phase==8&&done){
            if(mc.mouseHandler.isMouseGrabbed())throw new AssertionError("Rune gallery captured the mouse");
            return true;
        }
        return false;
    }
}
