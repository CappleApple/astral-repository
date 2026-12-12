package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.network.NetworkPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.*;
import java.util.List;

/** Live, rotatable projection of the server's loaded crystal graph. */
public final class AtlasScreen extends Screen {
    private static final int PAPER=0xfff1f3ff, FAINT=0xffa7b2da, LILAC=0xffc8bcff, CYAN=0xff76f6e3,
            GOLD=0xffffcf86, ROSE=0xffff91ad, LINE=0xff3e4979, BACK=0xff10132b;
    private static final String[] TABS={"Sky","Flow","Access"};
    private static final String[] RIGHTS={"Deposit","Withdraw","Craft","Manage"};
    private final NexusScreen parent;
    private final List<Hit> hits=new ArrayList<>();
    private final List<Site> sites=new ArrayList<>();
    private final Deque<Pulse> transfers=new ArrayDeque<>();
    private int[] links=new int[0];
    private AtlasGraph graph=new AtlasGraph(0,new int[0]);
    private int x,y,w,h,panel,top,bottom,page,pick,hover=-1,timer,mouseX,mouseY,scroll;
    private double yaw=-.62,tilt=.85,zoom=1,panX,panY;
    private double time;
    private boolean labels=true,dragging;
    private int requestedSlot;
    private String message="";
    private int messageTime,mask=7,limit=48;
    private CompoundTag data=new CompoundTag();
    private AstralEditBox input,number,workshop,assignee;
    private final Map<String,net.minecraft.world.item.ItemStack> icons=new HashMap<>();
    private void icon(GuiGraphicsExtractor g,String id,double x,double y,double size){
        if(id.isEmpty())return;
        var stack=icons.computeIfAbsent(id,s->net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getValue(net.minecraft.resources.Identifier.parse(s)).getDefaultInstance());
        g.pose().pushMatrix();
        g.pose().translate((float)x,(float)y);float scale=(float)(size/16);
        g.pose().scale(scale,scale);g.item(stack,-8,-8);g.pose().popMatrix();
    }
    private record Hit(int x,int y,int w,int h,Runnable run){
        boolean at(double a,double b){return a>=x&&b>=y&&a<x+w&&b<y+h;}
    }
    private record Pulse(List<BlockPos> path,long end,long start,String dimension){}
    private static final class Site {
        final CompoundTag tag;
        final BlockPos pos;
        final String label,kind,world;
        final int color;
        double x,y;
        int px,py,dependents=-1;
        Site(CompoundTag t){
            tag=t;pos=BlockPos.of(t.getLongOr("Pos",0L));world=t.getStringOr("World","");kind=t.getStringOr("Kind","");label=t.getStringOr("Name","");
            color=t.getBooleanOr("Fault",false)?ROSE:t.getLongOr("Amount",0L)>0?GOLD:switch(kind){
                case "NEXUS" -> CYAN;case "RELAY"->0xff89bfff;case "MACHINE","POWER"->GOLD;
                case "OFFLINE"->ROSE;case "LIBRARY"->0xffec9ee8;case "STORE","STORAGE"->0xffb69cff;default->LILAC;
            };
        }
        boolean offline(){return kind.equals("OFFLINE");}
    }
    public AtlasScreen(NexusScreen parent,int page,int slot){
        super(Component.literal("Constellations"));this.parent=parent;this.page=page;requestedSlot=slot;
    }
    public boolean ready(){return !sites.isEmpty();}
    public int siteCount(){return sites.size();}
    public void showTab(int page){
        this.page=page;scroll=0;fields();setFocused(null);
        if(page==2&&!sites.isEmpty())workshop.setValue(sites.get(renameTarget()).label);
    }
    private int renameTarget(){return pick<sites.size()&&sites.get(pick).tag.getBooleanOr("Anchor",false)?pick:0;}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){parent.closeLayer();}
    private AstralEditBox field(int left,int top,int width,String hint,int length){
        var field=new AstralEditBox(font,left,top,width,18,Component.literal(hint));
        field.setMaxLength(length);field.setHint(Component.literal(hint));return addRenderableWidget(field);
    }
    @Override protected void init(){
        w=Math.min(614,width-10);h=Math.min(354,height-10);x=(width-w)/2;y=(height-h)/2;
        panel=x+w-Math.clamp(w/3,124,179);top=y+36;bottom=y+h;
        int col=panel-x-24;
        input=field(x+12,top+28,col,"Player or UUID",36);
        assignee=field(panel+10,bottom-70,x+w-panel-20,"Project or @player",36);
        number=field(panel+10,bottom-47,x+w-panel-60,"Keep",9);
        number.setFilter(s->s.matches("[0-9]{0,9}"));
        workshop=field(panel+10,top+28,x+w-panel-20,"Workshop name",24);
        fields();
        send(requestedSlot>=0?"inspect":"refresh","",0);
    }
    private void fields(){
        if(input==null)return;
        boolean keeper=data.getBooleanOr("Keeper",false);
        input.visible=workshop.visible=keeper&&page==2;
        number.visible=keeper&&page==1&&data.contains("Focus");
        assignee.visible=number.visible;
    }
    private void send(String op,String name,int value){parent.atlasRequest(op,name,value,requestedSlot);}
    public void receive(CompoundTag view){
        parent.survey(view);
        if(!view.contains("Sites"))return;
        boolean first=sites.isEmpty();
        var old=!first&&pick<sites.size()?sites.get(pick):null;
        boolean change=!data.getStringOr("Focus","").equals(view.getStringOr("Focus",""));
        data=view;
        sites.clear();
        for(var row:view.getListOrEmpty("Sites"))sites.add(new Site((CompoundTag)row));
        links=view.getIntArray("Edges").orElseGet(()->new int[0]);
        int[] active=new int[links.length];int count=0;
        for(int i=0;i<links.length;i+=2)if(!sites.get(links[i]).offline()&&!sites.get(links[i+1]).offline()){
            active[count++]=links[i];active[count++]=links[i+1];
        }
        graph=new AtlasGraph(sites.size(),Arrays.copyOf(active,count));
        pick=0;
        for(int i=0;i<sites.size();i++){
            var s=sites.get(i);
            if((first||change)&&s.tag.getLongOr("Amount",0L)>0){pick=i;break;}
            if(old!=null&&old.pos.equals(s.pos)&&old.world.equals(s.world))pick=i;
        }
        if(first){
            mask=view.getIntOr("Mask",0);limit=view.getIntOr("Limit",0);
            if(view.getBooleanOr("Keeper",false)&&!sites.isEmpty())workshop.setValue(sites.getFirst().label);
        }
        if(first||change)assignee.setValue(view.getStringOr("ReservedFor",""));
        if(first||change)number.setValue(Long.toString(Math.min(999999999L,view.getLongOr("Floor",0L))));
        if(!view.getStringOr("Message","").isEmpty()){message=view.getStringOr("Message","");messageTime=65;}
        requestedSlot=-1;
        fields();
    }
    @Override public void tick(){
        if(minecraft.player==null||minecraft.player.containerMenu!=parent.getMenu()){onClose();return;}
        if(++timer%16==0)send(requestedSlot>=0?"inspect":"refresh","",0);
        if(messageTime>0)messageTime--;
    }
    static void flight(NetworkPackets.Visual visual){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!(NexusScreen.activeLayer() instanceof AtlasScreen sky)||visual.slot()>=0)return;
        long now=Util.getMillis();
        if(sky.transfers.size()>=96)sky.transfers.removeFirst();
        sky.transfers.add(new Pulse(visual.path(),now+Math.clamp(visual.duration()*50,700,5000),now,mc.level.dimension().identifier().toString()));
    }
    private void text(GuiGraphicsExtractor g,String s,int a,int b,int color,int max){
        if(max>0)GuiText.text(g,font,font.width(s)>max?font.plainSubstrByWidth(s,Math.max(0,max-7))+"…":s,a,b,color,false);
    }
    private void right(GuiGraphicsExtractor g,String s,int end,int b,int color){GuiText.text(g,font,s,end-font.width(s),b,color,false);}
    private void button(GuiGraphicsExtractor g,String title,int a,int b,int width,boolean active,Runnable fn){
        if(width<12)return;
        var hit=new Hit(a,b,width,17,fn);hits.add(hit);
        boolean over=hit.at(mouseX,mouseY);
        g.fillGradient(a,b,a+width,b+17,over?0xff374771:active?0xff293e59:0xff252949,over?0xff243556:0xff171d39);
        g.fill(a,b+16,a+width,b+17,active?CYAN:over?LILAC:LINE);
        int left=a+Math.max(2,(width-font.width(title))/2);
        text(g,title,left,b+5,active?CYAN:over?PAPER:LILAC,a+width-left-2);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial){}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial){
        mouseX=mx;mouseY=my;hits.clear();time=Util.getMillis()*.001;
        g.fill(0,0,width,height,0xc3080a19);
        g.fill(x-1,y-1,x+w+1,y+h+1,0xff63689e);
        g.fillGradient(x,y,x+w,y+h,0xff171b3c,0xff0e1127);
        var decoration=new SkyInk(g);
        decoration.glow(x+18,y+16,40,0x52495ac7);
        decoration.glow(panel+(x+w-panel)*.52,top+80,95,0x307d50b4);
        decoration.submit();
        g.fill(x,y+31,x+w,y+32,LINE);
        g.fill(panel,top-4,panel+1,bottom,LINE);
        var emblem=new AtlasPixels(g,x,y,x+w,y+31);
        emblem.site(x+17,y+16,"NEXUS",CYAN,true,true,false,time);emblem.submit();
        int nav=x+w-171;
        if(messageTime>0){
            var lines=font.split(Component.literal(message),nav-x-35);
            int count=Math.min(2,lines.size());
            for(int i=0;i<count;i++)GuiText.text(g,font,lines.get(i),x+32,y+16-count*5+i*10,GOLD,false);
        }else{
            text(g,"Constellations",x+32,y+12,PAPER,nav-x-35);
            if(w>430)text(g,sites.isEmpty()?"":sites.getFirst().label,x+126,y+12,FAINT,nav-x-135);
        }
        for(int i=0;i<3;i++){int tab=i;button(g,TABS[i],nav+i*48,y+7,45,i==page,()->showTab(tab));}
        button(g,"×",x+w-23,y+7,17,false,this::onClose);
        if(!ready())text(g,"Reading crystal links…",x+14,top+12,LILAC,w-28);
        else if(page==0)sky(g);else if(page==1)flow(g);else access(g);
        var trim=new SkyInk(g);
        for(int u:new int[]{x+3,x+w-3})for(int v:new int[]{y+3,y+h-3})trim.star(u,v,3,GOLD);
        trim.submit();
        super.extractRenderState(g,mx,my,partial);
    }
    private void project(int cx,int cy,double radius){
        var origin=sites.getFirst();double extent=1;
        for(var s:sites){
            double a=s.pos.getX()-origin.pos.getX(),b=s.pos.getY()-origin.pos.getY(),c=s.pos.getZ()-origin.pos.getZ();
            double distance=Math.sqrt(a*a+b*b+c*c),scale=Math.log1p(distance)/Math.max(1,distance);
            double z=(a*Math.sin(yaw)+c*Math.cos(yaw))*scale;
            s.x=(a*Math.cos(yaw)-c*Math.sin(yaw))*scale;
            s.y=z*Math.sin(tilt)-b*Math.cos(tilt)*scale;
            extent=Math.max(extent,Math.hypot(s.x,s.y));
        }
        for(var s:sites){s.x=cx+s.x*radius/extent;s.y=cy+s.y*radius/extent;}
        int size=sites.size();
        double gap=size>60?11:Math.min(36,Math.max(20,radius*.28));
        for(int pass=0;pass<(size>60?2:7);pass++)for(int i=0;i<size;i++)for(int j=i+1;j<size;j++){
            var a=sites.get(i);var b=sites.get(j);
            double dx=b.x-a.x,dy=b.y-a.y;
            if(Math.abs(dx)>gap||Math.abs(dy)>gap)continue;
            double d=Math.hypot(dx,dy);
            if(d>=gap)continue;
            if(d<.001){dx=Math.cos(j);dy=Math.sin(j);d=1;}
            double f=.52*(gap-d)/d;
            if(i>0){a.x-=dx*f;a.y-=dy*f;}
            b.x+=dx*f;b.y+=dy*f;
        }
        for(var s:sites){s.px=(int)Math.round(s.x);s.py=(int)Math.round(s.y);}
    }
    private void sky(GuiGraphicsExtractor g){
        int a=x+1,b=top-4,end=bottom,span=panel-a,high=end-b;
        int cx=(int)(a+span*.5+panX),cy=(int)(b+high*.51+panY);
        double r=Math.min(span,high)*.365*zoom;
        g.enableScissor(a,b,panel,end);
        g.fillGradient(a,b,panel,end,0xff080f26,0xff151231);
        project(cx,cy,r);
        var ink=new AtlasPixels(g,a,b,panel,end);
        ink.nebula(cx-(int)(r*.75),cy-(int)(r*.6),(int)(r*1.7),0x3559ae);
        ink.nebula(cx+(int)r,cy+(int)(r*.25),(int)(r*1.7),0x6939a7);
        var random=new Random(8023);
        for(int i=0;i<span*high/390;i++){
            int u=a+random.nextInt(span),v=b+random.nextInt(high);
            int col=((int)(75+47*Math.sin(time*.7+i))<<24)|0xb1caff;
            ink.spark(u,v,i%29==2?2:i%13==5?1:0,col);
        }
        int outer=(int)Math.round(r*1.38);
        for(int i=1;i<=4;i++)ink.orbit(cx,cy,outer*i/4,(int)Math.round(outer*i*.21),i==4?0x71465d91:0x48445a87);
        for(int i=0;i<48;i++){
            double t=i*Math.PI/24,dx=Math.cos(t),dy=Math.sin(t)*.84;
            int reach=outer+(i%6==0?6:1);
            ink.line(cx+(int)Math.round(dx*outer),cy+(int)Math.round(dy*outer),
                cx+(int)Math.round(dx*reach),cy+(int)Math.round(dy*reach),0,0x96547aa7);
        }
        hover=-1;double closest=14;
        if(mouseX>=a&&mouseX<panel&&mouseY>=b&&mouseY<end)for(int i=0;i<sites.size();i++){
            var s=sites.get(i);double d=Math.hypot(s.px-mouseX,s.py-mouseY);
            if(d<closest){hover=i;closest=d;}
        }
        int active=hover>=0?hover:pick;
        var path=graph.path(active);
        for(int k=0;k<links.length;k+=2){
            int i=links[k],j=links[k+1];var u=sites.get(i);var v=sites.get(j);
            boolean broken=u.offline()||v.offline();
            int color=broken?0xeff581a2:u.tag.getBooleanOr("Anchor",false)&&v.tag.getBooleanOr("Anchor",false)?0xb578a5ec:0x9e9785db;
            ink.line(u.px,u.py,v.px,v.py,0,color);
        }
        // Draw the entire focused route over crossings, including the moving glint.
        for(int i=1;i<path.size();i++){
            var u=sites.get(path.get(i-1));var v=sites.get(path.get(i));
            ink.line(u.px,u.py,v.px,v.py,1,0xff236178);
            ink.line(u.px,u.py,v.px,v.py,0,CYAN);
            double f=time*.66%1;
            ink.spark((int)Math.round(u.px+(v.px-u.px)*f),(int)Math.round(u.py+(v.py-u.py)*f),2,PAPER);
        }
        pulses(ink);
        boolean compact=sites.size()>55||r<65;
        for(int i=0;i<sites.size();i++){
            var s=sites.get(i);
            ink.site(s.px,s.py,s.kind,s.color,compact,i==active||i==pick,s.tag.getBooleanOr("Busy",false),time);
        }
        ink.submit();
        var occupied=new ArrayList<Hit>();
        for(int j=0;j<sites.size();j++){
            int id=(active+j)%sites.size();var s=sites.get(id);
            if(j>0&&(!labels||sites.size()>30&&s.tag.getLongOr("Amount",0L)==0))continue;
            String name=s.tag.getLongOr("Amount",0L)>0?s.label+"  ×"+s.tag.getLongOr("Amount",0L):s.label;
            int length=font.width(name)+8;
            if(length>=span-6)continue;
            int left=Math.clamp(s.px-length/2,a+3,panel-length-3);
            int gap=compact?11:17;
            int py=s.py+(s.py<cy?-13-gap:gap);
            int padding=compact?6:11;
            if(j==0){
                if(py<b+3)py=s.py+gap;
                else if(py+13>end-2)py=s.py-13-gap;
                py=Math.clamp(py,b+3,end-15);
                // Keep the selected label over its own marker, clear of nearby sprites when zoomed out.
                int min=Math.max(a+3,s.px-length+4),max=Math.min(panel-length-3,s.px-4);
                for(var other:sites)if(other.py>=py-padding&&other.py<=py+13+padding){
                    if(other.px<s.px)min=Math.max(min,other.px+padding+1);
                    else max=Math.min(max,other.px-padding-length-1);
                }
                if(min<=max)left=Math.clamp(left,min,max);
            }else{
                boolean collision=py<b+3||py+14>end-2;
                for(var prev:occupied)if(prev.x<left+length&&prev.x+prev.w>left&&prev.y<py+13&&prev.y+prev.h>py)collision=true;
                for(var other:sites)if(other.px>=left-padding&&other.px<=left+length+padding&&other.py>=py-padding&&other.py<=py+13+padding)collision=true;
                if(collision)continue;
            }
            occupied.add(new Hit(left,py,length,14,null));
            g.fill(left,py,left+length,py+13,j==0?0xf6252e55:0xc20a1028);
            g.fill(left,py,left+1,py+13,s.color);
            text(g,name,left+4,py+3,j==0?PAPER:s.color,length-6);
        }
        g.disableScissor();
        details(g);
    }
    private void pulses(AtlasPixels ink){
        long now=Util.getMillis();transfers.removeIf(p->p.end<now);
        for(var p:transfers){
            double position=(p.path.size()-1)*(now-p.start)/(double)(p.end-p.start);
            int j=Math.clamp((int)position,0,p.path.size()-2);
            Site a=null,b=null;
            for(var s:sites)if(s.world.equals(p.dimension)){
                if(s.pos.equals(p.path.get(j)))a=s;
                if(s.pos.equals(p.path.get(j+1)))b=s;
            }
            if(a!=null&&b!=null){
                double f=position-j;
                int u=(int)Math.round(a.px+f*(b.px-a.px)),v=(int)Math.round(a.py+f*(b.py-a.py));
                ink.glow(u,v,10,0xffffc578);ink.spark(u,v,3,0xffffcf86);ink.spark(u,v,1,0xfffff1bd);
            }
        }
    }
    private void details(GuiGraphicsExtractor g){
        int a=panel+10,span=x+w-a-10,b=top+9;
        var s=sites.get(pick);
        text(g,s.kind.replace('_',' '),a,b,s.color,span-40);
        button(g,"‹",a+span-38,b-5,17,false,()->step(-1));
        button(g,"›",a+span-17,b-5,17,false,()->step(1));
        text(g,s.label,a,b+17,PAPER,span);
        text(g,s.pos.toShortString(),a,b+30,FAINT,span);
        text(g,s.world.substring(s.world.indexOf(':')+1),a,b+42,FAINT,span);
        g.fill(a,b+56,a+span,b+57,LINE);
        String summary=s.tag.getIntOr("Types",0)+" types";
        if(s.kind.equals("RELAY")&&!data.getBooleanOr("Partial",false)){
            if(s.dependents<0)s.dependents=graph.disconnected(pick).cardinality();
            summary=s.dependents+(s.dependents==1?" dependent site":" dependent sites");
        }
        text(g,graph.degree(pick)+" links  ·  "+summary,a,b+64,LILAC,span);
        String state=s.tag.getBooleanOr("Obstructed",false)?"Blocked sight":s.offline()?"Missing link":!data.getBooleanOr("Power",false)?"Needs power":s.tag.getBooleanOr("Fault",false)?"Unavailable":
            s.tag.getBooleanOr("Busy",false)?"In use":data.getBooleanOr("Discovering",false)?"Discovering":data.getIntOr("Failures",0)>0?data.getIntOr("Failures",0)+" unavailable":"Connected";
        text(g,state,a,b+77,state.equals("Connected")?CYAN:GOLD,span);
        if(bottom-b>=225){
            text(g,sites.size()+" sites  ·  "+data.getIntOr("Jobs",0)+" jobs",a,b+91,FAINT,span);
            if(data.contains("Focus")){
                text(g,data.getStringOr("Focus",""),a,b+110,GOLD,span);
                text(g,shorten(s.tag.getLongOr("Amount",0L))+" here  /  "+shorten(data.getLongOr("Stock",0L))+" total",a,b+123,PAPER,span);
            }
        }
        int row=bottom-86;
        if(bottom-b>=280||bottom-b>=259&&!data.contains("Focus")){
            int height=data.contains("Focus")?b+161:b+142;
            var stamp=new AtlasPixels(g,a,b,a+span,bottom);
            int middle=a+span/2,orbit=Math.min(49,(int)(span*.36));
            stamp.glow(middle,height,32,0xff3e7fbb);
            stamp.orbit(middle,height,orbit,orbit/4,0xa56d7bbe);
            stamp.orbit(middle,height,orbit*7/10,orbit*27/100,0x87ae98ff);
            int dx=(int)Math.round(orbit*Math.cos(time*.8)),dy=(int)Math.round(orbit*.25*Math.sin(time*.8));
            stamp.spark(middle+dx,height+dy,2,GOLD);
            stamp.spark(middle-dx,height-dy,1,CYAN);
            stamp.submit();
            icon(g,s.tag.getStringOr("Icon",""),middle,height+Math.sin(time*1.2)*2-(s.tag.getBooleanOr("Anchor",false)?7:0),s.tag.getBooleanOr("Anchor",false)?48:26);
        }
        if(!data.getBooleanOr("Partial",false)&&data.getBooleanOr("Keeper",false)&&s.tag.contains("Types")&&bottom-b>=244)
            button(g,s.tag.getBooleanOr("Restricted",false)?"Unlock pickup":"Lock pickup",a,bottom-91,span,s.tag.getBooleanOr("Restricted",false),()->send("lock","",pick));
        else if(data.getBooleanOr("Partial",false))text(g,"Partial survey",a,row,ROSE,span);
        else if(row-b>165)text(g,(pick+1)+" / "+sites.size()+" sites",a,row,FAINT,span);
        if(data.contains("Focus"))button(g,"Item flow",a,bottom-70,span,false,()->showTab(1));
        if(!s.offline()&&minecraft.level!=null&&s.world.equals(minecraft.level.dimension().identifier().toString())){
            button(g,"Trace in world",a,bottom-49,span,false,()->{
                var route=graph.path(pick).stream().map(sites::get).filter(n->n.world.equals(s.world)).map(n->n.pos).toList();
                if(route.isEmpty())return;
                WorldVisuals.trace(route);onClose();parent.onClose();
            });
        }
        button(g,"Labels",a,bottom-26,span/2-2,labels,()->labels=!labels);
        button(g,"Reset",a+span/2+2,bottom-26,span/2-2,false,()->{yaw=-.62;tilt=.85;zoom=1;panX=panY=0;});
    }
    private void step(int direction){pick=Math.floorMod(pick+direction,sites.size());}
    private static String shorten(long n){
        if(n<0)return "−"+shorten(-n);
        if(n<100000)return Long.toString(n);
        if(n<1000000)return n/1000+"k";
        if(n<1000000000)return n/1000000+"M";
        return n/1000000000+"G";
    }
    private void flow(GuiGraphicsExtractor g){
        int a=x+11,span=panel-a-10,b=top+9,u=panel+10,col=x+w-u-10;
        int period=data.getIntOr("Seconds",0);
        text(g,"Transfers",a,b,LILAC,span-95);
        int i=0;
        for(int sec:new int[]{15,60,300}){
            button(g,sec==15?"15s":sec==60?"1m":"5m",panel-102+i++*31,b-5,29,sec==period,()->send("period","",sec));
        }
        var series=data.getLongArray("Series").orElseGet(()->new long[0]);
        int chartTop=b+26,chartHeight=Math.clamp(h/4,40,79),mid=chartTop+chartHeight/2;
        g.fillGradient(a,chartTop,a+span,chartTop+chartHeight,0xff0b1029,0xff131632);
        for(i=-2;i<=2;i++)g.fill(a,mid+i*chartHeight/4,a+span,mid+i*chartHeight/4+1,i==0?LINE:0xff242947);
        long max=Arrays.stream(series).max().orElse(0);
        if(max>0){
            var ink=new SkyInk(g);
            int bar=Math.max(1,(int)Math.round(span*1.4/series.length));
            for(i=0;i<series.length;i+=2){
                int left=a+(i+1)*span/series.length-bar/2;
                for(int j=0;j<2;j++){
                    if(series[i+j]==0)continue;
                    int magnitude=Math.max(1,(int)Math.round(series[i+j]/(double)max*(chartHeight*.44)));
                    int y0=j==0?mid-magnitude:mid,y1=j==0?mid:mid+magnitude;
                    int edge=j==0?y0:y1-1;
                    ink.rect(left,y0,left+bar,y1,j==0?0xff50a6ae:0xff8a72c5);
                    ink.rect(left,edge,left+bar,edge+1,j==0?CYAN:LILAC);
                }
            }
            ink.submit();
        }else text(g,data.contains("Focus")?"No transfers in period":"Select an item below",a+6,mid-10,FAINT,span-12);
        if(series.length>0){
            int bucket=Math.clamp((mouseX-a)*series.length/(span*2),0,series.length/2-1);
            int chartEnd=chartTop+chartHeight;
            if(mouseX>a&&mouseX<a+span&&mouseY>chartTop&&mouseY<chartEnd){
                int left=a+2*bucket*span/series.length;
                g.fill(left,chartTop,left+2*span/series.length,chartEnd,0x2f8edbff);
                text(g,"+"+series[bucket*2]+"   −"+series[bucket*2+1],a+4,chartTop+4,PAPER,span-8);
            }else if(max>0)text(g,"Peak  "+shorten(max),a+5,chartTop+4,FAINT,span-8);
            text(g,"−"+period+"s",a+4,chartEnd-11,FAINT,44);
            right(g,"Now",a+span-3,chartEnd-11,FAINT);
        }
        int list=chartTop+chartHeight+12;
        text(g,"Item",a,list,FAINT,span-90);
        right(g,"In/h",panel-57,list,CYAN);right(g,"Out/h",panel-11,list,LILAC);
        var rows=data.getListOrEmpty("Flow");
        int visible=Math.max(1,(bottom-list-18)/17);
        scroll=Math.clamp(scroll,0,Math.max(0,rows.size()-visible));
        for(i=0;i<visible&&scroll+i<rows.size();i++){
            int idx=i+scroll,ry=list+14+i*17;
            var row=rows.getCompoundOrEmpty(idx);var rates=row.getLongArray("Rates").orElseGet(()->new long[0]);
            Hit hit=new Hit(a,ry,span,16,()->send("flow","",idx));hits.add(hit);
            if(hit.at(mouseX,mouseY)||row.getBooleanOr("Current",false))g.fill(a,ry,a+span,ry+16,0xff262e52);
            icon(g,row.getStringOr("Item",""),a+9,ry+8,13);
            text(g,row.getStringOr("Label",""),a+19,ry+4,PAPER,span-102);
            right(g,shorten(rates[0]),panel-57,ry+4,CYAN);right(g,shorten(rates[1]),panel-11,ry+4,LILAC);
        }
        if(rows.isEmpty())text(g,"No activity yet",a,list+19,FAINT,span);
        text(g,"Inventory",u,b,LILAC,col);
        if(data.contains("Focus")){
            text(g,data.getStringOr("Focus",""),u,b+21,GOLD,col);
            text(g,shorten(data.getLongOr("Stock",0L))+" stored",u,b+36,PAPER,col);
            long[] rates=data.getLongArray("Rates").orElseGet(()->new long[0]);long net=rates[0]-rates[1];
            text(g,(net>0?"+":"")+shorten(net)+" / hour",u,b+51,net>=0?CYAN:ROSE,col);
            if(net<0)text(g,"Empty in ~"+Math.round(data.getLongOr("Stock",0L)*60.0/-net)+" min",u,b+65,FAINT,col);
            long floor=data.getLongOr("Floor",0L);
            text(g,floor==Long.MAX_VALUE?"Enchanted item":shorten(floor)+" protected",u,b+84,LILAC,col);
            if(bottom-b>=190)button(g,"Locate",u,b+100,col,false,()->showTab(0));
            if(bottom-b>266){
                var seal=new AtlasPixels(g,u,b,u+col,bottom);
                int cx=u+col/2;
                seal.glow(cx,b+154,32,0xff626cd9);
                seal.orbit(cx,b+154,23,23,0x9a99b8fa);
                seal.spark(cx+(int)Math.round(23*Math.cos(time*.6)),b+154+(int)Math.round(23*Math.sin(time*.6)),2,CYAN);
                seal.submit();
                icon(g,data.getStringOr("Item",""),cx,b+154+Math.sin(time)*2,29);
            }
            if(number.visible){
                if(bottom-b>210)text(g,"Keep for manual use",u,bottom-83,FAINT,col);
                button(g,"Set",x+w-45,bottom-47,35,false,()->{
                    if(!number.getValue().isBlank())send("reserve",assignee.getValue(),Integer.parseInt(number.getValue()));
                });
            }
        }else{
            text(g,"No item selected",u,b+24,FAINT,col);
        }
        if(data.getBooleanOr("Keeper",false))button(g,"Guard enchanted",u,bottom-24,col,data.getBooleanOr("Protect",false),()->send("protect","",data.getBooleanOr("Protect",false)?0:1));
    }
    private void access(GuiGraphicsExtractor g){
        int a=x+12,span=panel-x-24,b=top+9,u=panel+10,col=x+w-u-10;
        if(!input.visible){
            text(g,"Workshop access",a,b,LILAC,span);text(g,"Only the placer or an operator",a,b+24,PAPER,span);
            text(g,"can change these settings.",a,b+38,PAPER,span);
            return;
        }
        text(g,input.getValue().isBlank()?"All visitors":"Player permissions",a,b,LILAC,span);
        for(int i=0;i<4;i++){
            int bit=1<<i;
            button(g,RIGHTS[i],a+i%2*(span/2+2),top+53+i/2*20,span/2-2,(mask&bit)!=0,()->mask^=bit);
        }
        text(g,"Job limit",a,top+101,FAINT,span-60);
        button(g,"−",a+span-65,top+96,17,false,()->limit=Math.max(1,limit-1));
        text(g,""+limit,a+span-40,top+101,PAPER,21);
        button(g,"+",a+span-17,top+96,17,false,()->limit=Math.min(48,limit+1));
        button(g,"Set rights",a,top+119,span/2-2,false,()->send("rule",input.getValue().strip(),mask));
        button(g,"Set limit",a+span/2+2,top+119,span/2-2,false,()->send("limit",input.getValue().strip(),limit));
        button(g,"Reset rights",a,top+140,span/2-2,false,()->send("rule",input.getValue().strip(),-1));
        button(g,"Reset limit",a+span/2+2,top+140,span/2-2,false,()->send("limit",input.getValue().strip(),-1));
        text(g,renameTarget()==0?"Nexus name":"Crystal name",u,b,LILAC,col);
        button(g,"Rename",u,top+53,col,false,()->send("rename",workshop.getValue(),renameTarget()));
        if(bottom-top>220){
            int y0=top+172;
            g.fill(a,y0,a+span,y0+1,LINE);text(g,"Presets",a,y0+9,FAINT,span);
            String[] choices={"Private","Drop-off","Requests","Shared"};
            int[] presets={0,1,4,7};
            for(int i=0;i<4;i++){
                int bits=presets[i],cell=span/4;
                button(g,choices[i],a+cell*i,y0+24,cell-3,mask==bits,()->mask=bits);
            }
        }
        text(g,"Members",u,top+84,FAINT,col);
        var members=data.getListOrEmpty("Members");
        int rows=Math.max(1,(bottom-top-100)/19);
        scroll=Math.clamp(scroll,0,Math.max(0,members.size()+1-rows));
        for(int i=0;i<rows&&scroll+i<=members.size();i++){
            var member=i+scroll==0?data:members.getCompoundOrEmpty(scroll+i-1);
            String name=member.getStringOr("Name","");
            button(g,name.isBlank()?"Visitors":name,u,top+98+i*19,col,name.equals(input.getValue()),()->{
                input.setValue(name);mask=member.getIntOr("Mask",0);limit=member.getIntOr("Limit",0);
            });
        }
    }
    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick){
        double mx=event.x(), my=event.y(); int button=event.button();
        for(var h:hits)if(h.at(mx,my)){if(button==0)h.run.run();return true;}
        if(page==0&&mx>x&&mx<panel&&my>top-4&&my<bottom){
            dragging=true;if(button==0&&hover>=0)pick=hover;return true;
        }
        return super.mouseClicked(event,doubleClick);
    }
    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event){
        double mx=event.x(), my=event.y(); int button=event.button();dragging=false;return super.mouseReleased(event);}
    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event,double dx,double dy){
        double mx=event.x(), my=event.y(); int button=event.button();
        if(dragging&&page==0){
            if(button==0){yaw+=dx*.011;tilt=Math.clamp(tilt+dy*.011,-1.56,1.56);}
            else {panX=Math.clamp(panX+dx,-w,w);panY=Math.clamp(panY+dy,-h,h);}
            return true;
        }
        return super.mouseDragged(event,dx,dy);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(page==0)zoom=Math.clamp(zoom*Math.pow(1.15,dy),.25,6);
        else scroll=Math.max(0,scroll-(int)Math.signum(dy));
        return true;
    }
}
