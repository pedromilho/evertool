package evertool;

import static evertool.Evertool.Form;
import static java.math.BigInteger.*;
import java.math.BigInteger;
import java.util.*;
import java.nio.file.*;
import org.bson.*;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;

/** One snapshot per stack. No player-wide balances. All purchases are one point. */
final class Progress {
 static final String KEY="EvertoolProgress";
 static final int[][] thresholds={{50,100,200,800,1500},{30,50,120,200,500},{10,30,80,150,350}};
 static final BigInteger[] xp={ONE,TWO,valueOf(5)};
 enum Ore {
  Copper(2),Iron(3),Silver(4),Gold(4),Thorium(5),Cobalt(6),Adamantite(8),Mithril(10),Onyxium(12),Prisma(15);
  final int base;
  Ore(int base){this.base=base;}
 }
 static Map<Ore,BigInteger> rewards=Map.of();
 static Map<Ore,BigInteger> loadOres(Path file,Properties properties)throws java.io.IOException{
  var result=new EnumMap<Ore,BigInteger>(Ore.class);
  var missing=new StringBuilder();
  for(var ore:Ore.values()){
   String key="Pickaxe."+ore;
   var amount=new BigInteger(properties.getProperty(key,Integer.toString(ore.base)).trim());
   if(amount.signum()<=0)throw new IllegalArgumentException("Invalid XP for "+key);
   result.put(ore,amount);
   if(!properties.containsKey(key))missing.append(key).append('=').append(amount).append('\n');
  }
  // Append only absent keys. Preserve existing comments, custom settings and legacy Pickaxe.
  if(!missing.isEmpty())Files.writeString(file,"\n# XP per confirmed ore block. Pickaxe remains the fallback.\n"+missing,StandardOpenOption.APPEND);
  return Map.copyOf(result);
 }
 static final BigInteger[] prefix=new BigInteger[31];
 static final BigInteger first=valueOf(Math.round(10*Math.pow(1.08,29)));
 static {
  prefix[1]=ZERO;
  for(int i=1;i<30;i++)prefix[i+1]=prefix[i].add(valueOf(Math.round(10*Math.pow(1.08,i-1))));
 }
 static BigInteger swordCap=TEN,holyBase=valueOf(20),holyStep=valueOf(5);
 static void configure(Path dir){
  try{
   Files.createDirectories(dir);
   Path combat=dir.resolve("combat.properties");
   if(!Files.exists(combat))Files.writeString(combat,"SwordSpeedMaxRanks=10\nHolySwingPercent=20\nHolyDamagePerRank=5\n",StandardOpenOption.CREATE_NEW);
   var cfg=new Properties();
   try(var r=Files.newBufferedReader(combat)){cfg.load(r);}
   swordCap=new BigInteger(cfg.getProperty("SwordSpeedMaxRanks","10").trim());
   holyBase=new BigInteger(cfg.getProperty("HolySwingPercent","20").trim());
   holyStep=new BigInteger(cfg.getProperty("HolyDamagePerRank","5").trim());
   if(swordCap.signum()<1||holyBase.signum()<0||holyStep.signum()<1)throw new IllegalArgumentException("Invalid combat settings");
   Path file=dir.resolve("xp.properties");
   if(!Files.exists(file))Files.writeString(file,"Pickaxe=1\nHatchet=2\nSword=5\n",StandardOpenOption.CREATE_NEW);
   var p=new Properties();
   try(var r=Files.newBufferedReader(file)){p.load(r);}
   for(Form f:Form.values()){
    var n=new BigInteger(p.getProperty(f.name(),xp[f.ordinal()].toString()).trim());
    if(n.signum()<=0)throw new IllegalArgumentException("XP must be positive");
    xp[f.ordinal()]=n;
   }
   rewards=loadOres(file,p);
  }catch(java.io.IOException e){throw new IllegalStateException(e);}
 }
 static BigInteger total(BigInteger level){
  if(level.compareTo(valueOf(30))<=0)return prefix[level.intValueExact()];
  var n=level.subtract(valueOf(30));
  return prefix[30].add(n.multiply(first)).add(n.multiply(n.subtract(ONE)).multiply(valueOf(7)).divide(TWO));
 }
 static BigInteger level(BigInteger earned){
  if(earned.compareTo(prefix[30])<0){
   for(int i=2;i<=30;i++)if(earned.compareTo(prefix[i])<0)return valueOf(i-1);
  }
  var b=first.multiply(TWO).subtract(valueOf(7));
  return earned.subtract(prefix[30]).multiply(valueOf(56)).add(b.pow(2)).sqrt().subtract(b).divide(valueOf(14)).add(valueOf(30));
 }
 enum Stat{
  Speed(5,0,"%"), Damage(5,0,"%"), Holy(0,0,"%"), Cooldown(-1,4,"s"), Minimum(-1,4,""), Duration(1,4,"s"),
  Fortune(5,0,"%"), Chance(2,4,"%"), Critical(5,0,"%"), Ability(0,4,""), BurnTime(1,0,"s"), BurnPower(1,10,""), PoisonTime(1,0,"s"), PoisonPower(1,10,"");
  final int delta,limit;final String unit;
  Stat(int d,int n,String u){delta=d;limit=n;unit=u;}
 }
 static final class Mode {
  final Form f;
  final BsonDocument data;
  Mode(Form f,BsonDocument data){this.f=f;this.data=data;}
  BigInteger number(String k){
   if(!data.containsKey(k))return ZERO;
   var n=new BigInteger(data.getString(k).getValue());
   if(n.signum()<0)throw new IllegalArgumentException("Negative progress");
   return n;
  }
  void put(String k,BigInteger n){data.put(k,new BsonString(n.toString()));}
  BigInteger count(){return number("Count");}
  BigInteger earned(){return number("XP");}
  BigInteger level(){return Progress.level(earned());}
  BigInteger needed(){return total(level().add(ONE)).subtract(earned());}
  BigInteger rank(Stat s){return number(s.name());}
  BigInteger bonus(Stat s){return rank(s).multiply(s==Stat.Holy?holyStep:valueOf(s.delta));}
  BigInteger points(){
   var balance=level().subtract(ONE).add(number("PointCredit"));
   for(var s:Stat.values())balance=balance.subtract(rank(s));
   return balance;
  }
  int tier(){
   int t=1;
   for(int n:thresholds[f.ordinal()])if(count().compareTo(valueOf(n))>=0)t++;
   return t;
  }
  int remaining(){return tier()==6?0:thresholds[f.ordinal()][tier()-1]-count().intValueExact();}
  void award(BigInteger events){
   award(events,events.multiply(xp[f.ordinal()]));
  }
  void award(BigInteger events,BigInteger gained){
   if(events.signum()<=0||gained.signum()<=0)throw new IllegalArgumentException();
   put("Count",count().add(events));
   put("XP",earned().add(gained));
  }
  boolean capped(Stat s){return f==Form.Sword&&s==Stat.Speed&&rank(s).compareTo(swordCap)>=0;}
  boolean holyUnlocked(){return f==Form.Sword&&owns(1);}
  BigInteger holyPercent(){return holyUnlocked()&&enabled(1)?holyBase.add(bonus(Stat.Holy)):ZERO;}
  int core(Stat s){return switch(s){case BurnTime,BurnPower->0;case Holy->1;case PoisonTime,PoisonPower->2;default->-1;};}
  boolean buy(Stat s,BigInteger next){
   if(core(s)>=0&&(f!=Form.Sword||!owns(core(s))))return false;
   if(s==Stat.Ability&&f!=Form.Sword&&next.compareTo(TWO)>0)return false;
   if(s==Stat.Ability&&secondOnly()){
    if(!next.equals(ONE)||points().signum()<=0)return false;
    put("Ability",TWO);
    data.remove("SecondOnly");
    return true;
   }
   if(capped(s)||s==Stat.Damage&&f!=Form.Sword||s==Stat.Holy&&!holyUnlocked())return false;
   if(!next.equals(rank(s).add(ONE))||points().signum()<=0||s.limit>0&&next.compareTo(valueOf(s.limit))>0)return false;
   put(s.name(),next);return true;
  }
  boolean secondOnly(){return data.getBoolean("SecondOnly",BsonBoolean.FALSE).getValue();}
  boolean owns(int index){return secondOnly()?index==1:index>=0&&index<(f==Form.Sword?4:2)&&rank(Stat.Ability).compareTo(valueOf(index))>0;}
  boolean enabled(int index){return owns(index)&&!data.getBoolean("Off"+index,BsonBoolean.FALSE).getValue();}
  boolean toggle(int index,boolean on){
   if(!owns(index)||enabled(index)==on)return false;
   data.put("Off"+index,BsonBoolean.valueOf(!on));return true;
  }
  double strike(double base,String role){
   if(f!=Form.Sword)return base;
   var percent=bonus(Stat.Damage);
   if(role!=null&&SkillTips.holyTargets.contains(role))percent=percent.add(holyPercent());
   return Math.min(Float.MAX_VALUE,base*(1+percent.doubleValue()/100));
  }
  double boost(Stat s,double base){
   double value=base*(1+bonus(s).doubleValue()/100);
   return Math.min(Float.MAX_VALUE,value);
  }
 }
 final BsonDocument root;
 Progress(ItemStack stack){
  var m=stack.getMetadata();
  if(m!=null&&m.containsKey(KEY)){
   root=m.getDocument(KEY);
   int version=root.getInt32("Version").getValue();
   if(version<1||version>3)throw new IllegalArgumentException("Unsupported progress");
   if(version<3)for(Form f:new Form[]{Form.Pickaxe,Form.Hatchet}){
    var legacy=mode(f);
    // The former first ability is now second. Keep its purchase and switch.
    var first=legacy.data.remove("Off0");
    var second=legacy.data.remove("Off1");
    if(first!=null)legacy.data.put("Off1",first);
    if(second!=null)legacy.data.put("Off0",second);
    if(legacy.rank(Stat.Ability).equals(ONE))legacy.data.put("SecondOnly",BsonBoolean.TRUE);
   }
   // Points are derived from the remaining ranks. Never credit a second balance.
   for(Form f:new Form[]{Form.Pickaxe,Form.Hatchet})mode(f).data.remove("Damage");
   Mode sword=mode(Form.Sword);
   if(sword.rank(Stat.Speed).compareTo(swordCap)>0)sword.put("Speed",swordCap);
   root.put("Version",new BsonInt32(3));
  }else{
   root=new BsonDocument("Version",new BsonInt32(3)).append("Id",new BsonString(UUID.randomUUID().toString()));
   for(var f:Form.values())root.put(f.name(),new BsonDocument());
   var f=Form.of(stack);int tier=f.tier(stack);
   if(tier>1)mode(f).put("Count",valueOf(thresholds[f.ordinal()][tier-2]));
  }
 }
 Mode mode(Form f){return new Mode(f,root.getDocument(f.name()));}
 ItemStack replace(ItemContainer bar,byte slot,ItemStack source,Form target){
  return replace(bar,slot,source,target,false);
 }
 static final String PENDING="EvertoolPendingAppearance";
 ItemStack replace(ItemContainer bar,byte slot,ItemStack source,Form target,boolean stage){
  if(source.getQuantity()!=1||bar.getItemStack(slot)!=source)return null;
  var meta=source.getMetadata();if(meta==null)meta=new BsonDocument();
  meta.put(KEY,root.clone());
  if(stage)meta.put(PENDING,BsonBoolean.TRUE);else meta.remove(PENDING);
  String id=stage?source.getItemId():Skills.id(mode(target));
  int nativeQuality=Item.getAssetMap().getAsset(source.getItemId()).getQualityIndex();
  int quality=source.getQualityIndex()==nativeQuality?Item.getAssetMap().getAsset(id).getQualityIndex():source.getQualityIndex();
  var next=new ItemStack(id,1,source.getDurability(),source.getMaxDurability(),quality,meta);
  next.setOverrideDroppedItemAnimation(source.getOverrideDroppedItemAnimation());
  return bar.replaceItemStackInSlot(slot,source,next).succeeded()?next:null;
 }
}
