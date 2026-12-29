package evertool;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.InteractionChainData;
import com.hypixel.hytale.server.core.entity.*;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.modules.interaction.IInteractionSimulationHandler;
import com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler;
import com.hypixel.hytale.server.core.modules.interaction.interaction.operation.Label;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.*;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.client.ChargingInteraction;
import java.lang.reflect.Proxy;
final class HoldTest {
 static class Target extends Label {Target(){super(77);}}
 static void run(){
  try {
   simulate(.11f,false,false);
   simulate(.349f,true,false);
   simulate(.35f,true,true);
   simulate(.41f,true,true);
   System.out.println("HOLD THRESHOLD PASSED");
  }catch(Exception e){throw new IllegalStateException(e);}
 }
 // Exercise the installed charging implementation without a connected client.
 static void simulate(float t,boolean held,boolean expect) throws Exception {
  var sim=(IInteractionSimulationHandler)Proxy.newProxyInstance(HoldTest.class.getClassLoader(),new Class[]{IInteractionSimulationHandler.class},
   (obj,m,a)->switch(m.getName()){
    case "isCharging"->held;
    case "getChargeValue"->t;
    case "shouldCancelCharging"->false;
    default->throw new UnsupportedOperationException(m.getName());
   });
  var manager=new InteractionManager(null,sim);
  var ctor=InteractionContext.class.getDeclaredConstructor(InteractionManager.class,Ref.class,int.class,ItemContainer.class,byte.class,ItemStack.class);
  ctor.setAccessible(true);
  var ctx=ctor.newInstance(manager,null,-1,null,(byte)0,new ItemStack("Evertool_Pickaxe"));
  var root=RootInteraction.getAssetMap().getAsset("Evertool_Wheel");
  var chain=new InteractionChain(InteractionType.Secondary,ctx,new InteractionChainData(),root,null,false);
  var entry=new InteractionEntry(0,0,0);
  for(String field:new String[]{"chain","entry"}){
   var f=InteractionContext.class.getDeclaredField(field);f.setAccessible(true);f.set(ctx,field.equals("chain")?chain:entry);
  }
  ctx.setLabels(new Label[]{new Target()});
  var test=ChargingInteraction.class.getDeclaredMethod("simulateTick0",boolean.class,float.class,InteractionType.class,InteractionContext.class,CooldownHandler.class);
  test.setAccessible(true);
  test.invoke(Interaction.getAssetMap().getAsset("Evertool_Hold"),false,t,InteractionType.Secondary,ctx,null);
  Probe.check((ctx.getOperationCounter()==77)==expect,"hold at "+t);
  Probe.check(ctx.getState().state==((held && !expect)?InteractionState.NotFinished:InteractionState.Finished),"phase at "+t);
 }
}
