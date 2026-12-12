package com.cappleapple.astralrepository.gametest;

import com.cappleapple.astralrepository.client.NexusScreen;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.logistics.*;
import com.cappleapple.astralrepository.network.NetworkManager;
import java.nio.file.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** Disposable workshop. Both quantity checks and the shot use an actual manifest request. */
public final class CourierGallerySmoke {
    private static final Path OUT=Path.of("../build/client-smoke/atlas");
    private static final BlockPos CENTER=new BlockPos(22,-58,-12),LEFT=CENTER.west(2),RIGHT=CENTER.east(2),
            NODE=CENTER.above().north(),ROOT=new BlockPos(1,-59,0);
    private static int phase,ticks,oldFov;
    private static long before;
    private static boolean oldHud;
    private static Vec3 original;
    private static float yaw,pitch;
    private static CompletableFuture<Void> task;
    private static double captured;
    private static void server(Consumer<ServerPlayer> work){
        var server=Minecraft.getInstance().getSingleplayerServer();
        task=CompletableFuture.runAsync(()->work.accept(server.getPlayerList().getPlayers().getFirst()),server);
    }
    private static void fixture(ServerPlayer p){
        original=p.position();yaw=p.getYRot();pitch=p.getXRot();
        p.closeContainer();
        var level=p.serverLevel();
        for(int x=-6;x<=6;x++){
            for(int z=-3;z<=5;z++)level.setBlockAndUpdate(CENTER.offset(x,-2,z),Blocks.POLISHED_DEEPSLATE.defaultBlockState());
            for(int y=-1;y<=5;y++){
                Block tile=Math.abs(x)==3?Blocks.POLISHED_BASALT:y==2||y==-1?Blocks.POLISHED_BLACKSTONE_BRICKS:Blocks.DEEPSLATE_TILES;
                if(Math.abs(x)==2&&y>=0&&y<=2)tile=Blocks.AMETHYST_BLOCK;
                if(Math.abs(x)==1&&y==1)tile=Blocks.CHISELED_POLISHED_BLACKSTONE;
                level.setBlockAndUpdate(CENTER.offset(x,y,-2),tile.defaultBlockState());
            }
        }
        for(int sign:new int[]{-1,1}){
            var store=CENTER.offset(sign*2,0,0);
            level.setBlockAndUpdate(store.below(),Blocks.CHISELED_DEEPSLATE.defaultBlockState());
            level.setBlockAndUpdate(store,Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING,Direction.SOUTH));
            level.setBlockAndUpdate(store.above(),(sign<0?Blocks.SOUL_LANTERN:Blocks.LANTERN).defaultBlockState());
            level.setBlockAndUpdate(CENTER.offset(sign,-1,-1),Blocks.AMETHYST_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(CENTER.offset(sign,-1,0),Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState());
        }
        level.setBlockAndUpdate(CENTER.north().below(),Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        level.setBlockAndUpdate(CENTER.north(),Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
        level.setBlockAndUpdate(NODE,AstralContent.STORAGE_NEXUS.get().defaultBlockState());
        ((CrystalNodeBlockEntity)level.getBlockEntity(NODE)).setChannel(DyeColor.LIGHT_BLUE.getId());
        ((Container)level.getBlockEntity(LEFT)).setItem(0,new ItemStack(Items.DIAMOND,32));
        var book=new ItemStack(AstralContent.ASTRAL_MANIFEST.get());
        PhysicalProgramming.bind(book,"ManifestSite",GlobalPos.of(level.dimension(),RIGHT));
        p.getInventory().setItem(10,book);
        p.getInventory().setItem(11,new ItemStack(Items.DIAMOND));
        p.getInventory().selected=1;
        p.connection.teleport(22.5,-59,-8.35,180,1.5f);
        NetworkManager.changed(level,NODE);NetworkManager.changed(level,LEFT);NetworkManager.changed(level,RIGHT);
    }
    private static void advance(){phase++;ticks=0;}
    private static void shot(String name)throws Exception{
        try(var img=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){img.writeToFile(OUT.resolve(name+".png"));}
    }
    private static void check(boolean value,String detail){if(!value)throw new AssertionError(detail);}
    public static boolean tick()throws Exception{
        var mc=Minecraft.getInstance();
        if(task!=null&&task.isDone())task.join();
        if(++ticks>500)throw new AssertionError("Courier smoke stalled at "+phase+" on "+mc.screen+", draws="+CourierRenderer.rendered());
        if(phase==0&&mc.screen instanceof NexusScreen){
            Files.createDirectories(OUT);
            oldHud=mc.options.hideGui;oldFov=mc.options.fov().get();
            mc.options.hideGui=true;mc.options.fov().set(55);
            server(CourierGallerySmoke::fixture);advance();
        }else if(phase==1&&task.isDone()&&ticks>60&&mc.screen==null){
            server(p->NetworkManager.open(p,GlobalPos.of(p.level().dimension(),NODE)));advance();
        }else if(phase==2&&mc.screen instanceof NexusScreen screen&&ticks>5
                &&screen.getMenu().entries.stream().anyMatch(row->row.stack().is(Items.DIAMOND)&&row.count()==32)){
            PacketDistributor.sendToServer(new Logistics.Command(screen.getMenu().containerId,Logistics.Action.ADD_LINE,
                    11,1,12,10,0,false,new ItemStack(Items.DIAMOND)));
            advance();
        }else if(phase==3&&mc.screen instanceof NexusScreen screen&&ticks>5){
            var book=mc.player.getInventory().getItem(10);
            if(book.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getList("ManifestLines",10).isEmpty())return false;
            LogisticsScreen.open(screen,screen.getMenu(),new ItemStack(Items.DIAMOND));
            ((LogisticsScreen)mc.screen).showTab(1);advance();
        }else if(phase==4&&ticks>8&&mc.screen instanceof LogisticsScreen supply){
            shot("manifest-loaded");supply.showTab(4);advance();
        }else if(phase==5&&ticks>8&&mc.screen instanceof LogisticsScreen supply){
            shot("courier-loaded");supply.onClose();
            before=CourierRenderer.rendered();
            PacketDistributor.sendToServer(new Logistics.Command(mc.player.containerMenu.containerId,Logistics.Action.RUN,
                    11,1,12,10,1,false,ItemStack.EMPTY));
            mc.player.closeContainer();advance();
        }else if(phase==6&&mc.screen==null&&CourierRenderer.rendered()>before&&CourierRenderer.lastProgress()>=.45){
            captured=CourierRenderer.lastProgress();
            check(captured<.90,"Missed in-flight courier");
            shot("courier-flight");
            server(p->{
                var level=p.serverLevel();
                int a=((Container)level.getBlockEntity(LEFT)).countItem(Items.DIAMOND);
                int b=((Container)level.getBlockEntity(RIGHT)).countItem(Items.DIAMOND);
                check(a==20&&b==12,"Manifest totals "+a+" + "+b);
            });
            advance();
        }else if(phase==7&&ticks>18&&task.isDone()){
            mc.options.hideGui=oldHud;mc.options.fov().set(oldFov);
            server(p->p.connection.teleport(original.x,original.y,original.z,yaw,pitch));advance();
        }else if(phase==8&&ticks>8&&task.isDone()){
            server(p->NetworkManager.open(p,GlobalPos.of(p.level().dimension(),ROOT)));advance();
        }else if(phase==9&&ticks>8&&mc.screen instanceof NexusScreen screen&&screen.getMenu().entries.stream().anyMatch(row->row.stack().is(Items.COPPER_INGOT))){
            check(!mc.mouseHandler.isMouseGrabbed()&&mc.options.getSoundSourceVolume(SoundSource.MASTER)==0,"Courier smoke input or audio changed");
            Files.writeString(OUT.resolve("courier-result.txt"),"PASS  Dispatch from a real manifest moved 12 of 32 diamonds into a barrel. Courier renderer drew "
                    +(CourierRenderer.rendered()-before)+" frames. Captured progress "+captured+". Reopened the original Storage Nexus.\n");
            return true;
        }
        return false;
    }
    private CourierGallerySmoke(){}
}
