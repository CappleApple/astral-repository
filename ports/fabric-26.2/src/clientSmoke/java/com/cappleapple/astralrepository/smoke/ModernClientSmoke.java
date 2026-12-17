package com.cappleapple.astralrepository.smoke;

import com.cappleapple.astralrepository.client.*;
import com.cappleapple.astralrepository.logistics.LogisticsScreen;
import com.cappleapple.astralrepository.content.*;
import com.cappleapple.astralrepository.network.*;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

/** Development-only background client gate. Never included in release artifacts. */
public final class ModernClientSmoke implements net.fabricmc.api.ClientModInitializer {
    @Override public void onInitializeClient() { net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(ModernClientSmoke::tick); }
    private static final Path OUT=Path.of("captures");
    private static final BlockPos NEXUS=new BlockPos(0,-60,0), STORAGE=new BlockPos(2,-60,0), CHEST=new BlockPos(4,-60,0);
    private static int phase,ticks;
    private static CompletableFuture<Void> pending;
    private static boolean done;
    private static boolean advancedTransparency;
    public static void tick(Minecraft event) {
        if(!Boolean.getBoolean("astral_repository.modernClientSmoke")||done)return;
        var mc=Minecraft.getInstance();
        mc.options.pauseOnLostFocus=false;mc.mouseHandler.releaseMouse();mc.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0D);
        try {
            if(Boolean.getBoolean("astral_repository.recipeCompatRuntime")){ModernRecipeChecks.tick(mc);return;}
            if(phase==2){
                if(ticks%20==0)transferSprites();
                if(ticks>70&&!advancedTransparency){
                    check(TransferRenderPass.deferredDraws>0,"Classic transfer geometry never drew after clouds");
                    check(BindingPreviewRenderer.renderedSegments>0,"Binding beam produced no world geometry");
                    mc.options.improvedTransparency().set(true);advancedTransparency=true;
                }
            }
            if(++ticks>1800)throw new AssertionError("Client gate timeout in phase "+phase);
            if(pending!=null){if(!pending.isDone())return;pending.join();pending=null;}
            if(phase==0&&mc.gui.screen()!=null&&mc.gui.overlay()==null){
                verifyModels();
                if(Boolean.getBoolean("astral_repository.productionGameplay")){
                    check(!net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment(),"Packaged gate accidentally uses a development runtime");
                    var source=com.cappleapple.astralrepository.AstralRepository.class.getProtectionDomain().getCodeSource().getLocation();
                    check(source.toString().contains(".jar"),"Mod classes did not load from the release JAR: "+source);
                    LogUtils.getLogger().info("FABRIC_PRODUCTION_JAR {}",source);
                }
                mc.options.guiScale().set(2);mc.options.renderDistance().set(3);mc.resizeGui();
                mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
                next(1);
                mc.createWorldOpenFlows().createFreshLevel("astral-port-smoke-"+System.currentTimeMillis(),
                        new LevelSettings("Astral port smoke",GameType.CREATIVE,new LevelSettings.DifficultySettings(Difficulty.PEACEFUL,false,false),true,WorldDataConfiguration.DEFAULT),
                        new WorldOptions(42,false,false),r->r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.gui.screen());
            } else if(phase==1&&mc.player!=null&&mc.level!=null&&mc.getSingleplayerServer()!=null&&mc.gui.overlay()==null){
                verifyNames();mc.options.improvedTransparency().set(false);mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.FANCY);mc.gui.setScreen(null);server(ModernClientSmoke::workshop);next(2);
            } else if(phase==2&&ticks>120){
                check(WorldVisuals.asyncBatches() > 0 && WorldVisuals.particlesEmitted() > 0,
                        "Missing asynchronous transfer motion or particles");
                LogUtils.getLogger().info("ASTRAL_TRANSFER_OK batches={} emissions={} frame={}",
                        WorldVisuals.asyncBatches(), WorldVisuals.particlesEmitted(), WorldVisuals.performance());
                check(AstralPlaneRenderType.ready(),"Astral render pipelines did not register");
                check(RuneRenderer.visibleFaces()>0,"Rune packets did not reach the client");
                check(RuneRenderer.renderedGlyphs()>0,"Rune world renderer produced no glyphs");
                check(TransferRenderPass.compositorDraws>0,"Improved transparency did not draw transfer geometry through its compositor");
                check(WorldVisuals.performance().iconsDrawn()>0,"Reduced-detail item transfer sprite did not render");
                check(WorldVisuals.performance().resourcesDrawn()>0,"Fluid, power and source sprites did not render");
                LogUtils.getLogger().info("FABRIC_TRANSFER_RENDER_PASSES_OK classic={} improved={} beamSegments={} resources={}",TransferRenderPass.deferredDraws,TransferRenderPass.compositorDraws,BindingPreviewRenderer.renderedSegments,WorldVisuals.performance().resourcesDrawn());
                capture("world.png");next(3);
            } else if(phase==3){
                mc.options.guiScale().set(1);mc.resizeGui();
                server(p->{p.teleportTo(p.level(),.5,-58,5.5,Set.of(),180,15,false);NetworkManager.open(p,GlobalPos.of(p.level().dimension(),NEXUS));});next(4);
            } else if(phase==4&&mc.gui.screen() instanceof NexusScreen screen&&ticks>30){
                check(!screen.getMenu().entries.isEmpty(),"Nexus did not receive real linked inventory contents");
                capture("nexus.png");
                screen.openAtlas(0,-1);next(81);
            }else if(phase==81&&NexusScreen.activeLayer() instanceof AtlasScreen sky&&sky.ready()&&ticks>20){
                check(sky.siteCount()>=2,"Missing linked storage on Constellations map");
                capture("constellations.png");sky.onClose();next(82);
            }else if(phase==82&&mc.gui.screen() instanceof NexusScreen screen&&ticks>4){
                CraftDeskScreen.open(screen,ItemStack.EMPTY,1,1);next(83);
            }else if(phase==83&&NexusScreen.activeLayer() instanceof CraftDeskScreen desk&&desk.ready()&&ticks>20){
                capture("library.png");desk.onClose();next(84);
            }else if(phase==84&&mc.gui.screen() instanceof NexusScreen screen&&ticks>4){
                LogisticsScreen.open(screen,screen.getMenu());next(85);
            }else if(phase==85&&NexusScreen.activeLayer() instanceof LogisticsScreen supplies&&supplies.ready()&&ticks>20){
                capture("supplies.png");supplies.onClose();next(86);
            }else if(phase==86&&mc.gui.screen() instanceof NexusScreen screen&&ticks>4){
                check(mc.player.containerMenu==screen.getMenu(),"Workshop closed the linked Nexus");
                next(5);
            } else if(phase==5&&ModernGameplayChecks.tick(mc)){mc.options.guiScale().set(2);mc.resizeGui();mc.gui.setScreen(new ItemGallery());next(6);
            } else if(phase==6&&ticks>30){verifyLinkingGlintMaterials();capture("items.png");next(7);
            } else if(phase==7){mc.gui.setScreen(null);mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);next(8);
            } else if(phase==8&&ticks>30){capture("armor.png");next(9);
            } else if(phase==9){
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);mc.options.guiScale().set(1);mc.resizeGui();
                server(p->{
                    var base=RunePreset.initial(RuneLayer.Mode.PUSH);int n=base.design().size();
                    var art=new RuneDesign(n,base.design().argbPixels(),List.of(
                        new RuneDesign.Icon(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(Items.STONE),n*.3F,n*.5F,n*.4F,30),
                        new RuneDesign.Icon(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(AstralContent.ASTRAL_GEM.get()),n*.7F,n*.5F,n*.3F,0)));
                    WandPackets.openPreset(p,new RunePreset(base.id(),"Port runtime check",base.mode(),art,base.filter(),base.priority(),base.enabled(),base.cadence()));
                });next(10);
            } else if(phase==10&&mc.gui.screen() instanceof WandScreen screen&&ticks>30){
                check(screen.editing()&&screen.snapshot().design().icons().size()==2,"Wand artwork did not synchronize");
                capture("wand.png");next(11);
            } else if(phase==11){
                check(!mc.mouseHandler.isMouseGrabbed(),"Client grabbed the mouse");
                Files.createDirectories(OUT);Files.writeString(OUT.resolve("result.txt"),"PASS: localization for every registered block/item; actual block-item placement for all 10 blocks; upgrades and stored-block replacement; packet-driven Nexus search, pickup, deposit, shift transfers; recipe teaching and bookshelf insertion; autocrafting conservation; rune filtered transfers and persistence; remote/local menus; background client; registered models; world crystals and minerals; live rune packets and glyph drawing; linked Nexus menu; item gallery including native pure red/blue linking glints; astral trim and foil; worn armor; wand editor with embedded 3D item artwork; captures saved.\n");
                LogUtils.getLogger().info("FABRIC_MODERN_PORT_CLIENT_SMOKE_OK");done=true;mc.stop();
            }
        }catch(Throwable failure){fail(failure);}
    }
    private static void transferSprites(){
        var from=new BlockPos(4,-58,1);var to=new BlockPos(6,-58,1);
        com.cappleapple.astralrepository.AstralClientConfig.maxItemTransferModels.set(0);
        WorldVisuals.add(new NetworkPackets.Visual(from,to,new ItemStack(Items.IRON_INGOT),0x80cfff,80,-1,List.of(from,to)));
        for(int style=-2;style>=-4;style--)WorldVisuals.add(new NetworkPackets.Visual(from,to,ItemStack.EMPTY,0x80cfff,80,style,List.of(from,to),null,null,style==-2?net.minecraft.resources.Identifier.withDefaultNamespace("water"):null));
    }
    private static void verifyModels(){
        var models=new ArrayList<>(List.of(AstralMineralClient.GEM_MODEL,AstralMineralClient.WAND_MODEL,AstralMineralClient.REMOTE_MODEL,AstralMineralClient.GOGGLES_MODEL,AstralMineralClient.GOGGLES_ICON_MODEL));
        for(var node:AstralContent.NODES)models.add(CrystalModelRenderer.modelLocation(node.get()));
        for(var key:models){
            var model=AstralModels.get(key);int quads=model.getQuads(null,null,net.minecraft.util.RandomSource.create(42)).size();
            for(var side:Direction.values())quads+=model.getQuads(null,side,net.minecraft.util.RandomSource.create(42)).size();
            check(quads>0,"Model has no geometry: "+key.id());
            check(!model.getParticleIcon().contents().name().getPath().equals("missingno"),"Model has missing texture: "+key.id());
        }
    }
    private static void verifyNames(){
        int items=0,blocks=0;
        for(var entry:AstralContent.BLOCKS.getEntries()){
            var block=entry.get();String key=block.getDescriptionId();
            check(net.minecraft.locale.Language.getInstance().has(key),"Untranslated block: "+entry.getId()+" key="+key);
            check(!block.getName().getString().equals(key),"Literal block translation key: "+key);blocks++;
        }
        for(var entry:AstralContent.ITEMS.getEntries()){
            var stack=new ItemStack(entry.get());String actual=stack.getHoverName().getString();
            check(!actual.contains("astral_repository."),"Untranslated item: "+entry.getId()+" name="+actual);
            String key=(entry.get() instanceof BlockItem?"block.":"item.")+"astral_repository."+entry.getId().getPath();
            check(net.minecraft.locale.Language.getInstance().has(key),"Missing item key: "+key);
            check(actual.equals(net.minecraft.client.resources.language.I18n.get(key)),"Wrong name: "+entry.getId()+" name="+actual);items++;
        }
        LogUtils.getLogger().info("FABRIC_GAMEPLAY_LOCALIZATION_OK items={} blocks={}",items,blocks);
    }
    private static void verifyPlacement(ServerPlayer p){
        var level=p.level();int index=0;
        for(var entry:AstralContent.BLOCKS.getEntries()){
            var pos=new BlockPos(20+index*2,-60,0);level.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
            var stack=new ItemStack(entry.get());p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack);
            p.teleportTo(level,pos.getX()+.5,-60,3.5,Set.of(),180,0,false);
            var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos.below()).add(0,.5,0),Direction.UP,pos.below(),false);
            var result=p.gameMode.useItemOn(p,level,stack,net.minecraft.world.InteractionHand.MAIN_HAND,hit);
            check(result.consumesAction()&&level.getBlockState(pos).is(entry.get()),"Real item placement failed: "+entry.getId()+" result="+result);
            check(level.getBlockEntity(pos)!=null,"Placed block has no block entity: "+entry.getId());index++;
        }
        LogUtils.getLogger().info("FABRIC_GAMEPLAY_PLACEMENT_OK blocks={}",index);
    }
    private static void workshop(ServerPlayer p){
        verifyPlacement(p);
        var level=p.level();
        for(int x=-4;x<15;x++)for(int z=-2;z<12;z++)level.setBlockAndUpdate(new BlockPos(x,-61,z),Blocks.SMOOTH_STONE.defaultBlockState());
        level.setBlockAndUpdate(NEXUS,AstralContent.STORAGE_NEXUS.get().defaultBlockState());
        level.setBlockAndUpdate(STORAGE,AstralContent.SEED_STORAGE_CRYSTAL.get().defaultBlockState());
        ((CrystalNodeBlockEntity)level.getBlockEntity(STORAGE)).inventory().insertItem(0,new ItemStack(Items.IRON_INGOT,64),false);
        check(NetworkManager.get(level.getServer()).toggleLink(AnchorAddress.crystal(level,NEXUS),AnchorAddress.crystal(level,STORAGE)).success(),"Could not link test storage");
        level.setBlockAndUpdate(CHEST,Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH));
        var runes=RuneSurfaces.getOrCreate(level,CHEST,Direction.SOUTH);runes.addLayer(RuneGlyph.id(RuneLayer.Mode.PUSH),RuneLayer.Mode.PUSH);
        int x=6;for(var block:List.of(AstralContent.ASTRAL_GEODE.get(),AstralContent.BUDDING_ASTRAL.get(),AstralContent.SMALL_ASTRAL_BUD.get(),AstralContent.MEDIUM_ASTRAL_BUD.get(),AstralContent.LARGE_ASTRAL_BUD.get(),AstralContent.ASTRAL_CLUSTER.get()))level.setBlockAndUpdate(new BlockPos(x++,-60,0),block.defaultBlockState());
        p.setItemSlot(EquipmentSlot.CHEST,trimmedChestplate(level.registryAccess()));
        p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(AstralContent.RESONANCE_GOGGLES.get()));
        p.getInventory().setItem(0,new ItemStack(AstralContent.ATTUNEMENT_WAND.get()));p.getInventory().setSelectedSlot(0);
        p.getAbilities().flying=true;p.onUpdateAbilities();
        ModernGameplayChecks.setup(p);
        RuneProgramming.link(p.getMainHandItem(),level,new RuneProgramming.Selection(runes.address(),runes.layers().getFirst().id()),p);
        p.containerMenu.broadcastChanges();
        Vec3 target=new Vec3(5.5,-59.3,.5),eye=new Vec3(5.5,-58,8.5),delta=target.subtract(eye);
        float yaw=(float)Math.toDegrees(Math.atan2(delta.z,delta.x))-90,pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.sqrt(delta.x*delta.x+delta.z*delta.z)));
        p.teleportTo(level,eye.x,eye.y-p.getEyeHeight(),eye.z,Set.of(),yaw,pitch,false);
    }
    private static ItemStack trimmedChestplate(net.minecraft.core.RegistryAccess registries){
        var stack=new ItemStack(Items.DIAMOND_CHESTPLATE);
        stack.set(net.minecraft.core.component.DataComponents.TRIM,new net.minecraft.world.item.equipment.trim.ArmorTrim(
            registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(AstralTrims.MATERIAL),
            registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(net.minecraft.world.item.equipment.trim.TrimPatterns.SENTRY)));
        return stack;
    }
    private static void server(Consumer<ServerPlayer> action){
        var mc=Minecraft.getInstance();var id=mc.player.getUUID();pending=new CompletableFuture<>();var job=pending;
        mc.getSingleplayerServer().execute(()->{try{action.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id));job.complete(null);}catch(Throwable failure){job.completeExceptionally(failure);}});
    }
    private static void capture(String filename)throws Exception{
        Files.createDirectories(OUT);pending=new CompletableFuture<>();var job=pending;
        Screenshot.takeScreenshot(Minecraft.getInstance().gameRenderer.mainRenderTarget(),image->{try(image){image.writeToFile(OUT.resolve(filename));job.complete(null);}catch(Throwable failure){job.completeExceptionally(failure);}});
    }
    private static void next(int value){phase=value;ticks=0;LogUtils.getLogger().info("FABRIC_CLIENT_PHASE {}",phase);}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static void fail(Throwable failure){done=true;LogUtils.getLogger().error("Modern client smoke failed",failure);try{Files.createDirectories(OUT);Files.writeString(OUT.resolve("result.txt"),"FAIL: "+failure+"\n");}catch(Exception ignored){}Minecraft.getInstance().stop();}
    private static ItemStack linkingWand(int rgb){
        var stack=new ItemStack(AstralContent.ATTUNEMENT_WAND.get());var tag=new net.minecraft.nbt.CompoundTag();
        tag.put("RuneLinkStart",new AnchorAddress(GlobalPos.of(Level.OVERWORLD,BlockPos.ZERO),Direction.SOUTH).save());
        tag.putInt("RuneLinkColor",rgb);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(tag));
        check(RuneProgramming.selection(stack)!=null&&RuneProgramming.linkingColor(stack)==rgb&&stack.hasFoil(),"Actual linking-wand data must enable the exact color and foil");
        return stack;
    }
    private static void verifyLinkingGlintMaterials()throws Exception{
        var field=RuneLinkGlint.class.getDeclaredField("materials");field.setAccessible(true);
        var materials=(Map<?,?>)field.get(null);
        check(materials.containsKey(0xff0000)&&materials.containsKey(0x0000ff),"The native item renderer must create both colored glint materials from the gallery wands");
        for(int rgb:new int[]{0xff0000,0x0000ff}){
            var material=materials.get(rgb);var texture=material.getClass().getDeclaredMethod("texture");texture.setAccessible(true);
            var id=(net.minecraft.resources.Identifier)texture.invoke(material);
            var image=((net.minecraft.client.renderer.texture.DynamicTexture)Minecraft.getInstance().getTextureManager().getTexture(id)).getPixels();
            check(image!=null,"The linking glint material must own an uploaded texture");
            boolean lit=false;
            for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
                int pixel=image.getPixel(x,y),red=pixel>>16&255,green=pixel>>8&255,blue=pixel&255;
                check(green==0&&(rgb==0xff0000?blue==0:red==0),"Glint texture must preserve the requested pure color without purple leakage");
                lit|=rgb==0xff0000?red>0:blue>0;
            }
            check(lit,"The native glint texture must retain nonzero animated intensity");
        }
        Files.createDirectories(OUT);Files.writeString(OUT.resolve("linking-glint-result.txt"),"PASS: actual red/blue linking-wand custom data; native item renderer created both custom materials; uploaded dynamic texture retains nonzero requested channel and zero other channels; gallery remained stable for30 ticks.\n");
        LogUtils.getLogger().info("MODERN_LINKING_GLINT_MATERIALS_OK red=true blue=true");
    }
    private static final class ItemGallery extends Screen {
        private final List<ItemStack> items=new ArrayList<>();
        ItemGallery(){
            super(Component.literal("Astral Repository port item check"));
            for(var item:List.of(AstralContent.ASTRAL_GEM.get(),AstralContent.ATTUNEMENT_WAND.get(),AstralContent.ASTRAL_NEXUS.get(),AstralContent.RESONANCE_GOGGLES.get(),AstralContent.RECIPE_TOME.get(),AstralContent.STORAGE_NEXUS.get().asItem(),AstralContent.SEED_STORAGE_CRYSTAL.get().asItem(),AstralContent.RELAY_CRYSTAL.get().asItem()))items.add(new ItemStack(item));
            check(items.getFirst().has(net.minecraft.core.component.DataComponents.PROVIDES_TRIM_MATERIAL),"Gem does not provide its smithing trim material");
            var access=Minecraft.getInstance().level.registryAccess();
            var armor=new ItemStack(Items.DIAMOND_CHESTPLATE);
            armor.set(net.minecraft.core.component.DataComponents.TRIM,new net.minecraft.world.item.equipment.trim.ArmorTrim(access.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(AstralTrims.MATERIAL),access.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(net.minecraft.resources.ResourceKey.create(Registries.TRIM_PATTERN,net.minecraft.resources.Identifier.withDefaultNamespace("sentry")))));
            check(AstralTrims.isAstral(armor.get(net.minecraft.core.component.DataComponents.TRIM)),"Astral trim did not resolve");items.add(armor);
            var foil=new ItemStack(AstralContent.ATTUNEMENT_WAND.get());foil.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE,true);items.add(foil);
            items.add(linkingWand(0xff0000));items.add(linkingWand(0x0000ff));
        }
        @Override public void extractRenderState(GuiGraphicsExtractor graphics,int mouseX,int mouseY,float partialTick){
            graphics.fill(0,0,width,height,0xff182132);graphics.centeredText(font,title,width/2,20,0xffffffff);
            int x=width/2-items.size()*12;for(var item:items){graphics.item(item,x,height/2);x+=24;}
        }
        @Override public boolean isPauseScreen(){return false;}
    }
}
