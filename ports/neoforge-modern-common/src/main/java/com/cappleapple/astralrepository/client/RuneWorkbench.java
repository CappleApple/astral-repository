package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.content.RuneProgram;
import com.cappleapple.astralrepository.content.RuneProgram.*;
import com.cappleapple.astralrepository.network.RuneSettingsPackets.*;
import java.util.*;
import java.util.function.IntConsumer;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;

/** Side rail and isolated rule editor. The underlying container and its transaction queue stay open. */
final class RuneWorkbench {
    private enum Tab {
        FILTER(Items.SPYGLASS,"Find items, fluids, #tags or @mods"),
        LOGIC(Items.AMETHYST_SHARD,"Conditions, projections and redstone"),
        COPY(Items.WRITABLE_BOOK,"Copy design, rules, conditions and targets"),
        PASTE(Items.WRITTEN_BOOK,"Paste settings. Shift-click to replace links too.");
        final ItemStack icon;
        final String tip;
        Tab(Item item,String tip){icon=new ItemStack(item);this.tip=tip;}
    }
    private static final int W=304,H=222;
    private static final int INK=0xff0c1027, EDGE=0xff5767a3, HAZE=0xff9caee2,
        LIGHT=0xffece8ff, AQUA=0xff78f4e4, GOLD=0xffffd28c, VIOLET=0xffc4acff;
    private final Font font=Minecraft.getInstance().font;
    private final RuneSettingsScreen parent;
    private final RuneFilterSearch catalogue;
    private final List<Zone> zones=new ArrayList<>();
    private record Zone(int x,int y,int w,int h,IntConsumer click) {
        boolean has(double mx,double my){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
    }
    private final List<EditBox> fields=new ArrayList<>();
    private final List<Clause> rows=new ArrayList<>();
    private Tab view;
    private Output output;
    private boolean any;
    private RuneFilterSearch.Category category=RuneFilterSearch.Category.ALL;
    private List<RuneFilterSearch.Option> options=List.of();
    private int offset,x,y,mx,my;
    private String tooltip="",feedback="";
    private long messageUntil;
    RuneWorkbench(RuneSettingsScreen parent,RuneFilterSearch catalogue){this.parent=parent;this.catalogue=catalogue;}
    private Page page(){return parent.currentPage();}
    boolean open(){return view!=null;}
    void close(){view=null;zones.clear();fields.clear();parent.setFocused(null);}
    void receive(Page page){
        feedback=page.accepted()?page.status():"";
        messageUntil=Util.getMillis()+1450;
    }
    void show(boolean logic){
        close();x=(parent.width-W)/2;y=(parent.height-H)/2;
        if(logic){
            view=Tab.LOGIC;var p=page().program();output=p.output();any=p.any();
            rows.clear();rows.addAll(p.clauses());
            for(var row:rows)threshold(row.threshold());
        }else{
            view=Tab.FILTER;
            var query=field(12,29,280,"Find a rule");
            query.setHint(Component.literal("Item name, fluid, #tag or @mod"));
            query.setResponder(v->search());query.setFocused(true);search();
        }
    }
    private void search(){
        offset=0;options=catalogue.search(fields.getFirst().getValue(),category);
    }
    private AstralEditBox field(int dx,int dy,int width,String name){
        var field=new AstralEditBox(font,x+dx,y+dy,width,18,Component.literal(name));fields.add(field);return field;
    }
    private void threshold(long number){
        var box=field(169,80+(fields.size()*25),69,"Amount");
        box.setMaxLength(19);box.setFilter(v->v.matches("[0-9]*"));box.setValue(Long.toString(number));
    }
    private void add(){
        if(rows.size()>=4)return;
        int slot=page().rules().isEmpty()?0:rows.size()%page().rules().size();
        var row=output==Output.STOCKKEEP&&rows.isEmpty()?new Clause(Metric.STOCK,0,Comparison.BELOW,16,false):new Clause(page().rules().isEmpty()?Metric.JOBS:Metric.STOCK,slot,Comparison.AT_LEAST,slot==0&&page().rules().isEmpty()?1:64,false);
        rows.add(row);threshold(row.threshold());
    }
    private void remove(int row){
        fields.remove(row);rows.remove(row);
        for(int i=0;i<fields.size();i++)fields.get(i).setY(y+80+i*25);
        if(rows.isEmpty())output=Output.NORMAL;
    }
    private void change(int i,int column,int button){
        var row=rows.get(i);
        int step=button==1?-1:1;
        var metric=row.metric();int slot=row.slot();var op=row.comparison();boolean invert=row.not();
        switch(column){
            case 0 -> metric=Metric.values()[Math.floorMod(metric.ordinal()+step,Metric.values().length)];
            case 1 -> slot=Math.floorMod(slot+step,Math.max(1,page().rules().size()));
            case 2 -> op=Comparison.values()[Math.floorMod(op.ordinal()+step,Comparison.values().length)];
            case 3 -> invert=!invert;
        }
        rows.set(i,new Clause(metric,slot,op,row.threshold(),invert));
    }
    private void save(){
        var out=new ArrayList<Clause>();
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);
            try{
                long amount=Long.parseLong(fields.get(i).getValue());
                if(row.metric().resource&&row.slot()>=page().rules().size()){
                    feedback="Add a filter entry for this row first.";messageUntil=Util.getMillis()+2000;return;
                }
                out.add(new Clause(row.metric(),row.slot(),row.comparison(),amount,row.not()));
            }catch(NumberFormatException e){fields.get(i).setTextColor(0xffff8899);return;}
        }
        parent.runOperation(Operation.SET_PROGRAM,new RuneProgram(output,any,out).encode());close();
    }
    boolean click(net.minecraft.client.input.MouseButtonEvent event,boolean doubleClick){
        double mouseX=event.x(),mouseY=event.y();int button=event.button();
        if(!open()){
            int dx=(int)mouseX-parent.panelLeft(),dy=(int)mouseY-parent.panelTop()-6;
            if(dx>=-26&&dx<-2&&dy>=0&&dy<108){
                if(parent.pendingChanges())return true;
                switch(Tab.values()[dy/27]){
                    case FILTER -> show(false);
                    case LOGIC -> show(true);
                    case COPY -> parent.runOperation(Operation.COPY,"");
                    case PASTE -> {if(page().copied())parent.runOperation(AstralInput.hasShiftDown()?Operation.PASTE_LINKS:Operation.PASTE,"");}
                }
                return true;
            }
            return false;
        }
        for(var field:fields)field.setFocused(field.isMouseOver(mouseX,mouseY));
        for(var field:fields)if(field.isFocused()){field.mouseClicked(event,doubleClick);return true;}
        for(var zone:zones)if(zone.has(mouseX-x,mouseY-y)){zone.click.accept(button);return true;}
        return true;
    }
    boolean scroll(double mouseX,double mouseY,double delta){
        if(!open())return false;
        if(view==Tab.FILTER)offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,options.size()-5));
        else for(var field:fields)if(NumericScroll.adjust(field,mouseX,mouseY,delta,0,Long.MAX_VALUE,false))break;
        return true;
    }
    boolean key(net.minecraft.client.input.KeyEvent event){
        int key=event.key();
        if(key==256)close();
        else if(key==257||key==335){
            if(view==Tab.LOGIC)save();
            else if(offset<options.size())parent.chooseFilter(options.get(offset).rule());
        }else for(var field:fields)if(field.isFocused())field.keyPressed(event);
        return true;
    }
    boolean type(net.minecraft.client.input.CharacterEvent event){
        for(var field:fields)if(field.isFocused()){field.setTextColor(LIGHT);field.charTyped(event);}
        return true;
    }
    void render(GuiGraphicsExtractor g,int mouseX,int mouseY,float partial){
        tooltip="";
        if(!open()){
            int l=parent.panelLeft()-26,t=parent.panelTop()+6;
            for(var tab:Tab.values()){
                boolean hover=mouseX>=l&&mouseX<l+24&&mouseY>=t&&mouseY<t+26;
                boolean active=tab!=Tab.PASTE||page().copied();
                int border=hover?AQUA:tab==Tab.LOGIC&&!page().program().clauses().isEmpty()?GOLD:EDGE;
                g.fill(l,t,l+25,t+25,INK);g.outline(l,t,25,25,border);
                g.fill(l,t+6,l+2,t+19,border);g.item(tab.icon,l+5,t+4);
                g.pose().pushMatrix();g.nextStratum();
                if(!active)g.fill(l+1,t+1,l+24,t+24,0xab111430);
                g.pose().popMatrix();
                if(hover)tooltip=active?tab.tip:"Copy a rune first";
                t+=27;
            }
            if(messageUntil>Util.getMillis() && feedback.startsWith("Rune ")){
                int w=font.width(feedback);g.fill(l-w-6,t,l+24,t+14,INK);GuiText.text(g,font,feedback,l-w,t+3,AQUA,false);
            }
        }else{
            mx=mouseX-x;my=mouseY-y;zones.clear();
            g.pose().pushMatrix();g.nextStratum();g.fill(0,0,parent.width,parent.height,0xd0050617);
            g.pose().translate((float)x,(float)y);
            g.fillGradient(0,0,W,H,0xff24214a,INK);
            g.outline(0,0,W,H,EDGE);g.outline(3,3,W-6,H-6,0xff393866);
            for(int i=0;i<59;i++){
                int a=6+(i*137)%(W-12),b=6+(i*179)%(H-12);
                int tint=(int)(70+42*Math.sin(.002*Util.getMillis()+i));
                g.fill(a,b,a+1,b+1,(tint<<24)|0xc4cbff);
            }
            for(int side:new int[]{8,W-9})for(int v:new int[]{8,H-9})star(g,side,v,GOLD);
            String title=view==Tab.FILTER?"Filter catalogue":"Rune logic";
            centered(g,title,W/2,12,LIGHT);
            var sky=new SkyInk(g);
            sky.glow(22,16,27,0x603dcaf1);sky.glow(W-22,16,27,0x608e62ff);
            sky.seal(22,16,6,Util.getMillis()*.0016,AQUA);
            sky.seal(W-22,16,6,-Util.getMillis()*.0016,VIOLET);
            sky.line(32,16,86,16,.75,EDGE);sky.line(W-86,16,W-32,16,.75,EDGE);
            sky.submit();
            star(g,89,16,VIOLET);star(g,W-90,16,VIOLET);
            if(view==Tab.FILTER)drawCatalogue(g);else drawLogic(g);
            g.pose().translate(-x,-y);
            for(var field:fields)field.extractRenderState(g,mouseX,mouseY,partial);
            g.pose().popMatrix();
        }
        if(!tooltip.isEmpty()){
            g.pose().pushMatrix();g.nextStratum();
            g.setTooltipForNextFrame(font,Component.literal(tooltip),mouseX,mouseY);g.pose().popMatrix();
        }
    }
    private void drawCatalogue(GuiGraphicsExtractor g){
        var categories=RuneFilterSearch.Category.values();
        for(var c:categories)chip(g,12+c.ordinal()*56,50,54,16,switch(c){
            case ALL->"All";case ITEMS->"Items";case FLUIDS->"Fluids";case TAGS->"#Tags";case MODS->"@Mods";
        },c==category,AQUA,"",b->{category=c;search();});
        for(int i=0;i<5&&offset+i<options.size();i++){
            var option=options.get(offset+i);int yy=69+i*24;
            int color=page().rules().contains(option.rule())?AQUA:HAZE;
            boolean hover=zone(12,yy,274,23,b->{
                if(b==1)parent.runOperation(Operation.ADD_RULE,"!"+option.rule());else parent.chooseFilter(option.rule());
            });
            g.fill(12,yy,286,yy+23,hover?0xff354276:0xbb111631);
            g.fill(12,yy,14,yy+23,hover?AQUA:EDGE);
            RuneUi.icon(g,option,18,yy+3);
            GuiText.text(g,font,font.plainSubstrByWidth(option.name(),224),41,yy+2,LIGHT,false);
            GuiText.text(g,font,font.plainSubstrByWidth(option.rule(),224),41,yy+13,color,false);
            centered(g,color==AQUA?"=":"+",275,yy+7,color);
            if(hover)tooltip="Click to include  /  Right-click to exclude";
        }
        if(options.isEmpty())centered(g,"No matching entries",W/2,114,HAZE);
        if(options.size()>5){
            int yy=70+offset*98/(options.size()-5);
            g.fill(289,69,291,188,EDGE);g.fill(289,yy,291,yy+19,AQUA);
        }
        String status=parent.visibleError();
        if(status.isEmpty())status=messageUntil>Util.getMillis()?feedback:options.size()+" results    /    "+page().rules().size()+" of 64 rules";
        GuiText.text(g,font,font.plainSubstrByWidth(status,205),12,198,parent.visibleError().isEmpty()?HAZE:0xffff9bac,false);
        chip(g,226,194,64,18,"Done",true,AQUA,"",b->close());
    }
    private void drawLogic(GuiGraphicsExtractor g){
        for(var o:Output.values())chip(g,12+o.ordinal()*56,29,54,19,o==Output.DISPLAY?"Project":o.text,output==o,AQUA,switch(o){
            case NORMAL->"Run the original action when conditions pass";
            case DISPLAY->"Show the readings in the world";
            case POWER->"Power the inscribed side when conditions pass";
            case STOCKKEEP->"Craft the first item up to Target when conditions pass";
            case BOTH->"Project readings and emit a redstone signal";
        },b->{output=o;if(rows.isEmpty()&&o!=Output.NORMAL)add();});
        chip(g,12,53,56,17,any?"OR":"AND",true,GOLD,any?"Any row may pass":"Every row must pass",b->any=!any);
        GuiText.text(g,font,any?"Any condition":"All conditions",75,58,HAZE,false);
        if(rows.size()<4)chip(g,214,53,76,17,"+ Add row",false,LIGHT,"",b->add());
        if(rows.isEmpty()){
            var seal=new SkyInk(g);
            seal.glow(W/2,110,37,0xa0595cca);
            seal.orbit(W/2,110,35,.6,0,Math.TAU,0x807871e7,.6);
            seal.submit();
            for(int i=0;i<13;i++){
                double phase=(Util.getMillis()*.00035)+i*Math.TAU/13;
                star(g,W/2+(int)(Math.sin(phase)*35),110+(int)(Math.cos(phase)*21),i%3==0?GOLD:EDGE);
            }
            g.item(new ItemStack(Items.AMETHYST_SHARD),W/2-8,102);
            centered(g,"Always active",W/2,146,LIGHT);
            centered(g,"Add a row to gate this rune.",W/2,161,HAZE);
        }
        for(int i=0;i<rows.size();i++){
            int index=i,yy=80+i*25;var row=rows.get(i);
            var metric=row.metric();
            g.fill(10,yy-2,293,yy+20,0x99101836);
            chip(g,12,yy,66,18,metric.text,false,LIGHT,"Change source. Right-click goes back.",b->change(index,0,b));
            if(metric.resource){
                boolean hover=zone(81,yy,56,18,b->change(index,1,b));
                g.fill(81,yy,137,yy+18,hover?0xff425381:INK);
                var opt=row.slot()<page().rules().size()?catalogue.option(page().rules().get(row.slot())):null;
                if(opt!=null){
                    RuneUi.icon(g,opt,83,yy+1);centered(g,"#"+(row.slot()+1),117,yy+5,AQUA);
                    if(hover)tooltip=opt.name()+"  /  Click to cycle filter entries";
                }else{
                    centered(g,"No filter",109,yy+5,GOLD);if(hover)tooltip="Add a filter entry first";
                }
            }else centered(g,metric.unit.isEmpty()?"Value":metric.unit,109,yy+5,HAZE);
            chip(g,140,yy,26,18,row.comparison().text,true,VIOLET,"Change comparison",b->change(index,2,b));
            chip(g,241,yy,30,18,"NOT",row.not(),GOLD,"Invert this condition",b->change(index,3,b));
            chip(g,274,yy,17,18,"-",false,LIGHT,"Remove row",b->remove(index));
        }
        if(!rows.isEmpty()&&rows.size()<4){
            int baseline=81+rows.size()*25;
            int cy=(baseline+177)/2;
            var ink=new SkyInk(g);
            double phase=Util.getMillis()*.003;
            int tint=output.signal?GOLD:AQUA;
            for(int i=0;i<rows.size();i++){
                int xx=66+(i*40)-(rows.size()-1)*20;
                ink.gem(xx,cy,3,4,tint,LIGHT);
                ink.line(xx+4,cy,W/2-10,cy,.7,0x995970a1);
            }
            ink.seal(W/2,cy,7,phase*.5,tint);
            ink.line(W/2+10,cy,232,cy,.7,0x995970a1);
            ink.star(W/2+10+((Util.getMillis()/25)%68),cy,3,LIGHT);
            ink.submit();
            ink.sigil(output.signal?1:output.display?0:5,241,cy,tint,phase*.5);
        }
        if(messageUntil>Util.getMillis()&&feedback.startsWith("Add a"))GuiText.text(g,font,feedback,12,181,GOLD,false);
        else GuiText.text(g,font,output==Output.STOCKKEEP?"Craft item #1 up to the Target on the rune.":output==Output.NORMAL?"Conditions control the original action.":"Transfers and filtering pause for this glyph.",12,181,HAZE,false);
        chip(g,12,194,63,18,"Cancel",false,LIGHT,"",b->close());
        chip(g,211,194,79,18,"Apply",true,AQUA,"Save these settings",b->save());
    }
    private boolean zone(int x,int y,int w,int h,IntConsumer callback){
        Zone zone=new Zone(x,y,w,h,callback);zones.add(zone);return zone.has(mx,my);
    }
    private void chip(GuiGraphicsExtractor g,int x,int y,int w,int h,String text,boolean selected,int color,String tip,IntConsumer callback){
        boolean hovered=zone(x,y,w,h,callback);
        if(hovered)tooltip=tip;
        g.fill(x,y,x+w,y+h,hovered?0xff354575:selected?0xff29385b:0xff171e3b);
        g.outline(x,y,w,h,hovered?AQUA:selected?color:0xff3e4b79);
        centered(g,text,x+w/2,y+(h-8)/2,selected?color:hovered?LIGHT:HAZE);
    }
    private void centered(GuiGraphicsExtractor g,String text,int x,int y,int color){
        GuiText.text(g,font,text,x-font.width(text)/2,y,color,false);
    }
    private void star(GuiGraphicsExtractor g,int x,int y,int color){
        g.fill(x-2,y,x+3,y+1,color);g.fill(x,y-2,x+1,y+3,color);
    }
}
