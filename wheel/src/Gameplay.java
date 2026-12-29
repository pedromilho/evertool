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
  final Held source;
  final Map<Cell,List<BreakBlockEvent>> blocks=new HashMap<>();
  final Set<Damage> kills=Collections.newSetFromMap(new IdentityHashMap<>());
  final Map<Cell,String> confirmed=new LinkedHashMap<>();
  final Set<Cell> manual=new HashSet<>(),natural=new HashSet<>();
  final Map<Cell,List<Ref<EntityStore>>> drops=new HashMap<>();
  final Map<Damage,Skills.Loot> loot=new IdentityHashMap<>();
  Batch(Held h){source=h;}
  boolean credit(Progress.Mode mode,java.util.function.ToIntFunction<Cell> read){
   long n=mode.f==Form.Sword?kills.stream().filter(d->!d.isCancelled()).count():0;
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
   var updated=p.replace(current.bar,current.slot,current.item,current.form,m.tier()>tier);
   if(updated==null)return null;
   return new Reward(new Held(current.ref,current.bar,current.slot,updated,current.form),
     m.earned().subtract(before),m.level().subtract(level),m.tier()-tier);
  }
  void apply(){
   if(!source.ref.isValid())return;
   var result=persist(held(source.ref,source.ref.getStore()),Cell::block);
   if(result==null)return;
   var callback=Feedback.committed(source.ref,result.xp,result.points,result.jump>0);
   if(result.jump>0)TierRise.schedule(result,callback);
   Skills.effects(this,result.held);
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
 final class Drops extends com.hypixel.hytale.component.system.RefSystem<EntityStore>{
  public Query<EntityStore> getQuery(){return com.hypixel.hytale.server.core.modules.entity.item.ItemComponent.getComponentType();}
  public void onEntityRemove(Ref<EntityStore> ref,RemoveReason reason,Store<EntityStore> s,CommandBuffer<EntityStore> b){}
  public void onEntityAdded(Ref<EntityStore> ref,AddReason reason,Store<EntityStore> s,CommandBuffer<EntityStore> b){
   if(reason!=AddReason.SPAWN||pending.isEmpty())return;
   var transform=b.getComponent(ref,com.hypixel.hytale.server.core.modules.entity.component.TransformComponent.getComponentType());
   if(transform==null)return;
   for(var batch:pending.values()){
    if(!batch.source.ref.isValid()||batch.source.ref.getStore()!=s)continue;
    for(var cell:batch.blocks.keySet())if(Skills.center(cell).distanceSquared(transform.getPosition())<1e-8){
     batch.drops.computeIfAbsent(cell,k->new ArrayList<>()).add(ref);return;
    }
   }
  }
 }
 final class Breaks extends EntityEventSystem<EntityStore,BreakBlockEvent>{
  Breaks(){super(BreakBlockEvent.class);}
  public Query<EntityStore> getQuery(){return Player.getComponentType();}
  public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,BreakBlockEvent e){
   if(e.isCancelled()||Form.of(e.getItemInHand())==null)return;
   var h=held(c.getReferenceTo(i),b);
   if(h==null||h.item!=e.getItemInHand()||!suitable(h.form,e.getBlockType()))return;
   var v=e.getTargetBlock();var grid=e.getChunkGrid();
   if(grid==null||grid.getWorld()!=s.getExternalData().getWorld())return;
   var cell=new Cell(grid,v.x,v.y,v.z);
   if(cell.block()!=BlockType.getAssetMap().getIndex(e.getBlockType().getId()))return;
   var group=batch(h);
   if(!Skills.expanding.get())group.manual.add(cell);
   if(Skills.natural(cell))group.natural.add(cell);
   group.blocks.computeIfAbsent(cell,k->new ArrayList<>()).add(e);
  }
 }
 static final class Mining extends EntityEventSystem<EntityStore,DamageBlockEvent>{
  Mining(){super(DamageBlockEvent.class);}
  public Query<EntityStore> getQuery(){return Player.getComponentType();}
  public void handle(int i,ArchetypeChunk<EntityStore> c,Store<EntityStore> s,CommandBuffer<EntityStore> b,DamageBlockEvent e){
   if(e.isCancelled()||Form.of(e.getItemInHand())==null||e.getDamage()<=0)return;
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
    var npc=b.getComponent(victim,NPCComponent.getComponentType());
    var transform=b.getComponent(victim,com.hypixel.hytale.server.core.modules.entity.component.TransformComponent.getComponentType());
    if(transform!=null&&npc.getRole()!=null)group.loot.put(damage,new Skills.Loot(npc.getRole().getDropListId(),new org.joml.Vector3d(transform.getPosition())));
   }
  }
 }
}
