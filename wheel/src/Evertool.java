package evertool;

import com.hypixel.hytale.component.*;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.AnimationSlot;
import com.hypixel.hytale.protocol.packets.entities.PlayAnimation;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.modules.interaction.event.InteractionChainStartEvent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.CustomUIPage;
import com.hypixel.hytale.server.core.event.events.ecs.InventorySetActiveSlotEvent;
import com.hypixel.hytale.server.core.event.events.ecs.InventoryChangeEvent;
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.server.OpenCustomUIInteraction;
import com.hypixel.hytale.server.core.plugin.*;
import com.hypixel.hytale.server.core.ui.builder.*;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bson.BsonDocument;

public final class Evertool extends JavaPlugin {
    private final ConcurrentHashMap<UUID,Wheel> sessions = new ConcurrentHashMap<>();
    private com.hypixel.hytale.server.core.io.adapter.PacketFilter moves;
    final Gameplay gameplay=new Gameplay();
    public Evertool(JavaPluginInit init) { super(init); }

    @Override protected void setup() {
        moves=com.hypixel.hytale.server.core.io.adapter.PacketAdapters.registerInbound((com.hypixel.hytale.server.core.io.adapter.PlayerPacketFilter)Bond::inbound);
        Bond.type=getEntityStoreRegistry().registerComponent(Bond.class,"EvertoolBond",Bond.CODEC);
        getEntityStoreRegistry().registerSystem(new Bond.NoDrop());
        Progress.configure(getDataDirectory());
        Skills.configure(getDataDirectory());
        getEntityStoreRegistry().registerSystem(gameplay.new Drops());
        getEntityStoreRegistry().registerSystem(new Gameplay.Pulls());
        getCommandRegistry().registerCommand(new Admin(this));
        getChunkStoreRegistry().registerSystem(gameplay.new BeforeFall());
        getChunkStoreRegistry().registerSystem(gameplay.new AfterFall());
        getEntityStoreRegistry().registerSystem(gameplay.new Breaks());
        getEntityStoreRegistry().registerSystem(new Gameplay.Mining());
        getEntityStoreRegistry().registerSystem(new Gameplay.Hits());
        getEntityStoreRegistry().registerSystem(gameplay.new Kills());
        OpenCustomUIInteraction.registerCustomPageSupplier(this, Wheel.class, "EvertoolWheel", this::open);
        getEntityStoreRegistry().registerSystem(new Watch());
        getEntityStoreRegistry().registerSystem(new TierInterrupt());
        getEntityStoreRegistry().registerSystem(new SlotChange());
        getEntityStoreRegistry().registerSystem(new StackChange());
        getEventRegistry().register(PlayerDisconnectEvent.class, e -> {
            PlayerRef p=e.getPlayerRef(); Bond.routes.remove(p.getUuid()); Gameplay.clearPulls(p.getReference()); Skills.heat.remove(p.getReference()); Skills.felling.remove(p); Feedback.drop(p); TierRise.active.remove(p);
            sessions.computeIfPresent(p.getUuid(), (id,w) -> w.owner==p ? null : w);
        });
    }
    @Override protected void shutdown() { if(moves!=null)com.hypixel.hytale.server.core.io.adapter.PacketAdapters.deregisterInbound(moves); Bond.routes.clear(); Feedback.stop(); Skills.heat.clear(); Skills.felling.clear(); TierRise.shutdown(); sessions.clear(); gameplay.pending.clear(); gameplay.falls.clear(); Gameplay.pulls.clear(); Gameplay.corpses.clear(); }

    Wheel activeWheel(UUID player){return sessions.get(player);}

    enum Form {
        Pickaxe, Hatchet, Sword;
        String id(){ return "Evertool_"+name(); }
        String id(int tier){return id()+(tier==1?"":"_T"+tier);}
        int tier(ItemStack stack){
            String key=stack.getItemId();
            if(this==Sword && key.startsWith("Evertool_Sword")){
                int split=key.lastIndexOf("_S");
                if(split>=id().length()&&key.substring(split+2).matches("[1-9]|10"))key=key.substring(0,split);
            }
            for(int t=1;t<=6;t++) if(id(t).equals(key)) return t;
            return 0;
        }
        static Form of(ItemStack stack) {
            if(stack!=null) for(Form f:values()) if(f.tier(stack)!=0) return f;
            return null;
        }
    }

