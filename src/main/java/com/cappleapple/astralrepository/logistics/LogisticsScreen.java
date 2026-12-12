package com.cappleapple.astralrepository.logistics;

import com.cappleapple.astralrepository.client.AstralEditBox;
import com.cappleapple.astralrepository.client.AstralInput;
import com.cappleapple.astralrepository.client.AstralInterfaceRenderer;
import com.cappleapple.astralrepository.client.NexusScreen;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.menu.NexusMenu;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.cappleapple.astralrepository.platform.network.PacketDistributor;
import static com.cappleapple.astralrepository.logistics.Logistics.*;
import static com.cappleapple.astralrepository.logistics.SupplyBook.*;

/** Logistics remains a layer above the live Nexus. No inventory slot is owned by this screen. */
public final class LogisticsScreen extends Screen {
    private static final Identifier BG=Identifier.fromNamespaceAndPath("astral_repository","textures/gui/nexus.png");
    private static final int W=318,H=234,INK=0xe7090e29,EDGE=0xff56669e,AQUA=0xff77f4ef,LILAC=0xffc7b7ff,
            GOLD=0xffffd795,PALE=0xffe9edff,MUTED=0xffa9b4da;
    private static final String[] TABS={"Stock","Manifest","Builder","Loadouts","Courier"};
    private static final String[] MODES={"Idle","Fill once","Maintain","Redstone","Collect","Reshelve","Balance","Overflow","Sweep"};
    private static final String[] HELP={"","Fill each line once, then stop.","Keep the listed counts at the site.",
            "Refill on a rising redstone edge.","Move listed items out of the site.","Return items rejected by site filters.",
            "Even out listed items across stores.","Send stock above each limit to the site.",
            "Gather loose drops within 3 blocks. Skip player drops."};
    private record Hit(int x,int y,int w,int h,Runnable click,Runnable alternate){
        boolean inside(double px,double py){return px>=x&&py>=y&&px<x+w&&py<y+h;}
    }
    private final List<Hit> hits=new ArrayList<>();
    private final NexusScreen parent;
    private final NexusMenu menu;
    private SupplyBook data=new SupplyBook();
    private long[] available=new long[0];
    private boolean upgraded,craft=true,storage,localStock,localBuilder;
    private int tab,x,y,mx,my,page,kit,manifest=-1,selection=-1,ticks;
    private Mode mode=Mode.ONCE;
    private AstralEditBox amount,minimum;
    private ItemStack selected;
    private String status="",hint;
    private List<Component> tooltip=List.of();
    private double clock;

