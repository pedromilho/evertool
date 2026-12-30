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
 static final ThreadLocal<Boolean> gardening=ThreadLocal.withInitial(()->false);
 static Cell step(Cell c,int dx,int dy,int dz){return new Cell(c.grid(),c.x()+dx,c.y()+dy,c.z()+dz);}
 static String blockName(Cell c){
  if(c.y()<0||c.y()>=320)return "?";
  int id=c.block();if(id==BlockType.EMPTY_ID)return "";
  var type=id<0?null:BlockType.getAssetMap().getAsset(id);
  return type==null?"?":type.getId();
 }
 static boolean soil(String name){
  return name.equals("Soil_Dirt")||name.equals("Soil_Grass")||name.startsWith("Soil_Grass_")||
    name.startsWith("Soil_Dirt_")||name.equals("Soil_Sand");
 }
 static boolean log(String prefix,String id){return id.equals(prefix+"_Trunk")||id.equals(prefix+"_Trunk_Full");}
 record Tree(String prefix,Set<Cell> cuts,String sapling,Map<Cell,String> crown){}
 // Native growth prefabs do not always use the same stem for wood, leaves and seed.
 static String seedFor(String prefix,boolean snow){
  return "Plant_Sapling_"+(prefix.equals("Wood_Fir")?(snow?"Spruce_Frozen":"Spruce"):prefix.substring(5));
 }
 static boolean foliage(String prefix,String id){
  if(!id.startsWith("Plant_Leaves_"))return false;
  String leaf=id.substring(13),species=prefix.substring(5);
  return leaf.equals(species)||leaf.startsWith(species+"_")||switch(species){
   case "Amber" -> leaf.equals("Goldentree");
   case "Ice" -> leaf.equals("Frostwood");
   case "Bottletree","Gumboab" -> leaf.equals("Bottle");
   default -> false;
  };
 }
 // Capture the living crown before tree physics removes it. Never follow a lateral bridge of logs.
 static Tree inspect(Cell c,String wood,java.util.function.Function<Cell,String> read){
  String prefix=wood.substring(0,wood.indexOf("_Trunk"));
  var cuts=new LinkedHashSet<Cell>();cuts.add(c);
  var todo=new ArrayDeque<Cell>();todo.add(c);
  while(!todo.isEmpty()){
   Cell a=todo.remove();
   for(var d:directions)if(d[1]==0){
    var n=step(a,d[0],0,d[2]);
    if(cuts.contains(n)||!log(prefix,read.apply(n)))continue;
    if(Math.abs(n.x()-c.x())>8||Math.abs(n.z()-c.z())>8||cuts.size()>=81)return null;
    cuts.add(n);todo.add(n);
   }
  }
  // Follow leaning trunks and branches. Leaves are evidence, never an edge to another tree.
  var crown=new LinkedHashMap<Cell,String>();
  var seen=new HashSet<Cell>(cuts);todo.addAll(cuts);
  boolean snow=false;int leaves=0;
  while(!todo.isEmpty()){
   Cell a=todo.remove();
   for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)for(int y=0;y<=1;y++){
    Cell n=step(a,x,y,z);
    if(n.y()<=c.y()||n.y()>c.y()+64||Math.abs(n.x()-c.x())>24||Math.abs(n.z()-c.z())>24||!seen.add(n))continue;
    String id=read.apply(n);
    if(foliage(prefix,id)){snow|=id.endsWith("_Snow");leaves++;continue;}
    if(log(prefix,id))crown.put(n,id);
    else if(!id.startsWith(prefix+"_Branch"))continue;
    if(crown.size()>4096||seen.size()>30000)return null;
    todo.add(n);
   }
  }
  return leaves>=2&&!crown.isEmpty()?new Tree(prefix,cuts,seedFor(prefix,snow),crown):null;
 }
 static boolean place(Held h,Cell c,String id,Store<EntityStore> store){
  if(!blockName(c).isEmpty()||!same(h,held(h.ref(),store)))return false;
  var seed=new ItemStack(id);
  if(seed.getBlockKey()==null)return false;
  var section=c.grid().getChunkSectionReferenceAtBlock(c.x(),c.y(),c.z());
  var virtual=new com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer((short)1);
  virtual.setItemStackForSlot((short)0,seed);
  return BlockPlaceUtils.placeBlock(h.ref(),seed,seed.getBlockKey(),virtual,new Vector3i(0,1,0),new Vector3i(c.x(),c.y(),c.z()),
   new BlockRotation(Rotation.None,Rotation.None,Rotation.None),(byte)0,false,section,c.grid().getStore(),store,false,false,false);
 }
 static Cell middle(Collection<Cell> cells){
  double x=cells.stream().mapToInt(Cell::x).average().orElseThrow(),z=cells.stream().mapToInt(Cell::z).average().orElseThrow();
  return cells.stream().min(Comparator.<Cell>comparingDouble(a->Math.pow(a.x()-x,2)+Math.pow(a.z()-z,2))
    .thenComparingInt(Cell::x).thenComparingInt(Cell::z)).orElseThrow();
 }
 // One bounded, world-thread queue per player. Wait for tree physics, never retry edits.
 record Fell(Held source,Tree tree,long expires,long next){}
 static final Map<com.hypixel.hytale.server.core.universe.PlayerRef,List<Fell>> felling=new java.util.concurrent.ConcurrentHashMap<>();
 static void queueTree(Held h,Tree tree,Store<EntityStore> store){
  if(tree==null)return;
  var owner=store.getComponent(h.ref(),com.hypixel.hytale.server.core.universe.PlayerRef.getComponentType());
  if(owner==null)return;
  var list=felling.computeIfAbsent(owner,key->new ArrayList<>());
  list.removeIf(f->f.source.ref()!=h.ref());
  for(int i=list.size()-1;i>=0;i--){
   var other=list.get(i).tree;
   if(other.prefix.equals(tree.prefix)&&!Collections.disjoint(other.cuts,tree.cuts)){
    if(other.cuts.size()>=tree.cuts.size())return;
    list.remove(i);
   }
  }
  if(list.size()<8)list.add(new Fell(h,tree,now()+15000,now()+150));
 }
 static boolean clear(Tree tree,java.util.function.Function<Cell,String> read){
  for(var c:tree.cuts)if(!read.apply(c).isEmpty()||!read.apply(step(c,0,1,0)).isEmpty())return false;
  return true;
 }
 static void finishTrees(com.hypixel.hytale.server.core.universe.PlayerRef owner,Ref<EntityStore> ref,Store<EntityStore> store){
  var list=felling.get(owner);if(list==null)return;
  if(!ref.isValid()||owner.getReference()!=ref||store.getComponent(ref,DeathComponent.getComponentType())!=null){felling.remove(owner,list);return;}
  var player=store.getComponent(ref,TransformComponent.getComponentType());
  var h=held(ref,store);
  long time=now();
  for(int i=list.size()-1;i>=0;i--){
   var f=list.get(i);
   if(time>f.expires||player==null||f.source.ref()!=ref||!same(f.source,h)||!new Progress(h.item()).mode(Form.Hatchet).enabled(0)){
    list.remove(i);continue;
   }
   if(time<f.next)continue;
   if(!clear(f.tree,Skills::blockName)){
    list.set(i,new Fell(f.source,f.tree,f.expires,time+200));continue;
   }
   list.remove(i);
   if(center(middle(f.tree.cuts)).distanceSquared(player.getPosition())<=100)plant(h,f.tree,store);
  }
  if(list.isEmpty())felling.remove(owner,list);
 }
 static void plant(Held h,Tree tree,Store<EntityStore> store){
  if(tree==null)return;
  String prefix=tree.prefix(),sapling=tree.sapling();
  if(com.hypixel.hytale.server.core.asset.type.item.config.Item.getAssetMap().getAsset(sapling)==null)return;
  var roots=new LinkedHashMap<Cell,String>();
  var heights=new HashMap<Cell,Integer>();
  var surface=new ArrayList<Integer>();
  for(var cut:tree.cuts()){
   if(!blockName(cut).isEmpty()||log(prefix,blockName(step(cut,0,1,0))))return;
   // Root flares have gaps. Follow only same-species wood in this column.
   for(int i=1;i<=16;i++){
    Cell n=step(cut,0,-i,0);String id=blockName(n);
    if(!log(prefix,id)&&!id.equals(prefix+"_Roots"))break;
    if(!natural(n))return;
    roots.put(n,id);
   }
   for(var d:directions)if(d[1]==0){
    var side=step(cut,d[0],0,d[2]);if(tree.cuts().contains(side))continue;
    for(int i=1;i<=16;i++){
     Cell n=step(side,0,-i,0);String id=blockName(n);
     if(soil(id)){surface.add(n.y()+1);heights.merge(cut,n.y()+1,Math::max);break;}
     if(!id.isEmpty())break;
    }
   }
  }
  if(surface.isEmpty()||roots.size()>512)return;
  Collections.sort(surface);
  int ground=surface.get(surface.size()/2);
  var mid=middle(tree.cuts());
  var target=step(mid,0,heights.getOrDefault(mid,ground)-mid.y(),0);
  gardening.set(true);
  try{
   var ordered=new ArrayList<>(roots.keySet());ordered.sort(Comparator.comparingInt(Cell::y));
   for(var n:ordered){
    if(!same(h,held(h.ref(),store)))return;
    String actual=blockName(n);
    if(!actual.isEmpty()){
     if(!actual.equals(roots.get(n))||!natural(n))continue;
     var section=n.grid().getChunkSectionReferenceAtBlock(n.x(),n.y(),n.z());
     var pos=new Vector3i(n.x(),n.y(),n.z());
     if(actual.equals(prefix+"_Roots"))BlockHarvestUtils.performBlockBreak(h.ref(),h.item(),pos,section,store,n.grid().getStore());
     else BlockHarvestUtils.performBlockDamage(h.ref(),null,pos,h.item(),h.item().getItem().getTool(),null,false,1000f,0,false,section,store,n.grid().getStore());
    }
    if(!blockName(n).isEmpty())continue;
    var column=new Cell(n.grid(),n.x(),mid.y(),n.z());
    if(n.y()<heights.getOrDefault(column,ground))place(h,n,"Soil_Dirt",store);
   }
   if(soil(blockName(step(target,0,-1,0))))place(h,target,sapling,store);
  }finally{gardening.remove();}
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
  if(f==Form.Hatchet){
   int end=block.indexOf("_Trunk");
   return end>0&&log(block.substring(0,end),key);
  }
  if(key.equals(block)&&!BlockType.getAssetMap().getAsset(block).canBePlacedAsDeco())return false;
  return key.startsWith("Rock_");
 }
 static long bonus(Store<EntityStore> s,Vector3d pos,ItemStack sample,BigInteger count,Held h){
  if(count.signum()<=0||!plain(sample))return 0;
  // Bound world entity creation even with edited saves. Never split an existing drop.
  int max=sample.getItem().getMaxStack();
  var items=new ArrayList<ItemStack>();
  while(count.signum()>0&&items.size()<16){
   int n=count.min(BigInteger.valueOf(max)).intValueExact();
   items.add(sample.withQuantity(n));count=count.subtract(BigInteger.valueOf(n));
  }
  var refs=s.addEntities(ItemComponent.generateItemDrops(s,items,pos,com.hypixel.hytale.math.vector.Rotation3f.IDENTITY),AddReason.SPAWN);
  long spawned=0;
  for(var ref:refs)if(ref!=null&&ref.isValid()){
   attract(h,ref);
   var drop=s.getComponent(ref,ItemComponent.getComponentType());
   if(drop!=null&&drop.getItemStack()!=null&&sample.getItemId().equals(drop.getItemStack().getItemId()))
    spawned+=drop.getItemStack().getQuantity();
  }
  return spawned;
 }
 static void deathLoot(Progress.Mode m,Loot loot,Store<EntityStore> store,Held h){
  var qty=extra(m,roll());
  if(qty.signum()==0||loot.table()==null||loot.table().isBlank())return;
  for(var item:ItemModule.get().getRandomItemDrops(loot.table())){
   if(plain(item)){bonus(store,loot.position(),item,qty,h);break;}
  }
 }
 static void effects(Batch b,Held h){
  var store=h.ref().getStore();var m=new Progress(h.item()).mode(h.form());
  if(h.form()==Form.Sword){
   b.loot.forEach((damage,loot)->{if(!damage.isCancelled())deathLoot(m,loot,store,h);});
   return;
  }
  var player=store.getComponent(h.ref(),TransformComponent.getComponentType());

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
    attract(h,ref);
    if(wild&&plain(item)){
     String key=item.getItemId();
     if(matches(h.form(),id,key))resource=item;
    }
   }
   if(resource!=null){long spawned=bonus(store,center(c),resource,extra(m,roll()),h);
    if(h.form()==Form.Hatchet)b.extraWood+=spawned;
   }
   if(!wild||!b.manual.contains(c)||c.block()!=BlockType.EMPTY_ID||player==null||player.getPosition().distanceSquared(center(c))>100)continue;
   if(h.form()==Form.Hatchet&&m.enabled(0))queueTree(h,b.trees.get(c),store);
   if(h.form()==Form.Pickaxe&&m.enabled(1)){
    var ore=OreBlocks.ids.get(id);
    if(ore!=null&&expanded.add(ore))mine(h,c,ore,store);
   }
  }
 }
}
