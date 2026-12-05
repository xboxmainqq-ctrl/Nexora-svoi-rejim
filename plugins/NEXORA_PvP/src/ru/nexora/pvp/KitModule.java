package ru.nexora.pvp;

import cn.nukkit.Player;
import cn.nukkit.command.CommandSender;
import cn.nukkit.form.element.ElementButton;
import cn.nukkit.form.handler.FormResponseHandler;
import cn.nukkit.form.window.FormWindowSimple;
import cn.nukkit.item.Item;
import cn.nukkit.item.enchantment.Enchantment;
import cn.nukkit.math.Vector3;
import cn.nukkit.potion.Effect;
import cn.nukkit.utils.Config;
import cn.nukkit.utils.ConfigSection;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.lang.reflect.Method;
import java.util.*;

final class KitModule {
    private static final String PREFIX = "§d✦ NEXORA КИТЫ §8» §r";
    private final NEXORAPvP plugin;
    private final Config claims;

    KitModule(NEXORAPvP plugin) {
        this.plugin=plugin;
        File data=plugin.getDataFolder(), claimsFile=new File(data,"kits.yml");
        File old=new File(data.getParentFile(),"NEXORA_Survival/kits.yml");
        if(!claimsFile.exists() && old.isFile()) try { Files.copy(old.toPath(),claimsFile.toPath(),StandardCopyOption.COPY_ATTRIBUTES); }
        catch(Exception e) { plugin.getLogger().warning("Не удалось перенести историю кулдаунов: "+e.getMessage()); }
        claims=new Config(claimsFile,Config.YAML);
    }