    // The client switches UV pages at frame 30. Never put an interim item in a slot.
    static String morphClip(ItemStack source, Form target){
        Form from=Form.of(source);
        int material=new Progress(source).mode(target).tier();
        String key=from.name()+"To"+target.name();
        int step=Math.floorMod(material-from.tier(source),6);
        return step==0?key:key+"Shift"+step;
    }

    // Only a single, conditional replacement. No remove/add or overflow path.
    static boolean commit(ItemContainer bar, byte slot, ItemStack source, Form target) {
        if(target==null || Form.of(source)==null || target==Form.of(source)
                || bar.getItemStack(slot)!=source) return false;
        return new Progress(source).replace(bar,slot,source,target)!=null;
    }

    enum Secondary { IGNORE, WHEEL, ACTIVE }
    static Secondary secondary(MovementStates state) {
        if(state==null || state.forcedCrouching) return Secondary.IGNORE;
        return state.crouching ? Secondary.WHEEL : Secondary.ACTIVE;
    }

    private void activeAbility(Form mode, InteractionContext context) {
        // Reserved for mode-specific active abilities.
    }

    private CustomUIPage open(Ref<EntityStore> ref, ComponentAccessor<EntityStore> access,
                              PlayerRef owner, InteractionContext context) {
        var hot=access.getComponent(ref, InventoryComponent.Hotbar.getComponentType());
        Player player=access.getComponent(ref,Player.getComponentType());
        if(hot==null || player==null || player.getPageManager().getCustomPage()!=null
                || context.getHeldItemSectionId()!=hot.getSectionId()
                || context.getHeldItemSlot()!=hot.getActiveSlot()) return null;
        var source=hot.getActiveItem();
        if(!Bond.allowed(source,owner.getUuid()) || Form.of(source)==null || source!=context.getHeldItem()
                || source!=InventoryComponent.getItemInHand(access,ref)) return null;
        if(TierRise.active.containsKey(owner))return null;
        var movement=access.getComponent(ref,MovementStatesComponent.getComponentType());
        switch(secondary(movement==null ? null : movement.getMovementStates())) {
            case IGNORE: return null;
            case ACTIVE: activeAbility(Form.of(source),context); return null;
            case WHEEL: break;
        }
        Wheel page=new Wheel(owner,ref,hot,source);
        return sessions.putIfAbsent(owner.getUuid(),page)==null ? page : null;
    }

    static final class Transition {
        final Form from;
        Form to;
        long start;
        boolean cancelled,started;
        boolean ready(long now){return !started&&!cancelled&&to!=null&&now-start>=20_000_000L;}
        PlayAnimation launch(ItemStack held,int networkId,PlayerRef owner,long now){
            if(!ready(now)||Form.of(held)!=from)return null;
            var packet=new PlayAnimation(networkId,"EvertoolMorph",morphClip(held,to),AnimationSlot.Action);
            started=true;
            start=now;
            owner.getPacketHandler().write(packet);
            return packet;
        }
        boolean chooseForm(String choice,long now){
            try{return select(Form.valueOf(choice),now);}
            catch(IllegalArgumentException bad){return false;}
        }
        Transition(Form from){ this.from=from; }
        boolean select(Form f,long now){
            if(cancelled || to!=null || f==null || f==from) return false;
            to=f; start=now; return true;
        }
        // Once selected, the pending swap belongs to the held stack, not the UI.
        boolean acceptsContext(boolean ownPageOpen){
            return !cancelled && (to!=null || ownPageOpen);
        }
        boolean dismiss(){
            if(to!=null)return false;
            cancelled=true;
            return true;
        }
        boolean due(long now){ return !cancelled && to!=null && now-start>=1_000_000_000L; }
    }

