package evertool;

import java.math.BigInteger;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.ThreadLocalRandom;
import org.joml.Vector3d;
import org.joml.Vector3i;
import com.hypixel.hytale.component.*;
import com.hypixel.hytale.protocol.BlockRotation;
import com.hypixel.hytale.protocol.Rotation;
import com.hypixel.hytale.server.core.inventory.*;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.item.ItemComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.*;
import com.hypixel.hytale.server.core.modules.item.ItemModule;
import com.hypixel.hytale.server.core.modules.interaction.*;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.blocktype.component.BlockPhysics;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.npc.components.NPCComponent;
import static evertool.Gameplay.*;
import static evertool.Evertool.Form;
import static evertool.Progress.Stat.*;

final class Skills {
 static int minimum=8,duration=5,cooldown=15,power=25,crit=50,vein=12;
 static int burn=5,poison=3,burnSeconds=3,poisonSeconds=5;
 static void configure(Path dir){
  try{
   var path=dir.resolve("skills.properties");
   if(Files.notExists(path))Files.writeString(path,"Minimum=8\nDuration=5\nCooldown=15\nPowerPercent=25\nCriticalBonus=50\nVeinBlocks=12\nBurnDamage=5\nPoisonDamage=3\nBurnSeconds=3\nPoisonSeconds=5\n",StandardOpenOption.CREATE_NEW);
   var cfg=new Properties();try(var in=Files.newBufferedReader(path)){cfg.load(in);}
   burn=setting(cfg,"BurnDamage",5,1,15);poison=setting(cfg,"PoisonDamage",3,1,15);
   burnSeconds=setting(cfg,"BurnSeconds",3,1,60);poisonSeconds=setting(cfg,"PoisonSeconds",5,1,60);
   minimum=setting(cfg,"Minimum",8,5,10000);duration=setting(cfg,"Duration",5,1,3600);
   cooldown=setting(cfg,"Cooldown",15,5,3600);power=setting(cfg,"PowerPercent",25,1,1000);
   crit=setting(cfg,"CriticalBonus",50,0,1000);vein=setting(cfg,"VeinBlocks",12,1,64);
  }catch(java.io.IOException e){throw new IllegalStateException(e);}
 }
 static int setting(Properties p,String name,int fallback,int min,int max){
  try{return Math.clamp(Integer.parseInt(p.getProperty(name,"").trim()),min,max);}
  catch(NumberFormatException e){return fallback;}
 }
 static String id(Progress.Mode m){
  var key=m.f.id(m.tier());
  if(m.f==Form.Sword&&m.rank(Speed).signum()>0)key+="_S"+m.rank(Speed).min(BigInteger.TEN);
  return key;
 }
 static boolean needsSpeed(Held h){
  if(h==null||h.form()!=Form.Sword)return false;
  var meta=h.item().getMetadata();
  if(meta==null||!meta.containsKey(Progress.KEY))return !h.item().getItemId().equals(Form.Sword.id(Form.Sword.tier(h.item())));
  return !h.item().getItemId().equals(id(new Progress(h.item()).mode(Form.Sword)));
 }
 static int base(Progress.Stat s){
  return switch(s){case Minimum->minimum;case Duration->duration;case Cooldown->cooldown;case Critical->crit;default->0;};
 }
 static int stat(Progress.Mode m,Progress.Stat s){return base(s)+m.bonus(s).intValueExact();}
 static final class Heat {
  long end,ready;int actions;
  boolean active(long now){return now<end;}
  void advance(Progress.Mode m,long now){
   if(now<ready)return;
   if(++actions>=stat(m,Minimum)){
    actions=0;end=now+1000L*stat(m,Duration);ready=end+1000L*stat(m,Cooldown);
   }
  }
 }
 static final Map<Ref<EntityStore>,Map<String,Heat>> heat=Collections.synchronizedMap(new WeakHashMap<>());
 static Heat heat(Held h){
  var data=h.item().getMetadata();
  String id=data!=null&&data.containsKey(Progress.KEY)?data.getDocument(Progress.KEY).getString("Id").getValue():"initial-"+System.identityHashCode(h.item());
  var map=heat.computeIfAbsent(h.ref(),x->new LinkedHashMap<>(){
   protected boolean removeEldestEntry(Map.Entry<String,Heat> e){return size()>64;}
  });
  return map.computeIfAbsent(id+h.form(),x->new Heat());
 }
 static long now(){return System.currentTimeMillis();}
 static int roll(){return ThreadLocalRandom.current().nextInt(100);}
 static float amplify(Progress.Mode m,double amount,boolean hot,int roll){
  if(hot)amount*=1+power/100d;
  if(roll<stat(m,Chance))amount*=1+(crit+m.bonus(Critical).doubleValue())/100d;
  return (float)Math.min(Float.MAX_VALUE,amount);
 }
 static BigInteger extra(Progress.Mode m,int roll){
  var parts=m.bonus(Fortune).divideAndRemainder(BigInteger.valueOf(100));
  return roll<parts[1].intValue()?parts[0].add(BigInteger.ONE):parts[0];
 }
 static void hit(Held h,Progress.Mode m,Ref<EntityStore> victim,Damage d,Store<EntityStore> store){
  if(d.isCancelled()||!(d.getAmount()>0)||!h.ref().isValid())return;
  heat(h).advance(m,now());
  if((!m.enabled(0)&&!m.enabled(2))||!victim.isValid()||store.getComponent(victim,DeathComponent.getComponentType())!=null)return;
  var controller=store.getComponent(victim,EffectControllerComponent.getComponentType());
  if(controller==null)return;
  var map=EntityEffect.getAssetMap();
  for(int index:new int[]{0,2}){
   if(!m.enabled(index))continue;
   boolean fire=index==0;
   String prefix=fire?"ETBurn":"ETPoison";
   int amount=(fire?burn:poison)+m.rank(fire?BurnPower:PoisonPower).intValueExact();
   float duration=(fire?burnSeconds:poisonSeconds)+m.rank(fire?BurnTime:PoisonTime).min(BigInteger.valueOf(10000000)).floatValue()*.25f;
   var fx=map.getAsset(prefix+amount);
   if(fx==null)continue;
   for(int i=1;i<=25;i++)if(i!=amount){
    int id=map.getIndex(prefix+i);
    if(controller.hasEffect(id))controller.removeEffect(victim,id,store);
   }
   controller.addEffect(victim,fx,duration,com.hypixel.hytale.server.core.asset.type.entityeffect.config.OverlapBehavior.OVERWRITE,store,h.ref());
  }
 }
 static boolean natural(Cell c){
  var ref=c.grid().getChunkSectionReferenceAtBlock(c.x(),c.y(),c.z());
  if(ref==null||!ref.isValid())return false;
  var physics=c.grid().getStore().getComponent(ref,BlockPhysics.getComponentType());
  return physics==null||!physics.isDeco(c.x(),c.y(),c.z());
 }
 static Vector3d center(Cell c){return new Vector3d(c.x()+.5,c.y(),c.z()+.5);}
 static final ThreadLocal<Boolean> expanding=ThreadLocal.withInitial(()->false);
 static final int[][] directions={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
 static void mine(Held h,Cell start,Progress.Ore ore,Store<EntityStore> store){
  if(ore==null)return;
  var player=store.getComponent(h.ref(),TransformComponent.getComponentType());
  if(player==null)return;
  var queue=new ArrayDeque<Cell>();queue.add(start);
  var seen=new HashSet<Cell>();seen.add(start);
  int left=vein;
  expanding.set(true);
  try{
   while(!queue.isEmpty()){
    var c=queue.remove();
    for(var d:directions){
     var next=new Cell(c.grid(),c.x()+d[0],c.y()+d[1],c.z()+d[2]);
     if(!seen.add(next)||next.y()<0||next.y()>=320||center(next).distanceSquared(player.getPosition())>64)continue;
     int before=next.block();if(before<=0)continue;
     var block=BlockType.getAssetMap().getAsset(before);
     if(block==null||OreBlocks.ids.get(block.getId())!=ore||!suitable(Form.Pickaxe,block)||!natural(next))continue;
     if(!same(h,held(h.ref(),store))||h.bar().getItemStack(h.slot())!=h.item())return;
     var section=c.grid().getChunkSectionReferenceAtBlock(next.x(),next.y(),next.z());
     BlockHarvestUtils.performBlockDamage(h.ref(),null,new Vector3i(next.x(),next.y(),next.z()),h.item(),h.item().getItem().getTool(),null,false,1000f,0,false,section,store,c.grid().getStore());
     if(next.block()==BlockType.EMPTY_ID)queue.add(next);
     if(--left==0)return;
    }
   }
  }finally{expanding.remove();}
 }
 static void plant(Held h,Cell c,String wood,Store<EntityStore> store){
  if(c.y()<1||c.block()!=BlockType.EMPTY_ID)return;
  var below=new Cell(c.grid(),c.x(),c.y()-1,c.z());
  int id=below.block();if(id<=0)return;
  var soil=BlockType.getAssetMap().getAsset(id);
  if(soil==null||!soil.getId().startsWith("Soil_"))return;
  String sapling="Plant_Sapling_"+wood.substring(5,wood.indexOf("_Trunk"));
  var bag=InventoryComponent.getCombined(store,h.ref(),InventoryComponent.HOTBAR_STORAGE_BACKPACK);
  for(short i=0;i<bag.getCapacity()&&i<=127;i++){
   var seed=bag.getItemStack(i);
   if(seed==null||!seed.getItemId().equals(sapling)||seed.getBlockKey()==null)continue;
   var ref=c.grid().getChunkSectionReferenceAtBlock(c.x(),c.y(),c.z());
   BlockPlaceUtils.placeBlock(h.ref(),seed,seed.getBlockKey(),bag,new Vector3i(0,1,0),new Vector3i(c.x(),c.y(),c.z()),
    new BlockRotation(Rotation.None,Rotation.None,Rotation.None),(byte)i,true,ref,c.grid().getStore(),store,false,false,false);
   return;
  }
 }
 record Loot(String table,Vector3d position){}
 static boolean plain(ItemStack item){
  return item!=null&&!item.isEmpty()&&item.getItem().getMaxStack()>1&&Form.of(item)==null
    &&!item.getItem().getInteractions().containsKey(com.hypixel.hytale.protocol.InteractionType.Pickup)
    &&(item.getMetadata()==null||item.getMetadata().isEmpty());
 }
 static boolean matches(Form f,String block,String key){
  if(block.startsWith("Ore_")){
   var ore=OreBlocks.ids.get(block);
   return ore!=null&&key.equals("Ore_"+ore.name());
  }
  if(key.equals(block)&&!BlockType.getAssetMap().getAsset(block).canBePlacedAsDeco())return false;
  return f==Form.Hatchet?key.startsWith("Wood_"):key.startsWith("Rock_");
 }
 static void bonus(Store<EntityStore> s,Vector3d pos,ItemStack sample,BigInteger count){
  if(count.signum()<=0||!plain(sample))return;
  // Bound world entity creation even with edited saves. Never split an existing drop.
  int max=sample.getItem().getMaxStack();
  var items=new ArrayList<ItemStack>();
  while(count.signum()>0&&items.size()<16){
   int n=count.min(BigInteger.valueOf(max)).intValueExact();
   items.add(sample.withQuantity(n));count=count.subtract(BigInteger.valueOf(n));
  }
  s.addEntities(ItemComponent.generateItemDrops(s,items,pos,com.hypixel.hytale.math.vector.Rotation3f.IDENTITY),AddReason.SPAWN);
 }
 static void deathLoot(Progress.Mode m,Loot loot,Store<EntityStore> store){
  var qty=extra(m,roll());
  if(qty.signum()==0||loot.table()==null||loot.table().isBlank())return;
  for(var item:ItemModule.get().getRandomItemDrops(loot.table())){
   if(plain(item)){bonus(store,loot.position(),item,qty);break;}
  }
 }
 static void effects(Batch b,Held h){
  var store=h.ref().getStore();var m=new Progress(h.item()).mode(h.form());
  if(h.form()==Form.Sword){
   b.loot.forEach((damage,loot)->{if(!damage.isCancelled())deathLoot(m,loot,store);});
   return;
  }
  var player=store.getComponent(h.ref(),TransformComponent.getComponentType());
  boolean magnet=m.enabled(h.form()==Form.Pickaxe?0:1);
  var expanded=new HashSet<Progress.Ore>();
  for(var entry:b.confirmed.entrySet()){
   var c=entry.getKey();var id=entry.getValue();
   heat(h).advance(m,now());
   boolean wild=b.natural.contains(c);
   ItemStack resource=null;
   for(var ref:b.drops.getOrDefault(c,List.of())){
    if(!ref.isValid()||store.getComponent(ref,com.hypixel.hytale.server.core.modules.entity.item.PreventPickup.getComponentType())!=null||
       store.getComponent(ref,com.hypixel.hytale.server.core.modules.entity.item.PickupItemComponent.getComponentType())!=null)continue;
    var comp=store.getComponent(ref,ItemComponent.getComponentType());
    if(comp==null)continue;
    var item=comp.getItemStack();
    if(ItemStack.isEmpty(item)||comp.isRemovedByPlayerPickup())continue;
    if(magnet&&player!=null){
     var velocity=store.getComponent(ref,Velocity.getComponentType());
     var path=new Vector3d(player.getPosition()).add(0,.8,0).sub(center(c));
     if(velocity!=null&&path.lengthSquared()<=100&&path.lengthSquared()>.01){
      velocity.set(path.mul(3.5).add(0,2,0));comp.setPickupDelay(0);
     }
    }
    if(wild&&plain(item)){
     String key=item.getItemId();
     if(matches(h.form(),id,key))resource=item;
    }
   }
   if(resource!=null)bonus(store,magnet&&player!=null&&player.getPosition().distanceSquared(center(c))<=100?
     new Vector3d(player.getPosition()):center(c),resource,extra(m,roll()));
   if(!wild||!b.manual.contains(c)||c.block()!=BlockType.EMPTY_ID||player==null||player.getPosition().distanceSquared(center(c))>100)continue;
   if(h.form()==Form.Hatchet&&m.enabled(0))plant(h,c,id,store);
   if(h.form()==Form.Pickaxe&&m.enabled(1)){
    var ore=OreBlocks.ids.get(id);
    if(ore!=null&&expanded.add(ore))mine(h,c,ore,store);
   }
  }
 }
}
