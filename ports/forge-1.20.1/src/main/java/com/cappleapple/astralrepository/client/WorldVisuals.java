package com.cappleapple.astralrepository.client;

import com.cappleapple.astralrepository.content.GogglesEquipment;

import com.cappleapple.astralrepository.AstralRepository;
import com.cappleapple.astralrepository.AstralConfig;
import com.cappleapple.astralrepository.content.AstralContent;
import com.cappleapple.astralrepository.network.NetworkPackets;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import org.joml.Vector3f;
import java.util.*;

/** Bounded, client-only presentation. These representations never own inventory contents. */
@EventBusSubscriber(modid=AstralRepository.MOD_ID,value=Dist.CLIENT)
public final class WorldVisuals {
    // Slots belong to the client. Only immutable paths are handed to the worker.
    private static final class Route {
        final AsyncEffectBatch.Path path;
        int row = -1;

        Route(PreparedTransferPath curve, long started, int duration) {
            path = new AsyncEffectBatch.Path(curve, started, duration);
        }
    }
    private static final AsyncEffectBatch motion = new AsyncEffectBatch();
    private static long emitted;

    public static long asyncBatches() { return motion.completed(); }
    public static long particlesEmitted() { return emitted; }

    private record Flight(NetworkPackets.Visual packet,long started,long seed,ResourceArrival arrival,ResourceTrailSchedule trailSchedule,Route route,boolean detailedItem) {
        private Flight(NetworkPackets.Visual packet,long started,long seed,boolean detailedItem){
            this(packet,started,seed,ResourceArrival.create(packet,seed,com.cappleapple.astralrepository.AstralClientConfig.resourceArrivalVariance.get()),detailedItem);
        }
        private Flight(NetworkPackets.Visual packet,long started,long seed,ResourceArrival arrival,boolean detailedItem){
            this(packet,started,seed,arrival,packet.slot()>=-4&&packet.slot()<=-2?new ResourceTrailSchedule(started,seed):null,
                    packet.slot()<0&&!packet.from().equals(packet.to())?new Route(PreparedTransferPath.create(packet,seed,com.cappleapple.astralrepository.AstralClientConfig.transferPathVariation.get(),arrival),started,packet.duration()):null,detailedItem);
        }
    }
    private static final List<Flight> flights=new ArrayList<>();
    private static final List<ResourceTrail> resourceTrails=new ArrayList<>();
    private static NetworkPackets.Diagnostics diagnostics=new NetworkPackets.Diagnostics(List.of(),List.of());
    private static long diagnosticsAt,visualTicks,admitted,sampled;
    private static int movingItems,stations,trailCursor;
    private static Object currentLevel;
    private static Flight[] visibleFlights=new Flight[0];
    private static Vec3[] visiblePoints=new Vec3[0];
    private static double[] visibleAges=new double[0];
    private static long lastRenderNanos;
    private static int lastRenderedItems,lastRenderedIcons,lastRenderedResources,lastRenderedTrails;
    private static void level(net.minecraft.client.multiplayer.ClientLevel level){
        if(level!=currentLevel){flights.clear();resourceTrails.clear();diagnostics=new NetworkPackets.Diagnostics(List.of(),List.of());
            motion.reset();EffectVisibility.reset();emitted=0;
            currentLevel=level;visualTicks=level==null?0:level.getGameTime();movingItems=stations=trailCursor=0;admitted=sampled=0;}
    }
    public static void add(NetworkPackets.Visual packet){
        AtlasScreen.flight(packet);
        var world=Minecraft.getInstance().level;if(world==null)return;level(world);
        if(packet.duration()<=0||packet.path().size()<2||packet.path().size()>130)return;
        boolean detailedItem=true;
        if(packet.slot()>=0){
            int before=flights.size();
            flights.removeIf(f->f.packet.from().equals(packet.from())&&(packet.slot()<9?f.packet.slot()==packet.slot()||f.packet.slot()==packet.slot()+10:f.packet.slot()==packet.slot()));
            stations-=before-flights.size();
            if(packet.stack().isEmpty())return;
            if(stations>=512){sampled++;return;}
            stations++;
        }else{
            if(AstralConfig.particleDensity.get()<=0||flights.size()-stations>=com.cappleapple.astralrepository.AstralClientConfig.maxActiveTransfers.get()){sampled++;return;}
            if(packet.slot()==-1){detailedItem=movingItems<com.cappleapple.astralrepository.AstralClientConfig.maxItemTransferModels.get();if(detailedItem)movingItems++;}
        }
        flights.add(new Flight(packet,visualTicks,world.random.nextLong(),detailedItem));admitted++;
    }
    public static void clearStationDisplays(){flights.removeIf(f->f.packet.slot()>=0);stations=0;}
    public static void diagnostics(NetworkPackets.Diagnostics packet){level(Minecraft.getInstance().level);diagnostics=packet;diagnosticsAt=visualTicks;}
    /** Internal diagnostic snapshot; all limits affect presentation only. */
    public record Performance(int active,int trails,long admitted,long sampled,int itemsDrawn,int iconsDrawn,int resourcesDrawn,int trailsDrawn,int iconModelResolutions,long renderNanos) {}
    public static Performance performance(){return new Performance(flights.size(),resourceTrails.size(),admitted,sampled,lastRenderedItems,lastRenderedIcons,lastRenderedResources,lastRenderedTrails,TransferItemSprites.modelResolutions(),lastRenderNanos);}
    @SubscribeEvent public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event){if(event.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();level(mc.level);if(mc.level==null||mc.isPaused())return;
        // Server time-sync packets may correct gameTime. Existing flights use a local monotonic tick age.
        EffectVisibility.tick();
        var previous = motion.poll(visualTicks);
        visualTicks++;
        flights.removeIf(f->visualTicks-f.started>f.packet.duration());
        int routes = 0;
        movingItems = stations = 0;
        for (var flight : flights) {
            if (flight.route != null) routes++;
            if (flight.packet.slot() == -1 && flight.detailedItem) movingItems++;
            else if (flight.packet.slot() >= 0) stations++;
        }
        resourceTrails.removeIf(p->p.expired(visualTicks));
        double density=AstralConfig.particleDensity.get();
        if(density<=0)resourceTrails.clear();
        else emit(mc, previous, density);
        if (!motion.available() || routes == 0 && resourceTrails.isEmpty()) return;
        var paths = new AsyncEffectBatch.Path[routes];
        int row = 0;
        for (var flight : flights) {
            var route = flight.route;
            if (route != null) {
                route.row = row;
                paths[row++] = route.path;
            }
        }
        var trails = new AsyncEffectBatch.Trail[resourceTrails.size()];
        for (int i = 0; i < trails.length; i++) {
            var trail = resourceTrails.get(i);
            trails[i] = new AsyncEffectBatch.Trail(trail.origin(), trail.velocity(), trail.started(), trail.lifetime());
        }
        motion.submit(visualTicks, paths, trails);
    }

    private static void emit(Minecraft mc, AsyncEffectBatch.Frame previous, double density) {
        int budget=(int)(com.cappleapple.astralrepository.AstralClientConfig.maxTransferTrailEmissions.get()*density);
        int count=flights.size(),visited=0;
        while(visited<count&&budget>0){
            if(trailCursor>=count)trailCursor=0;
            Flight flight=flights.get(trailCursor++);visited++;
            var p=flight.packet;if(p.slot()>=0)continue;
            boolean resource=flight.trailSchedule!=null;
            double released=resource?flight.trailSchedule.poll(visualTicks):visualTicks;
            if(Double.isNaN(released))continue;
            if(resource&&resourceTrails.size()>=com.cappleapple.astralrepository.AstralClientConfig.maxResourceTrails.get())continue;
            double age=released-flight.started,t=com.cappleapple.astralrepository.platform.Backport.clamp(age/p.duration(),0,1);
            var route = flight.route;
            Vec3 point = route != null && previous != null && previous.contains(route.row, route.path)
                    ? previous.position(route.row, released - (visualTicks - 1)) : position(flight,t);
            if (!EffectVisibility.particle(point, .15)) continue;
            if(resource){
                float opacity=resourceOpacity(flight,point,age);if(opacity<=0)continue;
                Vec3 drift=position(flight,Math.min(1,t+1.0/p.duration())).subtract(point).scale(.12);
                resourceTrails.add(new ResourceTrail(p,point,drift,released,12+mc.level.random.nextInt(6),.04F+mc.level.random.nextFloat()*.025F,opacity));
            }else{
                int rgb=p.color();mc.level.addParticle(new DustParticleOptions(new Vector3f((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f),.55f),point.x,point.y,point.z,0,.006,0);
            }
            emitted++;
            budget--;
        }
    }
    private static float resourceSize(Flight flight,double ageTicks){
        return .16F*ResourceDeparture.scale(flight.packet,ageTicks);
    }
    private static float resourceOpacity(Flight flight,Vec3 point,double ageTicks){
        return ResourceDeparture.opacity(flight.packet,ageTicks)*(flight.arrival==null?1:flight.arrival.opacity(point));
    }
    private static Vec3 position(Flight flight,double t){return flight.route==null?position(flight.packet,t):flight.route.path.curve().position(t);}
    private static Vec3 position(NetworkPackets.Visual p,double t){
        Vec3 from=p.from().getCenter(),to=p.to().getCenter();
        if(p.slot()>=0){int slot=p.slot();if(slot>=10){slot-=10;return to.add(((slot%3)-1)*.27,.8,((slot/3)-1)*.27);}if(slot==9)return to.add(0,.8,0);double converge=Math.max(0,(t-.65)/.35);return to.add(((slot%3)-1)*.27*(1-converge),.8+Math.sin(t*Math.PI)*.12,((slot/3)-1)*.27*(1-converge));}
        if(from.equals(to))return to.add(Math.cos(t*Math.PI*2)*.25,.4+Math.sin(t*Math.PI)*.5,Math.sin(t*Math.PI*2)*.25);
        return com.cappleapple.astralrepository.network.TransferVisuals.position(p,t);
    }
    @SubscribeEvent public static void astralCoordinates(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY)
            AstralPlaneRenderType.beginWorld(event.getPoseStack().last().pose(), event.getCamera().getPosition());
        else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL)
            AstralPlaneRenderType.endWorld();
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        if(!TransferRenderPass.matches(event))return;
        var mc=Minecraft.getInstance();
        level(mc.level);
        if(mc.level==null||mc.player==null)return;
        PoseStack pose=event.getPoseStack();Vec3 camera=event.getCamera().getPosition();var buffers=mc.renderBuffers().bufferSource();
        boolean profile=Boolean.getBoolean("astral_repository.transferStress");long renderStart=profile?System.nanoTime():0;
        lastRenderedItems=lastRenderedIcons=lastRenderedResources=lastRenderedTrails=0;
        float partial=event.getPartialTick();
        EffectVisibility.begin(event.getFrustum(), camera);
        var prepared = partial >= 0 && partial <= 1 ? motion.poll(visualTicks) : null;
        boolean outside = prepared != null && prepared.bounds != null && event.getFrustum() != null
                && !event.getFrustum().isVisible(prepared.bounds);
        double now=(double)visualTicks+partial;
        double distance=com.cappleapple.astralrepository.AstralClientConfig.transferRenderDistance.get();distance*=distance;
        int capacity=flights.size();if(visibleFlights.length<capacity){visibleFlights=new Flight[capacity];visiblePoints=new Vec3[capacity];visibleAges=new double[capacity];}
        int visible=0;
        for(Flight flight:flights){
            var p=flight.packet;double age=AnimationTime.elapsed(visualTicks,flight.started,partial),t=com.cappleapple.astralrepository.platform.Backport.clamp(age/p.duration(),0,1);
            if(p.slot()>=-1&&p.stack().isEmpty()||(p.slot()==9&&t<.85))continue;
            var route = flight.route;
            boolean cached = route != null && prepared != null && prepared.contains(route.row, route.path);
            if (cached && outside) continue;
            Vec3 point = cached ? prepared.position(route.row, partial) : position(flight,t);
            if(!visible(event,point,camera,distance,p.slot()==-5 ? 1 : .5))continue;
            if(p.slot()==-5){
                com.cappleapple.astralrepository.logistics.CourierRenderer.render(pose,buffers,p,point.subtract(camera),age);
                continue;
            }
            if(p.slot()<=-2||p.slot()==-1&&!flight.detailedItem){visibleFlights[visible]=flight;visiblePoints[visible]=point;visibleAges[visible++]=age;continue;}
            pose.pushPose();pose.translate(point.x-camera.x,point.y-camera.y,point.z-camera.z);pose.scale(.45f,.45f,.45f);
            pose.mulPose(Axis.YP.rotationDegrees(AnimationTime.rotation(visualTicks,partial,120)));
            mc.getItemRenderer().renderStatic(p.stack(),ItemDisplayContext.GROUND,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY,pose,buffers,mc.level,0);pose.popPose();lastRenderedItems++;
        }
        TransferItemSprites.beginFrame();
        for(int i=0;i<visible;i++){
            var flight=visibleFlights[i];if(flight.packet.slot()!=-1)continue;
            if(TransferItemSprites.render(flight.packet.stack(),visiblePoints[i].subtract(camera),pose,buffers,event.getCamera().rotation(),.16F))lastRenderedIcons++;
        }
        TransferItemSprites.flush(buffers);
        // Keep each atlas contiguous: alternating fluid/energy packets must not flush one draw per sprite.
        for(int group=0;group<2;group++){
            boolean energy=group==1;
            for(int i=0;i<visible;i++){
                Flight flight=visibleFlights[i];if(flight.packet.slot()>-2||(flight.packet.slot()==-3)!=energy)continue;
                Vec3 point=visiblePoints[i];double age=visibleAges[i];float opacity=resourceOpacity(flight,point,age);
                if(opacity>0){ResourceTransferRenderer.render(flight.packet,point.subtract(camera),pose,buffers,event.getCamera().rotation(),resourceSize(flight,age),opacity);lastRenderedResources++;}
            }
            for(int i=0;i<resourceTrails.size();i++){
                var trail=resourceTrails.get(i);
                if((trail.packet().slot()==-3)!=energy)continue;
                Vec3 point=prepared==null?null:prepared.trail(i,trail.origin(),partial);
                if(point==null)point=trail.position(now);
                else if(outside)continue;
                if(!visible(event,point,camera,distance,.15))continue;
                float opacity=trail.opacity(now);if(opacity<=0)continue;
                ResourceTransferRenderer.render(trail.packet(),point.subtract(camera),pose,buffers,event.getCamera().rotation(),trail.radius()*(.6F+.4F*opacity),opacity);lastRenderedTrails++;
            }
            ResourceTransferRenderer.flush(buffers,energy);
        }
        Arrays.fill(visibleFlights,0,visible,null);Arrays.fill(visiblePoints,0,visible,null);
        if(traceWorld.get()==mc.level && visualTicks<traceExpiry && !trace.isEmpty()){
            var lines=buffers.getBuffer(RenderType.lines());
            Vec3 previous=null;
            for(var block:trace){
                Vec3 point=block.getCenter().subtract(camera);
                if(previous!=null && segmentVisible(event.getFrustum(),camera,previous,point))line(lines,pose,previous,point,0x7effe9);
                previous=point;
            }
            Vec3 marker=trace.get(trace.size() - 1).getCenter().subtract(camera);
            if (event.getFrustum() == null || event.getFrustum().isVisible(
                    new net.minecraft.world.phys.AABB(marker.add(camera), marker.add(camera).add(0,2.4,0)).inflate(.55))) {
                net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose,lines,
                        new net.minecraft.world.phys.AABB(marker,marker).inflate(.54f),.42f,1f,.91f,1f);
                line(lines,pose,marker,marker.add(0,2.4,0),0xffdb92);
                for(int i=0;i<8;i++){
                    double a=i*Math.PI*.25+visualTicks*.035;
                    Vec3 corner=marker.add(.4*Math.cos(a),1.6,.4*Math.sin(a));
                    line(lines,pose,marker.add(0,2.2,0),corner,0xffd890);
                    line(lines,pose,marker.add(0,1,0),corner,0xa7a3fc);
                }
            }
        }
        if(GogglesEquipment.isWearing(mc.player)&&now-diagnosticsAt<60){
            var lines=buffers.getBuffer(RenderType.lines());
            for(var edge:diagnostics.edges()){
                Vec3 a=edge.from().getCenter().subtract(camera), b=edge.to().getCenter().subtract(camera);
                if(segmentVisible(event.getFrustum(),camera,a,b))line(lines,pose,a,b,edge.color());
            }
            for(var node:diagnostics.nodes()){
                Vec3 point=node.pos().getCenter();if(point.distanceToSqr(camera)>144)continue;
                Vec3 look=point.subtract(camera).normalize();if(look.dot(Vec3.directionFromRotation(mc.player.getXRot(),mc.player.getYRot()))<.94)continue;
                pose.pushPose();pose.translate(point.x-camera.x,point.y-camera.y+1,point.z-camera.z);pose.mulPose(event.getCamera().rotation());pose.scale(-.018f,-.018f,.018f);
                int y=0;for(String text:node.text().split("\n")){mc.font.drawInBatch(text,-mc.font.width(text)/2f,y,0xFFE4EEE8,false,pose.last().pose(),buffers,Font.DisplayMode.SEE_THROUGH,0x80121B22,LightTexture.FULL_BRIGHT);y+=10;}pose.popPose();
            }
        }
        buffers.endBatch();
        lastRenderNanos=profile?System.nanoTime()-renderStart:0;
    }
    private static boolean visible(RenderLevelStageEvent event,Vec3 point,Vec3 camera,double distance,double radius){
        return point.distanceToSqr(camera)<=distance
                && (event.getFrustum()==null || event.getFrustum().isVisible(new net.minecraft.world.phys.AABB(
                    point.x-radius,point.y-radius,point.z-radius,point.x+radius,point.y+radius,point.z+radius)))
                && !EffectVisibility.hidden(point,radius);
    }
    private static boolean segmentVisible(net.minecraft.client.renderer.culling.Frustum frustum,Vec3 eye,Vec3 a,Vec3 b) {
        return frustum==null || frustum.isVisible(new net.minecraft.world.phys.AABB(a.add(eye),b.add(eye)).inflate(.05));
    }
    private static void line(VertexConsumer vertex,PoseStack pose,Vec3 a,Vec3 b,int color){Vec3 n=b.subtract(a).normalize();for(Vec3 p:List.of(a,b))vertex.vertex(pose.last().pose(),(float)p.x,(float)p.y,(float)p.z).color(color>>16&255,color>>8&255,color&255,130).normal(pose.last().normal(),(float)n.x,(float)n.y,(float)n.z).endVertex();}
    private static java.lang.ref.WeakReference<Object> traceWorld=new java.lang.ref.WeakReference<>(null);
    private static long traceExpiry;
    private static List<net.minecraft.core.BlockPos> trace=List.of();
    static void trace(List<net.minecraft.core.BlockPos> path){
        traceWorld=new java.lang.ref.WeakReference<>(Minecraft.getInstance().level);
        traceExpiry=visualTicks+600;trace=List.copyOf(path);
    }
    private WorldVisuals(){}
}


