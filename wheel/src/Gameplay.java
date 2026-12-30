package evertool;

import com.hypixel.hytale.component.*;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.event.events.ecs.*;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.entity.damage.*;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.universe.world.storage.*;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import com.hypixel.hytale.server.core.meta.MetaKey;

import java.util.*;
import com.hypixel.hytale.server.core.modules.entity.item.*;
import com.hypixel.hytale.server.core.modules.entity.component.*;
import org.joml.Vector3d;
import com.hypixel.hytale.component.dependency.*;
import com.hypixel.hytale.component.system.tick.TickingSystem;
import com.hypixel.hytale.builtin.blockphysics.BlockPhysicsSystems;
import com.hypixel.hytale.builtin.blocktick.system.ChunkBlockTickSystem;
import java.util.concurrent.ConcurrentHashMap;
import java.math.BigInteger;
import static evertool.Evertool.Form;
import static evertool.Progress.Stat;

final class Gameplay {
 static boolean eligible(Form f,String id,String gather){
  if(f==null||id==null||gather==null)return false;
  return switch(f){
   case Pickaxe -> (id.startsWith("Rock_") && (gather.equals("Rocks")||gather.equals("VolcanicRocks")))
       || (id.startsWith("Ore_") && (gather.startsWith("Ore") ||
           OreBlocks.ids.containsKey(id) && (gather.equals("Rocks")||gather.equals("VolcanicRocks")||gather.equals("Soils"))));
   case Hatchet -> id.startsWith("Wood_") && (id.endsWith("_Trunk")||id.endsWith("_Trunk_Full")) && gather.equals("Woods");
   default -> false;
  };
 }
 static boolean suitable(Form f,BlockType block){
  if(block==null)return false;
  var g=block.getGathering();var b=g==null?null:g.getBreaking();
  return b!=null && eligible(f,block.getId(),b.getGatherType());
 }
 static BigInteger blockXP(Form form,BlockType block){
  if(!suitable(form,block))return BigInteger.ZERO;
  var ore=OreBlocks.ids.get(block.getId());
  return form==Form.Pickaxe&&ore!=null?Progress.rewards.get(ore):Progress.xp[form.ordinal()];
 }
 record Held(Ref<EntityStore> ref,ItemContainer bar,byte slot,ItemStack item,Form form){}
 static Held held(Ref<EntityStore> ref,ComponentAccessor<EntityStore> a){
  if(ref==null||!ref.isValid())return null;
  var player=a.getComponent(ref,Player.getComponentType());
  if(player==null||player.getGameMode()!=GameMode.Adventure)return null;
  var h=equipped(ref,a);
  return h==null||h.item.isBroken()?null:h;
 }
 // Admin previews may run in Creative. Natural rewards still require held().
 static Held equipped(Ref<EntityStore> ref,ComponentAccessor<EntityStore> a){
  var hot=a.getComponent(ref,InventoryComponent.Hotbar.getComponentType());
  if(hot==null)return null;
  ItemStack item=hot.getActiveItem();Form form=Form.of(item);
  if(form==null||item.getQuantity()!=1||InventoryComponent.getItemInHand(a,ref)!=item)return null;
  var owner=a.getComponent(ref,com.hypixel.hytale.server.core.universe.PlayerRef.getComponentType());
  if(owner==null||!Bond.allowed(item,owner.getUuid()))return null;
  return new Held(ref,hot.getInventory(),hot.getActiveSlot(),item,form);
 }
 static boolean same(Held a,Held b){
  if(b==null||a.bar!=b.bar||a.slot!=b.slot||a.form!=b.form)return false;
  if(a.item==b.item)return true;
  var x=a.item.getMetadata();var y=b.item.getMetadata();
  return x!=null&&y!=null&&x.containsKey(Progress.KEY)&&y.containsKey(Progress.KEY)
    && x.getDocument(Progress.KEY).getString("Id").equals(y.getDocument(Progress.KEY).getString("Id"));
 }
 // BreakBlockEvent is pre-removal. Check the final cancellation flag and the loaded
 // section on the world queue. Group simultaneous breaks/kills into one slot write.
 record Cell(ChunkGrid grid,int x,int y,int z){
  int block(){
   var ref=grid.getChunkSectionReferenceAtBlock(x,y,z);
   if(ref==null||!ref.isValid())return -1;
   var section=grid.getStore().getComponent(ref,BlockSection.getComponentType());
   return section==null?-1:section.get(x,y,z);
  }
  boolean confirmed(BreakBlockEvent e,int after){
   return !e.isCancelled()&&e.getTargetBlock().equals(x,y,z)&&after==BlockType.EMPTY_ID;
  }
 }
 record Reward(Held held,BigInteger xp,BigInteger points,int jump){}
 static final class Batch{
  final Map<Cell,Skills.Tree> trees=new HashMap<>();
  final Held source;
  long fallen,extraWood;
  final Map<Cell,List<BreakBlockEvent>> blocks=new HashMap<>();
  final Set<Damage> kills=Collections.newSetFromMap(new IdentityHashMap<>());
  final Map<Cell,String> confirmed=new LinkedHashMap<>();
  final Set<Cell> manual=new HashSet<>(),natural=new HashSet<>();
  final Map<Cell,List<Ref<EntityStore>>> drops=new HashMap<>();
  final Map<Damage,Skills.Loot> loot=new IdentityHashMap<>();
  Batch(Held h){source=h;}
  boolean credit(Progress.Mode mode,java.util.function.ToIntFunction<Cell> read){
   long n=mode.f==Form.Sword?kills.stream().filter(d->!d.isCancelled()).count():mode.f==Form.Hatchet?fallen:0;
   BigInteger gained=Progress.xp[mode.f.ordinal()].multiply(BigInteger.valueOf(n));
   for(var entry:blocks.entrySet()){
    Cell cell=entry.getKey();
    int after=read.applyAsInt(cell);
    for(var event:entry.getValue()){
     if(!cell.confirmed(event,after))continue;
     var amount=blockXP(mode.f,event.getBlockType());
     if(amount.signum()==0)continue;
     confirmed.put(cell,event.getBlockType().getId());
     gained=gained.add(amount);
     n++;
     break; // one confirmed position, regardless of duplicate reports
    }
   }
   if(n==0)return false;
   mode.award(BigInteger.valueOf(n),gained);
   return true;
  }
  Reward persist(Held current,java.util.function.ToIntFunction<Cell> read){
   if(!same(source,current)||current.bar.getItemStack(current.slot)!=current.item)return null;
   var p=new Progress(current.item);
   var m=p.mode(current.form);
   var before=m.earned();
   var level=m.level();
   int tier=m.tier();
   if(!credit(m,read))return null;
   var updated=p.replace(current.bar,current.slot,current.item,current.form,m.tier()>tier||TierRise.pending(current));
   if(updated==null)return null;
   return new Reward(new Held(current.ref,current.bar,current.slot,updated,current.form),
     m.earned().subtract(before),m.level().subtract(level),m.tier()-tier);
  }
  void apply(){
   if(!source.ref.isValid())return;
   var result=persist(held(source.ref,source.ref.getStore()),Cell::block);
   if(result==null)return;
   var owner=source.ref.getStore().getComponent(source.ref,com.hypixel.hytale.server.core.universe.PlayerRef.getComponentType());
   var rise=owner==null?null:TierRise.active.get(owner);
   if(rise!=null)rise.refresh(result.held);
   var callback=Feedback.committed(source.ref,result.xp,result.points,result.jump>0);
   if(result.jump>0)TierRise.schedule(result,callback);
   Skills.effects(this,result.held);
   if(extraWood>0){
    // Credit only the fresh Fortune stacks. No break events or source drops to roll again.
    var bonus=new Batch(result.held);bonus.fallen=extraWood;bonus.apply();
   }
  }
 }
 final Map<Ref<EntityStore>,Batch> pending=new ConcurrentHashMap<>();
 Batch batch(Held held){
  var old=pending.get(held.ref);
  if(old!=null&&same(old.source,held))return old;
  var b=new Batch(held);pending.put(held.ref,b);
  held.ref.getStore().getExternalData().getWorld().execute(()->{
   if(pending.remove(held.ref,b))b.apply();
  });
  return b;
 }
 record Ticket(Held owner,long expires){}
 static final Map<Ref<EntityStore>,Ticket> pulls=new ConcurrentHashMap<>(),corpses=new ConcurrentHashMap<>();
 static boolean magnetic(Held h){
  return new Progress(h.item).mode(h.form).enabled(switch(h.form){case Pickaxe->0;case Hatchet->1;case Sword->3;});
 }
 static void attract(Held h,Ref<EntityStore> drop){
  if(magnetic(h))pulls.putIfAbsent(drop,new Ticket(h,System.nanoTime()+12_000_000_000L));
 }
 static void clearPulls(Ref<EntityStore> player){
  for(var map:List.of(pulls,corpses))map.values().removeIf(t->t.owner.ref==player);
 }
 static final class Pulls extends TickingSystem<EntityStore>{
  public void tick(float dt,int index,Store<EntityStore> s){
   if(pulls.isEmpty()&&corpses.isEmpty())return;
   var world=s.getExternalData().getWorld();
   if(world.getTick()%3!=0)return;
   world.execute(()->{
    long now=System.nanoTime();
    for(var map:List.of(pulls,corpses))map.entrySet().removeIf(e->now>=e.getValue().expires||!e.getKey().isValid()||!e.getValue().owner.ref.isValid());
    var owners=new HashMap<Ref<EntityStore>,Held>();
    pulls.forEach((ref,t)->{
     if(!ref.isValid()||ref.getStore()!=s)return;
     var h=owners.computeIfAbsent(t.owner.ref,r->held(r,s));
     if(!same(t.owner,h)||!magnetic(h)||s.getComponent(h.ref,DeathComponent.getComponentType())!=null||
       s.getComponent(h.ref,Spectating.getComponentType())!=null){pulls.remove(ref,t);return;}
     collect(s,ref,h.ref);
    });
   });
  }
  static void collect(Store<EntityStore> s,Ref<EntityStore> ref,Ref<EntityStore> player){
   var drop=s.getComponent(ref,ItemComponent.getComponentType());
   if(drop==null||drop.isRemovedByPlayerPickup()||!drop.canPickUp()||drop.getPickupRadius(s)<=0||
     s.getComponent(ref,PreventPickup.getComponentType())!=null||s.getComponent(ref,PickupItemComponent.getComponentType())!=null||
     s.getComponent(ref,Interactable.getComponentType())!=null||s.getComponent(ref,PropComponent.getComponentType())!=null)return;
   var stack=drop.getItemStack();
   var from=s.getComponent(ref,TransformComponent.getComponentType());
   var to=s.getComponent(player,TransformComponent.getComponentType());
   if(ItemStack.isEmpty(stack)||stack.getItem().getInteractions().containsKey(InteractionType.Pickup)||from==null||to==null||
      from.getPosition().distanceSquared(to.getPosition())>100)return;
   var origin=new Vector3d(from.getPosition());
   var remainder=Player.giveItem(stack,player,s).getRemainder();
   int left=ItemStack.isEmpty(remainder)?0:remainder.getQuantity();
   if(left>=stack.getQuantity())return;
   if(left==0){
    drop.setRemovedByPlayerPickup(true);
    s.removeEntity(ref,RemoveReason.REMOVE);
   }else drop.setItemStack(remainder);
   var taken=stack.withQuantity(stack.getQuantity()-left);
   var effect=ItemComponent.generatePickedUpItem(taken,origin,s,player);
   if(effect!=null)s.addEntity(effect,AddReason.SPAWN);
   Player.notifyPickupItem(player,taken,origin,s);
  }
 }
 final class Drops extends com.hypixel.hytale.component.system.RefSystem<EntityStore>{
  public Query<EntityStore> getQuery(){return com.hypixel.hytale.server.core.modules.entity.item.ItemComponent.getComponentType();}
  public void onEntityRemove(Ref<EntityStore> ref,RemoveReason reason,Store<EntityStore> s,CommandBuffer<EntityStore> b){pulls.remove(ref);}
  public void onEntityAdded(Ref<EntityStore> ref,AddReason reason,Store<EntityStore> s,CommandBuffer<EntityStore> b){
   if(reason!=AddReason.SPAWN||(pending.isEmpty()&&falls.isEmpty()&&corpses.isEmpty()))return;
   var transform=b.getComponent(ref,com.hypixel.hytale.server.core.modules.entity.component.TransformComponent.getComponentType());
   if(transform==null)return;
   for(var batch:pending.values()){
    if(!batch.source.ref.isValid()||batch.source.ref.getStore()!=s)continue;
    for(var cell:batch.blocks.keySet())if(Skills.center(cell).distanceSquared(transform.getPosition())<1e-8){
     batch.drops.computeIfAbsent(cell,k->new ArrayList<>()).add(ref);return;
    }
   }
   var pos=transform.getPosition();
   var list=falls.get(s.getExternalData().getWorld().getChunkStore());
   if(list!=null)for(var f:list){
    if(!f.confirmed)continue;
    var cell=new Cell(f.cut.grid,(int)Math.floor(pos.x),(int)Math.floor(pos.y),(int)Math.floor(pos.z));
    var id=f.logs.get(cell);
    if(id!=null&&Skills.center(cell).distanceSquared(pos)<1e-8&&Skills.matches(Form.Hatchet,id,b.getComponent(ref,ItemComponent.getComponentType()).getItemStack().getItemId())){
     attract(f.owner,ref);return;
    }
   }
   for(var entry:corpses.entrySet()){
    var victim=entry.getKey();
    if(!victim.isValid()||victim.getStore()!=s)continue;
    var v=b.getComponent(victim,TransformComponent.getComponentType());
    if(v!=null&&new Vector3d(v.getPosition()).add(0,1,0).distanceSquared(pos)<1e-8){
     attract(entry.getValue().owner,ref);return;
    }
   }
  }
 }
 // Observe the native physics pass, not drops, inventory gains, or arbitrary later edits.
 static final class Fall{
  final Held owner;
  final Cell cut;
  final BreakBlockEvent event;
  final Map<Cell,String> logs;
  final long deadline=System.nanoTime()+8_000_000_000L;
  long quiet=System.nanoTime()+750_000_000L;
  int removed;
  boolean confirmed;
  Fall(Held h,Cell c,BreakBlockEvent e,Skills.Tree tree){
   owner=h;cut=c;event=e;logs=new HashMap<>(tree.crown());
   for(var base:tree.cuts()){
    if(base.equals(c))continue;
    String id=Skills.blockName(base);
    if(Skills.log(tree.prefix(),id))logs.put(base,id);
   }
   logs.keySet().removeIf(n->!Skills.natural(n));
  }
 }
 final Map<ChunkStore,List<Fall>> falls=new ConcurrentHashMap<>();
 void watch(Held h,Cell cut,BreakBlockEvent event,Skills.Tree tree){
  var list=falls.computeIfAbsent(cut.grid().getWorld().getChunkStore(),k->new ArrayList<>());
  if(list.size()>=64)return;
  list.add(new Fall(h,cut,event,tree));
 }
 final class BeforeFall extends TickingSystem<ChunkStore>{
  public Set<Dependency<ChunkStore>> getDependencies(){
   return Set.of(new SystemDependency<>(Order.AFTER,ChunkBlockTickSystem.PreTick.class),
     new SystemDependency<>(Order.BEFORE,BlockPhysicsSystems.Ticking.class));
  }
  public void tick(float dt,int index,Store<ChunkStore> store){
   var list=falls.get(store.getExternalData());if(list==null)return;
   var claimed=new HashSet<Cell>();
   for(int i=list.size()-1;i>=0;i--){
    var f=list.get(i);
    if(!f.confirmed)f.confirmed=f.cut.confirmed(f.event,f.cut.block());
    if(!f.confirmed)continue;
    f.logs.entrySet().removeIf(e->!claimed.add(e.getKey())||!e.getValue().equals(Skills.blockName(e.getKey())));
   }
  }
 }
 final class AfterFall extends TickingSystem<ChunkStore>{
  public Set<Dependency<ChunkStore>> getDependencies(){
   return Set.of(new SystemDependency<>(Order.AFTER,BlockPhysicsSystems.Ticking.class),
     new SystemDependency<>(Order.BEFORE,ChunkBlockTickSystem.Ticking.class));
  }
  public void tick(float dt,int index,Store<ChunkStore> store){
   var grid=store.getExternalData();var list=falls.get(grid);if(list==null)return;
   long now=System.nanoTime();
   var gone=new HashMap<Cell,Fall>();
   for(var f:list)if(f.confirmed){
    f.logs.keySet().removeIf(n->{
     if(n.block()!=BlockType.EMPTY_ID)return false;
     gone.put(n,f);return true;
    });
   }
   for(var f:gone.values()){f.removed++;f.quiet=now+500_000_000L;}
   list.removeIf(f->{
    if(!f.confirmed||!f.owner.ref.isValid())return true;
    boolean finished=now>=f.deadline||now>=f.quiet||f.logs.isEmpty();
    if(f.removed>0&&finished){
     int count=f.removed;f.removed=0;
     grid.getWorld().execute(()->{
      var ref=f.owner.ref;
      if(!ref.isValid()||ref.getStore().getExternalData().getWorld()!=grid.getWorld())return;
      var current=held(ref,ref.getStore());
      if(same(f.owner,current))batch(current).fallen+=count;
     });
    }
    return finished;
   });
   if(list.isEmpty())falls.remove(grid,list);
  }
 }
 final class Breaks extends EntityEventSystem<EntityStore,BreakBlockEvent>{
  Breaks(){super(BreakBlockEvent.class);}
  public Query<EntityStore> getQuery(){return Player.getComponentType();}
  public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,BreakBlockEvent e){
   if(Skills.gardening.get()||e.isCancelled()||Form.of(e.getItemInHand())==null)return;
   var h=held(c.getReferenceTo(i),b);
   if(h==null||h.item!=e.getItemInHand()||!suitable(h.form,e.getBlockType()))return;
   var v=e.getTargetBlock();var grid=e.getChunkGrid();
   if(grid==null||grid.getWorld()!=s.getExternalData().getWorld())return;
   var cell=new Cell(grid,v.x,v.y,v.z);
   if(cell.block()!=BlockType.getAssetMap().getIndex(e.getBlockType().getId()))return;
   var group=batch(h);
   if(!Skills.expanding.get())group.manual.add(cell);
   if(Skills.natural(cell)){
    group.natural.add(cell);
    if(h.form==Form.Hatchet){
     // Reuse the complete pre-cut footprint when several base cells break in one tick.
     var tree=group.trees.values().stream().filter(t->t.cuts().contains(cell)).findFirst().orElse(null);
     if(tree==null)tree=Skills.inspect(cell,e.getBlockType().getId(),Skills::blockName);
     if(tree!=null){
      group.trees.put(cell,tree);
      watch(h,cell,e,tree);
     }
    }
   }
   group.blocks.computeIfAbsent(cell,k->new ArrayList<>()).add(e);
  }
 }
 static final class Mining extends EntityEventSystem<EntityStore,DamageBlockEvent>{
  Mining(){super(DamageBlockEvent.class);}
  public Query<EntityStore> getQuery(){return Player.getComponentType();}
  public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,DamageBlockEvent e){
   if(Skills.gardening.get()||e.isCancelled()||Form.of(e.getItemInHand())==null||e.getDamage()<=0)return;
   var h=held(c.getReferenceTo(i),b);
   if(h==null||h.item!=e.getItemInHand()||!suitable(h.form,e.getBlockType()))return;
   var mode=new Progress(h.item).mode(h.form);
   e.setDamage(Skills.amplify(mode,mode.boost(Stat.Speed,e.getDamage()),Skills.heat(h).active(Skills.now()),Skills.roll()));
  }
 }
 static final MetaKey<Held> STRIKE=Damage.META_REGISTRY.registerMetaObject();
 static boolean direct(Damage d,boolean playerTarget){
  if(playerTarget||d.isCancelled()||!(d.getAmount()>0)||d.getSource()==null||
     d.getSource().getClass()!=Damage.EntitySource.class||d.getCause()!=DamageCause.PHYSICAL)return false;
  var type=d.getIfPresentMetaObject(Damage.INTERACTION_TYPE);
  return type==InteractionType.Primary||type==InteractionType.Ability1;
 }
 static Held consume(DeathComponent death,boolean playerTarget){
  var d=death.getDeathInfo();
  if(d==null||!direct(d,playerTarget))return null;
  var h=d.removeMetaObject(STRIKE);
  return h!=null&&h.form==Form.Sword&&Objects.equals(h.ref,((Damage.EntitySource)d.getSource()).getRef())?h:null;
 }
 static final class Hits extends DamageEventSystem {
  public Query<EntityStore> getQuery(){return NPCComponent.getComponentType();}
  public SystemGroup<EntityStore> getGroup(){return DamageModule.get().getGatherDamageGroup();}
  public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,Damage d){
   if(d.hasMetaObject(STRIKE)||!direct(d,c.getComponent(i,Player.getComponentType())!=null))return;
   var attacker=((Damage.EntitySource)d.getSource()).getRef();
   if(attacker==null||!attacker.isValid()||attacker.getStore()!=s)return;
   var h=held(attacker,b);
   if(h==null||h.form!=Form.Sword)return;
   d.putMetaObject(STRIKE,h);
   var npc=c.getComponent(i,NPCComponent.getComponentType());
   var mode=new Progress(h.item).mode(h.form);
   d.setAmount(Skills.amplify(mode,mode.strike(d.getAmount(),npc.getRoleName()),Skills.heat(h).active(Skills.now()),Skills.roll()));
   var victim=c.getReferenceTo(i);
   b.run(store->Skills.hit(h,mode,victim,d,store));
  }
 }
 final class Kills extends DeathSystems.OnDeathSystem {
  public Query<EntityStore> getQuery(){return NPCComponent.getComponentType();}
  public void onComponentAdded(Ref<EntityStore> victim,DeathComponent death,Store<EntityStore> s,CommandBuffer<EntityStore> b){
   var h=consume(death,b.getComponent(victim,Player.getComponentType())!=null);
   if(h!=null&&h.ref!=null&&h.ref.isValid()&&h.ref.getStore()==s){
    var group=batch(h);var damage=death.getDeathInfo();
    if(!group.kills.add(damage))return;
    if(magnetic(h))corpses.put(victim,new Ticket(h,System.nanoTime()+12_000_000_000L));
    var npc=b.getComponent(victim,NPCComponent.getComponentType());
    var transform=b.getComponent(victim,com.hypixel.hytale.server.core.modules.entity.component.TransformComponent.getComponentType());
    if(transform!=null&&npc.getRole()!=null)group.loot.put(damage,new Skills.Loot(npc.getRole().getDropListId(),new org.joml.Vector3d(transform.getPosition())));
   }
  }
 }
}
