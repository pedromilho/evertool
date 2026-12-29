package evertool;
import com.hypixel.hytale.server.core.inventory.*;
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.asset.type.itemanimation.config.ItemPlayerAnimations;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.*;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.protocol.ChargingInteraction;
import org.bson.BsonDocument;
import com.hypixel.hytale.server.core.ui.builder.*;
import static evertool.Evertool.*;
import static java.math.BigInteger.*;
import static evertool.Progress.Stat.*;
import com.hypixel.hytale.server.core.modules.entity.damage.*;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent;
import java.nio.file.*;
import com.hypixel.hytale.server.core.command.system.*;
class Probe {
 record Sender(boolean allowed) implements CommandSender{
  public String getUsername(){return "Probe";}
  public java.util.UUID getUuid(){return new java.util.UUID(0,1);}
  public boolean hasPermission(String key){return allowed&&Admin.PERMISSION.equals(key);}
  public boolean hasPermission(String key,boolean fallback){return hasPermission(key);}
  public void sendMessage(com.hypixel.hytale.server.core.Message m){}
 }
 static void adminTest(){
  var root=CommandManager.get().getCommandRegistration().get("evertool");
  var op=new Sender(true);var guest=new Sender(false);
  check(root instanceof Admin&&root.hasPermission(op)&&!root.hasPermission(guest),"admin registration");
  var up=(Admin.UpgradeTier)root.getSubCommand("upgradetier");
  check(up.getRequiredArguments().isEmpty()&&up.hasPermission(op)&&!up.hasPermission(guest),"tier admin registration");
  java.util.function.Consumer<Gameplay.Reward> reject=r->{throw new AssertionError("unexpected tier");};
  check(up.apply(op,null,false,reject).contains("Hold"),"no item");
  for(Form f:Form.values()){
   var bag=new SimpleItemContainer((short)2);
   var item=new ItemStack(f.id(),1,17,60,2,BsonDocument.parse("{custom:42}"));
   var seed=new Progress(item);
   for(var other:Form.values()){
    var m=seed.mode(other);m.put("Count",valueOf(7));m.put("XP",valueOf(456));m.put("PointCredit",TEN);
    check(m.buy(Ability,ONE)&&m.toggle(0,false),"admin tier seed");
   }
   item=item.withMetadata(Progress.KEY,seed.root);
   bag.setItemStackForSlot((short)0,item);
   for(int tier=1;tier<=6;tier++){
    var held=new Gameplay.Held(null,bag,(byte)0,item,f);
    check(up.apply(guest,held,false,reject).contains("denied"),"admin tier denied");
    check(up.apply(op,held,true,reject).contains("Wait"),"admin busy");
    if(tier==6){check(up.apply(op,held,false,reject).contains("maximum")&&bag.getItemStack((short)0)==item,"max");break;}
    var expected=new Progress(item);
    expected.mode(f).put("Count",valueOf(Progress.thresholds[f.ordinal()][tier-1]));
    var results=new java.util.ArrayList<Gameplay.Reward>();
    check(up.apply(op,held,false,results::add).contains("T"+(tier+1))&&results.size()==1,"admin result");
    item=bag.getItemStack((short)0);
    var reward=results.get(0);
    check(item==reward.held().item()&&item.getItemId().equals(f.id(tier))&&bag.getItemStack((short)1)==null,"admin target");
    check(new Progress(item).root.equals(expected.root)&&reward.xp().equals(ZERO)&&reward.points().equals(ZERO),"count only");
    check(item.getDurability()==17&&item.getMaxDurability()==60&&item.getMetadata().getInt32("custom").getValue()==42,"admin data");
    check(up.apply(op,held,false,reject).contains("changed"),"admin stale");
    var lane=new Feedback.Lane(2);var ticket=new Feedback.TierCompletion();
    var r=new TierRise(reward,()->ticket.complete(lane,4000),0);
    check(r.advance(reward.held(),40000000,7).animationId.equals(f.name()+"TierUp1"),"admin clip");
    r.advance(reward.held(),r.start+3999999999L,7);check(lane.idle(),"too early");
    r.advance(reward.held(),r.start+4000000000L,7);
    r.deliver(sent->{},()->{});
    item=bag.getItemStack((short)0);
    check(item.getItemId().equals(f.id(tier+1))&&lane.pending.equals(ONE),"admin complete");
   }
  }
  System.out.println("UPGRADETIER PASSED 15");
  var points=(Admin.Grant)root.getSubCommand("addpoints");
  var levels=(Admin.Grant)root.getSubCommand("addlevels");
  check(points.getRequiredArguments().size()==2&&levels.getRequiredArguments().size()==2,"required arguments");
  var bar=new SimpleItemContainer((short)1);
  byte slot=0;
  var original=new ItemStack(Form.Hatchet.id(3),1,17,60,2,BsonDocument.parse("{custom:42}"));
  bar.setItemStackForSlot(slot,original);
  for(var command:new Admin.Grant[]{points,levels}){
   java.util.function.Predicate<Progress> never=p->{throw new AssertionError("Unexpected write");};
   check(command.apply(guest,original,"sword","5",never).contains("denied"),"user denied");
   for(String invalid:new String[]{"0","-1","1.5","1e6","2147483648","999999999999999999999999",""})
    check(command.apply(op,original,"pickaxe",invalid,never).contains("whole number"),"reject "+invalid);
   check(command.apply(op,original,"bad","5",never).contains("Choose"),"mode");
   check(command.apply(op,null,"sword","5",never).contains("Hold"),"empty hand");
   check(command.apply(op,original,"sword","1",x->false).contains("Try again"),"stale");
  }
  var p=new Progress(original);p.mode(Form.Sword).put("XP",valueOf(7));
  var item=p.replace(bar,slot,original,Form.Hatchet);
  check(points.apply(op,item,"sWoRd","5",x->x.replace(bar,slot,item,Form.Hatchet)!=null).contains("5 points available"),"grant");
  var next=bar.getItemStack(slot);
  var a=new Progress(next).mode(Form.Sword);
  check(a.earned().equals(valueOf(7))&&a.level().equals(ONE)&&a.points().intValue()==5,"independent credit");
  check(levels.apply(op,next,"sword","35",x->x.replace(bar,slot,next,Form.Hatchet)!=null).contains("Level 36"),"level command");
  var updated=bar.getItemStack(slot);
  check(updated.getItemId().equals(original.getItemId())&&updated.getQuantity()==1&&updated.getDurability()==17&&updated.getMaxDurability()==60&&updated.getMetadata().getInt32("custom").getValue()==42,"item");
  var saved=new Progress(ItemStack.CODEC.decode(ItemStack.CODEC.encode(updated)));
  var m=saved.mode(Form.Sword);
  check(m.level().intValue()==36&&m.earned().subtract(Progress.total(m.level())).equals(valueOf(7))&&m.points().intValue()==40,"remainder");
  check(m.count().equals(ZERO)&&m.tier()==1&&saved.mode(Form.Pickaxe).points().equals(ZERO)&&saved.mode(Form.Hatchet).count().intValue()==50,"tiers");
  var tree=new Evertool.Wheel.Tree(Form.Sword);
  tree.draw(new UICommandBuilder(),new UIEventBuilder(),updated,"cmd");
  check(!tree.offers.isEmpty()&&m.buy(Ability,ONE),"refresh");
  m.award(m.needed());check(m.points().equals(m.level().add(valueOf(3))),"credit persists");
  for(var command:new Admin.Grant[]{points,levels})
   check(command.apply(op,updated,"sword","2147483647",x->x.mode(Form.Sword).points().equals(valueOf(2147483687L))).contains("added"),"large amount");
  System.out.println("ADMIN TEST PASSED");
 }

