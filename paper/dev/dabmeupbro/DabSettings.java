package dev.dabmeupbro;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/** /dabset and its inventory edit the same validated schema, including on vanilla clients. */
final class DabSettings implements TabExecutor, Listener {
    private static final String ADMIN="dabmeupbro.admin";
    private final DabMeUpBro plugin;
    private final Path file;

    DabSettings(DabMeUpBro plugin) {
        this.plugin=plugin;
        file=plugin.getDataFolder().toPath().resolve("config.yml");
        var cmd=Objects.requireNonNull(plugin.getCommand("dabset"));
        cmd.setExecutor(this);
        cmd.setTabCompleter(this);
        plugin.getServer().getPluginManager().registerEvents(this,plugin);
    }

    @Override public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args) {
        if (!sender.hasPermission(ADMIN)) return true;
        if (args.length==0 && sender instanceof Player p) {
            p.openInventory(new Menu().getInventory());
            return true;
        }
        if (args.length==1 && args[0].equalsIgnoreCase("reload")) { reload(sender); return true; }
        Setting key=args.length==0 ? null : Setting.find(args[0]);
        if (key==null || args.length>2) {
            sender.sendMessage(Component.text("/dabset boost.height 5 • /dabset <ключ> [значение|reset] • /dabset reload",AQUA));
        } else if (args.length==1) sender.sendMessage(value(key));
        else try { change(sender,key,key.parse(args[1])); }
        catch (IllegalArgumentException e) { sender.sendMessage(Component.text(e.getMessage(),RED)); }
        return true;
    }
    @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args) {
        if (!sender.hasPermission(ADMIN) || args.length==0 || args.length>2) return List.of();
        var candidates=new ArrayList<String>();
        if (args.length==1) {
            candidates.add("reload");
            for (var key:Setting.values()) candidates.add(key.key);
        } else {
            var key=Setting.find(args[0]);
            if (key==null) return List.of();
            candidates.add("reset");
            if (key.toggle()) candidates.addAll(List.of("on","off"));
            else candidates.add(Setting.display(plugin.features.value(key)));
        }
        String prefix=args[args.length-1].toLowerCase(Locale.ROOT);
        return candidates.stream().filter(s->s.startsWith(prefix)).toList();
    }
    private Component value(Setting key) {
        return Component.text(key.key+" = ",GRAY).append(Component.text(Setting.display(plugin.features.value(key)),AQUA));
    }
    private void change(CommandSender sender,Setting key,Object next) {
        var c=plugin.getConfig();
        Object before=c.get(key.key);
        if (!Objects.equals(next,before)) {
            c.set(key.key,next);
            try {
                var temp=Files.createTempFile(file.getParent(),"settings-",".tmp");
                try {
                    Files.writeString(temp,c.saveToString());
                    Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(temp); }
            } catch (IOException ex) {
                c.set(key.key,before);
                sender.sendMessage(Component.text("Не удалось сохранить config.yml: "+ex.getMessage(),RED));
                return;
            }
            apply();
        }
        if (sender instanceof Player p) p.sendActionBar(value(key));
        else sender.sendMessage(value(key));
    }
    private void reload(CommandSender sender) {
        // Validate before replacing the live settings; a broken edit must not reset the game.
        try {
            var check=new YamlConfiguration();
            check.load(file.toFile());
            for (var key:Setting.values()) {
                var raw=check.get(key.key);
                if (raw==null) continue;
                if (key.toggle() ? !(raw instanceof Boolean) : !(raw instanceof Number n) || !Double.isFinite(n.doubleValue())
                        || n.doubleValue()<key.min || n.doubleValue()>key.max || key.initial instanceof Integer && n.doubleValue()!=n.intValue())
                    throw new InvalidConfigurationException("Недопустимое значение: "+key.key);
            }
        } catch (IOException | InvalidConfigurationException ex) {
            sender.sendMessage(Component.text("Ошибка config.yml: "+ex.getMessage(),RED));
            return;
        }
        plugin.reloadConfig();
        plugin.getConfig().options().copyDefaults(true);
        apply();
        sender.sendMessage(Component.text("Настройки Dab Me Up Bro применены",GREEN));
    }
    private void apply() {
        plugin.applySettings();
        for (var p:Bukkit.getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu) menu.draw();
        }
    }

    private static Component text(String text,NamedTextColor color) {
        return Component.text(text,color).decoration(TextDecoration.ITALIC,false);
    }
    private static ItemStack item(Material icon,String label,NamedTextColor color,Component... lines) {
        var stack=ItemStack.of(icon);
        stack.editMeta(meta->{ meta.displayName(text(label,color)); meta.lore(List.of(lines)); });
        return stack;
    }
    private final class Menu implements InventoryHolder {
        private final Inventory inventory=Bukkit.createInventory(this,36,Component.text("Dab Me Up Bro  •  Настройки",DARK_AQUA));
        private final Map<Integer,Setting> buttons=new HashMap<>();
        private Setting.Tab tab=Setting.Tab.BOOST;
        Menu() { draw(); }
        @Override public Inventory getInventory() { return inventory; }
        void draw() {
            inventory.clear(); buttons.clear();
            for (var t:Setting.Tab.values()) {
                var icon=switch(t) {
                    case BOOST -> item(Material.FIREWORK_ROCKET,"Подсадка",GOLD);
                    case CHAIN -> item(Material.LADDER,"Цепочка",AQUA);
                    case DAB -> item(Material.NETHER_STAR,"Дэб",LIGHT_PURPLE);
                    case GROUP -> item(Material.COMPASS,"Группа и SOS",GREEN);
                    case INPUT -> item(Material.TRIPWIRE_HOOK,"Управление",YELLOW);
                    case EFFECTS -> item(Material.GLOWSTONE_DUST,"Эффекты и HUD",GOLD);
                    case SERVER -> item(Material.COMPARATOR,"Сервер и обновления",AQUA);
                };
                if (t==tab) icon.editMeta(m->m.setEnchantmentGlintOverride(true));
                inventory.setItem(1+t.ordinal(),icon);
            }
            int i=0;
            for (var key:Setting.values()) if (key.tab==tab) {
                int slot=10+(i/7)*9+i%7;
                buttons.put(slot,key);
                var v=plugin.features.value(key);
                boolean yes=Boolean.TRUE.equals(v);
                Material icon=key.toggle() ? yes ? Material.LIME_DYE : Material.RED_DYE : Material.AMETHYST_SHARD;
                String action=key.toggle() ? "Нажми, чтобы переключить" : "ЛКМ + / ПКМ − "+Setting.number(key.step)+"  •  Shift ×5";
                inventory.setItem(slot,item(icon,key.label+": "+Setting.display(v),key.toggle() ? yes ? GREEN : RED : AQUA,
                        text(action,WHITE),text("Q — по умолчанию: "+Setting.display(key.initial),GRAY),text("/dabset "+key.key,DARK_GRAY)));
                i++;
            }
            inventory.setItem(27,item(Material.REPEATER,"Перечитать config.yml",YELLOW));
            inventory.setItem(31,item(Material.BOOK,"Изменения сохраняются сразу",AQUA,
                    text("Верхний ряд — разделы",WHITE),text("Точное значение: /dabset boost.height 5",GRAY)));
            inventory.setItem(35,item(Material.BARRIER,"Закрыть",RED));
        }
    }

    @EventHandler public void drag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
    }
    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Menu menu)) return;
        boolean blocked=event.isCancelled();
        event.setCancelled(true);
        if (blocked || !(event.getWhoClicked() instanceof Player p) || !p.hasPermission(ADMIN)) return;
        int slot=event.getRawSlot();
        var click=event.getClick();
        if (click!=ClickType.LEFT && click!=ClickType.RIGHT && click!=ClickType.SHIFT_LEFT
                && click!=ClickType.SHIFT_RIGHT && click!=ClickType.DROP) return;
        if (slot>=1 && slot<=Setting.Tab.values().length) {
            menu.tab=Setting.Tab.values()[slot-1]; menu.draw();
        } else if (slot==27) reload(p);
        else if (slot==35) Bukkit.getScheduler().runTask(plugin,()->{
            if (p.getOpenInventory().getTopInventory().getHolder(false)==menu) p.closeInventory();
        });
        else {
            var key=menu.buttons.get(slot);
            if (key==null) return;
            int delta=(event.isRightClick() ? -1 : 1)*(event.isShiftClick() ? 5 : 1);
            change(p,key,click==ClickType.DROP ? key.initial : key.adjust(plugin.features.value(key),delta));
        }
    }
    void close() {
        for (var p:Bukkit.getOnlinePlayers()) if (p.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) p.closeInventory();
    }
}
