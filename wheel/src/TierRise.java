package evertool;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.*;
import com.hypixel.hytale.protocol.packets.inventory.*;
import com.hypixel.hytale.protocol.packets.entities.EntityUpdates;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.component.PreventInventoryAccess;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.protocol.packets.entities.PlayAnimation;
import com.hypixel.hytale.server.core.entity.AnimationUtils;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.concurrent.ConcurrentHashMap;

// Cosmetic only. Progress is durable immediately. The visual ID follows the last frame.
final class TierRise {
 static final long DURATION=4_000_000_000L;
 static final ConcurrentHashMap<PlayerRef,TierRise> active=new ConcurrentHashMap<>();
 volatile Gameplay.Held expected;
 final String clip;
 final Runnable complete;
 final long queued;
 long start;
 boolean playing,ended,masked;
 TierRise(Gameplay.Reward reward,Runnable complete,long now){
  expected=reward.held();
  clip=expected.form().name()+"TierUp"+reward.jump();
  this.complete=complete;
  queued=now;
 }
 static void schedule(Gameplay.Reward reward,Runnable complete){
  var ref=reward.held().ref();
  var owner=ref.getStore().getComponent(ref,PlayerRef.getComponentType());
  if(owner!=null)active.putIfAbsent(owner,new TierRise(reward,complete,System.nanoTime()));
 }
 boolean current(Gameplay.Held h){
  return h!=null&&expected.ref()==h.ref()&&expected.item()==h.item()
    &&expected.slot()==h.slot()&&expected.bar()==h.bar()&&expected.form()==h.form();
 }
 boolean refresh(Gameplay.Held h){
  if(ended||h==null||!pending(h)||expected.ref()!=h.ref()||!Gameplay.same(expected,h)
     ||!expected.item().getItemId().equals(h.item().getItemId()))return false;
  expected=h;return true;
 }
 static boolean pending(Gameplay.Held h){
  if(h==null)return false;
  var data=h.item().getMetadata();
  return data!=null&&data.containsKey(Progress.PENDING)&&data.containsKey(Progress.KEY);
 }
 static boolean settle(Gameplay.Held h){
  return pending(h)&&new Progress(h.item()).replace(h.bar(),h.slot(),h.item(),h.form())!=null;
 }
 static void handoff(com.hypixel.hytale.server.core.inventory.container.ItemContainer bar,
                     java.util.function.Consumer<com.hypixel.hytale.protocol.ToClientPacket> send,Runnable stop){
  var update=new com.hypixel.hytale.protocol.packets.inventory.UpdatePlayerInventory();
  update.hotbar=bar.toPacket();
  send.accept(update);
  stop.run();
 }
 // Owner-only client prediction mask. Never persist a temporary component on the player.
 volatile EntityUpdates restore;
 static boolean inventoryInput(Packet p){
  return p instanceof SetActiveSlot || p instanceof MoveItemStack || p instanceof SmartMoveItemStack
   || p instanceof DropItemStack || p instanceof InventoryAction || p instanceof SetCreativeItem
   || p instanceof SmartGiveCreativeItem || p instanceof SwitchHotbarBlockSet || p instanceof DropCreativeItem;
 }
 static EntityUpdates mask(int id,boolean lock,Interactions interactions,boolean prevented){
  var remove=new java.util.ArrayList<ComponentUpdateType>();
  var set=new java.util.ArrayList<ComponentUpdate>();
  if(lock||prevented)set.add(new PreventInventoryAccessUpdate());
  else remove.add(ComponentUpdateType.PreventInventoryAccess);
  if(lock)set.add(new InteractionsUpdate(new java.util.EnumMap<>(InteractionType.class),null,true));
  else if(interactions==null)remove.add(ComponentUpdateType.Interactions);
  else{
   var ids=new java.util.EnumMap<InteractionType,Integer>(InteractionType.class);
   if(interactions.getInteractions()!=null)interactions.getInteractions().forEach((key,value)->ids.put(key,RootInteraction.getAssetMap().getIndex(value)));
   set.add(new InteractionsUpdate(ids,interactions.getInteractionHint(),interactions.isOverrideAll()));
  }
  return new EntityUpdates(null,new EntityUpdate[]{new EntityUpdate(id,remove.toArray(ComponentUpdateType[]::new),set.toArray(ComponentUpdate[]::new))});
 }
 void unlock(PlayerRef owner){
  var packet=restore;restore=null;
  if(packet!=null&&owner.isValid())owner.getPacketHandler().writeNoCache(packet);
 }
 static void shutdown(){
  active.forEach((owner,r)->r.unlock(owner));active.clear();
 }
 boolean committed;
 void deliver(java.util.function.Consumer<com.hypixel.hytale.protocol.ToClientPacket> send,Runnable stop){
  if(!committed)return;
  committed=false;
  handoff(expected.bar(),send,stop);
  if(complete!=null)complete.run();
 }
 PlayAnimation advance(Gameplay.Held held,long now,int networkId){
  if(ended)return null;
  if(!current(held)){ended=true;return null;}
  if(!playing){
   if(now-queued<30_000_000L)return null;
   playing=true;start=now;
   return new PlayAnimation(networkId,"EvertoolMorph",clip,AnimationSlot.Action);
  }
  if(now-start>=DURATION){
   ended=true;
   committed=settle(expected);
  }
  return null;
 }
 static void interrupt(PlayerRef owner,TierRise rise,com.hypixel.hytale.component.ComponentAccessor<EntityStore> access){
  if(rise.ended||!active.remove(owner,rise))return;
  rise.unlock(owner);
  rise.ended=true;
  settle(rise.expected);
  var ref=rise.expected.ref();
  if(rise.playing&&ref.isValid()&&owner.getReference()==ref)
   AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,access);
 }
 static void tick(PlayerRef owner,Ref<EntityStore> ref,Store<EntityStore> store){
  var r=active.get(owner);
  if(r==null)return;
  try{
  if(!ref.isValid()||!owner.isValid()||ref!=r.expected.ref()||owner.getReference()!=ref){
   active.remove(owner,r);return;
  }
  var network=store.getComponent(ref,NetworkId.getComponentType());
  if(network==null){active.remove(owner,r);return;}
  if(store.getComponent(ref,DeathComponent.getComponentType())!=null){interrupt(owner,r,store);return;}
  if(!r.masked)r.restore=mask(network.getId(),false,store.getComponent(ref,Interactions.getComponentType()),
      store.getArchetype(ref).contains(PreventInventoryAccess.getComponentType()));
  if(!r.playing && !r.masked){
   r.masked=true;
   owner.getPacketHandler().writeNoCache(mask(network.getId(),true,null,false));
  }
  var held=Gameplay.equipped(ref,store);
  boolean interrupted=!r.current(held);
  var packet=r.advance(held,System.nanoTime(),network.getId());
  if(r.ended){
   active.remove(owner,r);
   if(interrupted)settle(r.expected);
   else if(r.committed){
    r.deliver(owner.getPacketHandler()::writeNoCache,
       ()->AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,store));

   }else if(r.playing)AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,store);
  }
  if(interrupted&&r.playing)AnimationUtils.stopAnimation(ref,AnimationSlot.Action,true,store);
  if(packet!=null){
   owner.getPacketHandler().write(packet);
   AnimationUtils.playAnimation(ref,packet.slot,packet.itemAnimationsId,packet.animationId,false,store);
  }
  }catch(RuntimeException ex){active.remove(owner,r);throw ex;}
  finally{if(active.get(owner)!=r)r.unlock(owner);}
 }
}
