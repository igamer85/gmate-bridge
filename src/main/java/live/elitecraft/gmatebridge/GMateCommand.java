package live.elitecraft.gmatebridge;

import org.bukkit.ChatColor;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import java.util.Arrays;

public class GMateCommand implements CommandExecutor {
    private final GMateBridgePlugin plugin;
    public GMateCommand(GMateBridgePlugin plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length > 0 && "reload".equalsIgnoreCase(args[0])) {
            if (!sender.hasPermission("gmate.owner") && !sender.isOp()) {
                sender.sendMessage(ChatColor.RED + "[gMate] No permission.");
                return true;
            }
            plugin.reloadBridge(sender);
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage("[gMate-Bridge] Only players can open the GUI. Use /gmate reload from console.");
            return true;
        }
        if (args.length == 0) {
            if (plugin.isModUser(p.getUniqueId())) { p.sendMessage(ChatColor.AQUA + "[gMate] Mod active — use your native gMate Mod UI!"); return true; }
        plugin.gui().openEntry(p); return true;
        }

        switch (args[0].toLowerCase()) {
            case "login", "register" -> {
                if (args.length < 2) { p.sendMessage(ChatColor.YELLOW + "Usage: /gmate " + args[0] + " <password>"); return true; }
                plugin.doLogin(p, plugin.sessions().cleanUsername(p), args[1]);
            }
            case "logout" -> { plugin.sessions().logout(p.getUniqueId()); p.sendMessage(ChatColor.YELLOW + "[gMate] Logged out."); }
            case "link" -> {
                if (args.length < 2) { p.sendMessage(ChatColor.YELLOW + "Usage: /gmate link <code>"); return true; }
                plugin.linkMinecraftAccount(p, args[1]);
            }
            case "wc" -> {
                if (args.length < 2) plugin.showWorldChat(p);
                else plugin.sendWorldChat(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "gc" -> {
                if (args.length < 2) plugin.showGuildChat(p);
                else plugin.sendGuildChat(p, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
            }
            case "dm" -> {
                if (args.length < 3) { p.sendMessage(ChatColor.YELLOW + "Usage: /gmate dm <player> <message>"); return true; }
                plugin.sendDm(p, args[1], String.join(" ", Arrays.copyOfRange(args, 2, args.length)));
            }
            default -> { if (plugin.isModUser(p.getUniqueId())) p.sendMessage(ChatColor.AQUA + "[gMate] Mod active — use your native gMate Mod UI!"); else plugin.gui().openEntry(p); }
        }
        return true;
    }
}
