package evertool;
import com.hypixel.hytale.codec.KeyedCodec;
import com.hypixel.hytale.codec.builder.BuilderCodec;
import com.hypixel.hytale.component.*;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.EntityEventSystem;
import com.hypixel.hytale.server.core.event.events.ecs.DropItemEvent;
import com.hypixel.hytale.server.core.inventory.*;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.container.filter.*;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.entity.entities.Player;
import java.util.*;
import com.hypixel.hytale.protocol.packets.inventory.*;
import static com.hypixel.hytale.server.core.inventory.InventoryComponent.*;
import org.bson.BsonString;
import static evertool.Evertool.Form;

final class Bond implements Component<EntityStore> {
 static ComponentType<EntityStore,Bond> type;
 static final String OWNER="EvertoolOwner";
 static final BuilderCodec<Bond> CODEC=BuilderCodec.builder(Bond.class,Bond::new)
   .append(new KeyedCodec<>("Snapshot",ItemStack.CODEC),(b,x)->b.snapshot=x,b->b.snapshot).add().build();
 ItemStack snapshot;
 ItemContainer bar;
 short slot=-1;
 long retry;
 public Bond clone(){var b=new Bond();b.snapshot=snapshot;return b;}
 static boolean allowed(ItemStack item,UUID uuid){
  if(Form.of(item)==null)return true;
  var m=item.getMetadata();
  return m==null||!m.containsKey(OWNER)||new BsonString(uuid.toString()).equals(m.get(OWNER));
 }
 static String identity(ItemStack item){
  var m=item.getMetadata();
  return m==null||!m.containsKey(Progress.KEY)?null:m.getDocument(Progress.KEY).getString("Id").getValue();
 }
 static final ThreadLocal<ItemStack> moving=new ThreadLocal<>();
 static boolean free(FilterActionType action,ItemContainer inv,short index,ItemStack ignored){
  var current=inv.getItemStack(index);
  return Form.of(current)==null||current==moving.get();
 }
 void lock(ItemContainer inv,short i,ItemStack item){
  inv.setSlotFilter(FilterActionType.ADD,i,Bond::free);
  inv.setSlotFilter(FilterActionType.REMOVE,i,Bond::free);
  inv.setSlotFilter(FilterActionType.DROP,i,Bond::free);
  snapshot=item;bar=inv;slot=i;
 }
 static short empty(ItemContainer inv){
  for(short i=0;i<inv.getCapacity();i++)if(ItemStack.isEmpty(inv.getItemStack(i)))return i;
  return -1;
 }
 static ItemStack bind(ItemStack original,UUID owner){
  var item=original.withMetadata(OWNER,new BsonString(owner.toString()));
  return identity(item)==null?item.withMetadata(Progress.KEY,new Progress(item).root):item;
 }
 void reconcile(UUID owner,ItemContainer hot,List<ItemContainer> bags){
  if(snapshot!=null&&!allowed(snapshot,owner))return;
  String wanted=snapshot==null?null:identity(snapshot);
  short space=empty(hot);
  for(var inv:bags)for(short i=0;i<inv.getCapacity();i++){
   var item=inv.getItemStack(i);
   if(Form.of(item)==null||item.getQuantity()!=1||!allowed(item,owner))continue;
   if(wanted!=null&&!wanted.equals(identity(item)))continue;
   if(identity(item)==null||!item.getMetadata().containsKey(OWNER)){
    var tagged=bind(item,owner);
    if(!inv.replaceItemStackInSlot(i,item,tagged).succeeded())return;
    item=inv.getItemStack(i);
   }
   lock(inv,i,item);return;
  }
  var target=hot;
  if(space<0){
   for(int n=1;n<Math.min(3,bags.size());n++){
    var candidate=bags.get(n);
    short free=empty(candidate);
    if(free>=0){target=candidate;space=free;break;}
   }
  }
  if(space<0)return;
  var tool=snapshot==null?bind(new ItemStack(Form.Pickaxe.id()),owner):snapshot;
  if(target.addItemStackToSlot(space,tool).succeeded())lock(target,space,target.getItemStack(space));
 }
 static void tick(Ref<EntityStore> ref,Store<EntityStore> store,PlayerRef owner){
  if(!ref.isValid()||owner.getReference()!=ref||!owner.isValid()||store.getComponent(ref,DeathComponent.getComponentType())!=null)return;
  var p=store.getComponent(ref,Player.getComponentType());
  if(p==null||p.isWaitingForClientReady())return;
  var hot=store.getComponent(ref,InventoryComponent.Hotbar.getComponentType());
  var storage=store.getComponent(ref,InventoryComponent.Storage.getComponentType());
  if(hot==null||storage==null)return;
  var b=store.ensureAndGetComponent(ref,type);
  var inv=hot.getInventory();
  if((b.bar==inv||b.bar==storage.getInventory()||b.bar!=null&&store.getComponent(ref,InventoryComponent.Backpack.getComponentType())!=null&&b.bar==store.getComponent(ref,InventoryComponent.Backpack.getComponentType()).getInventory())&&b.slot>=0&&b.slot<inv.getCapacity()){
   var current=inv.getItemStack(b.slot);
   if(current==b.snapshot&&current!=null)return;
   if(Form.of(current)!=null&&allowed(current,owner.getUuid())&&identity(b.snapshot).equals(identity(current))){
    b.snapshot=current;return;
   }
  }
  long now=System.nanoTime();
  if(b.snapshot!=null&&now<b.retry)return;
  b.retry=now+500000000L;
  var bags=new ArrayList<ItemContainer>();bags.add(inv);bags.add(storage.getInventory());
  for(int section:new int[]{InventoryComponent.BACKPACK_SECTION_ID,InventoryComponent.UTILITY_SECTION_ID,InventoryComponent.TOOLS_SECTION_ID,InventoryComponent.ARMOR_SECTION_ID,InventoryComponent.ABILITIES_SECTION_ID,InventoryComponent.RUNE_BAG_SECTION_ID}){
   var t=InventoryComponent.getComponentTypeById(section);
   var component=t==null?null:store.getComponent(ref,t);
   if(component!=null&&component.getInventory()!=null)bags.add(component.getInventory());
   else if(section==InventoryComponent.BACKPACK_SECTION_ID)bags.add(storage.getInventory());
  }
  b.reconcile(owner.getUuid(),inv,bags);
  b.publish(owner.getUuid(),bags.subList(0,3));
 }
 static final int[] sections={HOTBAR_SECTION_ID,STORAGE_SECTION_ID,BACKPACK_SECTION_ID};
 record Address(int section,int index){
  boolean matches(int s,int i){return s==section&&i==index;}
 }
 static final Map<UUID,Address> routes=new java.util.concurrent.ConcurrentHashMap<>();
 void publish(UUID owner,List<ItemContainer> personal){
  int i=personal.indexOf(bar);
  if(i>=0&&i<3)routes.put(owner,new Address(sections[i],slot));else routes.remove(owner);
 }
 static int section(int code){
  for(int i=0;i<sections.length;i++)if(code==sections[i])return i;
  return -1;
 }
 record Request(int from,int index,int to,int dest,int quantity,boolean smart){
  static Request read(com.hypixel.hytale.protocol.Packet packet,Address a){
   if(a==null)return null;
   if(packet instanceof MoveItemStack p&&section(p.fromSectionId)>=0&&section(p.toSectionId)>=0&&
       (a.matches(p.fromSectionId,p.fromSlotId)||a.matches(p.toSectionId,p.toSlotId)))
    return new Request(section(p.fromSectionId),p.fromSlotId,section(p.toSectionId),p.toSlotId,p.quantity,false);
   if(packet instanceof SmartMoveItemStack p&&a.matches(p.fromSectionId,p.fromSlotId))
    return new Request(section(p.fromSectionId),p.fromSlotId,-1,-1,p.quantity,true);
   return null;
  }
 }
 static boolean inbound(PlayerRef owner,com.hypixel.hytale.protocol.Packet packet){
  var rise=TierRise.active.get(owner);
  if(rise!=null && TierRise.inventoryInput(packet)){
   if(packet instanceof SetActiveSlot slot && slot.inventorySectionId==HOTBAR_SECTION_ID)
    owner.getPacketHandler().writeNoCache(new SetActiveSlot(slot.inventorySectionId,rise.expected.slot()));
   return true;
  }
  var request=Request.read(packet,routes.get(owner.getUuid()));
  if(request==null)return false;
  var ref=owner.getReference();
  if(ref==null||!ref.isValid())return true;
  var store=ref.getStore();
  store.getExternalData().getWorld().execute(()->{
   if(!ref.isValid()||owner.getReference()!=ref||!owner.isValid()||
      TierRise.active.containsKey(owner)||store.getArchetype(ref).contains(com.hypixel.hytale.server.core.modules.entity.component.PreventInventoryAccess.getComponentType())||
      store.getComponent(ref,DeathComponent.getComponentType())!=null)return;
   var bond=store.getComponent(ref,type);
   if(bond==null)return;
   var bags=new ArrayList<ItemContainer>();
   for(int id:sections){
    var part=store.getComponent(ref,InventoryComponent.getComponentTypeById(id));
    if(part==null)break;
    bags.add(part.getInventory());
   }
   if(bags.size()<2)return;
   bond.move(owner.getUuid(),bags,request);
   var packetOut=new UpdatePlayerInventory();
   packetOut.hotbar=bags.get(0).toPacket();packetOut.storage=bags.get(1).toPacket();
   if(bags.size()>2)packetOut.backpack=bags.get(2).toPacket();
   owner.getPacketHandler().writeNoCache(packetOut);
  });
  return true;
 }
 boolean move(UUID owner,List<ItemContainer> bags,Request r){
  if(r==null||r.from<0||r.from>=bags.size()||r.quantity<=0||snapshot==null)return false;
  var src=bags.get(r.from);
  if(r.index<0||r.index>=src.getCapacity())return false;
  int to=r.to,dest=r.dest;
  if(r.smart){
   for(int n:new int[]{r.from==0?1:0,r.from==2?1:2}){
    if(n>=bags.size()||n==r.from)continue;
    dest=empty(bags.get(n));
    if(dest>=0){to=n;break;}
   }
  }
  if(to<0||to>=bags.size())return false;
  var dst=bags.get(to);
  if(dest<0||dest>=dst.getCapacity()||src==dst&&dest==r.index)return false;
  var first=src.getItemStack((short)r.index);
  var second=dst.getItemStack((short)dest);
  boolean forward=bar==src&&slot==r.index;
  if(!forward&&(r.smart||bar!=dst||slot!=dest))return false;
  var tool=forward?first:second;
  if(ItemStack.isEmpty(first)||Form.of(tool)==null||Form.of(forward?second:first)!=null||
     !allowed(tool,owner)||!Objects.equals(identity(tool),identity(snapshot)))return false;
  moving.set(tool);
  try{
   src.moveItemStackFromSlotToSlot((short)r.index,Math.min(first.getQuantity(),r.quantity),dst,(short)dest);
  }finally{moving.remove();}
  var target=forward?dst:src;
  short next=(short)(forward?dest:r.index);
  var result=target.getItemStack(next);
  if(Form.of(result)==null||!Objects.equals(identity(result),identity(tool)))return false;
  lock(target,next,result);publish(owner,bags);
  return true;
 }
 static final class NoDrop extends EntityEventSystem<EntityStore,DropItemEvent.PlayerRequest>{
  NoDrop(){super(DropItemEvent.PlayerRequest.class);}
  public Query<EntityStore> getQuery(){return PlayerRef.getComponentType();}
  public void handle(int i,ArchetypeChunk<EntityStore> chunk,Store<EntityStore> store,CommandBuffer<EntityStore> cmd,DropItemEvent.PlayerRequest e){
   var t=InventoryComponent.getComponentTypeById(e.getInventorySectionId());
   var part=t==null?null:chunk.getComponent(i,t);
   if(part==null)return;
   var inv=part.getInventory();short index=e.getSlotId();
   if(index>=0&&index<inv.getCapacity()&&Form.of(inv.getItemStack(index))!=null)e.setCancelled(true);
  }
 }
}
