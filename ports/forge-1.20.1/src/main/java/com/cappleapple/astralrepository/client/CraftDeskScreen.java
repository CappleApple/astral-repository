package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.network.CraftDeskPackets;
import com.cappleapple.astralrepository.network.CraftDeskPackets.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.cappleapple.astralrepository.platform.PacketDistributor;

/** A layered view keeps the server menu and the Nexus's personal grid alive. */
public final class CraftDeskScreen extends Screen {
    private static final int INK=0xffeef0ff, IRIS=0xffc2b8ff, SOFT=0xffa5add7, CYAN=0xff7feee4,
            GOLD=0xffffd08a, ROSE=0xffff98a9, RULE=0xff484d80;
    private static final ResourceLocation SKY=new ResourceLocation("astral_repository","textures/gui/rune_settings.png");
    private static final String[] TABS={"Plan","Library","Orders"};
    private static final int ROW=26, START=86;
    private static int next;
    private final NexusScreen parent;
    private final List<Hit> hits=new ArrayList<>();
    private final Set<Integer> folded=new HashSet<>();
    private final Set<String> chosen=new LinkedHashSet<>();
    private final ArrayList<Component> tooltip=new ArrayList<>();
    private record Hit(int x,int y,int width,int height,Runnable action) {
        boolean contains(double mx,double my){return mx>=x&&mx<x+width&&my>=y&&my<y+height;}
    }
    private ItemStack target;
    private int left,top,w,h,rows,tab,scroll,token,cooldown,age,mx,my;
    private String count,query="",collection="";
    private AstralEditBox amount,search,section;
    private boolean toTotal,catalogue;
    private Page page;
    private Row selected;
    private Operation pending;
    private boolean refreshing;
    private RecipeConstellation diagram;

