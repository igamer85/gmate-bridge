package live.elitecraft.gmatebridge;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class SessionManager {
    public enum PromptType {
        LOGIN_PASSWORD, ADD_FRIEND, SEND_DM_TARGET, SEND_DM_TEXT,
        SEND_WORLD_CHAT, SEND_GUILD_CHAT, SEND_TEAM_CHAT, INVITE_TEAM, CREATE_GUILD_NAME, CREATE_GUILD_TAG, SEARCH_GUILD, JOIN_GUILD_ID
    }
    public static class PromptState {
        public final PromptType type;
        public final String extra;
        public PromptState(PromptType type, String extra) { this.type = type; this.extra = extra; }
    }
    public static class VcState {
        public String channel = "OFF";
        public boolean muted = false;
        public boolean speaking = false;
    }

    private final GMateBridgePlugin plugin;
    private final File file;
    private final Map<UUID, String> tokens = new ConcurrentHashMap<>();
    private final Map<UUID, String> usernames = new ConcurrentHashMap<>();
    private final Map<UUID, PromptState> prompts = new ConcurrentHashMap<>();
    private final Map<UUID, VcState> vcStates = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastChatMs = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> killsDelta = new ConcurrentHashMap<>();
    private final Map<UUID, Long> joinTimestamp = new ConcurrentHashMap<>();

    public SessionManager(GMateBridgePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "sessions.yml");
        load();
    }

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        if (!yml.isConfigurationSection("sessions")) return;
        for (String key : yml.getConfigurationSection("sessions").getKeys(false)) {
            try {
                UUID u = UUID.fromString(key);
                String t = yml.getString("sessions." + key + ".token", "");
                if (!t.isEmpty()) {
                    tokens.put(u, t);
                    usernames.put(u, yml.getString("sessions." + key + ".username", ""));
                }
            } catch (IllegalArgumentException ignored) {}
        }
    }

    public synchronized void save() {
        YamlConfiguration yml = new YamlConfiguration();
        tokens.forEach((u, t) -> {
            yml.set("sessions." + u + ".token", t);
            yml.set("sessions." + u + ".username", usernames.getOrDefault(u, ""));
        });
        try {
            if (!plugin.getDataFolder().exists()) plugin.getDataFolder().mkdirs();
            yml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save sessions.yml: " + e.getMessage());
        }
    }

    public String cleanUsername(Player p) {
        String n = p.getName(), pre = plugin.getConfig().getString("bedrock.username-prefix", ".");
        if (pre != null && !pre.isEmpty() && n.startsWith(pre) && n.length() > pre.length()) n = n.substring(pre.length());
        return n.replace(" ", "_");
    }

    public boolean isLoggedIn(UUID u) { return tokens.containsKey(u); }
    public String getToken(UUID u) { return tokens.get(u); }
    public String getUsername(Player p) { return usernames.getOrDefault(p.getUniqueId(), cleanUsername(p)); }
    public void setSession(UUID u, String t, String name) { tokens.put(u, t); usernames.put(u, name); save(); }
    public void logout(UUID u) { tokens.remove(u); usernames.remove(u); vcStates.remove(u); prompts.remove(u); save(); }
    public void setPrompt(UUID u, PromptType type, String extra) { prompts.put(u, new PromptState(type, extra)); }
    public PromptState consumePrompt(UUID u) { return prompts.remove(u); }
    public boolean hasPrompt(UUID u) { return prompts.containsKey(u); }
    public VcState getVcState(UUID u) { return vcStates.computeIfAbsent(u, k -> new VcState()); }

    public long checkChatCooldownMs(UUID u) {
        long cd = plugin.getConfig().getLong("chat.cooldown-ms", 1000L), now = System.currentTimeMillis();
        long prev = lastChatMs.getOrDefault(u, 0L);
        if (now - prev < cd) return cd - (now - prev);
        lastChatMs.put(u, now);
        return 0L;
    }

    public void recordJoin(UUID u) { joinTimestamp.put(u, System.currentTimeMillis()); }
    public void recordKill(UUID u) { killsDelta.merge(u, 1, Integer::sum); }
    public int drainKills(UUID u) { Integer v = killsDelta.remove(u); return v == null ? 0 : v; }
    public double drainPlaytimeMinutes(UUID u) {
    long now = System.currentTimeMillis();
    Long prev = joinTimestamp.put(u, now);
    return (prev == null || now <= prev) ? 0.0 : (now - prev) / 60000.0;
  }
  public double drainPlaytimeHours(UUID u) {
        long now = System.currentTimeMillis();
        Long prev = joinTimestamp.put(u, now);
        return (prev == null || now <= prev) ? 0.0 : (now - prev) / 3600000.0;
    }
    public void clearRuntime(UUID u) { prompts.remove(u); joinTimestamp.remove(u); }
}
