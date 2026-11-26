package live.elitecraft.gmatebridge;

import java.lang.reflect.Method;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

public class EconomyHook {
  private static final String[] DEFAULT_PAPI = {
    "%vault_eco_balance_formatted%", "%essentials_balance_formatted%",
    "%cmi_user_balance_formatted%", "%coinsengine_balance_formatted_coins%",
    "%playerpoints_points_formatted%", "%economyshopgui_balance%"
  };
  private final GMateBridgePlugin plugin;

  public EconomyHook(GMateBridgePlugin plugin) { this.plugin = plugin; }

  public String getBalanceDisplay(Player p) {
    if (p == null) return "";
    String custom = plugin.getConfig().getString("economy.placeholder", "").trim();
    if (!custom.isEmpty()) {
      String c = tryPapi(p, new String[]{custom});
      if (!c.isEmpty()) return c;
    }
    String v = tryVault(p);
    if (!v.isEmpty()) return v;
    return tryPapi(p, DEFAULT_PAPI);
  }

  private String tryVault(Player p) {
    try {
      Class<?> cls = Class.forName("net.milkbowl.vault.economy.Economy");
      RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(cls);
      if (rsp == null || rsp.getProvider() == null) return "";
      Object econ = rsp.getProvider();
      double bal = ((Number) cls.getMethod("getBalance", OfflinePlayer.class).invoke(econ, p)).doubleValue();
      try {
        return clean(String.valueOf(cls.getMethod("format", double.class).invoke(econ, bal)));
      } catch (Throwable ignored) {
        return String.format(Locale.US, "%.2f", bal);
      }
    } catch (Throwable ignored) { return ""; }
  }

  private String tryPapi(Player p, String[] tags) {
    try {
      if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return "";
      Method set = Class.forName("me.clip.placeholderapi.PlaceholderAPI")
        .getMethod("setPlaceholders", OfflinePlayer.class, String.class);
      for (String tag : tags) {
        String out = clean(String.valueOf(set.invoke(null, p, tag)));
        if (!out.isEmpty() && !out.contains("%") && !"null".equalsIgnoreCase(out)) return out;
      }
    } catch (Throwable ignored) {}
    return "";
  }

  private static String clean(String raw) {
    if (raw == null) return "";
    String s = ChatColor.stripColor(raw).trim();
    return s.length() > 32 ? s.substring(0, 32) : s;
  }
}