    boolean handle(CommandSender sender,String command,String[] args) {
        if(!command.equalsIgnoreCase("kit") && !command.equalsIgnoreCase("kits")) return false;
        if(args.length>0 && args[0].equalsIgnoreCase("give")) { give(sender,args); return true; }
        if(!(sender instanceof Player p)) { sender.sendMessage("§cИспользуй /kit в игре."); return true; }
        if(args.length==0) openList(p); else claim(p,args[0].toLowerCase(Locale.ROOT),false);
        return true;
    }
    private List<String> ids() {
        List<String> out=new ArrayList<>(); ConfigSection s=plugin.getConfig().getSection("kits");
        if(s!=null) for(String id:s.getKeys(false)) if(plugin.getConfig().exists("kits."+id+".items")) out.add(id);
        return out;
    }
    private boolean admin(CommandSender s) { return s.isOp() || s.hasPermission("nexora.pvp.kits.admin"); }
    private boolean hasKit(Player p,String id) {
        if(id.equals("start")||id.equals("daily")||admin(p)) return true;
        try {
            Object donate=plugin.getServer().getPluginManager().getPlugin("NEXORA_Donate");
            if(donate==null) return false;
            Method m=donate.getClass().getMethod("hasKit",UUID.class,String.class);
            return Boolean.TRUE.equals(m.invoke(donate,p.getUniqueId(),id));
        } catch(Exception e) { plugin.getLogger().warning("Проверка ранга для "+id+": "+e.getMessage()); return false; }
    }
    private long left(Player p,String id) {
        int h=plugin.getConfig().getInt("kits."+id+".cooldown-hours",24);
        long last=claims.getLong("players."+p.getUniqueId()+"."+id,0L);
        if(last<=0)return 0; if(h<=0)return -1;
        return Math.max(0,last+h*3600000L-System.currentTimeMillis());
    }
    private String time(long ms) {
        long m=(ms+59999)/60000,d=m/1440,h=(m%1440)/60,n=m%60;
        return d>0?d+"д. "+h+"ч.":h>0?h+"ч. "+n+"м.":n+"м.";
    }
    private String kitName(String id) { return plugin.getConfig().getString("kits."+id+".name",id); }
    private void show(Player p,String title,String body,List<String> labels,java.util.function.IntConsumer action) {
        FormWindowSimple w=new FormWindowSimple(title,body);
        for(String s:labels) w.addButton(new ElementButton(s));
        w.addHandler(FormResponseHandler.withoutPlayer(ignored->{ if(!w.wasClosed()){int n=w.getResponse().getClickedButtonId();if(n>=0&&n<labels.size())action.accept(n);} }));
        p.showFormWindow(w);
    }
    private void openList(Player p) {
        List<String> all=ids();
        all.sort(Comparator.comparingInt(id->!hasKit(p,id)?2:(left(p,id)==0?0:1)));
        List<String> labels=new ArrayList<>();
        for(String id:all) {
            boolean ok=hasKit(p,id); long t=left(p,id);
            labels.add((ok?"§f":"§8")+kitName(id)+"\n"+(!ok?"§8Нужна привилегия":t<0?"§7Уже получен":t>0?"§eЧерез "+time(t):"§aМожно забрать"));
        }
        labels.add("§8Закрыть");
        show(p,"§l§0✦ NEXORA · КИТЫ","§7Выбери набор. Привилегированные наборы открываются по рангу.",labels,i->{if(i<all.size())openKit(p,all.get(i));});
    }
    private void openKit(Player p,String id) {
        if(!plugin.getConfig().exists("kits."+id+".items"))return;
        boolean ok=hasKit(p,id); long t=left(p,id);
        StringBuilder b=new StringBuilder("§7Статус: "+(!ok?"§cНужна привилегия":t<0?"§7Уже получен":t>0?"§eЧерез "+time(t):"§aМожно забрать")+"\n§7Кулдаун: §f"+plugin.getConfig().getInt("kits."+id+".cooldown-hours",24)+" ч.\n\n§7Содержимое:");
        for(String raw:plugin.getConfig().getStringList("kits."+id+".items")) b.append("\n§8• §f").append(raw);
        List<String> buttons=new ArrayList<>(); boolean ready=ok&&t==0;
        if(ready)buttons.add("§a§lЗабрать набор"); buttons.add("§e← Назад");
        show(p,"§l§0"+kitName(id),b.toString(),buttons,i->{if(ready&&i==0)claim(p,id,false);else openList(p);});
    }
    private boolean claim(Player p,String id,boolean force) {
        if(!plugin.getConfig().exists("kits."+id+".items")){p.sendMessage(PREFIX+"§cТакого набора нет.");return false;}
        boolean bypass=admin(p);
        if(!force&&!hasKit(p,id)){p.sendMessage(PREFIX+"§cНужна соответствующая привилегия.");return false;}
        long t=left(p,id);
        if(!force&&!bypass&&t!=0){p.sendMessage(PREFIX+(t<0?"§7Набор уже получен.":"§eДоступен через §f"+time(t)));return false;}
        int count=0,dropped=0;
        for(String raw:plugin.getConfig().getStringList("kits."+id+".items")){
            Item item=parse(raw); if(item==null){plugin.getLogger().warning("Некорректный предмет кита "+id+": "+raw);continue;}
            Map<Integer,Item> rest=p.getInventory().addItem(item);
            for(Item extra:rest.values()){p.getLevel().dropItem((Vector3)p,extra);dropped+=extra.getCount();}
            count++;
        }
        if(count==0){p.sendMessage(PREFIX+"§cВ наборе нет корректных предметов.");return false;}
        for(String raw:plugin.getConfig().getStringList("kits."+id+".perk-effects"))try{
            String[] a=raw.split(":");Effect e=Effect.getEffect(Integer.parseInt(a[0]));
            if(e!=null)p.addEffect(e.setDuration(Integer.parseInt(a[1])*20).setAmplifier(a.length>2?Integer.parseInt(a[2]):0));
        }catch(Exception e){plugin.getLogger().warning("Некорректный эффект "+raw);}
        if(!force&&!bypass){claims.set("players."+p.getUniqueId()+"."+id,System.currentTimeMillis());claims.save();}
        p.sendMessage(PREFIX+"§aПолучен §f"+kitName(id)+"§a. Предметов: §f"+count+(dropped>0?" §7(часть выпала рядом)":""));
        return true;
    }
    private Item parse(String raw) {
        try {
            String[] p=raw.trim().split(":"); if(p.length<3)return null;
            Item item=Item.get(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2]));
            if(item==null||item.isNull())return null;
            for(int i=3;i<p.length;i++) for(String token:p[i].split(",")) {
                String[] pair=token.trim().split("="); if(pair.length!=2)continue;
                String key=pair[0].toLowerCase(Locale.ROOT); int eid=switch(key){
                    case "protection"->0;case "sharpness"->9;case "fire_aspect"->13;case "efficiency"->15;case "unbreaking"->17;case "power"->19;case "infinity"->22;default->Integer.parseInt(key);};
                Enchantment e=Enchantment.getEnchantment(eid);int level=Integer.parseInt(pair[1]);
                if(e!=null&&level>0)item.addEnchantment(e.setLevel(level));
            }
            return item;
        }catch(Exception e){return null;}
    }
    private void give(CommandSender sender,String[] args) {
        if(!admin(sender)){sender.sendMessage(PREFIX+"§cТолько администрация может выдавать наборы.");return;}
        if(args.length<3){sender.sendMessage("§e/kit give <игрок> <кит>");return;}
        String id=args[args.length-1].toLowerCase(Locale.ROOT),nick=String.join(" ",Arrays.copyOfRange(args,1,args.length-1));
        Player target=null;for(Player online:plugin.getServer().getOnlinePlayers().values())if(online.getName().equalsIgnoreCase(nick)){target=online;break;}
        if(target==null){sender.sendMessage(PREFIX+"§cИгрок не найден.");return;}
        if(claim(target,id,true))sender.sendMessage(PREFIX+"§aНабор выдан игроку §f"+target.getName());else sender.sendMessage(PREFIX+"§cНе удалось выдать набор.");
    }
}
