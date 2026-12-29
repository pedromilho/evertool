package evertool;

import java.math.BigInteger;
import java.util.concurrent.ConcurrentHashMap;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.SoundCategory;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.hud.*;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.SoundUtil;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

final class Feedback extends CustomUIHud {
 static final String ID="EvertoolProgress";
 static final String SOUND="SFX_Workbench_Upgrade_Complete_Default";
 static final ConcurrentHashMap<PlayerRef,Feedback> active=new ConcurrentHashMap<>();
 final Ref<EntityStore> ref;
 final HudManager manager;
 final Lane[] rows={new Lane(0),new Lane(1),new Lane(2)};
 long next=Long.MIN_VALUE;
 Feedback(PlayerRef owner,Ref<EntityStore> ref,HudManager manager){
  super(owner,ID);this.ref=ref;this.manager=manager;
 }
 protected void build(UICommandBuilder ui){ui.append("Pages/EvertoolFeedback.ui");}
 protected void onRemove(){active.remove(getPlayerRef(),this);}
 static final class Lane {
  final int row;
  BigInteger pending=BigInteger.ZERO;
  long due,start;
  int frame=-1;
  String text;
  Lane(int row){this.row=row;}
  void add(BigInteger amount,long now){
   if(amount.signum()<=0)return;
   if(pending.signum()==0)due=now+(row==0?150:0);
   pending=pending.add(amount);
  }
  boolean idle(){return frame<0&&pending.signum()==0;}
  boolean advance(long now,UICommandBuilder ui){
   int old=frame;
   if(old<0){
    if(idle()||now<due)return false;
    text=switch(row){
     case 0->"+"+pending+" XP";
     case 1->"+"+pending+(pending.equals(BigInteger.ONE)?" Point":" Points");
     default->"Tier Upgraded";
    };
    pending=BigInteger.ZERO;
    start=now;
   }
   long t=now-start;
   int exit=row==0?700:1100;
   frame=t<300?(int)(t/50):t<exit?5:t<exit+300?6+(int)((t-exit)/50):-1;
   if(frame==old)return false;
   String id="#F"+row+"x";
   if(old>=0)ui.set(id+old+".Visible",false);
   if(frame>=0){
    for(int i=0;i<(row==0?1:6);i++)ui.set(id+frame+"L"+i+".Text",text);
    ui.set(id+frame+".Visible",true);
   }
   return true;
  }
 }
 // Only the tier-up animation may consume this callback, on the world thread.
 static final class TierCompletion {
  boolean done;
  void complete(Lane tier,long now){
   if(!done){done=true;tier.add(BigInteger.ONE,now);}
  }
 }
 static Runnable committed(Ref<EntityStore> ref,BigInteger xp,BigInteger points,boolean tierUp){
  var hud=obtain(ref);
  if(hud==null)return null;
  long now=System.nanoTime()/1000000;
  hud.rows[0].add(xp,now);
  hud.rows[1].add(points,now);
  return tierUp?afterTier(ref):null;
 }
 static Runnable afterTier(Ref<EntityStore> ref){
  var ticket=new TierCompletion();
  return ()->{
   if(ticket.done||!ref.isValid())return;
   var target=obtain(ref);
   if(target!=null)ticket.complete(target.rows[2],System.nanoTime()/1000000);
  };
 }
 static Feedback obtain(Ref<EntityStore> ref){
  var store=ref.getStore();
  var owner=store.getComponent(ref,PlayerRef.getComponentType());
  var player=store.getComponent(ref,Player.getComponentType());
  if(owner==null||player==null)return null;
  var manager=player.getHudManager();
  var existing=active.get(owner);
  if(existing!=null&&existing.ref==ref&&manager.getCustomHud(ID)==existing)return existing;
  if(existing!=null)existing.close();
  if(manager.getCustomHud(ID)!=null)return null;
  var hud=new Feedback(owner,ref,manager);
  manager.addCustomHud(owner,hud);
  active.put(owner,hud);
  return hud;
 }
 void tick(Ref<EntityStore> current,long now){
  if(current!=ref||manager.getCustomHud(ID)!=this){close();return;}
  if(now<next)return;
  next=now+50;
  var ui=new UICommandBuilder();
  boolean changed=false,idle=true,notify=false;
  for(var lane:rows){
   int old=lane.frame;
   changed|=lane.advance(now,ui);
   idle&=lane.idle();
   notify|=lane.row==1&&old<0&&lane.frame==0;
  }
  if(idle){close();return;}
  if(changed)update(false,ui);
  if(notify){
   var sounds=com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent.getAssetMap();
   int index=sounds.getIndex(SOUND);
   if(index>0)SoundUtil.playSoundEvent2dToPlayer(getPlayerRef(),index,SoundCategory.SFX,1f,1f);
  }
 }
 void close(){
  active.remove(getPlayerRef(),this);
  if(manager.getCustomHud(ID)==this)manager.removeCustomHud(getPlayerRef(),ID);
 }
 static void drop(PlayerRef owner){active.remove(owner);}
 static void stop(){
  for(var h:active.values()){
   active.remove(h.getPlayerRef(),h);
   if(h.ref.isValid())h.ref.getStore().getExternalData().getWorld().execute(h::close);
  }
 }
}