 static class Death extends DeathComponent{Death(Damage d){super(d);}}
 static void eventTests(){
  var pick=new ItemStack(Form.Pickaxe.id());
  var rock=BlockType.getAssetMap().getAsset("Rock_Stone");
  check(Gameplay.suitable(Form.Pickaxe,rock)&&Gameplay.suitable(Form.Hatchet,BlockType.getAssetMap().getAsset("Wood_Oak_Trunk")),"loaded materials");
  var event=new BreakBlockEvent(null,pick,new org.joml.Vector3i(1,2,3),rock);
  var cell=new Gameplay.Cell(null,1,2,3);
  check(!cell.confirmed(event,-1)&&cell.confirmed(event,BlockType.EMPTY_ID),"break confirmation");
  event.setCancelled(true);check(!cell.confirmed(event,BlockType.EMPTY_ID),"cancelled break");
  event.setCancelled(false);event.setTargetBlock(new org.joml.Vector3i(3,2,1));
  check(!cell.confirmed(event,BlockType.EMPTY_ID),"redirect");
  var h=new Gameplay.Held(null,null,(byte)0,new ItemStack(Form.Sword.id()),Form.Sword);
  var hit=new Damage(new Damage.EntitySource(null),DamageCause.PHYSICAL,6);
  check(!Gameplay.direct(hit,false),"unattributed");
  hit.putMetaObject(com.hypixel.hytale.server.core.modules.entity.damage.Damage.INTERACTION_TYPE,InteractionType.Primary);
  check(Gameplay.direct(hit,false)&&!Gameplay.direct(hit,true),"direct NPC only");
  var projectile=new Damage(new Damage.ProjectileSource(null,null),DamageCause.PHYSICAL,6);
  projectile.putMetaObject(com.hypixel.hytale.server.core.modules.entity.damage.Damage.INTERACTION_TYPE,InteractionType.Primary);
  check(!Gameplay.direct(projectile,false),"no projectile");
  hit.putMetaObject(Gameplay.STRIKE,h);
  var death=new Death(hit);
  hit.setCancelled(true);check(Gameplay.consume(death,false)==null,"cancelled kill");
  hit.setCancelled(false);
  check(Gameplay.consume(death,true)==null&&Gameplay.consume(death,false)==h&&Gameplay.consume(death,false)==null,"death once");
  System.out.println("EVENT FILTERS PASSED");
 }
 static void restartTest(){
  try{
   var file=Path.of("progress-test.bson.json");
   if(Files.exists(file)){
    var item=ItemStack.CODEC.decode(BsonDocument.parse(Files.readString(file)));
    var p=new Progress(item);
    check(p.mode(Form.Hatchet).tier()==4 && p.mode(Form.Pickaxe).tier()==2
      && p.mode(Form.Sword).number("PointCredit").equals(valueOf(13)) && p.mode(Form.Sword).owns(0)&&!p.mode(Form.Sword).enabled(0),"restart");
    System.out.println("RESTART PASSED");
   }
   var stack=new ItemStack(Form.Pickaxe.id());
   var p=new Progress(stack);p.mode(Form.Hatchet).award(valueOf(120));p.mode(Form.Pickaxe).award(valueOf(50));
   var sword=p.mode(Form.Sword);sword.put("PointCredit",valueOf(13));sword.award(valueOf(50));check(sword.buy(Ability,ONE)&&sword.toggle(0,false),"seed");
   var bar=new SimpleItemContainer((short)1);bar.setItemStackForSlot((short)0,stack);
   var item=p.replace(bar,(byte)0,stack,Form.Hatchet);
   Files.writeString(file,ItemStack.CODEC.encode(item).asDocument().toJson());
  }catch(Exception e){throw new IllegalStateException(e);}
 }

