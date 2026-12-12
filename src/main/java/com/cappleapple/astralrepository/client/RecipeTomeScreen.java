package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.menu.RecipeTomeMenu;
import com.cappleapple.astralrepository.network.RecipeTomePackets;
import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import com.cappleapple.astralrepository.platform.network.PacketDistributor;

/** Inventory and recipe-viewer samples select an output; the server resolves every recipe. */
public final class RecipeTomeScreen extends AbstractContainerScreen<RecipeTomeMenu> implements GhostIngredientScreen {
    private static final int INK=0x354842;
    private List<RecipeTomeMenu.Entry> entries=List.of();
    private RecipeTomeMenu.Entry selection;
    private ItemStack chosen=ItemStack.EMPTY,taught=ItemStack.EMPTY;
    private String outputId="",status="",preferred="";
    private int page,total;
    private Button previous,next,inscribe,block;
    public RecipeTomeScreen(RecipeTomeMenu menu,Inventory inventory,Component title){super(menu, inventory, title, 192, 306);}
    @Override protected void init(){
        super.init();
        previous=addRenderableWidget(new PageButton(leftPos+36,topPos+153,false,b->request(page-1),true));
        next=addRenderableWidget(new PageButton(leftPos+126,topPos+153,true,b->request(page+1),true));
        inscribe=addRenderableWidget(Button.builder(Component.literal("Inscribe"),b->inscribeSelection()).bounds(leftPos+14,topPos+184,94,20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"),b->onClose()).bounds(leftPos+112,topPos+184,66,20).build());
        block=addRenderableWidget(Button.builder(Component.literal("Block recipe"),b->toggleExclusion()).bounds(leftPos+36,topPos+168,120,14).build());
        controls();
    }
    public List<RecipeTomeMenu.Entry> visibleRecipes(){return entries;}
    public boolean selectRecipe(Identifier id){selection=entries.stream().filter(e->e.recipe().equals(id)).findFirst().orElse(null);controls();return selection!=null;}
    public void inscribeSelection(){if(selection!=null)com.cappleapple.astralrepository.platform.network.PacketDistributor.sendToServer(new RecipeTomePackets.Action(menu.containerId,1,"",page,selection.recipe().toString()));}
    public void toggleExclusion(){if(selection!=null&&!taught.isEmpty())com.cappleapple.astralrepository.platform.network.PacketDistributor.sendToServer(new RecipeTomePackets.Action(menu.containerId,selection.excluded()?4:3,"",page,selection.recipe().toString()));}
    public void update(RecipeTomePackets.Page packet){
        if(packet.menu()!=menu.containerId)return;
        taught=packet.taught().copy();preferred=packet.preferred();
        if(chosen.isEmpty()&&!taught.isEmpty())acceptItem(taught);
        entries=packet.entries();selection=entries.isEmpty()?null:entries.getFirst();page=packet.page();total=packet.total();status=packet.status();controls();
    }
    private void controls(){if(previous==null)return;previous.visible=page>0;next.visible=page+1<total;inscribe.active=selection!=null;inscribe.setMessage(Component.literal(status.equals("Inscribed.")?"Inscribed":"Inscribe"));
        block.active=selection!=null&&!taught.isEmpty();block.setMessage(Component.literal(selection!=null&&selection.excluded()?"Allow recipe":"Block recipe"));
        block.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(taught.isEmpty()?"Inscribe the final output first.":
                "Applies to every crafting path to "+taught.getHoverName().getString()+". Browse another output to block an intermediate recipe. Started jobs keep their plan.")));
    }
    private void request(int requested){com.cappleapple.astralrepository.platform.network.PacketDistributor.sendToServer(new RecipeTomePackets.Action(menu.containerId,0,"="+outputId,requested,""));}
    @Override public Rect2i ingredientArea(){return new Rect2i(leftPos+32,topPos+28,120,120);}
    @Override public boolean acceptItem(ItemStack stack){
        if(stack.isEmpty())return false;chosen=stack.copyWithCount(1);outputId=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();selection=null;controls();
        com.cappleapple.astralrepository.platform.network.PacketDistributor.sendToServer(new RecipeTomePackets.Action(menu.containerId,2,outputId,0,"",chosen));return true;
    }
    @Override protected void slotClicked(Slot slot,int id,int button,ContainerInput type){if(type==ContainerInput.QUICK_MOVE){if(slot!=null)acceptItem(slot.getItem());return;}super.slotClicked(slot,id,button,type);}
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick){double x=event.x(), y=event.y(); int button=event.button();
        if(button==0&&overPreference(x,y)){
            PacketDistributor.sendToServer(new RecipeTomePackets.Action(menu.containerId,5,"",page,selection.recipe().toString()));
            return true;
        }
        if(ingredientArea().contains((int)x,(int)y)&&!menu.getCarried().isEmpty())return acceptItem(menu.getCarried());
        boolean handled=super.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x,y,new net.minecraft.client.input.MouseButtonInfo(button,AstralInput.modifiers())), false);if(handled&&getFocused() instanceof Button)setFocused(null);return handled;
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g,int x,int y){}
    
    private boolean preferred(){return selection!=null&&selection.recipe().toString().equals(preferred);}
    private boolean showPreference(){
        return selection!=null&&!taught.isEmpty()&&ItemStack.isSameItemSameComponents(selection.output(),taught)
                &&(!selection.excluded()||preferred());
    }
    private boolean overPreference(double x,double y){
        return showPreference()&&x>=leftPos+103&&x<leftPos+152&&y>=topPos+12&&y<topPos+27;
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial){
        g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,BookViewScreen.BOOK_LOCATION,leftPos,topPos,0,0,192,192,256,256,0xFFF0FFFC);
        GuiText.text(g,font,"Recipe Tome",leftPos+36,topPos+16,INK,false);
        if(showPreference()){
            int x=leftPos+103,y=topPos+12;
            g.fill(x+1,y,x+48,y+15,0xff5b567e);
            g.fill(x,y+1,x+49,y+14,overPreference(mx,my)?0xff42447a:0xff242247);
            int tint=preferred()?0xffffcf7f:0xff93deeb;
            g.fill(x+4,y+7,x+11,y+8,tint);g.fill(x+7,y+4,x+8,y+11,tint);
            GuiText.text(g,font,preferred()?"First":"Prefer",x+14,y+4,tint,false);
        }
        ItemStack output=selection==null?chosen:selection.output();
        if(output.isEmpty())GuiText.centeredText(g,font,"+",leftPos+92,topPos+38,INK);else g.item(output,leftPos+84,topPos+34);
        if(selection!=null){
            var lines=font.split(selection.output().getHoverName(),114);for(int i=0;i<Math.min(2,lines.size());i++)GuiText.text(g,font,lines.get(i),leftPos+36,topPos+60+i*9,INK,false);
            for(int i=0;i<selection.ingredients().size();i++){
                ItemStack ingredient=selection.ingredients().get(i);int x=leftPos+66+i%3*18,y=topPos+96+i/3*18;
                g.item(ingredient,x,y);g.itemDecorations(font,ingredient,x,y);
            }
        }else if(!chosen.isEmpty())g.textWithWordWrap(font,Component.literal("No recipe"),leftPos+36,topPos+68,114,0xff000000|INK);
        if(total>1){String number=(page+1)+" / "+total;GuiText.text(g,font,number,leftPos+92-font.width(number)/2,topPos+155,INK,false);}
        if(selection!=null)GuiText.text(g,font,font.plainSubstrByWidth(processName(),114),leftPos+36,topPos+82,selection.excluded()?0xA02020:INK,false);
        AstralInterfaceRenderer.blit(g,Identifier.fromNamespaceAndPath("astral_repository","textures/gui/rune_settings.png"),leftPos+7,topPos+210,178,96);
        for(var slot:menu.slots)RuneUi.slot(g,leftPos+slot.x-1,topPos+slot.y-1,18,isHovering(slot.x,slot.y,16,16,mx,my));
    }
    public String processName(){return selection==null?"":selection.process().isEmpty()?RecipeProcessLabels.describe(selection.type().toString()):selection.process();}
    public List<Component> processTooltip(){
        if(selection==null)return List.of();
        List<Component> lines=new ArrayList<>();
        lines.add(Component.literal(processName()));
        lines.add(Component.literal("Recipe type: "+selection.type()));
        lines.add(Component.literal("Recipe: "+selection.recipe()));
        if(!selection.process().isEmpty()&&!selection.process().contains("/unbound")){
            lines.add(Component.literal("Ingredient counts use this network recipe profile."));
            lines.add(Component.literal("Native power, setup and machine modes are still required."));
        }else if(selection.type().getNamespace().equals("mekanism")){
            lines.add(Component.literal("Shown ingredient counts are base recipe amounts."));
            lines.add(Component.literal("Chemical totals depend on processing time and upgrades."));
        }
        if(selection.excluded())lines.add(Component.literal("Blocked for this tome"));
        lines.add(Component.literal("Describes this recipe; a compatible processor must be connected."));
        return List.copyOf(lines);
    }
    private ItemStack hoveredIngredient(int x,int y){
        if(selection!=null)for(int i=0;i<selection.ingredients().size();i++){
            int ix=leftPos+66+i%3*18,iy=topPos+96+i/3*18;
            if(x>=ix&&x<ix+16&&y>=iy&&y<iy+16)return selection.ingredients().get(i);
        }
        return ItemStack.EMPTY;
    }
    private boolean hoveringProcess(int x,int y){return x>=leftPos+36&&x<leftPos+150&&y>=topPos+80&&y<topPos+94;}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial){
        super.extractRenderState(g,mx,my,partial);extractTooltip(g,mx,my);
        if(overPreference(mx,my))g.setComponentTooltipForNextFrame(font,List.of(
                Component.literal(preferred()?"Restore automatic recipe choice":"Try this recipe first"),
                Component.literal("Other allowed recipes remain available.")),mx,my);
        else if(selection!=null&&hoveringProcess(mx,my))g.setComponentTooltipForNextFrame(font,processTooltip(),mx,my);
        else if(!hoveredIngredient(mx,my).isEmpty())g.setTooltipForNextFrame(font,hoveredIngredient(mx,my),mx,my);
        else if(!chosen.isEmpty()&&ingredientArea().contains(mx,my))g.setTooltipForNextFrame(font,chosen,mx,my);
    }
}