    public LogisticsScreen(NexusScreen parent,NexusMenu menu,ItemStack selected){
        super(Component.literal("Astral Logistics"));
        this.parent=parent;this.menu=menu;
        this.selected=selected.copy();
        if(!selected.isEmpty()){
            storage=true;
            for(int i=0;i<menu.entries.size();i++)if(ItemStack.isSameItemSameComponents(selected,menu.entries.get(i).stack())){
                selection=36+i;page=i/36;break;
            }
        }
    }
    public static void setup(){
        Logistics.receiver=packet->{
            if(NexusScreen.activeLayer() instanceof LogisticsScreen screen && screen.menu.containerId==packet.menu())screen.receive(packet);
        };
    }
    public static void open(NexusScreen parent,NexusMenu menu){open(parent,menu,ItemStack.EMPTY);}
    public static void open(NexusScreen parent,NexusMenu menu,ItemStack selected){
        if(menu.getCarried().isEmpty())parent.openLayer(new LogisticsScreen(parent,menu,selected));
    }
    public void showTab(int next){tab=Math.clamp(next,0,4);setFocused(null);layout();}
    @Override protected void init(){
        x=(width-W)/2;y=(height-H)/2;
        amount=field(129,78,amount==null?"64":amount.getValue());
        minimum=field(44,78,minimum==null?"16":minimum.getValue());
        layout();chooseBook(false);
        send(Action.READ,0);
    }
    private AstralEditBox field(int a,int b,String value){
        var f=new AstralEditBox(font,x+a,y+b,39,16,Component.literal("Item amount"));
        f.setMaxLength(4);f.setFilter(s->s.matches("[0-9]{0,4}"));f.setValue(value);
        return addWidget(f);
    }
    private void layout(){
        if(amount==null)return;
        minimum.visible=tab==0;
        amount.visible=tab!=4;
        amount.setX(x+(tab==2?258:129));amount.setY(y+(tab==2?72:78));
    }
    private boolean received;
    public boolean ready(){return received;}
    private void receive(View v){
        var state=v.state();
        data=SupplyBook.read(state,minecraft.player.registryAccess());
        available=state.getLongArray("Available").orElseGet(()->new long[0]);
        status=state.getStringOr("Status","");
        upgraded=state.getBooleanOr("Upgraded",false);
        received=true;
        localStock=state.getBooleanOr("LocalStock",false);localBuilder=state.getBooleanOr("LocalBuilder",false);
    }
    private static int value(AstralEditBox field){
        try{return Math.clamp(Integer.parseInt(field.getValue()),1,4096);}
        catch(NumberFormatException invalid){return 1;}
    }
    private void send(Action action,int arg){
        if(minecraft==null||minecraft.player==null||minecraft.player.containerMenu!=menu)return;
        int goal=value(amount),low=Math.min(goal,value(minimum));
        if(action==Action.STOCK&&value(minimum)>goal){status="Start must be at or below the target";return;}
        boolean needsItem=action==Action.STOCK||action==Action.ADD_LINE||action==Action.DELIVER;
        if(needsItem&&selection<0){status="Choose an item on the right";return;}
        PacketDistributor.sendToServer(new Command(menu.containerId,action,selection,low,goal,manifest,arg,craft,
                needsItem?selected.copyWithCount(1):ItemStack.EMPTY));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){
        parent.closeLayer();
        if(minecraft.gui.screen()==parent&&menu.currentPage()!=null)parent.update(menu.currentPage());
    }
    @Override public void tick(){
        if(minecraft.player==null||minecraft.player.containerMenu!=menu){onClose();return;}
        if(!book().is(AstralContent.ASTRAL_MANIFEST.get()))chooseBook(false);
        if(++ticks%40==0)send(Action.READ,0);
    }
    private ItemStack inv(int i){return minecraft.player.getInventory().getItem(i);}
    private ItemStack book(){return manifest<0?ItemStack.EMPTY:inv(manifest);}
    private void chooseBook(boolean next){
        if(!next&&book().is(AstralContent.ASTRAL_MANIFEST.get()))return;
        for(int i=1;i<=36;i++){
            int slot=(manifest+i)%36;
            if(inv(slot).is(AstralContent.ASTRAL_MANIFEST.get())){manifest=slot;return;}
        }
        manifest=-1;
    }
    @Override public boolean mouseScrolled(double a,double b,double dx,double dy){
        for(var field:List.of(amount,minimum))if(field.visible&&field.isMouseOver(a,b)){
            int step=(AstralInput.hasShiftDown()?10:1)*(AstralInput.hasControlDown()?100:1);
            field.setValue(Integer.toString(Math.clamp(value(field)+(dy>0?step:-step),1,4096)));return true;
        }
        if(storage&&a>x+180){page=Math.clamp(page+(dy>0?-1:1),0,menu.entries.size()>36?1:0);return true;}
        return false;
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick){
        double a=event.x(), b=event.y(); int button=event.button();
        if(super.mouseClicked(event,doubleClick))return true;
        setFocused(null);
        for(var hit:hits)if(hit.inside(a-x,b-y)){
            if(button==0)hit.click.run();else if(button==1&&hit.alternate!=null)hit.alternate.run();
            return true;
        }
        return true;
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float partial){
        if(minecraft.player==null)return;
        hits.clear();tooltip=List.of();hint=null;
        mx=mouseX-x;my=mouseY-y;clock=ticks+partial;
        g.fill(0,0,width,height,0xdd020518);
        g.pose().pushMatrix();g.pose().translate((float)x,(float)y);
        AstralInterfaceRenderer.blit(g,BG,0,0,W,H);
        g.fillGradient(5,5,W-5,27,0xff252451,0xff171936);
        box(g,4,4,W-8,H-8,0x42121a36,EDGE);
        for(int dx:new int[]{5,W-6})for(int dy:new int[]{5,H-6}){
            int sx=dx<W/2?1:-1,sy=dy<H/2?1:-1;
            g.fill(dx,dy,dx+sx*7,dy+sy,0xffb6b9fe);
            g.fill(dx,dy,dx+sx,dy+sy*7,0xffb6b9fe);
        }
        star(g,14,15,GOLD,4);text(g,"Astral Logistics",24,11,PALE,106);
        orbit(g,137,14,96,COLORS[data.tint]);
        button(g,245,7,63,"‹ Nexus",false,"Return to storage",this::onClose);
        for(int i=0;i<TABS.length;i++){
            int n=i;button(g,10+i*60,30,58,TABS[i],tab==i,"Open "+TABS[i],()->showTab(n));
        }
        switch(tab){
            case 0,1,3 -> {picker(g);if(tab==0)stock(g);else if(tab==1)manifest(g);else kits(g);}
            case 2 -> builder(g);
            case 4 -> courier(g);
        }
        box(g,10,207,298,17,0xb50a112d,0xff465589);
        star(g,18,215,status.isEmpty()?LILAC:AQUA,2);
        String fallback=tab==2?"Select a hotbar slot to pin its exact item":tab==4?"Dispatch the current manifest":"Pick a sample from your pack or the Nexus";
        String line=hint!=null?hint:status.isEmpty()?fallback:status;
        text(g,line,25,212,hint==null?MUTED:GOLD,278);
        if(font.width(line)>278&&over(10,207,298,17))tooltip=List.of(Component.literal(line));
        g.pose().popMatrix();
        for(var f:List.of(amount,minimum))if(f.visible)f.extractRenderState(g,mouseX,mouseY,partial);
        if(!tooltip.isEmpty())g.setComponentTooltipForNextFrame(font,tooltip,mouseX,mouseY);
    }
    private void picker(GuiGraphicsExtractor g){
        box(g,178,52,130,150,INK,EDGE);
        button(g,184,58,45,"Pack",!storage,"Show inventory samples",()->{storage=false;page=0;});
        button(g,231,58,49,"Nexus",storage,"Use the current Nexus search results",()->storage=true);
        button(g,282,58,20,page==0?"›":"‹",false,"More items from this Nexus page",()->{if(storage&&menu.entries.size()>36)page=1-page;});
        for(int i=0;i<36;i++){
            int index=storage?36+page*36+i:(i+9)%36;
            ItemStack stack=storage?index-36<menu.entries.size()?menu.entries.get(index-36).stack():ItemStack.EMPTY:inv(index);
            int sx=186+(i%6)*19,sy=80+i/6*19;
            slot(g,sx,sy,18,stack,!stack.isEmpty()&&index==selection);
            if(!stack.isEmpty()){
                hit(sx,sy,18,18,()->{selection=index;selected=stack.copyWithCount(1);},null);
                if(over(sx,sy,18,18))itemTip(stack,"Select as an exact sample");
            }
        }
        slot(g,11,54,19,selected,true);
        text(g,selected.isEmpty()?"Choose an item":selected.getHoverName().getString(),34,60,selected.isEmpty()?MUTED:PALE,135);
        text(g,tab==0?"Target":"Count",89,82,LILAC,39);
    }
    private void stock(GuiGraphicsExtractor g){
        text(g,"Start",12,82,LILAC,32);
        button(g,11,99,87,"Set target",true,"Craft below Start until Target is reached",()->send(Action.STOCK,0));
        button(g,100,99,69,data.stock.active()?"Pause":"Resume",false,"Pause or resume all stock targets",()->send(Action.TOGGLE_STOCK,0));
        text(g,data.stock.active()?(localStock?"Keeping stock":"Other Nexus"):"Stock targets",12,124,GOLD,107);
        text(g,data.stock.lines.size()+" / 18",125,124,MUTED,46);
        grid(g,data.stock.lines,138,true);
        text(g,"Right-click to remove a rule",12,189,MUTED,160);
    }
    private void manifest(GuiGraphicsExtractor g){
        button(g,11,78,69,"Add line",true,"Add this amount or replace a matching line",()->send(Action.ADD_LINE,0));
        if(manifest<0){
            g.item(new ItemStack(AstralContent.ASTRAL_MANIFEST.get()),12,110);
            text(g,"Astral Manifest needed",32,114,GOLD,135);
            text(g,"Carry a manifest and use it",12,138,PALE,160);
            text(g,"while sneaking on a store",12,150,PALE,160);
            text(g,"to set the destination.",12,162,PALE,160);
            return;
        }
        button(g,11,100,51,"Book "+(manifest+1),false,"Cycle manifests in inventory slot order",()->chooseBook(true));
        var site=ManifestItem.site(book());
        text(g,site==null?"Unbound":site.pos().toShortString(),66,105,site==null?GOLD:AQUA,105);
        grid(g,SupplyBook.manifest(book(),minecraft.player.registryAccess()),123,false);
        button(g,11,169,73,"Fill once",true,"Deliver once using stored stock and optional crafting",()->send(Action.RUN,Mode.ONCE.ordinal()));
        button(g,86,169,84,"Courier ›",false,"Choose a repeat mode and color",()->showTab(4));
        text(g,"Right-click to remove a line",12,191,MUTED,161);
    }
    private void grid(GuiGraphicsExtractor g,List<Line> lines,int top,boolean stock){
        for(int i=0;i<18;i++){
            int n=i,a=10+i%9*18,b=top+i/9*21;
            Line entry=i<lines.size()?lines.get(i):null;
            var stack=entry==null?ItemStack.EMPTY:entry.key.sample();
            slot(g,a,b,18,stack,entry!=null&&entry.filling);
            if(entry==null)continue;
            long count=stock&&n<available.length?available[n]:entry.goal;
            int width=(int)Math.min(16,16.0*count/entry.goal);
            g.fill(a+1,b+18,a+17,b+20,0xff243360);
            g.fill(a+1,b+18,a+1+width,b+20,count<entry.low?GOLD:AQUA);
            if(!stock)g.itemDecorations(font,stack,a+1,b+1,String.valueOf(entry.goal));
            hit(a,b,18,18,()->{
                amount.setValue(String.valueOf(entry.goal));minimum.setValue(String.valueOf(entry.low));
                for(int k=0;k<36;k++)if(entry.key.matches(inv(k))){selected=entry.key.sample();selection=k;return;}
                for(int k=0;k<menu.entries.size();k++)if(entry.key.matches(menu.entries.get(k).stack())){selected=entry.key.sample();selection=k+36;return;}
                status="Select a matching sample to update this amount";
            },()->send(stock?Action.REMOVE_STOCK:Action.REMOVE_LINE,n));
            if(over(a,b,18,18))itemTip(stack,stock?"Available "+count+" • start "+entry.low+" • fill to "+entry.goal:"Requested "+entry.goal,"Right-click to remove");
        }
    }
    private void kits(GuiGraphicsExtractor g){
        button(g,11,78,70,"Deliver",true,"Send this quantity to available inventory slots",()->send(Action.DELIVER,0));
        button(g,11,99,84,craft?"Craft on":"Craft off",craft,"Request taught items when stock runs out",()->craft=!craft);
        button(g,97,99,72,"Stop",false,"Stop personal delivery. Existing crafts continue.",()->send(Action.STOP_PERSONAL,0));
        for(int i=0;i<3;i++){
            int n=i;
            button(g,11+i*53,122,51,"Kit "+(i+1),i==kit,"Preview saved loadout "+(i+1),()->kit=n);
        }
        var lines=data.kits.get(kit);
        if(lines.isEmpty())text(g,"Save a kit to reuse it later",12,151,MUTED,152);
        for(int i=0;i<Math.min(lines.size(),8);i++){
            Line line=lines.get(i);int sx=11+i*18;
            slot(g,sx,144,18,line.key.sample(),false);
            if(over(sx,144,18,18))itemTip(line.key.sample(),"Slot "+(line.slot+1)+" • "+line.goal);
        }
        if(lines.size()>8)text(g,"+",158,149,GOLD,12);
        button(g,11,167,77,"Save pack",false,"Replace this kit with current slots and counts",()->send(Action.SAVE_KIT,kit));
        button(g,90,167,79,"Refill kit",true,"Refill empty or matching slots without swapping gear",()->send(Action.FILL_KIT,kit));
        text(g,data.personal.active()?"Waiting for "+data.personal.lines.stream().filter(l->l.remaining>0).mapToInt(l->l.remaining).sum()+" items":lines.isEmpty()?"Personal delivery idle":lines.size()+" saved slots",12,190,MUTED,157);
    }
    private void builder(GuiGraphicsExtractor g){
        box(g,10,54,298,46,INK,EDGE);
        g.item(new ItemStack(AstralContent.BUILDER_ATTUNEMENT.get()),17,68);
        text(g,"Builder's Attunement",40,64,GOLD,174);
        text(g,upgraded?"Bound orb connected":"Attune a bound handheld Nexus",40,80,upgraded?AQUA:LILAC,176);
        text(g,"Target",213,76,LILAC,40);
        for(int i=0;i<9;i++){
            int n=i,a=16+i*32;
            Line line=data.builder.lines.stream().filter(l->l.slot==n).findFirst().orElse(null);
            var sample=line==null?inv(i):line.key.sample();
            slot(g,a,111,28,sample,line!=null);
            center(g,line==null?String.valueOf(i+1):"×"+line.goal,a+14,143,line==null?MUTED:AQUA);
            hit(a,111,28,28,()->send(Action.HOTBAR,n),null);
            if(over(a,111,28,28))itemTip(sample,line==null?"Pin this slot":"Release this slot","Empty slots refill with the exact saved item.");
        }
        var b=data.builder;
        button(g,10,160,82,b.active()?"Pause":"Resume",b.active(),"Keep the selected slots supplied",()->send(Action.TOGGLE_BUILDER,0));
        button(g,95,160,97,b.crafting?"Craft on":"Craft off",b.crafting,"Allow requests for taught replacements",()->send(Action.BUILDER_CRAFT,0));
        button(g,195,160,113,b.returns?"Return excess":"Keep excess",b.returns,"Send excess matching items back to storage",()->send(Action.RETURN_EXCESS,0));
        text(g,!localBuilder&&b.origin!=null?"Pinned at another Nexus":upgraded?"Click to pin or release. Other items stay in place.":"Use the upgrade with an Astral Nexus in your offhand.",12,188,MUTED,293);
    }
    private void courier(GuiGraphicsExtractor g){
        int tint=COLORS[data.tint];
        box(g,10,53,298,52,INK,EDGE);
        g.item(new ItemStack(AstralContent.ASTRAL_MANIFEST.get()),18,60);
        var site=ManifestItem.site(book());
        var lines=manifest<0?List.<Line>of():SupplyBook.manifest(book(),minecraft.player.registryAccess());
        text(g,manifest<0?"No manifest":lines.size()==1?"1 line":lines.size()+" lines",38,64,PALE,75);
        orbit(g,112,67,80,tint);
        if(!lines.isEmpty()){
            var l=lines.get((ticks/50)%lines.size());
            int shift=(int)(74*((clock%50)/50.0));
            g.item(l.key.sample(),105+shift,58);
        }
        g.item(new ItemStack(Items.BARREL),199,59);
        text(g,site==null?"Unbound":site.pos().toShortString(),218,64,site==null?GOLD:AQUA,85);
        button(g,16,81,78,"Next book",false,"Select a different Astral Manifest",()->chooseBook(true));
        for(int i=0;i<COLORS.length;i++){
            int n=i,a=106+i*18;
            box(g,a,83,14,14,0x45000000|COLORS[i],i==data.tint?PALE:EDGE);
            star(g,a+7,90,COLORS[i],4);
            hit(a,83,14,14,()->send(Action.TINT,n),null);
            if(over(a,83,14,14))hint="Select courier glow and trail color";
        }
        button(g,223,81,79,craft?"Craft on":"Craft off",craft,"Craft shortages in fill modes",()->craft=!craft);
        for(int i=1;i<Mode.values().length;i++){
            Mode option=Mode.values()[i];
            button(g,10+(i-1)%4*75,111+(i-1)/4*21,73,MODES[i],mode==option,HELP[i],()->mode=option);
        }
        text(g,HELP[mode.ordinal()],12,156,LILAC,294);
        var work=data.dispatch;
        text(g,work.active()?MODES[work.mode.ordinal()]+" • "+(work.armed?"running":"awaiting pulse"):"Courier idle",12,182,work.active()?AQUA:MUTED,158);
        button(g,172,176,136,work.active()?"Stop courier":"Dispatch",true,work.active()?"Stop this order. Accepted crafts finish.":"Start with a copy of the current list",()->send(work.active()?Action.STOP:Action.RUN,mode.ordinal()));
    }
    private boolean over(int a,int b,int w,int h){return mx>=a&&mx<a+w&&my>=b&&my<b+h;}
    private void hit(int a,int b,int w,int h,Runnable run,Runnable alternate){hits.add(new Hit(a,b,w,h,run,alternate));}
    private void itemTip(ItemStack item,String... lines){
        var result=new ArrayList<Component>();
        if(!item.isEmpty())result.add(item.getHoverName());
        for(String line:lines)result.add(Component.literal(line).withColor(MUTED&0xffffff));
        tooltip=result;
    }
    private void slot(GuiGraphicsExtractor g,int a,int b,int width,ItemStack stack,boolean active){
        boolean hover=over(a,b,width,width);
        box(g,a,b,width,width,hover?0xff36436e:active?0xff173d57:0xff0c1330,hover?GOLD:active?AQUA:0xff435080);
        if(!stack.isEmpty())g.item(stack,a+(width-16)/2,b+(width-16)/2);
        if(active)g.fill(a+2,b+width-2,a+width-2,b+width-1,AQUA);
    }
    private void button(GuiGraphicsExtractor g,int a,int b,int w,String caption,boolean active,String tip,Runnable run){
        boolean hover=over(a,b,w,17);
        box(g,a,b,w,17,hover?0xff3a4570:active?0xff193d58:0xff1c2148,hover?GOLD:active?AQUA:EDGE);
        g.fill(a+2,b+1,a+w-2,b+2,hover?0xff716596:active?0xff34717c:0xff393f70);
        center(g,font.plainSubstrByWidth(caption,w-4),a+w/2,b+5,hover?GOLD:active?AQUA:PALE);
        if(hover)hint=tip;
        hit(a,b,w,17,run,null);
    }
    private void text(GuiGraphicsExtractor g,String caption,int a,int b,int color,int max){
        g.text(font,font.plainSubstrByWidth(caption,max),a,b,color,false);
    }
    private void center(GuiGraphicsExtractor g,String caption,int a,int b,int color){
        g.text(font,caption,a-font.width(caption)/2,b,color,false);
    }
    private static void box(GuiGraphicsExtractor g,int a,int b,int w,int h,int fill,int edge){
        g.fill(a+1,b+1,a+w-1,b+h-1,fill);
        g.fill(a+1,b,a+w-1,b+1,edge);g.fill(a+1,b+h-1,a+w-1,b+h,edge);
        g.fill(a,b+1,a+1,b+h-1,edge);g.fill(a+w-1,b+1,a+w,b+h-1,edge);
    }
    private static void star(GuiGraphicsExtractor g,int a,int b,int color,int radius){
        color|=0xff000000;
        g.fill(a-radius,b,a+radius+1,b+1,color);g.fill(a,b-radius,a+1,b+radius+1,color);
        if(radius>2)g.fill(a-1,b-1,a+2,b+2,color);
        g.fill(a,b,a+1,b+1,PALE);
    }
    private void orbit(GuiGraphicsExtractor g,int a,int b,int length,int tint){
        for(int i=0;i<=length;i+=3){
            int d=(int)(Math.sin(i*6.283/length)*3);
            g.fill(a+i,b+d,a+i+2,b+d+1,EDGE);
        }
        for(int i=0;i<3;i++){
            int offset=(int)((clock*1.46+length*i/3.0)%length);
            star(g,a+offset,b+(int)(Math.sin(offset*6.283/length)*3),i==1?GOLD:tint,i==0?3:1);
        }
    }
}
