package evertool;
import java.math.*;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.server.DamageEntityInteraction;
import java.util.*;
import com.hypixel.hytale.server.core.ui.*;
import com.hypixel.hytale.server.core.ui.builder.*;
import static com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType.ValueChanged;
import static evertool.Evertool.*;
import static evertool.Progress.Stat.*;
import static java.math.BigInteger.*;

final class Panel {
 record Offer(Progress.Stat stat,BigInteger rank){}
 static Progress.Stat[] stats(String branch,Progress.Mode m){
  return switch(branch){
   case "Efficiency" -> m.f!=Form.Sword?new Progress.Stat[]{Speed}:
        new Progress.Stat[]{Speed,Damage};
   case "Overheat" -> new Progress.Stat[]{Cooldown,Minimum,Duration};
   case "Luck" -> new Progress.Stat[]{Fortune,Chance,Critical};
   case "Abilities" -> m.f==Form.Sword?new Progress.Stat[]{Ability,BurnTime,BurnPower,Holy,PoisonTime,PoisonPower}:new Progress.Stat[]{Ability};
   default -> throw new IllegalArgumentException(branch);
  };
 }
 static String title(Form f,Progress.Stat stat){
  return switch(stat){
   case BurnTime,PoisonTime -> "Duration";
   case BurnPower -> "Burn Damage";
   case PoisonPower -> "Poison Damage";
   case Holy -> "Holy Damage";
   case Minimum -> "Minimum "+switch(f){case Pickaxe->"Blocks";case Hatchet->"Logs";case Sword->"Hits";};
   case Chance -> "Crit Chance";
   case Critical -> "Crit Damage";
   default -> stat.name();
  };
 }
 static String signed(BigInteger value,String unit){return (value.signum()>=0?"+":"")+shorten(value)+unit;}
 static String rankLabel(BigInteger n){
  String digits=n.toString();
  return digits.length()<=7?digits:"..."+digits.substring(digits.length()-5);
 }
 static String shorten(BigInteger n){
  String s=n.toString();
  return s.length()<8?s:s.substring(0,1)+"."+s.substring(1,3)+"e"+(s.length()-1);
 }
 static void bar(UICommandBuilder ui,String selector,BigInteger done,BigInteger cost){
  int w=done.multiply(valueOf(191)).divide(cost).intValue();
  var a=new Anchor();a.setLeft(Value.of(0));a.setTop(Value.of(0));a.setWidth(Value.of(Math.max(1,w)));a.setHeight(Value.of(8));
  ui.setObject(selector+".Anchor",a);ui.set(selector+".Visible",w>0);
 }
 static final String[] attacks={"Swing_Left","Swing_Right","Swing_Down","Thrust","Vortexstrike_Spin","Vortexstrike_Stab"};
 static int startup(Item item,String action){
  var id=item.getInteractionVars().get(action);
  String key=id==null?"Weapon_Sword_Primary_"+action:RootInteraction.getAssetMap().getAsset(id).getInteractionIds()[0];
  return Math.round(1000*Interaction.getAssetMap().getAsset(key).getRunTime());
 }
 static float physical(Item item,String action){
  var root=RootInteraction.getAssetMap().getAsset(item.getInteractionVars().get(action+"_Damage"));
  var hit=(DamageEntityInteraction)Interaction.getAssetMap().getAsset(root.getInteractionIds()[0]);
  return hit.getDamageCalculator().getBaseDamage().getFloat("Physical");
 }
 static float power(Item item,String type){
  for(var spec:item.getTool().getSpecs())if(type.equals(spec.getGatherType()))return spec.getPower();
  throw new IllegalArgumentException(type);
 }
 static String value(float raw,BigInteger percent){
  var amount=new BigDecimal(Float.toString(raw)).multiply(new BigDecimal(percent.add(valueOf(100)),2)).stripTrailingZeros();
  return amount.precision()>7?amount.round(new MathContext(4)).toString():amount.toPlainString();
 }
 static String detail(Progress.Mode m,Item item){
  boolean sword=m.f==Form.Sword;
  var bonus=m.bonus(sword?Damage:Speed);
  var info=new StringBuilder(sword?"Physical damage per hit":"Block power per hit");
  info.append("   ").append(signed(bonus,"%")).append("\nBase  ->  Total");
  if(sword){
   for(String key:attacks){
    float raw=physical(item,key);
    info.append("\n").append(key.replace('_',' ')).append("   ").append(value(raw,ZERO)).append(" -> ").append(value(raw,bonus));
   }
   info.append("\n\nSwing startup   "+startup(item,attacks[0])+" / "+startup(item,attacks[1])+" / "+startup(item,attacks[2])+" ms");
   var fast=Item.getAssetMap().getAsset(Skills.id(m));
   info.append("\nUpgraded   "+startup(fast,attacks[0])+" / "+startup(fast,attacks[1])+" / "+startup(fast,attacks[2])+" ms");
   if(m.holyPercent().signum()>0)info.append("\nUndead and Void   +").append(m.holyPercent()).append("% extra");
  }else for(var spec:item.getTool().getSpecs()){
   String g=spec.getGatherType();
   if(m.f==Form.Hatchet?!g.equals("Woods"):!(g.endsWith("Rocks")||g.startsWith("Ore")))continue;
   float raw=spec.getPower();
   info.append("\n").append(g).append("   ").append(value(raw,ZERO)).append(" -> ").append(value(raw,bonus));
  }
  return info.toString();
 }
 static void summary(UICommandBuilder ui,Progress p,Form f){
  var m=p.mode(f);int tier=m.tier();
  var item=Item.getAssetMap().getAsset(f.id(tier));
  ui.set("#PowerInfo.TooltipText",detail(m,item));
  String material=new String[]{"Crude","Copper","Iron","Thorium","Adamantite","Mithril"}[tier-1];
  String unit=f==Form.Sword?" kills":" blocks";
  ui.set("#Mode.Text",f.name().toUpperCase(Locale.ROOT));
  ui.set("#Equipped.ItemId",f.id(tier));
  ui.set("#Material.Text","T"+tier+" - "+material);
  ui.set("#Rarity.Text",shorten(m.count())+unit);
  ui.set("#NextTier.Text",tier==6?"Max Tier":"For next Tier");
  ui.set("#TierNeeded.Text",tier==6?"":m.remaining()+unit+" needed");
  if(tier==6)bar(ui,"#TierBar",ONE,ONE);
  else{
   int[] t=Progress.thresholds[f.ordinal()];int previous=tier==1?0:t[tier-2];
   bar(ui,"#TierBar",m.count().subtract(valueOf(previous)),valueOf(t[tier-1]-previous));
  }
  for(Form mode:Form.values()){
   var other=p.mode(mode);var level=other.level();var start=Progress.total(level);
   ui.set("#Level"+mode+".Text","Lv. "+shorten(level));
   ui.set("#Need"+mode+".Text",shorten(other.needed())+" XP needed");
   bar(ui,"#Bar"+mode,other.earned().subtract(start),Progress.total(level.add(ONE)).subtract(start));
   ui.set("#Notice"+mode+".Visible",other.points().signum()>0);
   ui.set("#Selected"+mode+".Visible",mode==f);
  }
  ui.set("#PointMode.Text",f.name().toUpperCase(Locale.ROOT));
  ui.set("#Points.Text",shorten(m.points())+" Points");
  for(int i=0;i<4;i++){
   ui.set("#Owned"+i+".Text",m.owns(i)?SkillTips.abilities[f.ordinal()][i][0]:i==0&&!m.owns(1)?"None":"");
   ui.set("#Enable"+i+".Visible",m.owns(i));
   if(m.owns(i))ui.set("#Enable"+i+".Value",m.enabled(i));
  }
  int i=0;
  for(var stat:new Progress.Stat[]{Speed,Damage,Cooldown,Minimum,Duration,Fortune,Chance,Critical,Holy}){
   if((stat==Damage&&f!=Form.Sword)||(stat==Holy&&!m.holyUnlocked())){
    for(String field:new String[]{"Name","Base","Total"})ui.set("#Stat"+field+i+".Text","");
    i++;continue;
   }
   String name=title(f,stat),base,total,delta=signed(m.bonus(stat),stat.unit);
   if(stat==Damage){
    name="Left swing dmg";
    float dmg=physical(item,"Swing_Left");
    base=value(dmg,ZERO);total=value(dmg,m.bonus(stat));
   }else if(stat==Holy){
    base=shorten(Progress.holyBase)+"%";total=m.enabled(1)?shorten(m.holyPercent())+"%":"Off";
   }else if(stat==Speed){
    if(f==Form.Sword){
     name="Swing startup";base=startup(item,attacks[0])+" ms";total=startup(Item.getAssetMap().getAsset(Skills.id(m)),attacks[0])+" ms";
    }else{
     name=f==Form.Pickaxe?"Rock power":"Wood power";
     float raw=power(item,f==Form.Pickaxe?"Rocks":"Woods");
     base=value(raw,ZERO);total=value(raw,m.bonus(stat));
    }
   }else {
    base=Skills.base(stat)+stat.unit;
    total=shorten(m.bonus(stat).add(valueOf(Skills.base(stat))))+stat.unit;
   }
   ui.set("#StatName"+i+".Text",name);
   ui.set("#StatBase"+i+".Text",base+" ("+delta+")");
   ui.set("#StatTotal"+i+".Text",total);i++;
  }
 }
 // One cumulative stack, at most nine loose purchases, next and locked.
 record History(BigInteger complete,int acquired){
  static History of(BigInteger rank){
   int loose=rank.mod(TEN).intValue();
   return new History(rank.subtract(valueOf(loose)),loose+(rank.compareTo(TEN)>=0?1:0));
  }
  boolean stack(int i){return i==0&&complete.signum()>0;}
  BigInteger number(int i){return complete.add(valueOf(i+(complete.signum()>0?0:1)));}
 }
 static int columns(Progress.Mode m,String branch){
  int cols=3;
  for(var s:stats(branch,m)){
   int n=s==Speed&&m.f==Form.Sword?Progress.swordCap.intValueExact():
    s.limit>0?s.limit:History.of(m.rank(s)).acquired()+2;
   cols=Math.max(cols,s.limit==0&&s!=Speed?2:s==Speed&&m.f!=Form.Sword?2:n-m.rank(s).intValue());
  }
  return cols;
 }
 static String speedScope(int i){return "#SpeedList["+i+"] ";}
 static Map<String,Offer> draw(UICommandBuilder ui,UIEventBuilder ev,Progress p,Form f,String branch,String key,String token,Map<String,Offer> previous){
  if(ev!=null){
  ui.append("Pages/Upgrades.ui");
  String variant="";
  ui.append("#Tree","Pages/Tree"+f+branch+variant+".ui");
  }
  ui.set("#PurchaseToken.Value",token);
  summary(ui,p,f);
  ui.set("#CategoryEfficiency.Text",f==Form.Sword?"DAMAGE":"EFFICIENCY");
  var m=p.mode(f);
  if(ev!=null){
  for(Form mode:Form.values())Evertool.Wheel.Tree.button(ev,"Tab"+mode,key);
  for(String b:Evertool.Wheel.Tree.branches){
   ui.set("#Active"+b+".Visible",branch.equals(b));
   Evertool.Wheel.Tree.button(ev,"Branch"+b,key);
  }
  Evertool.Wheel.Tree.button(ev,"Exit",key);
  for(int i=0;i<4;i++){
   String id="Enable"+i;
   ev.addEventBinding(ValueChanged,"#"+id,EventData.of("Choice",id).append("Session",key)
       .append("Action","ValueChanged").append("@Enabled","#"+id+".Value"),false);
  }
  }
  Map<String,Offer> offers=new HashMap<>();
  boolean shared=branch.equals("Efficiency")||branch.equals("Luck")||branch.equals("Overheat");
  if(shared){
   var canvas=new Anchor();
   canvas.setWidth(Value.of(Math.max(642,Math.multiplyExact(212,columns(m,branch)))));
   canvas.setHeight(Value.of(412));
   ui.setObject("#SkillCanvas.Anchor",canvas);
  }
  int idx=0;
  for(var stat:stats(branch,m)){
   var rank=m.rank(stat);
   boolean speed=f==Form.Sword&&stat==Speed;
   boolean child=m.core(stat)>=0;
   boolean rolling=!child&&!speed&&stat.limit==0;
   var history=rolling?History.of(rank):null;
   if(rolling)ui.set("#Spacer"+idx+".Visible",false);
   int count=child?1:stat==Ability?(f==Form.Sword?4:2):speed?Progress.swordCap.intValueExact():rolling?12:stat.limit;
   for(int i=0;i<count;i++){
    String slot=speed?"S":Integer.toString(idx++);
    String scope=speed?speedScope(i):"";
    if(speed&&ev!=null){
     ui.append("#SpeedList","Pages/SwordSpeedRank.ui");

     ui.set(scope+"#Link.Visible",i<count-1);
    }
    boolean visible=!rolling||i<history.acquired()+2;
    boolean stack=rolling&&history.stack(i);
    var next=child?rank.add(ONE):rolling?history.number(i):valueOf(i+1L);
    if(rolling){

     ui.set("#Link"+slot+".Visible",i<=history.acquired());
    }
    boolean owned=next.signum()>0&&rank.compareTo(next)>=0, prior=rank.add(ONE).equals(next);
    if(stat==Ability){
     owned=m.owns(i);
     prior=!owned&&(i==0||m.owns(i-1));
    }
    if(child)prior=m.owns(m.core(stat));
    if(shared){
     if(speed){ui.set(scope.trim()+".Visible",!owned);ui.set(scope+"#Prev.Visible",i>rank.intValue());}
     else ui.set("#Slot"+slot+".Visible",!owned&&(!rolling||visible));
    }
    boolean max=child&&stat.limit>0&&rank.intValue()>=stat.limit;
    boolean can=!max&&prior&&m.points().signum()>0;
    String name=title(f,stat)+" "+signed(stat==Holy?Progress.holyStep:valueOf(stat.delta),stat.unit);
    String effect=switch(stat){
     case Ability -> SkillTips.abilities[f.ordinal()][i][1]+(f==Form.Sword&&i==1?" (+"+Progress.holyBase+"%)":"");
     case Speed -> f==Form.Sword?"Speed up primary swings and thrusts.":"Increase block damage per hit on matching materials.";
     case Damage -> "Increase direct physical damage against NPCs.";
     case BurnTime,PoisonTime -> "Duration +0.25 s per rank. Current: "+((stat==BurnTime?Skills.burnSeconds:Skills.poisonSeconds)+rank.doubleValue()*.25)+" s.";
     case BurnPower,PoisonPower -> "Damage per second. Current: "+((stat==BurnPower?Skills.burn:Skills.poison)+rank.intValue())+".";
     case Holy -> "Add damage against undead and Void creatures while Holy Swing is active.";
     case Cooldown -> "Reduce the time between Overheat activations.";
     case Minimum -> "Reduce the actions needed to trigger Overheat.";
     case Duration -> "Extend Overheat duration.";
     case Fortune -> "Extra drops: one per 100%, plus a chance for the remainder.";
     case Chance -> "Increase critical hit chance.";
     case Critical -> "Increase critical hit damage.";
    };
    if(stat==Speed||stat==Damage)effect+="\nHover the Efficiency stats for base and total values.";
    if(stat==Cooldown||stat==Minimum||stat==Duration)effect+="\nOverheat grants +"+Skills.power+"% "+(f==Form.Sword?"damage.":"block power.");
    if(stat==Ability&&f==Form.Hatchet&&i==0)effect+="\nClears roots and plants a matching sapling for free.";
    if(stat==Ability&&f==Form.Pickaxe&&i==1)effect+="\nUp to "+Skills.vein+" additional nearby ore blocks.";
    if(stat==BurnTime||stat==PoisonTime)name="Duration +0.25s";
    if(stat==Ability)name=SkillTips.abilities[f.ordinal()][i][0];
    if(stat==Ability&&m.secondOnly()&&i==1)effect+=" (Previously unlocked)";
    if(stack){
     name=title(f,stat)+" "+signed(next.multiply(stat==Holy?Progress.holyStep:valueOf(stat.delta)),stat.unit);
     effect="Ranks 1 to "+next+" unlocked.\n"+effect;
    }
    String status=max?"Max":owned?"Unlocked":can?"Available":prior?"Not enough points":"Locked";
    String requires=stat==Holy?(next.compareTo(ONE)>0?"Holy Swing and previous upgrade":"Holy Swing"):next.compareTo(ONE)<=0?"None":stat==Ability?SkillTips.abilities[f.ordinal()][i-1][0]:"Previous upgrade";
    if(child)requires=SkillTips.abilities[2][m.core(stat)][0];
    if(stat==Ability&&owned)requires="Met";
    ui.set(scope+"#Name"+slot+".Text",name);
    ui.set(scope+"#Tip"+slot+".TooltipText",name+"\n"+effect+"\n\nRequires   "+requires+"\nStatus       "+status+"\nCost          "+(owned?"None":"1 point"));
    ui.set(scope+"#Bought"+slot+".Visible",owned);
    ui.set(scope+"#Rank"+slot+".Text",stack?"x"+shorten(next):can||owned?rankLabel(next):"");
    ui.set(scope+"#Lock"+slot+".Visible",!can&&!owned);
    String id=speed?"UpgradeSpeed"+i:"Upgrade"+slot;
    String button=scope+"#Upgrade"+slot;
    if(stat==Ability)ui.set(button+".Visible",!owned);
    ui.set(button+".Disabled",!can);
    ui.set(button+".Text",max?"Max":owned?"Active":"Upgrade");
    if(ev!=null)ev.addEventBinding(com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType.Activating,
     button,EventData.of("Choice",id).append("Action","Activating").append("Session",key)
      .append("@Ticket","#PurchaseToken.Value"),false);
    if(can)offers.put(id,new Offer(stat,next));
    if(can!=previous.containsKey(id))
     for(int j=0;j<=10;j++){
      if(speed)ui.set(scope+"#Pulse"+j+".Visible",can&&j==0);
      else if(shared)ui.set("#PulseCard"+slot+"F"+j+".Visible",can&&j==0);
      else ui.set("#Halo"+j+"Card"+slot+".Visible",can);
     }
   }
  }
  return Map.copyOf(offers);
 }
}