    public CraftDeskScreen(NexusScreen parent,ItemStack target,int count,int tab){
        super(Component.literal("Astral Workshop"));
        this.parent=parent;this.target=target.copy();this.count=Integer.toString(com.cappleapple.astralrepository.platform.Backport.clamp(count,1,4096));
        this.tab=tab==0&&target.isEmpty()?1:tab;
    }
    public static void setup(){
        CraftDeskPackets.receiver=p->{if(Minecraft.getInstance().screen instanceof CraftDeskScreen desk)desk.accept(p);};
    }
    public static void open(NexusScreen parent,ItemStack target,int count,int tab){
        Minecraft.getInstance().pushGuiLayer(new CraftDeskScreen(parent,target,count,tab));
    }
    public boolean ready(){return page!=null && !refreshing;}
    public Page displayedPage(){return page;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.popGuiLayer();}
    @Override protected void init(){
        w=Math.min(width-8,450);
        rows=com.cappleapple.astralrepository.platform.Backport.clamp((height-124)/ROW,3,10);
        h=rows*ROW+116;
        left=(width-w)/2;top=(height-h)/2;
        amount=field(w-167,34,45,"Qty",4,count);
        amount.setFilter(s->s.matches("[0-9]{0,4}"));
        amount.setResponder(s->{count=s;queueRefresh();});
        search=field(12,34,w-110,"Search products, recipes or collections",64,query);
        search.setResponder(s->{query=s;scroll=0;queueRefresh();});
        section=field(12,h-24,w-161,"Collection name",32,collection);
        section.setResponder(s->collection=s);
        controls();
        if(page==null)refresh();
    }
    private AstralEditBox field(int x,int y,int width,String hint,int max,String value){
        var f=new AstralEditBox(font,left+x,top+y,width,18,Component.literal(hint));
        f.setMaxLength(max);f.setHint(Component.literal(font.plainSubstrByWidth(hint,width-14)));
        f.setValue(value);return addRenderableWidget(f);
    }
    private void controls(){
        amount.visible=tab==0;search.visible=tab==1;section.visible=tab==1&&catalogue;
        setFocused(null);
    }
    private void queueRefresh(){cooldown=6;page=null;token=++next;refreshing=false;}
    private void change(int mode){
        if(mode==0&&target.isEmpty())return;
        tab=mode;scroll=0;selected=null;folded.clear();page=null;controls();refresh();
    }
    private int quantity(){return count.isEmpty()?0:Integer.parseInt(count);}
    private void refresh(){
        ask(tab==2?Operation.JOURNAL:tab==1?catalogue?Operation.CATALOGUE:Operation.SHELVES:
                toTotal?Operation.TOTAL:Operation.PLAN,List.of());
    }
    private void ask(Operation op,List<String> keys){
        cooldown=0;token=++next;pending=op;refreshing=true;
        var input=switch(op){
            case COPY -> selected.icon();
            case ORDER,FILL,PLAN,TOTAL,MAX -> target;
            default -> ItemStack.EMPTY;
        };
        int n=op==Operation.MAX?1:quantity();
        PacketDistributor.sendToServer(new Action(parent.getMenu().containerId,token,op,input,n,query,collection,keys));
    }
    private void accept(Page response){
        if(response.menu()!=parent.getMenu().containerId||response.token()!=token)return;
        page=response;refreshing=false;
        diagram=tab==0?RecipeConstellation.create(page):null;
        if(pending==Operation.MAX&&response.amount()>0){
            count=Integer.toString(response.amount());
            amount.setValue(count);
            cooldown=0;page=response;
        }
        if(pending==Operation.INSCRIBE)chosen.clear();
        String key=selected==null?"":selected.key();
        selected=page.rows().stream().filter(r->r.key().equals(key)).findFirst().orElse(null);
        folded.clear();
        if(page.message().startsWith("Previous plan") || page.message().startsWith("Please refresh"))cooldown=6;
    }
    @Override public void tick(){
        age++;
        if(minecraft.player==null || minecraft.player.containerMenu!=parent.getMenu()){onClose();return;}
        if(cooldown>0&&--cooldown==0)refresh();
        else if(tab==2&&age%16==0&&!refreshing)refresh();
    }
    private void pick(Row row){
        target=row.icon().copyWithCount(1);
        if(tab==2){count=Long.toString(com.cappleapple.astralrepository.platform.Backport.clamp(row.amount(),1,4096));amount.setValue(count);}
        toTotal=false;change(0);
    }
    /** A volume key ends in the packed shelf position and slot. Dimension paths may contain slashes. */
    private net.minecraft.core.BlockPos selectedShelf(){
        if(selected==null||minecraft.level==null)return null;
        String key=selected.key();
        int slot=key.lastIndexOf('/'), pos=key.lastIndexOf('/',slot-1);
        if(pos<1||!key.substring(0,pos).equals(minecraft.level.dimension().location().toString()))return null;
        try{return net.minecraft.core.BlockPos.of(Long.parseLong(key.substring(pos+1,slot)));}
        catch(NumberFormatException invalid){return null;}
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(button==0)for(var hit:List.copyOf(hits))if(hit.contains(x-left,y-top)){
            setFocused(null);hit.action.run();hits.clear();return true;
        }
        return super.mouseClicked(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double dy){
        if(dy==0)return false;
        if(tab==0&&amount.isMouseOver(x,y)){
            int step=hasControlDown()?100:hasShiftDown()?10:1;
            amount.setValue(Integer.toString(com.cappleapple.astralrepository.platform.Backport.clamp(quantity()+(dy>0?step:-step),1,4096)));
        }else scroll=com.cappleapple.astralrepository.platform.Backport.clamp(scroll+(dy>0?-1:1),0,Math.max(0,visible().size()-rows));
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==257||key==335){refresh();return true;}
        return super.keyPressed(key,scan,modifiers);
    }
    private List<Integer> visible(){
        var result=new ArrayList<Integer>();
        if(page==null)return result;
        int hideBelow=Integer.MAX_VALUE;
        for(int i=0;i<page.rows().size();i++){
            var row=page.rows().get(i);
            if(row.depth()>hideBelow)continue;
            result.add(i);
            hideBelow=folded.contains(i)?row.depth():Integer.MAX_VALUE;
        }
        return result;
    }
    private boolean over(int x,int y,int width,int height){return mx>=x&&mx<x+width&&my>=y&&my<y+height;}
    private void hint(String text){
        for(String line:text.split("\n"))if(!line.isBlank())
            minecraft.font.getSplitter().splitLines(line,Math.max(110,Math.min(254,width-34)),net.minecraft.network.chat.Style.EMPTY,
                    false,(style,start,end)->tooltip.add(Component.literal(line.substring(start,end))));
    }
    private void text(GuiGraphics g,String s,int x,int y,int color,int room){
        if(room<8)return;
        String clipped=font.width(s)>room?font.plainSubstrByWidth(s,room-font.width("…"))+"…":s;
        g.drawString(font,clipped,x,y,color,false);
    }
    private void right(GuiGraphics g,String s,int x,int y,int color){text(g,s,x-font.width(s),y,color,font.width(s)+2);}
    private void star(GuiGraphics g,int x,int y,int scale,int color){
        g.fill(x-scale,y,x+scale+1,y+1,color);g.fill(x,y-scale,x+1,y+scale+1,color);
        if(scale>=3)g.fill(x-1,y-1,x+2,y+2,color);
        g.fill(x,y,x+1,y+1,0xffffffff);
    }
    private void button(GuiGraphics g,int x,int y,int width,String label,boolean active,boolean enabled,String tip,Runnable action){
        boolean hover=over(x,y,width,18);
        int border=enabled?(hover?CYAN:active?0xff709eaf:RULE):0xff313354;
        g.fill(x+1,y,x+width-1,y+18,border);
        g.fill(x,y+1,x+width,y+17,border);
        g.fillGradient(x+1,y+1,x+width-1,y+17,hover&&enabled?0xff435397:active?0xff2d4668:0xff292954,
                active?0xff162e48:0xff151832);
        int color=enabled?(active||hover?CYAN:INK):0xff8689a6;
        text(g,label,x+Math.max(4,(width-font.width(label))/2),y+5,color,width-7);
        if(enabled)hits.add(new Hit(x,y,width,18,action));
        if(hover)hint(tip);
    }
    private void medallion(GuiGraphics g,ItemStack item,int x,int y){
        for(int i=0;i<28;i++){
            double a=i*Math.PI/14;
            int px=x+(int)Math.round(Math.cos(a)*13),py=y+(int)Math.round(Math.sin(a)*12);
            g.fill(px,py,px+1,py+1,i%7==0?GOLD:0xff7374bd);
        }
        double angle=age*.045;
        star(g,x+(int)(Math.cos(angle)*13),y+(int)(Math.sin(angle)*12),2,CYAN);
        g.renderItem(item,x-8,y-8);
    }
    private void header(GuiGraphics g){
        g.fill(0,0,w,h,0xff090d21);
        AstralInterfaceRenderer.blit(g,SKY,1,1,w-2,h-2);
        g.fillGradient(2,2,w-2,h-2,0xc2222152,0xd00b102a);
        g.renderOutline(0,0,w,h,0xff8786d9);g.renderOutline(2,2,w-4,h-4,0xff3a4077);
        for(int x:new int[]{3,w-4})for(int y:new int[]{3,h-4})star(g,x,y,2,GOLD);
        star(g,16,15,5,GOLD);star(g,21,10,1,CYAN);
        text(g,w>=354?"Astral Workshop":"Workshop",28,11,IRIS,w-226);
        for(int i=0;i<3;i++){
            int x=w-198+i*54;int mode=i;
            boolean hover=over(x,6,54,20);
            if(tab==i || hover)g.fillGradient(x,6,x+54,26,0x003978c2,tab==i?0x803794a6:0x5b666dbc);
            text(g,TABS[i],x+(54-font.width(TABS[i]))/2,11,tab==i?CYAN:SOFT,53);
            if(tab==i)g.fill(x+4,24,x+50,25,CYAN);
            if(i!=0||!target.isEmpty())hits.add(new Hit(x,6,54,20,()->change(mode)));
            else if(hover)hint("Select a tome in the Library to plan a craft.");
        }
        button(g,w-28,6,19,"×",false,true,"Return to the Nexus",this::onClose);
        g.fill(8,26,w-8,27,RULE);
        if(tab==0){
            medallion(g,target,26,46);
            text(g,target.getHoverName().getString(),46,35,INK,w-219);
            text(g,page==null?"Checking stock":page.stored()+" in storage",46,47,SOFT,w-219);
            button(g,w-119,34,70,toTotal?"To total":"Additional",toTotal,true,
                    "Additional makes new items. To total subtracts stock and active orders.",()->{toTotal=!toTotal;page=null;refresh();});
            button(g,w-46,34,34,"Max",false,!refreshing,"Largest batch found from local materials and workstations, up to 4096.",
                    ()->{toTotal=false;page=null;ask(Operation.MAX,List.of());});
        }else if(tab==1){
            button(g,w-94,34,82,catalogue?"My shelves":"Bulk inscribe",catalogue,true,
                    "Switch between the network's shelves and available recipes.",()->{catalogue=!catalogue;query="";search.setValue("");chosen.clear();change(1);});
        }else{
            medallion(g,new ItemStack(Items.CLOCK),26,46);
            text(g,"My crafting orders",46,36,INK,w-151);
            text(g,"Select an order for controls",46,48,SOFT,w-151);
            boolean alerts=page!=null&&page.alerts();
            button(g,w-99,34,87,alerts?"Alerts on":"Alerts off",alerts,true,"Show completed crafts above your hotbar.",
                    ()->ask(Operation.ALERTS,List.of()));
        }
        String status=page==null?"Calculating"+".".repeat((age/6)%4):page.message();
        int statusRoom=w-24;
        if(tab==0&&page!=null&&page.ticks()>0){
            String time="~"+String.format(Locale.ROOT,"%.1f",page.ticks()/20d)+"s work";
            right(g,time,w-13,64,GOLD);statusRoom-=font.width(time)+8;
            if(over(w-20-font.width(time),61,font.width(time)+10,13))hint("Combined recipe time before parallelism, travel, fuel, power or waiting.");
        }
        text(g,status,13,64,tab==0&&page!=null&&page.amount()==0?GOLD:IRIS,statusRoom);
        if(over(12,61,statusRoom,12))hint(status);
        g.fill(11,77,w-11,78,RULE);
    }
    private static String compact(long n){
        if(n>=1000000000)return (n/1000000000)+"G";
        if(n>=1000000)return (n/1000000)+"M";
        if(n>=10000)return (n/1000)+"k";
        return Long.toString(n);
    }
    private String process(String name){
        return switch(name){
            case "crafting","smelting","blasting","smoking","stonecutting","brewing" -> RecipeProcessLabels.describe("minecraft:"+name);
            default -> name;
        };
    }
    private void drawRow(GuiGraphics g,Row row,int index,int y){
        int x=12, end=w-18;
        boolean hover=over(x,y,end-x,ROW-1);
        boolean active=tab==1&&catalogue?chosen.contains(row.key()):selected==row;
        int accent=switch(row.kind()){
            case CONFLICT,SHORTAGE -> ROSE;
            case STOCK,ACTIVE,RECIPE -> CYAN;
            case DUPLICATE,EXTERNAL,BYPRODUCT -> GOLD;
            default -> IRIS;
        };
        g.fill(x,y,end,y+ROW-1,active?0xe4294269:hover?0xde2a315f:index%2==0?0xb01e2247:0xb0171a39);
        g.fill(x,y,x+2,y+ROW-1,active?CYAN:accent&0x88ffffff);
        int indent=Math.min(6,row.depth())*9;
        if(tab==0){
            for(int d=0;d<indent;d+=9)g.fill(x+10+d,y-1,x+11+d,y+26,0xff434c77);
            if(indent>0)g.fill(x+1+indent,y+12,x+11+indent,y+13,0xff8291c8);
            star(g,x+10+indent,y+12,folded.contains(index)?4:2,accent);
        }
        int itemX=x+(tab==0?18+indent:6);
        g.fill(itemX-1,y+3,itemX+18,y+22,0xa00b1127);
        g.renderItem(row.icon(),itemX,y+5);
        int textX=itemX+23;
        String sub=row.label(),value="",extra="";
        if(tab==0){
            sub=process(row.label());
            if(row.kind()==Kind.SHORTAGE)value="Need "+compact(row.amount());
            else if(row.kind()==Kind.STOCK)value="Use "+compact(row.stock());
            else if(row.kind()==Kind.BYPRODUCT)value=(row.stock()==row.amount()?"":compact(row.stock())+"–")+compact(row.amount());
            else {
                value="Make "+compact(row.amount());
                if(row.stock()>0)extra="Use "+compact(row.stock());
                if(row.extra()>0)extra+=(extra.isEmpty()?"":"  ")+"+"+compact(row.extra())+" extra";
            }
            if(folded.contains(index))sub="+  "+sub;
        }else if(tab==1){
            if(catalogue){sub=process(row.label());value=active?"Selected":"Choose";extra="Yield "+compact(row.amount());}
            else{
                sub=row.detail().split("\n",2)[0]+"  /  "+row.label();
                value=switch(row.kind()){case CONFLICT->"Conflict";case DUPLICATE->"Duplicate";default->row.extra()>0?"Preferred":"Taught";};
                if(row.stock()>0)extra=row.stock()+" blocked";
            }
        }else{
            value="× "+compact(row.amount());
            sub=row.label().substring(0,1)+row.label().substring(1).toLowerCase(Locale.ROOT);
            if(row.kind()==Kind.ACTIVE&&row.extra()>0){
                extra=row.stock()+" / "+row.extra();
                g.fill(textX,y+23,end-7,y+24,RULE);
                g.fill(textX,y+23,textX+(int)((end-7-textX)*com.cappleapple.astralrepository.platform.Backport.clamp((double)row.stock()/row.extra(),0,1)),y+24,CYAN);
            }
        }
        text(g,row.icon().getHoverName().getString(),textX,y+3,INK,end-textX-14-font.width(value));
        text(g,sub,textX,y+14,SOFT,end-textX-14-font.width(extra));
        right(g,value,end-7,y+3,active?CYAN:accent);
        if(!extra.isBlank())right(g,extra,end-7,y+14,GOLD);
        hits.add(new Hit(x,y,end-x,ROW-1,()->{
            if(tab==0){
                if(index+1<page.rows().size()&&page.rows().get(index+1).depth()>row.depth()&&!folded.remove(index))folded.add(index);
            }else if(tab==1&&catalogue){
                if(!chosen.remove(row.key())&&chosen.size()<16)chosen.add(row.key());
            }else selected=row;
        }));
        if(hover){
            tooltip.add(row.icon().getHoverName());
            if(row.kind()==Kind.BYPRODUCT)hint("Declared output per operation. Actual yields may vary.");
            else if(tab==0&&row.kind()!=Kind.SHORTAGE){
                hint(row.stock()+" from "+row.key()+" available");
                if(row.amount()>0)hint(row.amount()+" planned  /  "+row.extra()+" surplus");
                if(index+1<page.rows().size()&&page.rows().get(index+1).depth()>row.depth())hint("Click to fold this branch");
            }else if(tab==1&&!catalogue){
                hint("Shelf "+row.label()+"\n"+row.amount()+" matching tome(s)  /  "+row.stock()+" blocked recipes");
                if(row.kind()==Kind.CONFLICT)hint("Tomes differ. All exclusions apply.");
            }
            hint(row.detail());
        }
    }
    private void footer(GuiGraphics g){
        int y=h-24;
        if(tab==0){
            String label=page!=null&&page.amount()>0?"Craft "+page.amount():"Craft";
            text(g,"Preview only  •  stock can change",12,y+5,SOFT,w-167);
            button(g,w-151,y,56,"Refresh",false,!refreshing,"Recalculate without reserving materials.",this::refresh);
            button(g,w-90,y,78,label,true,ready()&&page.amount()>0,"Submit a new order using current stock.",()->{
                ask(toTotal?Operation.FILL:Operation.ORDER,List.of());onClose();
            });
        }else if(tab==1){
            if(catalogue)button(g,w-144,y,132,"Inscribe "+chosen.size()+" / 16",true,ready()&&!chosen.isEmpty()&&page.stored()>=chosen.size(),
                    "Select up to 16 recipes. Each uses one blank inventory tome. Place finished tomes on shelves.",
                    ()->ask(Operation.INSCRIBE,List.copyOf(chosen)));
            else{
                if(selected==null)text(g,"Select a tome",12,y+5,SOFT,w-178);
                else{
                    var shelf=selectedShelf();
                    button(g,12,y,84,"Trace shelf",false,shelf!=null,
                            shelf==null?"This shelf is in another dimension.":"Highlight the shelf in the world.",
                            ()->{WorldVisuals.trace(List.of(shelf));onClose();parent.onClose();});
                }
                button(g,w-166,y,72,"Duplicate",false,selected!=null,"Copy this volume into a blank inventory tome.",
                        ()->ask(Operation.COPY,List.of(selected.key())));
                button(g,w-90,y,78,"Plan craft",true,selected!=null,"Preview this product.",()->pick(selected));
            }
        }else{
            boolean local=selected!=null&&selected.kind()==Kind.ACTIVE;
            button(g,12,y,66,"First",false,local,"Move to the front of your queue.",()->ask(Operation.FIRST,List.of(selected.key())));
            button(g,82,y,66,"Last",false,local,"Move to the back of your queue.",()->ask(Operation.LAST,List.of(selected.key())));
            button(g,w-103,y,91,"Plan again",true,selected!=null,"Review this amount before ordering.",()->pick(selected));
        }
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial){
        mx=mouseX-left;my=mouseY-top;hits.clear();tooltip.clear();
        g.fill(0,0,width,height,0xbd03061a);
        g.pose().pushPose();g.pose().translate(left,top,0);
        g.fill(-2,-2,w+3,h+4,0x99000011);header(g);
        var indexes=visible();
        scroll=com.cappleapple.astralrepository.platform.Backport.clamp(scroll,0,Math.max(0,indexes.size()-rows));
        for(int i=0;i<rows&&scroll+i<indexes.size();i++){
            int index=indexes.get(scroll+i);
            drawRow(g,page.rows().get(index),index,START+i*ROW);
        }
        if(page!=null&&diagram!=null&&tab==0&&rows-indexes.size()>=3){
            int y=START+indexes.size()*ROW+3;
            var hover=diagram.draw(g,font,12,y,w-30,h-31-y,mx,my);
            if(hover!=null){
                tooltip.add(hover.icon().getHoverName());
                hint(hover.stock()+" from storage  /  "+hover.amount()+" planned");
            }
        }
        if(indexes.isEmpty()){
            int cy=START+rows*ROW/2;
            medallion(g,new ItemStack(page==null?Items.AMETHYST_SHARD:tab==1?Items.BOOK:Items.CLOCK),w/2,cy-8);
            String line=page==null?"Reading the network":tab==2?"No recent orders":tab==1?"No matching volumes":"No local plan";
            text(g,line,(w-font.width(line))/2,cy+12,IRIS,w-22);
        }
        if(indexes.size()>rows){
            int track=rows*ROW;int thumb=Math.max(12,track*rows/indexes.size());
            int offset=scroll*(track-thumb)/(indexes.size()-rows);
            g.fill(w-14,START,w-11,START+track,RULE);
            g.fill(w-14,START+offset,w-11,START+offset+thumb,CYAN);
        }
        footer(g);
        g.pose().popPose();
        // Screen.render would blur the live parent again. Draw only the three text controls.
        for(var f:List.of(amount,search,section))if(f.visible)f.render(g,mouseX,mouseY,partial);
        if(!tooltip.isEmpty())g.renderComponentTooltip(font,tooltip,mouseX,mouseY);
    }
}