 static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
 static void holyTests(){
  var stack=new ItemStack(Form.Sword.id());var seed=new Progress(stack);
  seed.root.put("Version",new org.bson.BsonInt32(1));
  for(Form f:Form.values()){
   var mode=seed.mode(f);mode.put("XP",Progress.total(valueOf(100)));
   mode.put("Damage",valueOf(7));mode.put("Speed",valueOf(13));
   mode.put("Ability",TWO);mode.toggle(1,false);
  }
  var old=stack.withMetadata(Progress.KEY,seed.root);
  var p=new Progress(old);
  for(Form f:Form.values()){
   var m=p.mode(f);
   check(m.points().intValue()==(f==Form.Sword?80:84),"refund");
   check(m.owns(1)&&!m.enabled(f==Form.Sword?1:0),"preserve legacy toggle");
   if(f!=Form.Sword)check(!m.buy(Holy,ONE)&&m.strike(100,"Zombie")==100&&Panel.stats("Efficiency",m).length==1,"no tool damage");
  }
  var again=new Progress(old.withMetadata(Progress.KEY,p.root));check(again.root.equals(p.root),"idempotent");
  var m=p.mode(Form.Sword);
  check(m.strike(100,"Zombie")==135&&m.toggle(1,true),"disabled");
  check(m.strike(100,"Zombie")==155&&m.buy(Holy,ONE),"base holy");
  for(String role:new String[]{"Zombie","Wraith","Skeleton_Archer","Ghoul","Eye_Void","Crawler_Void","Void_Spawn","Bear_Voidtaken"})
   check(m.strike(100,role)==160,"valid target "+role);
  for(String role:new String[]{"Wolf_Black","Cow","Void_Anomaly_Crystal_Large","FakeZombie","Unknown"})
   check(m.strike(100,role)==135,"unrelated "+role);
  check(m.toggle(1,false)&&m.strike(100,"Void_Spawn")==135,"toggle holy");
  var fresh=new Progress(stack).mode(Form.Sword);fresh.put("XP",Progress.total(valueOf(100)));
  check(!fresh.buy(Holy,ONE)&&Panel.stats("Efficiency",fresh).length==2,"hidden");
  for(int i=1;i<=10;i++)check(fresh.buy(Speed,valueOf(i)),"speed");
  var points=fresh.points();
  check(!fresh.buy(Speed,valueOf(11))&&fresh.points().equals(points)&&fresh.bonus(Speed).intValue()==50,"cap");
  var tree=new Evertool.Wheel.Tree(Form.Sword);
  tree.draw(new UICommandBuilder(),new UIEventBuilder(),old,"session");
  check(!tree.offers.containsKey("UpgradeSpeed9")&&!tree.offers.containsKey("Upgrade12"),"cap UI");
  m.put("XP",Progress.total(TEN.pow(30)));
  for(var stat:new Progress.Stat[]{Damage,Holy}){
   m.put(stat.name(),TEN.pow(20));check(m.buy(stat,TEN.pow(20).add(ONE)),"unlimited");
  }
  System.out.println("HOLY AND MIGRATION PASSED");
 }
 static void luckTests(){
  for(Form f:Form.values()){
   var stack=new ItemStack(f.id());
   var p=new Progress(stack);var m=p.mode(f);
   m.put("PointCredit",valueOf(250));
   var tree=new Evertool.Wheel.Tree(f);tree.navigate("BranchLuck");
   tree.draw(new UICommandBuilder(),new UIEventBuilder(),stack.withMetadata(Progress.KEY,p.root.clone()),"luck");
   for(int n=0;n<105;n++){
    for(var stat:new Progress.Stat[]{Fortune,Critical}){
     int slot=(stat==Fortune?0:16)+(n>=10?1:0)+n%10;
     var data=new BsonDocument("@Ticket",new org.bson.BsonString(tree.ticket));
     var o=tree.offer("Upgrade"+slot,data);
     check(o!=null&&o.stat()==stat&&m.buy(stat,o.rank()),"luck order");
     var current=stack.withMetadata(Progress.KEY,p.root.clone());
     var ui=tree.refresh(current);
     for(var c:ui.getCommands())check(c.type.name().equalsIgnoreCase("Set"),"shared scroll preserved");
     check(tree.offer("Upgrade"+slot,data)==null,"stale luck");
     if(n==4||n==9||n==19||n==104){
      var reopened=new Evertool.Wheel.Tree(f);reopened.navigate("BranchLuck");
      reopened.draw(new UICommandBuilder(),new UIEventBuilder(),current,"again");
      check(reopened.offers.equals(tree.offers),"reopen luck");
     }
    }
    check(Panel.columns(m,"Luck")==4,"width");
   }
   check(m.bonus(Fortune).intValue()==105&&m.bonus(Critical).intValue()==525&&Fortune.unit.equals("%"),"percent");
   for(int j=1;j<=4;j++)check(m.buy(Chance,valueOf(j)),"chance");
   check(!m.buy(Chance,valueOf(5))&&m.bonus(Chance).intValue()==8,"chance cap");
   if(f==Form.Sword)continue;
   var names=SkillTips.abilities[f.ordinal()];
   check(names[0][0].equals(f==Form.Pickaxe?"Magnetism":"Auto-Replant")&&names[1][0].equals(f==Form.Pickaxe?"Vein Miner":"Magnetism"),"order");
   for(int old=0;old<=2;old++)for(int mask=0;mask<4;mask++){
    var seed=new Progress(stack);var a=seed.mode(f);
    seed.root.put("Version",new org.bson.BsonInt32(2));
    a.put("PointCredit",TEN);a.put("Ability",valueOf(old));
    for(int k=0;k<old;k++)if((mask&(1<<k))!=0)a.toggle(k,false);
    var migrated=new Progress(stack.withMetadata(Progress.KEY,seed.root.clone()));var b=migrated.mode(f);
    check(b.points().equals(a.points()),"balance migration");
    for(int k=0;k<2;k++)check(b.owns(1-k)==a.owns(k)&&b.enabled(1-k)==a.enabled(k),"identity");
    var item=stack.withMetadata(Progress.KEY,migrated.root.clone());
    check(new Progress(item).root.equals(migrated.root),"migration once");
    var menu=new Evertool.Wheel.Tree(f);menu.navigate("BranchAbilities");
    menu.draw(new UICommandBuilder(),new UIEventBuilder(),item,"migration");
    check(old==2?menu.offers.isEmpty():menu.offers.size()==1&&menu.offers.containsKey("Upgrade0"),"missing first");
    if(old<2){
     check(!b.buy(Ability,TWO)&&b.buy(Ability,ONE)&&!b.buy(Ability,ONE),"first");
     if(old==0)check(b.buy(Ability,TWO),"second");
     check(b.owns(0)&&b.owns(1)&&b.points().intValue()==8&&b.enabled(0),"cost");
     if(old==1)check(b.enabled(1)==a.enabled(0),"toggle retained");
    }
   }
  }
  System.out.println("LUCK AND MIGRATION PASSED");
 }
 static void rankTests(){
  for(Form f:Form.values()){
   var stack=new ItemStack(f.id());
   var p=new Progress(stack);var m=p.mode(f);
   var big=TEN.pow(40);
   check(!Panel.rankLabel(big).equals(Panel.rankLabel(big.add(ONE))),"distinct large ranks");
   m.put("PointCredit",big.multiply(TEN));
   if(f==Form.Sword)m.put("Ability",TWO);
   for(var stat:Panel.stats("Efficiency",m)){
    boolean speed=f==Form.Sword&&stat==Speed;
    int base=stat==Holy?12:0;
    if(!speed)m.put(stat.name(),ZERO);
    for(int i=0;i<(speed?11:22);i++){
     var tree=new Evertool.Wheel.Tree(f);
     var ui=new UICommandBuilder();
     var saved=stack.withMetadata(Progress.KEY,p.root.clone());
     tree.draw(ui,new UIEventBuilder(),saved,"rank");
     var commands=java.util.Arrays.asList(ui.getCommands());
     check(commands.stream().filter(c->c.selector!=null&&c.selector.endsWith(".Disabled")&&c.selector.contains("#Upgrade")).count()==(f==Form.Sword?22:12),"all cards");
     if(speed&&i==10){
      check(tree.offers.values().stream().noneMatch(x->x.stat()==Speed),"no eleventh speed");
      break;
     }
     int bought=i%10+(i>=10?1:0);
     String choice=speed?"UpgradeSpeed"+i:"Upgrade"+(base+bought);
     if(!speed){
      var state=new java.util.HashMap<String,String>();
      for(var c:commands)if(c.selector!=null)state.put(c.selector,c.data);
      for(int j=0;j<12;j++){
       int slot=base+j;
       check(state.get("#Slot"+slot+".Visible").contains(String.valueOf(j>=bought&&j<bought+2)),"visible "+i+"/"+j);
       if(j>=bought+2)continue;
       check(state.get("#Bought"+slot+".Visible").contains(String.valueOf(j<bought)),"owned");
       check(state.get("#Lock"+slot+".Visible").contains(String.valueOf(j==bought+1)),"locked");
       String label=j==bought+1?"":i>=10&&j==0?"x"+(i/10*10):String.valueOf(i-bought+j+1);
       check(state.get("#Rank"+slot+".Text").contains("\""+label+"\""),"rank "+i+"/"+j+" "+state.get("#Rank"+slot+".Text"));
      }
     }
     var ticket=new BsonDocument("@Ticket",new org.bson.BsonString(tree.ticket));
     var offer=tree.offer(choice,ticket);
     check(offer!=null&&offer.stat()==stat&&offer.rank().equals(m.rank(stat).add(ONE)),"reopen next");
     check(tree.offers.values().stream().filter(x->x.stat()==stat).count()==1,"only one");
     check(!m.buy(stat,offer.rank().add(ONE))&&m.buy(stat,offer.rank()),"ordered");
     var update=tree.refresh(stack.withMetadata(Progress.KEY,p.root.clone()));
     for(var c:update.getCommands())check(c.type.name().equalsIgnoreCase("Set"),"stable scroll");
     check(tree.offer(choice,ticket)==null,"stale");
     if(!speed)check(tree.offers.get("Upgrade"+(base+(i+1)%10+(i>=9?1:0))).rank().equals(offer.rank().add(ONE)),"advance");
    }
    if(!speed){
     var history=Panel.History.of(big.add(valueOf(9)));
     check(history.acquired()==10&&history.number(10).equals(big.add(TEN)),"large history");
    }
   }
  }
  var bar=new SimpleItemContainer((short)1);
  var item=new ItemStack(Form.Pickaxe.id());
  bar.setItemStackForSlot((byte)0,item);
  var seed=new Progress(item);seed.mode(Form.Pickaxe).put("PointCredit",valueOf(22));
  item=seed.replace(bar,(byte)0,item,Form.Pickaxe);
  var live=new Evertool.Wheel.Tree(Form.Pickaxe);
  live.draw(new UICommandBuilder(),new UIEventBuilder(),item,"live");
  for(int i=0;i<22;i++){
   var event=new BsonDocument("@Ticket",new org.bson.BsonString(live.ticket));
   var next=live.offer("Upgrade"+(i%10+(i>=10?1:0)),event);
   var progress=new Progress(item);
   check(next!=null&&progress.mode(Form.Pickaxe).buy(next.stat(),next.rank()),"live buy");
   item=progress.replace(bar,(byte)0,item,Form.Pickaxe);
   for(var c:live.refresh(item).getCommands())check(c.type.name().equalsIgnoreCase("Set"),"in place");
  }
  check(live.offers.isEmpty()&&new Progress(item).mode(Form.Pickaxe).rank(Speed).intValue()==22,"live history");
  System.out.println("RANK WINDOWS PASSED");
 }
 static void purchaseSequence(){
  var bar=new SimpleItemContainer((short)2);
  byte slot=0;
  var original=new ItemStack(Form.Pickaxe.id());
  bar.setItemStackForSlot(slot,original);
  var seed=new Progress(original);
  seed.mode(Form.Sword).put("PointCredit",valueOf(10));
  var initial=seed.replace(bar,slot,original,Form.Pickaxe);
  var tree=new Evertool.Wheel.Tree(Form.Sword);
  class Session {
   ItemStack held=initial;
   boolean writing,cancelled;
   int notifications;
   com.hypixel.hytale.server.core.inventory.container.ItemContainer.ItemContainerChangeEvent last;
   void change(com.hypixel.hytale.server.core.inventory.container.ItemContainer.ItemContainerChangeEvent event){
    last=event;
    if(event.transaction().wasSlotModified(slot))notifications++;
    if(externalChange(writing,bar,slot,held,event.container(),event.transaction()))cancelled=true;
   }
   void save(Progress p){
    writing=true;
    try{held=p.replace(bar,slot,held,Form.Pickaxe);}finally{writing=false;}
    check(held!=null&&held==bar.getItemStack(slot)&&!cancelled,"session survived write");
    check(last!=null&&!externalChange(false,bar,slot,held,last.container(),last.transaction()),"queued notification");
    var ui=tree.refresh(held);
    var selectors=new java.util.HashSet<String>();
    for(var c:ui.getCommands()){
     check(c.type.name().equalsIgnoreCase("Set"),"only update existing elements");
     selectors.add(c.selector);
    }
    for(String field:new String[]{"#Points.Text","#NoticeSword.Visible","#StatTotal0.Text","#Owned0.Text","#Enable0.Visible","#Upgrade0.Disabled","#PurchaseToken.Value"})
     check(selectors.contains(field),"refresh "+field);
   }
   void navigate(String branch){
    tree.navigate("Branch"+branch);
    var events=new UIEventBuilder();
    tree.draw(new UICommandBuilder(),events,held,"test");
    check(tree.tab==Form.Sword&&tree.view.equals(branch),"branch");
   }
   void purchase(String choice){
    String branch=tree.view;
    var data=new BsonDocument("@Ticket",new org.bson.BsonString(tree.ticket));
    var offer=tree.offer(choice,data);
    check(offer!=null,"enabled "+choice);
    var p=new Progress(held);
    var mode=p.mode(tree.tab);
    var before=mode.points();
    check(mode.buy(offer.stat(),offer.rank()),"buy");
    save(p);
    check(tree.offer(choice,data)==null,"reject replay");
    check(new Progress(held).mode(tree.tab).points().equals(before.subtract(ONE))&&tree.view.equals(branch),"exact debit");
   }
  }
  var session=new Session();
  bar.registerChangeEvent(session::change);
  session.navigate("Efficiency");
  session.purchase("UpgradeSpeed0");session.purchase("UpgradeSpeed1");session.purchase("Upgrade0");
  session.navigate("Abilities");session.purchase("Upgrade0");session.purchase("Upgrade1");
  for(boolean enabled:new boolean[]{false,true}){
   var p=new Progress(session.held);
   check(p.mode(Form.Sword).toggle(1,enabled),"toggle");
   session.save(p);
   check(new Progress(session.held).mode(Form.Sword).enabled(1)==enabled,"toggle persisted");
  }
  session.purchase("Upgrade5");
  session.navigate("Luck");
  for(int n=0;n<4;n++)session.purchase("Upgrade"+n);
  check(tree.offers.isEmpty()&&session.notifications==12&&!session.cancelled,"empty balance");
  check(!new Progress(session.held).mode(Form.Sword).buy(Chance,ONE),"rejected without points");
  bar.removeItemStackFromSlot(slot);
  check(session.cancelled,"external removal cancels");
  System.out.println("PURCHASE SEQUENCE PASSED");
 }
 static void soundTests(){
  class Sink extends com.hypixel.hytale.server.core.io.PacketHandler {
   Sink(){super(null,null);}
   public String getIdentifier(){return "test";}
   public void accept(com.hypixel.hytale.protocol.ToServerPacket packet){}
   int sounds;
   public void writeNoCache(com.hypixel.hytale.protocol.ToClientPacket p){write(p);}
   public void write(com.hypixel.hytale.protocol.ToClientPacket p){
    if(p instanceof com.hypixel.hytale.protocol.packets.world.PlaySoundEvent2D sound){
     var map=com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent.getAssetMap();
     check(sound.soundEventIndex>0&&map.getAsset(sound.soundEventIndex)==map.getAsset(Feedback.SOUND),"loaded index");
     check(sound.category==com.hypixel.hytale.protocol.SoundCategory.SFX&&sound.volumeModifier==1f&&sound.pitchModifier==1f,"SFX defaults");
     sounds++;
    }
   }
  }
  var a=new Sink();var b=new Sink();
  for(var sink:new Sink[]{a,b}){
   var owner=new com.hypixel.hytale.server.core.universe.PlayerRef(null,java.util.UUID.randomUUID(),"probe","en-US",sink,null);
   var manager=new com.hypixel.hytale.server.core.entity.entities.player.hud.HudManager();
   var h=new Feedback(owner,null,manager);manager.addCustomHud(owner,h);
   h.rows[0].add(ONE,0);h.rows[2].add(ONE,0);
   for(int t=0;t<=3500;t+=50){
    if(sink==a&&t==150)h.rows[1].add(ONE,t);
    if(sink==a&&t==200)h.rows[1].add(valueOf(3),t);
    h.tick(null,t);
    check(sink.sounds==(sink==b||t<150?0:t<1600?1:2),"point sound at "+t);
   }
  }
  var map=com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent.getAssetMap();
  System.out.println("POINT SOUND PASSED old="+map.getIndex("SFX_Player_Pickup_Item")+" new="+map.getIndex(Feedback.SOUND)+" packets="+a.sounds+" other="+b.sounds);
 }
 static void feedbackTests(){
  var a=new com.hypixel.hytale.server.core.universe.PlayerRef(null,java.util.UUID.randomUUID(),"A","en-US",null,null);
  var b=new com.hypixel.hytale.server.core.universe.PlayerRef(null,java.util.UUID.randomUUID(),"B","en-US",null,null);
  var first=new Feedback(a,null,null);var other=new Feedback(b,null,null);
  Feedback.active.put(a,first);Feedback.active.put(b,other);
  var xp=first.rows[0];var points=first.rows[1];var tier=first.rows[2];
  var ui=new UICommandBuilder();first.build(ui);
  xp.add(ONE,0);xp.add(valueOf(8),149);
  check(!xp.advance(149,ui)&&xp.advance(150,ui)&&xp.text.equals("+9 XP"),"finite window");
  xp.add(valueOf(2),151);xp.add(ONE,400);
  for(int t=200;t<=1150;t+=50)xp.advance(t,ui);
  check(xp.frame==-1&&!xp.idle()&&xp.advance(1200,ui)&&xp.text.equals("+3 XP"),"next xp");
  check(xp.advance(2200,ui)&&xp.idle(),"xp cleanup");
  points.add(ONE,0);check(points.advance(0,ui)&&points.text.equals("+1 Point"),"singular");
  points.add(valueOf(4),1);points.advance(1400,ui);
  check(points.advance(1450,ui)&&points.text.equals("+4 Points"),"multiple");
  var ticket=new Feedback.TierCompletion();
  check(tier.idle()&&!tier.advance(10000,ui),"tier deferred");
  ticket.complete(tier,10001);tier.advance(10001,ui);ticket.complete(tier,10002);
  check(tier.text.equals("Tier Upgraded")&&tier.pending.signum()==0,"once");
  check(other.rows[0].idle()&&other.rows[1].idle()&&other.rows[2].idle(),"isolated");
  Feedback.drop(a);check(Feedback.active.size()==1&&Feedback.active.get(b)==other,"disconnect");
  other.onRemove();check(Feedback.active.isEmpty(),"remove");
  check(com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent.getAssetMap().getAsset(Feedback.SOUND)!=null,"sound");
  System.out.println("FEEDBACK TEST PASSED");
 }
 static void oreTests(){
  int[] expected={2,3,4,4,5,6,8,10,12,15};
  int[] sizes={3,7,6,6,3,3,2,1,0,0};
  var map=BlockType.getAssetMap();
  var batch=new Gameplay.Batch(null);
  int index=0,sum=0;
  for(var ore:Progress.Ore.values()){
   int amount=expected[ore.ordinal()];
   check(Progress.rewards.get(ore).equals(valueOf(amount)),"config "+ore);
   int seen=0;
   for(var entry:OreBlocks.ids.entrySet())if(entry.getValue()==ore){
    var block=map.getAsset(entry.getKey());
    check(block!=null&&block.getId().equals(entry.getKey())&&Gameplay.blockXP(Form.Pickaxe,block).equals(valueOf(amount)),entry.getKey());
    check(Gameplay.blockXP(Form.Hatchet,block).equals(ZERO),"wrong tool "+entry.getKey());
    var cell=new Gameplay.Cell(null,index,3,4);
    var e=new BreakBlockEvent(null,new ItemStack(Form.Pickaxe.id()),new org.joml.Vector3i(index,3,4),block);
    batch.blocks.put(cell,java.util.List.of(e,e));
    sum+=amount;seen++;index++;
   }
   check(seen==sizes[ore.ordinal()],"variants "+ore+" "+seen);
   check(Gameplay.blockXP(Form.Pickaxe,map.getAsset("Ore_"+ore)).equals(ZERO),"loose "+ore);
  }
  var stone=map.getAsset("Rock_Stone");
  check(Gameplay.blockXP(Form.Pickaxe,stone).equals(ONE),"stone");
  check(Gameplay.blockXP(Form.Hatchet,map.getAsset("Wood_Oak_Trunk")).equals(TWO),"wood");
  check(Gameplay.blockXP(Form.Pickaxe,map.getAsset("Ingredient_Bar_Iron")).equals(ZERO),"ingot");
  var cancelled=new BreakBlockEvent(null,null,new org.joml.Vector3i(90,3,4),stone);
  cancelled.setCancelled(true);
  batch.blocks.put(new Gameplay.Cell(null,90,3,4),java.util.List.of(cancelled));
  var m=new Progress(new ItemStack(Form.Pickaxe.id())).mode(Form.Pickaxe);
  m.award(valueOf(19));
  check(!batch.credit(m,c->1)&&m.count().intValue()==19,"no removal");
  check(batch.credit(m,c->BlockType.EMPTY_ID)&&m.count().intValue()==50&&m.tier()==2,"mixed tier");
  check(m.earned().equals(valueOf(19+sum))&&m.level().equals(Progress.level(valueOf(19+sum))),"mixed xp");
  try{
   Path dir=Files.createTempDirectory(Path.of("."),"legacy-xp-");
   Path file=dir.resolve("xp.properties");
   String old="# preserved\nPickaxe=7\nHatchet=4\nSword=9\nCustom=21\nPickaxe.Iron=17";
   Files.writeString(file,old);
   Progress.configure(dir);
   String upgraded=Files.readString(file);
   check(upgraded.startsWith(old)&&Gameplay.blockXP(Form.Pickaxe,stone).intValue()==7&&
    Gameplay.blockXP(Form.Pickaxe,map.getAsset("Ore_Iron_Stone")).intValue()==17&&
    Progress.xp[1].intValue()==4&&Progress.xp[2].intValue()==9,"legacy settings");
   Progress.configure(dir);
   check(upgraded.equals(Files.readString(file))&&m.earned().equals(valueOf(19+sum)),"idempotent");
   Progress.configure(Path.of("mods/Pedro_EvertoolPreview"));
  }catch(Exception e){throw new IllegalStateException(e);}
  System.out.println("ORE TEST PASSED variants="+index+" xp="+sum);
 }
 static void tierTests(){
  var clips=ItemPlayerAnimations.getAssetMap().getAsset("EvertoolMorph").getAnimations();
  for(var f:Form.values())for(int n=1;n<=5;n++){
   int boundary=Progress.thresholds[f.ordinal()][n-1];
   var bar=new SimpleItemContainer((short)2);
   var seed=new ItemStack(f.id(n),1,18,40,Item.getAssetMap().getAsset(f.id(n)).getQualityIndex(),BsonDocument.parse("{custom:19}"));
   var p=new Progress(seed);var mode=p.mode(f);
   mode.put("Count",valueOf(boundary-1));mode.put("XP",valueOf(9));
   var old=seed.withMetadata(Progress.KEY,p.root);
   bar.setItemStackForSlot((short)0,old);
   var h=new Gameplay.Held(null,bar,(byte)0,old,f);
   var batch=new Gameplay.Batch(h);
   if(f==Form.Sword){
    var hit=new Damage(new Damage.EntitySource(null),DamageCause.PHYSICAL,6);
    hit.putMetaObject(com.hypixel.hytale.server.core.modules.entity.damage.Damage.INTERACTION_TYPE,InteractionType.Primary);hit.putMetaObject(Gameplay.STRIKE,h);
    var death=new Death(hit);
    check(Gameplay.consume(death,false)==h,"tier kill");
    batch.kills.add(hit);batch.kills.add(hit);
   }else{
    var block=BlockType.getAssetMap().getAsset(f==Form.Pickaxe?"Rock_Stone":"Wood_Oak_Trunk");
    var e=new BreakBlockEvent(null,old,new org.joml.Vector3i(2,3,4),block);
    batch.blocks.put(new Gameplay.Cell(null,2,3,4),java.util.List.of(e,e));
   }
   var reward=batch.persist(h,c->BlockType.EMPTY_ID);
   check(reward!=null&&reward.jump()==1&&reward.points().equals(ONE)&&reward.xp().equals(Progress.xp[f.ordinal()]),"confirmed tier");
   check(batch.persist(h,c->BlockType.EMPTY_ID)==null,"no stale replay");
   var next=reward.held();var item=next.item();
   check(item==bar.getItemStack((short)0)&&bar.getItemStack((short)1)==null&&item.getQuantity()==1&&item.getItemId().equals(f.id(n)),"persist first");
   var saved=new Progress(ItemStack.CODEC.decode(ItemStack.CODEC.encode(item))).mode(f);
   check(saved.count().intValue()==boundary&&saved.earned().equals(valueOf(9).add(reward.xp()))&&saved.points().equals(ONE),"tier persisted");
   check(item.getMetadata().getInt32("custom").getValue()==19&&item.getDurability()==18&&item.getMaxDurability()==40,"preserved");
   var lane=new Feedback.Lane(2);var ticket=new Feedback.TierCompletion();
   var r=new TierRise(reward,()->ticket.complete(lane,4000),0);
   check(r.advance(next,0,8)==null&&lane.idle(),"inventory before clip");
   var packet=r.advance(next,40000000,8);
   check(packet!=null&&packet.animationId.equals(f.name()+"TierUp1")&&clips.containsKey(packet.animationId)&&packet.entityId==8,"source ID before animation");
   for(int frame=0;frame<240;frame++){
    check(r.advance(next,r.start+frame*1000000000L/60,8)==null&&lane.idle(),"no early notice");
   }
   check(!r.ended&&r.advance(next,r.start+3999999999L,8)==null&&lane.idle(),"before deadline");
   r.advance(next,r.start+4000000000L,8);r.advance(next,r.start+4500000000L,8);
   var order=new StringBuilder();
   r.deliver(sent->{
    check(sent instanceof com.hypixel.hytale.protocol.packets.inventory.UpdatePlayerInventory inv&&inv.hotbar.equals(bar.toPacket())&&inv.computeSize()>0,"tier inventory");
    order.append("inventory");
   },()->order.append("Stop"));
   r.deliver(sent->{throw new AssertionError();},()->{});
   check(order.toString().equals("inventoryStop")&&bar.getItemStack((short)0).getItemId().equals(f.id(n+1)),"final tier before stop");
   check(!TierRise.settle(next),"no stale settle");
   bar.setItemStackForSlot((short)0,item);
   check(r.ended&&lane.pending.equals(ONE)&&lane.advance(4000,new UICommandBuilder())&&lane.text.equals("Tier Upgraded"),"completion once");
   var aborted=new TierRise(reward,()->{throw new AssertionError("interrupted notice");},0);
   aborted.advance(next,40000000,8);aborted.advance(null,600000000,8);aborted.advance(next,5000000000L,8);
   for(long time:new long[]{2933333332L,2933333334L,3100000000L,3400000000L}){
    var cancel=new TierRise(reward,()->{throw new AssertionError("burst interruption");},0);
    check(cancel.advance(next,40000000,8)!=null,"one tier dispatch");
    check(cancel.advance(null,cancel.start+time,8)==null&&cancel.ended,"cancel near burst");
    check(cancel.advance(next,cancel.start+5000000000L,8)==null,"no replay");
   }
   check(aborted.ended&&bar.getItemStack((short)0)==item&&clips.containsKey(f.name()+"TierUp"+n),"abort preserves");
   check(TierRise.settle(next)&&bar.getItemStack((short)0).getItemId().equals(f.id(n+1)),"recover interrupted appearance");
  }
  for(Form f:Form.values()){
   for(int j=1;j<=5;j++){
    var clip=clips.get(f.name()+"TierUp"+j);
    check(clip.speed==.5f&&!clip.looping&&clip.firstPerson.equals(clip.thirdPerson)&&clip.firstPerson.equals(clip.thirdPersonMoving),"single pulse clip");
    check(Math.abs(88/(60.0*clip.speed)-2.933333333333333)<1e-6,"burst time");
   }
   for(Form dest:Form.values())if(f!=dest)for(int j=0;j<=5;j++){
    String id=f.name()+"To"+dest.name()+(j==0?"":"Shift"+j);
    check(clips.get(id).speed==1f,"1s "+id);
   }
  }
  System.out.println("TIER EFFECT PASSED 15");
 }
 static void skills(){
  check(com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect.getAssetMap().getAsset("Burn")!=null,"burn effect");
  for(Form f:Form.values())for(int t=1;t<=6;t++){
   var source=new ItemStack(f.id(t));
   var p=new Progress(source);var m=p.mode(f);
   m.put("PointCredit",valueOf(999));
   check(m.buy(Ability,ONE)&&m.buy(Ability,TWO),"ability unlocks");
   for(int index=0;index<2;index++){
    var balance=m.points();
    check(m.enabled(index)&&m.toggle(index,false)&&!m.enabled(index)&&m.owns(index)&&m.toggle(index,true)&&balance.equals(m.points()),"toggle");
   }
   var heat=new Skills.Heat();
   m.put("Minimum",valueOf(4));m.put("Duration",valueOf(4));m.put("Cooldown",valueOf(4));
   for(int i=1;i<Skills.minimum-4;i++)heat.advance(m,1000);
   check(!heat.active(1000),"early heat");heat.advance(m,1000);
   check(heat.active(1000)&&!heat.active(heat.end),"heat window");
   heat.advance(m,heat.ready-1);check(heat.actions==0,"cooldown");
   m.put("Chance",valueOf(4));m.put("Critical",valueOf(12));
   check(Skills.amplify(m,100,true,7)==262.5f&&Skills.amplify(m,100,false,8)==100,"crit heat");
   m.put("Fortune",valueOf(245));check(Skills.extra(m,44).intValue()==3&&Skills.extra(m,45).intValue()==2,"fortune");
   if(f!=Form.Sword)continue;
   var bar=new SimpleItemContainer((short)1);bar.setItemStackForSlot((short)0,source);
   for(int i=1;i<=10;i++){
    check(m.buy(Speed,valueOf(i)),"speed buy");
    source=p.replace(bar,(byte)0,source,f);
    check(source!=null&&Form.of(source)==f&&f.tier(source)==t,"speed id");
    var asset=source.getItem();
    check(asset.getPlayerAnimationsId().equals("EvertoolSpeed"+i)&&Panel.startup(asset,"Swing_Left")==Math.round(111/(1+.05*i)),"actual speed "+i);
    check(Panel.physical(asset,"Swing_Left")==Panel.physical(Item.getAssetMap().getAsset(f.id(t)),"Swing_Left"),"unchanged damage");
    check(new Progress(source).mode(f).rank(Speed).intValue()==i,"saved");
   }
   check(!m.buy(Speed,valueOf(11)),"speed limit");
  }
  check(Skills.matches(Form.Pickaxe,"Ore_Copper_Stone","Ore_Copper")&&!Skills.matches(Form.Pickaxe,"Ore_Copper_Stone","Ore_Iron"),"ore target");
  check(Skills.matches(Form.Hatchet,"Wood_Oak_Trunk","Wood_Oak_Trunk"),"oak deco flag");
  check(!Skills.matches(Form.Pickaxe,"Rock_Stone","Rock_Stone")&&Skills.matches(Form.Pickaxe,"Rock_Stone","Rock_Stone_Cobble"),"stone anti farm");
  check(Skills.plain(new ItemStack("Ore_Copper"))&&!Skills.plain(new ItemStack(Form.Pickaxe.id())),"fortune material filter");
  check(new ItemStack("Plant_Sapling_Oak").getBlockKey()!=null,"sapling placeable");
  System.out.println("SKILLS PASSED 18 / 60 SPEED");
 }
 static void bonds(){
  var id=java.util.UUID.randomUUID();
  var b=new Bond();var bar=new SimpleItemContainer((short)2);var bag=new SimpleItemContainer((short)2);
  var bags=java.util.List.<com.hypixel.hytale.server.core.inventory.container.ItemContainer>of(bar,bag);
  var other=new ItemStack("Ore_Copper");
  bar.setItemStackForSlot((short)0,other);bar.setItemStackForSlot((short)1,other);
  bag.setItemStackForSlot((short)0,other);bag.setItemStackForSlot((short)1,other);
  b.reconcile(id,bar,bags);check(b.snapshot==null&&bar.getItemStack((short)1)==other,"full");
  bag.dropAllItemStacks();b.reconcile(id,bar,bags);
  check(b.snapshot!=null&&bag.getItemStack((short)0)==b.snapshot&&bar.getItemStack((short)1)==other,"storage fallback");
  bar.removeItemStackFromSlot((short)1);b.reconcile(id,bar,bags);
  b.publish(id,bags);
  check(b.bar==bag,"no forced return");
  var shift=new com.hypixel.hytale.protocol.packets.inventory.SmartMoveItemStack();
  shift.fromSectionId=InventoryComponent.STORAGE_SECTION_ID;shift.fromSlotId=0;shift.quantity=1;
  shift.moveType=com.hypixel.hytale.protocol.SmartMoveType.PutInHotbarOrWindow;
  check(b.move(id,bags,Bond.Request.read(shift,Bond.routes.get(id)))&&b.bar==bar&&b.slot==1,"shift");
  var drag=new com.hypixel.hytale.protocol.packets.inventory.MoveItemStack();
  drag.quantity=1;drag.fromSectionId=InventoryComponent.HOTBAR_SECTION_ID;drag.fromSlotId=1;
  drag.toSectionId=0;drag.toSlotId=0;
  check(Bond.Request.read(drag,Bond.routes.get(id))==null,"external");
  drag.toSectionId=InventoryComponent.HOTBAR_SECTION_ID;
  var swap=Bond.Request.read(drag,Bond.routes.get(id));
  check(!b.move(java.util.UUID.randomUUID(),bags,swap),"foreign");
  check(b.move(id,bags,swap)&&b.slot==0,"hotbar swap");
  check(b.move(id,bags,Bond.Request.read(drag,Bond.routes.get(id)))&&b.slot==1,"reverse personal");
  drag.toSectionId=InventoryComponent.STORAGE_SECTION_ID;
  check(b.move(id,bags,Bond.Request.read(drag,Bond.routes.get(id))),"to bag");
  b.reconcile(id,bar,bags);check(b.bar==bag&&ItemStack.isEmpty(bar.getItemStack((short)1)),"stay in bag");
  check(b.move(id,bags,Bond.Request.read(shift,Bond.routes.get(id))),"back");
  var start=b.snapshot;
  check(start!=null&&start.getItemId().equals(Form.Pickaxe.id())&&!Bond.allowed(start,java.util.UUID.randomUUID()),"spawn");
  b.reconcile(id,bar,bags);check(b.snapshot==start,"rejoin");
  check(!bar.moveItemStackFromSlotToSlot((short)1,1,bag,(short)0).succeeded()&&bag.isEmpty(),"chest");
  bag.setItemStackForSlot((short)0,other);
  bag.moveItemStackFromSlotToSlot((short)0,1,bar,(short)1);
  check(bar.getItemStack((short)1)==start&&bag.getItemStack((short)0)==other,"reverse swap");
  check(!bar.removeItemStackFromSlot((short)1).succeeded(),"remove");
  var p=new Progress(start);var m=p.mode(Form.Sword);m.award(valueOf(200));m.put("PointCredit",TEN);
  check(m.buy(Ability,ONE)&&m.toggle(0,false),"toggle");
  var sword=p.replace(bar,(byte)1,start,Form.Sword);
  check(sword!=null,"bound transform");b.reconcile(id,bar,bags);
  var drops=bar.dropAllItemStacks();
  check(drops.size()==1&&bar.getItemStack((short)1)==sword,"death drops");
  var loaded=Bond.CODEC.decode(Bond.CODEC.encode(b));
  var fresh=new SimpleItemContainer((short)2);
  loaded.reconcile(id,fresh,java.util.List.of(fresh));loaded.reconcile(id,fresh,java.util.List.of(fresh));
  check(new Progress(fresh.getItemStack((short)0)).root.equals(p.root)&&fresh.getItemStack((short)1)==null,"restore");
  var legacy=new SimpleItemContainer((short)2);
  legacy.setItemStackForSlot((short)0,new ItemStack(sword.getItemId()).withMetadata(Progress.KEY,p.root.clone()));
  bar=new SimpleItemContainer((short)2);
  var migrated=new Bond();migrated.reconcile(id,bar,java.util.List.of(legacy));
  check(migrated.snapshot!=null&&new Progress(migrated.snapshot).root.equals(p.root),"legacy");
  for(Form f:Form.values())for(int t=1;t<=6;t++){
   var asset=Item.getAssetMap().getAsset(f.id(t));
   check(!asset.dropsOnDeath()&&!asset.getDurabilityLossOnDeath(),"death flags");
  }
  System.out.println("BOND PASSED");
 }
 static void run(){
  bonds();
  skills();
  var dots=new Progress(new ItemStack(Form.Sword.id())).mode(Form.Sword);
  dots.put("PointCredit",valueOf(100));
  check(!dots.buy(PoisonPower,ONE)&&!dots.buy(BurnTime,ONE),"core gates");
  for(int n=1;n<=3;n++)check(dots.buy(Ability,valueOf(n)),"core");
  check(dots.buy(PoisonPower,ONE)&&dots.buy(BurnTime,ONE)&&dots.toggle(2,false)&&!dots.enabled(2),"poison toggle");
  for(String prefix:new String[]{"ETBurn","ETPoison"})for(int i=1;i<=25;i++)
   check(com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect.getAssetMap().getAsset(prefix+i)!=null,"dot asset");
  tierTests();luckTests();rankTests();soundTests();feedbackTests();oreTests();purchaseSequence();adminTest();eventTests();restartTest();holyTests();
  for(int n:new int[]{1,2,10,30,31,100,10000}){
   var x=valueOf(n);var sum=Progress.total(x);
   System.out.println("LEVEL "+n+" total="+sum+" next="+Progress.total(x.add(ONE)).subtract(sum));
   check(Progress.level(sum).equals(x),"curve");
   if(n>1)check(Progress.level(sum.subtract(ONE)).equals(x.subtract(ONE)),"boundary");
  }
  var one=new Progress(new ItemStack(Form.Pickaxe.id())).mode(Form.Pickaxe);
  one.award(valueOf(10));
  check(one.points().equals(ONE)&&one.buy(Speed,ONE)&&!one.buy(Damage,ONE)&&one.points().equals(ZERO),"single balance");
  var huge=TEN.pow(50);
  check(Progress.level(Progress.total(huge)).equals(huge),"unbounded");
  check(Gameplay.eligible(Form.Pickaxe,"Rock_Stone","Rocks")&&Gameplay.eligible(Form.Pickaxe,"Ore_Iron_Basalt","OreIron"),"rocks");
  check(Gameplay.eligible(Form.Hatchet,"Wood_Oak_Trunk","Woods"),"logs");
  check(!Gameplay.eligible(Form.Hatchet,"Rock_Stone","Rocks")&&!Gameplay.eligible(Form.Pickaxe,"Wood_Oak_Trunk","Woods")&&!Gameplay.eligible(Form.Sword,"Rock_Stone","Rocks")&&!Gameplay.eligible(Form.Hatchet,"Wood_Oak_Planks","Woods"),"exclude");
  for(Form f:Form.values()){
   var stack=new ItemStack(f.id());
   var p=new Progress(stack);var m=p.mode(f);
   check(!m.buy(Speed,ONE)&&!m.toggle(0,false),"locked");
   var sibling=new Progress(new ItemStack(f.id()));
   check(!sibling.root.get("Id").equals(p.root.get("Id")),"distinct identities");
   int last=0,tier=1;
   for(int threshold:Progress.thresholds[f.ordinal()]){
    m.award(valueOf(threshold-last-1));check(m.tier()==tier&&m.remaining()==1,"before");
    m.award(ONE);check(m.tier()==++tier&&m.count().intValue()==threshold,"threshold");
    last=threshold;
   }
   var lvl=m.level();m.award(huge);check(m.tier()==6&&m.remaining()==0&&m.level().compareTo(lvl)>0,"after max");
   check(!m.buy(Ability,TWO)&&m.buy(Ability,ONE)&&!m.buy(Ability,ONE)&&m.enabled(0)&&m.toggle(0,false),"prereq");
   check(m.buy(Speed,ONE)&&m.boost(Speed,100)==105,"speed");
   check(m.buy(Damage,ONE)==(f==Form.Sword),"damage mode");
   check(m.buy(Minimum,ONE)&&m.bonus(Minimum).intValue()==-1&&m.buy(Cooldown,ONE)&&m.bonus(Cooldown).intValue()==-1,"reductions");
   check(m.points().equals(m.level().subtract(valueOf(f==Form.Sword?6:5))),"balance");
   check(new Progress(stack).mode(f).count().signum()==0,"stack isolation");
   var slot=new SimpleItemContainer((short)1);slot.setItemStackForSlot((short)0,stack);
   var saved=p.replace(slot,(byte)0,stack,f);check(saved!=null&&saved.getItemId().equals(f.id(6)+(f==Form.Sword?"_S1":"")),"tier visual");
   check(p.replace(slot,(byte)0,stack,f)==null,"stale purchase");
   var decoded=ItemStack.CODEC.decode(ItemStack.CODEC.encode(saved));
   check(new Progress(decoded).root.equals(p.root)&&!new Progress(decoded).mode(f).enabled(0),"codec");
   var other=Form.values()[(f.ordinal()+1)%3];
   check(commit(slot,(byte)0,saved,other),"swap");
   var switched=slot.getItemStack((short)0);
   check(switched.getItemId().equals(other.id())&&new Progress(switched).mode(other).points().signum()==0,"separate");
   check(commit(slot,(byte)0,switched,f)&&new Progress(slot.getItemStack((short)0)).root.equals(p.root),"return");
   var tree=new Evertool.Wheel.Tree(f);
   for(var branch:Evertool.Wheel.Tree.branches){
    tree.navigate("Branch"+branch);
    tree.draw(new UICommandBuilder(),new UIEventBuilder(),decoded,"test");
    check(!tree.offers.isEmpty(),"affordable");
    for(var offer:tree.offers.values()){
     var test=new Progress(decoded).mode(f);
     check(test.buy(offer.stat(),offer.rank())&&!test.buy(offer.stat(),offer.rank()),"atomic rank");
    }
   }
   var loaded=new Progress(decoded).mode(f);
   check(loaded.toggle(0,true)&&loaded.points().equals(m.points())&&!loaded.toggle(0,true),"enabled independent");
   check(loaded.buy(Ability,TWO)&&(loaded.buy(Ability,valueOf(3))==(f==Form.Sword)),"ability cap");
   check(new Progress(decoded).mode(f).rank(Ability).equals(ONE),"detached state");
   m.put("XP",Progress.total(huge));m.put("Speed",huge.divide(TWO));
   if(f==Form.Sword)check(!m.buy(Speed,huge.divide(TWO).add(ONE))&&m.buy(Damage,TWO),"sword cap");
   else check(m.buy(Speed,huge.divide(TWO).add(ONE))&&!m.buy(Damage,ONE),"large ranks");
  }
  HoldTest.run(); var root=RootInteraction.getAssetMap().getAsset("Evertool_Wheel").toPacket();
  var hold=(ChargingInteraction)Interaction.getAssetMap().getAsset("Evertool_Hold").toPacket();
  check(root.requireNewClick && root.interactions.length==1,"repeat");
  check(!hold.allowIndefiniteHold && hold.chargedNext.size()==1 && hold.chargedNext.get(.35f)==Interaction.getAssetMap().getIndex("Evertool_Open"),"charge");
  class Recipient extends com.hypixel.hytale.server.core.io.PacketHandler {
   Recipient(){super(null,null);}
   public String getIdentifier(){return "wheel";}
   public void accept(com.hypixel.hytale.protocol.ToServerPacket packet){}
   int count;
   public void write(com.hypixel.hytale.protocol.ToClientPacket packet){
    check(packet instanceof com.hypixel.hytale.protocol.packets.entities.PlayAnimation,"animation packet");
    count++;
   }
  }
  var recipient=new Recipient();
  var local=new com.hypixel.hytale.server.core.universe.PlayerRef(null,java.util.UUID.randomUUID(),"wheel","en-US",recipient,null);
  var clips=ItemPlayerAnimations.getAssetMap().getAsset("EvertoolMorph").getAnimations();
  for(Form from:Form.values()){
   var ui=new UICommandBuilder();var ev=new UIEventBuilder();
   Evertool.Wheel.draw(ui,ev,from,"test-token");
   check(ui.getCommands().length==4 && ev.getEvents().length==222,"wheel controls");
   for(var button:ev.getEvents()){
    var payload=BsonDocument.parse(button.data);
    check(payload.getString("Action").getValue().equals(button.type.name()) && payload.getString("Session").getValue().equals("test-token") &&
        button.selector.startsWith("#"+payload.getString("Choice").getValue()+"Zone") && Evertool.Wheel.known(payload.getString("Choice").getValue()),"wheel binding");
   }
   String[] materials={"Crude","Copper","Iron","Thorium","Adamantite","Mithril"};
   for(int t=1;t<=6;t++){
   Item item=Item.getAssetMap().getAsset(from.id(t));
   var vanilla=Item.getAssetMap().getAsset((from==Form.Sword?"Weapon_":"Tool_")+from.name()+"_"+materials[t-1]);
   check(item.getItemLevel()==vanilla.getItemLevel(),"native item level");
   var trial=new Progress(new ItemStack(from.id(t))).mode(from);
   check(trial.tier()==t&&!Panel.detail(trial,item).isEmpty(),"tier detail");
   if(from==Form.Sword){
    for(String key:Panel.attacks){
     float base=Panel.physical(vanilla,key);
     check(base>0&&Panel.physical(item,key)==base&&trial.strike(base,null)==base,"native "+key);
     trial.put("Damage",TWO);
     check(Math.abs(trial.strike(base,null)-1.1*base)<1e-5,"damage bonus");
     trial.put("Damage",ZERO);
     if(key.startsWith("Swing"))check(Panel.startup(item,key)==Panel.startup(vanilla,key),"native timing");
    }
   }else{
    check(java.util.Arrays.equals(item.getTool().toPacket().specs,vanilla.getTool().toPacket().specs),"native specs "+from+t);
    var raw=Panel.power(item,from==Form.Pickaxe?"Rocks":"Woods");
    check(raw>0&&trial.boost(Speed,raw)==raw,"base power");
    trial.put("Speed",TWO);
    check(Math.abs(trial.boost(Speed,raw)-1.1*raw)<1e-6,"power bonus");
   }
   System.out.println("NATIVE BASE PASSED "+from+t);
   var appearances=item.toPacket().itemAppearanceConditions;
   if(appearances!=null)for(var list:appearances.values())for(var c:list){
    check(c.modelVFXId==null||!c.modelVFXId.startsWith("Evertool"),"no Evertool ModelVFX");
    if(c.modelVFXId!=null)System.out.println("Inherited VFX "+c.modelVFXId);
   }
   int quality=Item.getAssetMap().getAsset("Tool_Pickaxe_"+materials[t-1]).getQualityIndex();
   check(item.getQualityIndex()==quality && Form.of(new ItemStack(from.id(t)))==from,"tier registration");
   check("Evertool_Wheel".equals(item.getInteractions().get(InteractionType.Secondary)),"secondary");
   check(from.name().equals(item.getPlayerAnimationsId()) && item.getInteractions().get(InteractionType.Primary)!=null,"native");
   var equipped=new ItemStack(from.id(t));
   var tree=new Evertool.Wheel.Tree(from);
   for(Form tab:Form.values()){
    check(tree.navigate("Tab"+tab.name()),"tab");
    for(String view:Evertool.Wheel.Tree.branches){
     check(tree.navigate("Branch"+view),"category");
     var commands=new UICommandBuilder();var actions=new UIEventBuilder();
     tree.draw(commands,actions,equipped,"sample");
     check(tree.offers.isEmpty()&&actions.getEvents().length>=11,"no free unlocks");
    }
   }
   for(Form to:Form.values())if(to!=from){
    check(clips.containsKey(from.name()+"To"+to.name()),"clip");
    for(int dest=1;dest<=6;dest++){
     var original=new ItemStack(from.id(t),1,7.5,45,quality,BsonDocument.parse("{other:123}"));
     var progress=new Progress(original);
     var target=progress.mode(to);
     if(dest>1)target.put("Count",valueOf(Progress.thresholds[to.ordinal()][dest-2]));
     target.put("XP",valueOf(1000));
     var held=original.withMetadata(Progress.KEY,progress.root.clone());
     var container=new SimpleItemContainer((short)2);
     container.setItemStackForSlot((short)0,held);
     var selection=new Transition(from);
     var click=java.util.Arrays.stream(ev.getEvents()).filter(e->e.selector.equals("#"+to+"Zone0")&&e.type.name().equals("Activating")).findFirst().orElseThrow();
     var data=BsonDocument.parse(click.data);
     check(selection.chooseForm(data.getString("Choice").getValue(),0)&&!selection.dismiss(),"wheel activation");
     check(selection.launch(held,37,local,0)==null,"await page close");
     var packet=selection.launch(held,37,local,30000000L);
     String key=packet.animationId;
     for(int frame=0;frame<60;frame++){
      long time=selection.start+Math.round(frame*1_000_000_000.0/60);
      check(!selection.ready(time)&&!selection.due(time),"uninterrupted action");
      check(container.getItemStack((short)0)==held,"held identity");
     }
     var abort=new Transition(from);
     abort.select(to,0);abort.cancelled=true;
     check(abort.launch(held,37,local,30000000L)==null,"cancel before playback");
     check(packet.entityId==37&&packet.slot==com.hypixel.hytale.protocol.AnimationSlot.Action&&packet.itemAnimationsId.equals("EvertoolMorph"),"owner dispatch");
     check(clips.containsKey(key)&&key.equals(from.name()+"To"+to.name()+(dest==t?"":"Shift"+((dest-t+6)%6))),"material clip "+key);
     check(selection.launch(held,37,local,60000000L)==null,"once");
     check(!selection.due(530000000L)&&container.getItemStack((short)0)==held,"no midpoint write");
     check(selection.due(1030000000L)&&commit(container,(byte)0,held,to),"morph commit");
     var order=new StringBuilder();
     TierRise.handoff(container,p->{
      check(p instanceof com.hypixel.hytale.protocol.packets.inventory.UpdatePlayerInventory inv&&inv.hotbar.equals(container.toPacket())&&inv.computeSize()>0,"mode inventory");
      order.append("inventory");
     },()->order.append("Stop"));
     check(order.toString().equals("inventoryStop"),"mode handoff");
     var result=container.getItemStack((short)0);
     check(result.getItemId().equals(to.id(dest))&&result.getDurability()==7.5&&result.getMaxDurability()==45&&result.getQuantity()==1&&container.getItemStack((short)1)==null,"morph state");
     check(result.getMetadata().equals(held.getMetadata())&&new Progress(result).root.equals(progress.root),"no progress changes");
     check(!commit(container,(byte)0,held,to),"no double write");
    }
    var escaped=new Transition(from);
    check(escaped.dismiss() && !escaped.select(to,1),"dismiss before selection");
    var state=new Transition(from);
    check(!state.acceptsContext(false) && state.acceptsContext(true),"wheel ownership");
    check(!state.select(from,0) && state.select(to,3) && !state.select(to,10),"concurrent");
    check(!state.dismiss() && state.acceptsContext(false),"close immediately without aborting");
    check(!state.due(1000000002L) && state.due(1000000003L),"timer");
    state.cancelled=true;check(!state.due(2000000000L),"cancel");
    var bar=new SimpleItemContainer((short)3);
    var meta=BsonDocument.parse("{test:{value:27}}");
    var stack=new ItemStack(from.id(t),1,8.5,45,quality,meta);
    bar.setItemStackForSlot((short)1,stack);
    var other=new ItemStack(from.id(t),1,8.5,45,quality,meta);
    check(!commit(bar,(byte)1,other,to),"different same-looking stack");
    bar.removeItemStackFromSlot((short)1);
    check(!commit(bar,(byte)1,stack,to),"drop");
    bar.setItemStackForSlot((short)1,stack);
    check(commit(bar,(byte)1,stack,to),"replace");
    var result=bar.getItemStack((short)1);
    check(Form.of(result)==to && result.getQuantity()==1 && result.getDurability()==8.5 && result.getMaxDurability()==45 && meta.get("test").equals(result.getMetadata().get("test")) && result.getQualityIndex()==Item.getAssetMap().getAsset(to.id()).getQualityIndex() && result.getItemId().equals(to.id()),"state");
    check(!commit(bar,(byte)1,stack,to) && !commit(bar,(byte)0,stack,to) && bar.getItemStack((short)2)==null,"stale");
   }
   }
  }
  check(recipient.count==216,"one animation per activation");
  System.out.println("LAYER DISPATCH PASSED 216");
  System.out.println("MORPH MATRIX PASSED 216");
  System.out.println("EVERTOOL PROBE PASSED");
 }
}
