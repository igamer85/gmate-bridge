package live.elitecraft.gmatebridge;

import com.google.gson.*;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PrefixManager {
    private final GMateBridgePlugin plugin;
    private final Map<String, String> tagsByLowerName = new ConcurrentHashMap<>();
    private boolean enabled;

    public PrefixManager(GMateBridgePlugin plugin) {
        this.plugin = plugin;
        this.enabled = plugin.getConfig().getBoolean("prefixes.enabled", true);
    }

    public boolean isEnabled() { return enabled && plugin.isPartner(); }
    public void reload() { this.enabled = plugin.getConfig().getBoolean("prefixes.enabled", true); }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        plugin.getConfig().set("prefixes.enabled", enabled);
        plugin.saveConfig();
        Bukkit.getOnlinePlayers().forEach(this::applyToPlayer);
    }

    public String getTag(Player p) {
        if (!isEnabled()) return "";
        return tagsByLowerName.getOrDefault(plugin.sessions().getUsername(p).toLowerCase(), "");
    }

    public String formatPrefix(String tag) {
        if (tag == null || tag.isEmpty()) return "";
        String fmt = plugin.getConfig().getString("prefixes.format", "&6[%tag%] &r");
        return ChatColor.translateAlternateColorCodes('&', fmt.replace("%tag%", tag));
    }

    public void applyToPlayer(Player p) {
        String display = formatPrefix(getTag(p)) + p.getName();
        p.setPlayerListName(display);
        p.setDisplayName(display);
    }

    public void refreshOnlinePrefixes() {
        if (!isEnabled()) return;
        JsonArray arr = new JsonArray();
        for (Player p : Bukkit.getOnlinePlayers()) arr.add(plugin.sessions().getUsername(p));
        if (arr.isEmpty()) return;
        JsonObject body = new JsonObject();
        body.add("usernames", arr);

        plugin.api().post("/v1/bridge/prefixes", body, null).thenAccept(res -> {
            if (!res.has("ok") || !res.get("ok").getAsBoolean() || !res.has("prefixes")) return;
            for (Map.Entry<String, JsonElement> e : res.getAsJsonObject("prefixes").entrySet()) {
                if (e.getValue() != null && !e.getValue().isJsonNull()) {
                    tagsByLowerName.put(e.getKey().toLowerCase(), e.getValue().getAsString());
                }
            }
            Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::applyToPlayer));
        });
    }
}
