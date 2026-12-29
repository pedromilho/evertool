package evertool;

import com.hypixel.hytale.component.*;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.*;
import com.hypixel.hytale.server.core.command.system.arguments.system.RequiredArg;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import com.hypixel.hytale.server.core.command.system.basecommands.*;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.math.BigInteger;
import java.util.function.Predicate;
import static evertool.Evertool.Form;

final class Admin extends AbstractCommandCollection {
    static final String PERMISSION="evertool.admin";
    final Evertool plugin;
    Admin(Evertool plugin){
        super("evertool","Administer the Evertool in your hand.");
        this.plugin=plugin;
        requirePermission(PERMISSION);
        addSubCommand(new Grant(false));
        addSubCommand(new Grant(true));
        addSubCommand(new UpgradeTier());
    }
    final class UpgradeTier extends AbstractPlayerCommand {
        UpgradeTier(){
            super("upgradetier","Raise the equipped Evertool form by one tier.");
            requirePermission(PERMISSION);
        }
        @Override protected void execute(CommandContext ctx,Store<EntityStore> store,Ref<EntityStore> ref,PlayerRef player,World world){
            if(!hasPermission(ctx.sender())||!player.getUuid().equals(ctx.sender().getUuid())||!ref.equals(player.getReference())){
                ctx.sendMessage(Message.raw("Permission denied."));return;
            }
            var wheel=plugin.activeWheel(player.getUuid());
            boolean busy=TierRise.active.containsKey(player)||(wheel!=null&&wheel.state.to!=null);
            var h=Gameplay.equipped(ref,store);
            String message=apply(ctx.sender(),h,busy,reward->TierRise.schedule(reward,Feedback.afterTier(ref)));
            ctx.sendMessage(Message.raw(message));
        }
        String apply(CommandSender sender,Gameplay.Held h,boolean busy,java.util.function.Consumer<Gameplay.Reward> schedule){
            if(!hasPermission(sender))return "Permission denied.";
            if(busy)return "Wait for the current Evertool transformation to finish.";
            if(h==null||h.form()==null||Form.of(h.item())!=h.form()||h.item().getQuantity()!=1)
                return "Hold one Evertool in your active hotbar slot.";
            var p=new Progress(h.item());
            var m=p.mode(h.form());
            int tier=m.tier();
            if(tier>=6)return h.form()+" is already at maximum tier (T6).";
            var threshold=BigInteger.valueOf(Progress.thresholds[h.form().ordinal()][tier-1]);
            m.put("Count",m.count().max(threshold));
            var next=p.replace(h.bar(),h.slot(),h.item(),h.form(),true);
            if(next==null)return "Held item changed. Try again.";
            var updated=new Gameplay.Held(h.ref(),h.bar(),h.slot(),next,h.form());
            schedule.accept(new Gameplay.Reward(updated,BigInteger.ZERO,BigInteger.ZERO,1));
            return h.form()+" upgraded to T"+m.tier()+".";
        }
    }
    final class Grant extends AbstractPlayerCommand {
        final boolean levels;
        final RequiredArg<String> mode,amount;
        Grant(boolean levels){
            super(levels?"addlevels":"addpoints",levels?"Grant levels and their points.":"Grant points without XP.");
            this.levels=levels;
            requirePermission(PERMISSION);
            mode=withRequiredArg("mode","Pickaxe, Hatchet or Sword",ArgTypes.STRING);
            amount=withRequiredArg("amount","Positive whole number",ArgTypes.STRING);
        }
        @Override protected void execute(CommandContext ctx,Store<EntityStore> store,Ref<EntityStore> ref,PlayerRef player,World world){
            if(!hasPermission(ctx.sender())||!player.getUuid().equals(ctx.sender().getUuid())){
                ctx.sendMessage(Message.raw("Permission denied."));return;
            }
            var hot=store.getComponent(ref,InventoryComponent.Hotbar.getComponentType());
            if(hot==null||!ref.equals(player.getReference()))return;
            byte slot=hot.getActiveSlot();
            var item=hot.getActiveItem();
            if(!Bond.allowed(item,player.getUuid())){ctx.sendMessage(Message.raw("This Evertool belongs to another player."));return;}
            var wheel=plugin.activeWheel(player.getUuid());
            String response=apply(ctx.sender(),item,mode.get(ctx),amount.get(ctx),progress->{
                if(slot!=hot.getActiveSlot()||hot.getActiveItem()!=item||
                   InventoryComponent.getItemInHand(store,ref)!=item)return false;
                if(wheel!=null)return wheel.source==item&&wheel.save(progress,ref,store);
                return progress.replace(hot.getInventory(),slot,item,Form.of(item))!=null;
            });
            ctx.sendMessage(Message.raw(response));
        }
        String apply(CommandSender sender,ItemStack item,String requested,String input,Predicate<Progress> write){
            if(!hasPermission(sender))return "Permission denied.";
            Form selected=null;
            for(Form f:Form.values())if(f.name().equalsIgnoreCase(requested))selected=f;
            if(selected==null)return "Choose pickaxe, hatchet or sword.";
            if(input==null||input.length()>10||!input.matches("[1-9][0-9]*")||
               Long.parseLong(input)>Integer.MAX_VALUE)return "Enter a whole number from 1 to 2147483647.";
            if(Form.of(item)==null||item.getQuantity()!=1)return "Hold one Evertool in your active hotbar slot.";
            var n=new BigInteger(input);
            var progress=new Progress(item);
            var m=progress.mode(selected);
            if(levels){
                var level=m.level();
                var remainder=m.earned().subtract(Progress.total(level));
                m.put("XP",Progress.total(level.add(n)).add(remainder));
            }else m.put("PointCredit",m.number("PointCredit").add(n));
            if(!write.test(progress))return "Evertool changed or is transforming. Try again.";
            return selected+": added "+n+(levels?" level(s)":" point(s)")+". Level "+m.level()+
                ", "+m.points()+" points available, "+m.needed()+" XP to next level.";
        }
    }
}