    final class Wheel extends CustomUIPage {
        String hover, displayed;
        Tree tree;
        int revision;
        String pageToken(){return token+"-"+revision;}
        static final class Tree {
            Form tab;
            static final java.util.List<String> branches=java.util.List.of("Efficiency","Overheat","Luck","Abilities");
            String view="Efficiency";
            int shown;
            long epoch,last;
            void resetPulse(){shown=0;epoch=last=System.nanoTime();}
            boolean due(long now){return now-last>=100_000_000L;}
            UICommandBuilder pulse(long now){
                if(!due(now))return null;
                last=now;
                int step=(int)(((now-epoch)/100_000_000L)%20);
                int next=Math.min(step,20-step);
                if(next==shown)return null;
                var update=new UICommandBuilder();
                if(!view.equals("Efficiency")&&!view.equals("Luck")&&!view.equals("Overheat")){
                    update.set("#Glow"+shown+".Visible",false);
                    update.set("#Glow"+next+".Visible",true);
                }else for(var entry:offers.entrySet()){
                    var offer=entry.getValue();
                    String pulse=tab==Form.Sword&&offer.stat()==Progress.Stat.Speed
                        ?Panel.speedScope(offer.rank().intValueExact()-1)+"#Pulse"
                        :"#PulseCard"+entry.getKey().substring("Upgrade".length())+"F";
                    if(shown!=0)update.set(pulse+"0.Visible",false);
                    update.set(pulse+shown+".Visible",false);
                    update.set(pulse+next+".Visible",true);
                }
                shown=next;
                return update;
            }
            java.util.Map<String,Panel.Offer> offers=java.util.Map.of();
            String ticket;
            Panel.Offer offer(String choice,BsonDocument event){
                var value=event.get("@Ticket");
                return value!=null&&value.isString()&&value.asString().getValue().equals(ticket)?offers.get(choice):null;
            }
            UICommandBuilder refresh(ItemStack item){
                var update=new UICommandBuilder();
                String fresh=UUID.randomUUID().toString();
                offers=Panel.draw(update,null,new Progress(item),tab,view,null,fresh,offers);
                ticket=fresh;
                return update;
            }
            Tree(Form active){tab=active;}
            boolean navigate(String action){
                for(Form f:Form.values())if(action.equals("Tab"+f.name())){
                    tab=f;return true;
                }
                for(String name:branches)if(action.equals("Branch"+name)){
                    view=name;return true;
                }
                return false;
            }
            void draw(UICommandBuilder ui,UIEventBuilder ev,ItemStack item,String key){
                ticket=UUID.randomUUID().toString();
                offers=Panel.draw(ui,ev,new Progress(item),tab,view,key,ticket,java.util.Map.of());
                resetPulse();
            }
            static void button(UIEventBuilder ev,String name,String key){
                ev.addEventBinding(CustomUIEventBindingType.Activating,"#"+name,
                    EventData.of("Choice",name).append("Session",key).append("Action","Activating"),false);
            }
        }
        void animate(long now){
            var update=tree.pulse(now);
            if(update!=null)sendUpdate(update,false);
        }
        void syncHover(){
            if(state.to!=null || java.util.Objects.equals(hover,displayed))return;
            UICommandBuilder update=new UICommandBuilder();
            if(displayed!=null)update.set("#"+displayed+"Hover.Visible",false);
            if(hover!=null)update.set("#"+hover+"Hover.Visible",true);
            displayed=hover;
            sendUpdate(update,false);
        }
        static boolean known(String key){
            return switch(key){
                case "Hatchet","Sword","Pickaxe","Upgrades","Cancel" -> true;
                default -> false;
            };
        }
        final PlayerRef owner;
        final Ref<EntityStore> entity;
        final ItemContainer bar;
        final int section;
        final byte slot;
        ItemStack source;
        boolean writing;
        final String token=UUID.randomUUID().toString();
        final Transition state;
        Wheel(PlayerRef owner, Ref<EntityStore> ref, InventoryComponent.Hotbar hot,ItemStack stack){
            super(owner,CustomPageLifetime.CanDismiss);
            this.owner=owner; entity=ref; bar=hot.getInventory(); slot=hot.getActiveSlot();
            section=hot.getSectionId(); source=stack; state=new Transition(Form.of(stack));
        }
        boolean current(Ref<EntityStore> ref, ComponentAccessor<EntityStore> access){
            if(state.cancelled || sessions.get(owner.getUuid())!=this || !entity.equals(ref)
                    || !ref.isValid() || !owner.isValid() || !ref.equals(owner.getReference())
                    || access.getComponent(ref,PlayerRef.getComponentType())!=owner) return false;
            var hot=access.getComponent(ref,InventoryComponent.Hotbar.getComponentType());
            var player=access.getComponent(ref,Player.getComponentType());
            return hot!=null && hot.getInventory()==bar && hot.getActiveSlot()==slot
                    && hot.getActiveItem()==source && InventoryComponent.getItemInHand(access,ref)==source
                    && player!=null && state.acceptsContext(player.getPageManager().getCustomPage()==this);
        }
        @Override public void build(Ref<EntityStore> ref,UICommandBuilder ui,UIEventBuilder ev,Store<EntityStore> store){
            if(tree==null)draw(ui,ev,state.from,pageToken());
            else tree.draw(ui,ev,source,pageToken());
        }
        static void draw(UICommandBuilder ui, UIEventBuilder ev, Form current, String token){
            ui.append("Pages/Evertool.ui");
            for(Form f:Form.values()){
                ui.set("#"+f+"Active.Visible",f==current);
                bind(ev,f.name(),token);
            }
            bind(ev,"Cancel",token);
            bind(ev,"Upgrades",token);
        }
        static void bind(UIEventBuilder ev,String key,String token){
            // Thin transparent strips approximate the curved hit area.
            int count=key.equals("Upgrades")?10:16;
            for(int i=0;i<count;i++){
                for(var type:new CustomUIEventBindingType[]{CustomUIEventBindingType.MouseEntered,
                        CustomUIEventBindingType.MouseExited,CustomUIEventBindingType.Activating}){
                    ev.addEventBinding(type,"#"+key+"Zone"+i,EventData.of("Choice",key)
                            .append("Session",token).append("Action",type.name()),false);
                }
            }
        }
        @Override public void handleDataEvent(Ref<EntityStore> ref,Store<EntityStore> store,String raw){
            if(state.to!=null)return; // Ignore queued events from the dismissed page.
            if(!current(ref,store)){ finish(ref,store,false);return; }
            String choice;
            try{
                BsonDocument event=BsonDocument.parse(raw);
                if(!pageToken().equals(event.getString("Session").getValue())) return;
                choice=event.getString("Choice").getValue();
                if(tree!=null){
                    String action=event.getString("Action").getValue();
                    if("ValueChanged".equals(action)){
                        if(!choice.equals("Enable0")&&!choice.equals("Enable1")&&!choice.equals("Enable2")&&!choice.equals("Enable3"))return;
                        var value=event.get("@Enabled");
                        if(value==null||!value.isBoolean())return;
                        var progress=new Progress(source);
                        if(progress.mode(tree.tab).toggle(choice.charAt(6)-48,value.asBoolean().getValue()))
                            save(progress,ref,store);
                        return;
                    }
                    if(!"Activating".equals(action))return;
                    if("Exit".equals(choice)){finish(ref,store,false);return;}
                    var offer=tree.offer(choice,event);
                    if(offer!=null){
                        var progress=new Progress(source);
                        if(progress.mode(tree.tab).buy(offer.stat(),offer.rank()))save(progress,ref,store);
                        return;
                    }
                    if(tree.navigate(choice)){revision++;rebuild();}
                    return;
                }
                if(!known(choice))return;
                switch(event.getString("Action").getValue()){
                    case "MouseEntered" -> {hover=choice;return;}
                    case "MouseExited" -> {if(choice.equals(hover))hover=null;return;}
                    case "Activating" -> {}
                    default -> {return;}
                }
            }catch(RuntimeException malformed){return;}
            choose(ref,store,choice);
        }
        boolean save(Progress p,Ref<EntityStore> ref,Store<EntityStore> store){
            if(writing||state.to!=null||!current(ref,store))return false;
            ItemStack next;
            writing=true;
            try{
                next=p.replace(bar,slot,source,state.from);
                if(next==null)return false;
                source=next;
            }finally{writing=false;}
            if(tree!=null)sendUpdate(tree.refresh(source),false);
            return true;
        }
        void choose(Ref<EntityStore> ref, Store<EntityStore> store, String choice){
            if(state.to!=null)return;
            if(!current(ref,store)){finish(ref,store,false);return;}
            if("Upgrades".equals(choice)){
                hover=displayed=null;
                tree=new Tree(state.from);
                revision++;
                rebuild();
                return;
            }
            if("Cancel".equals(choice)){finish(ref,store,false);return;}
            if(!state.chooseForm(choice,System.nanoTime())){finish(ref,store,false);return;}
            // Let the wheel and Secondary interaction finish before sending Action.
            try {
                close();
                if(!current(ref,store)){finish(ref,store,false);return;}
            } catch(RuntimeException ex) {
                sessions.remove(owner.getUuid(),this);
                throw ex;
            }
        }
        void launch(Ref<EntityStore> ref,Store<EntityStore> store){
            if(!current(ref,store)){finish(ref,store,false);return;}
            try {
                var network=store.getComponent(ref,NetworkId.getComponentType());
                if(network==null){finish(ref,store,false);return;}
                var packet=state.launch(source,network.getId(),owner,System.nanoTime());
                if(packet!=null){
                    AnimationUtils.playAnimation(ref,packet.slot,packet.itemAnimationsId,packet.animationId,false,store);
                    getLogger().atInfo().log("Evertool wheel started %s",packet.animationId);
                }
            } catch(RuntimeException ex) {
                sessions.remove(owner.getUuid(),this);
                throw ex;
            }
        }
        @Override public void onDismiss(Ref<EntityStore> ref,Store<EntityStore> store){
            if(state.dismiss()) sessions.remove(owner.getUuid(),this);
        }
        void finish(Ref<EntityStore> ref,Store<EntityStore> store,boolean apply){
            boolean allowed=apply && state.due(System.nanoTime()) && current(ref,store);
            if(!sessions.remove(owner.getUuid(),this))return;
            try{
                if(allowed && commit(bar,slot,source,state.to))
                    TierRise.handoff(bar,owner.getPacketHandler()::writeNoCache,
                        ()->AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,store));
                else if(state.started && entity.equals(ref) && ref.isValid())
                    AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,store);
            }finally{
                var player=ref.isValid()?store.getComponent(ref,Player.getComponentType()):null;
                if(state.to==null && player!=null && player.getPageManager().getCustomPage()==this)close();
            }
        }
    }

    // A new player action takes priority over the cosmetic clip.
    static final class TierInterrupt extends EntityEventSystem<EntityStore,InteractionChainStartEvent>{
        TierInterrupt(){super(InteractionChainStartEvent.class);}
        public Query<EntityStore> getQuery(){return PlayerRef.getComponentType();}
        public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,InteractionChainStartEvent e){
            if(!e.isCancelled())switch(e.getType()){
                case Primary,Secondary,Ability1,Ability2,Ability3,Ability4,Use,Pick,SwapTo,SwapFrom,Wielding,Dodge,ServerInputAction ->
                    {
                        var owner=c.getComponent(i,PlayerRef.getComponentType());
                        var rise=TierRise.active.get(owner);
                        if(rise!=null)e.setCancelled(true);
                    }
                default -> {}
            }
        }
    }
    final class Watch extends EntityTickingSystem<EntityStore> {
        public Query<EntityStore> getQuery(){return PlayerRef.getComponentType();}
        public void tick(float dt,int index,ArchetypeChunk<EntityStore> chunk,Store<EntityStore> store,CommandBuffer<EntityStore> cmd){
            if(!Feedback.active.isEmpty()){
                var owner=chunk.getComponent(index,PlayerRef.getComponentType());
                var hud=Feedback.active.get(owner);
                if(hud!=null)hud.tick(chunk.getReferenceTo(index),System.nanoTime()/1000000);
            }
            var ref=chunk.getReferenceTo(index);
            var playerRef=chunk.getComponent(index,PlayerRef.getComponentType());
            cmd.run(s->Bond.tick(ref,s,playerRef));
            if(Skills.felling.containsKey(playerRef))cmd.run(s->Skills.finishTrees(playerRef,ref,s));
            if(TierRise.active.containsKey(playerRef))cmd.run(s->TierRise.tick(playerRef,ref,s));
            else if(!sessions.containsKey(playerRef.getUuid())){
                // Interrupted by a drop, reconnect or restart: settle only the exact equipped stack.
                var held=Gameplay.equipped(ref,cmd);
                if(TierRise.pending(held)||Skills.needsSpeed(held))cmd.run(s->{
                    if(!TierRise.active.containsKey(playerRef)&&!sessions.containsKey(playerRef.getUuid()))
                        if(!TierRise.settle(held)&&Skills.needsSpeed(held))
                            new Progress(held.item()).replace(held.bar(),held.slot(),held.item(),held.form());
                });
            }
            var w=sessions.get(playerRef.getUuid());
            if(w==null)return;
            boolean active=w.current(ref,cmd);
            if(!active || w.state.started&&w.state.due(System.nanoTime()))cmd.run(s->w.finish(ref,s,active));
            else if(w.state.ready(System.nanoTime()))cmd.run(s->w.launch(ref,s));
            else if(w.tree!=null && w.state.to==null){
                long now=System.nanoTime();
                int revision=w.revision;
                if(!w.tree.offers.isEmpty()&&w.tree.due(now))cmd.run(s->{
                    if(w.revision==revision && w.current(ref,s))w.animate(now);
                });
            }
            else if(w.state.to==null && !java.util.Objects.equals(w.hover,w.displayed))
                cmd.run(s->{if(w.current(ref,s))w.syncHover();});
        }
    }
    final class SlotChange extends EntityEventSystem<EntityStore,InventorySetActiveSlotEvent> {
        SlotChange(){super(InventorySetActiveSlotEvent.class);}
        public Query<EntityStore> getQuery(){return PlayerRef.getComponentType();}
        public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,InventorySetActiveSlotEvent e){
            var w=sessions.get(c.getComponent(i,PlayerRef.getComponentType()).getUuid());
            var owner=c.getComponent(i,PlayerRef.getComponentType());
            var rise=TierRise.active.get(owner);
            var hot=c.getComponent(i,InventoryComponent.Hotbar.getComponentType());
            if(rise!=null&&hot!=null&&e.getInventorySectionId()==hot.getSectionId()&&e.getNewSlot()!=rise.expected.slot())
                TierRise.interrupt(owner,rise,b);
            if(w!=null && e.getInventorySectionId()==w.section && e.getNewSlot()!=w.slot) w.state.cancelled=true;
        }
    }
    // The container can deliver this event during the write or later on the ECS queue.
    // A committed write must still own the exact slot object on the next tick.
    static boolean externalChange(boolean writing,ItemContainer bar,byte slot,ItemStack source,
                                  ItemContainer changed,com.hypixel.hytale.server.core.inventory.transaction.Transaction tx){
        if(changed!=bar||!tx.wasSlotModified(slot)||!tx.succeeded())return false;
        if(writing)return false;
        return bar.getItemStack(slot)!=source;
    }
    final class StackChange extends EntityEventSystem<EntityStore,InventoryChangeEvent> {
        StackChange(){super(InventoryChangeEvent.class);}
        public Query<EntityStore> getQuery(){return PlayerRef.getComponentType();}
        public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,InventoryChangeEvent e){
            var w=sessions.get(c.getComponent(i,PlayerRef.getComponentType()).getUuid());
            var owner=c.getComponent(i,PlayerRef.getComponentType());
            var rise=TierRise.active.get(owner);
            if(rise!=null&&externalChange(false,rise.expected.bar(),rise.expected.slot(),rise.expected.item(),e.getItemContainer(),e.getTransaction())
               && !rise.refresh(Gameplay.equipped(c.getReferenceTo(i),b)))
                TierRise.interrupt(owner,rise,b);
            if(w!=null && externalChange(w.writing,w.bar,w.slot,w.source,e.getItemContainer(),e.getTransaction())) w.state.cancelled=true;
        }
    }
}