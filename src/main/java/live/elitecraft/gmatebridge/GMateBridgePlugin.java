package live.elitecraft.gmatebridge;

import com.google.gson.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public class GMateBridgePlugin extends JavaPlugin {
    private ApiClient api;
    private SessionManager sessions;
    private PrefixManager prefixes;
    public static final String API_URL = "https://api.elitecraft.live";
    private GuiManager gui;
    private CosmeticManager cosmetics;
  private EconomyHook economy;
    private final Set<UUID> modUsers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> uiPackUsers = ConcurrentHashMap.newKeySet();
    private final Map<String, List<String>> squads = new ConcurrentHashMap<>();
    private final Map<String, String> playerSquad = new ConcurrentHashMap<>();
    private final Map<String, List<String>> teamChats = new ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentLinkedQueue<JsonObject> smpChatQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private volatile boolean partner = false;
    private volatile String partnerServerName = "Free Non-Partner Mode";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.api = new ApiClient(API_URL,
                getConfig().getString("partner-api-key", ""));
        this.sessions = new SessionManager(this);
        this.prefixes = new PrefixManager(this);
        this.gui = new GuiManager(this);
        this.cosmetics = new CosmeticManager(this);
    this.economy = new EconomyHook(this);
    Bukkit.getOnlinePlayers().forEach(pl -> sessions.recordJoin(pl.getUniqueId()));

        if (getCommand("gmate") != null) getCommand("gmate").setExecutor(new GMateCommand(this));
        if (getCommand("vc") != null) getCommand("vc").setExecutor((sender, cmd, label, args) -> {
            if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
            String act = args.length == 0 ? "MUTE" : args[0].toUpperCase();
            sendVcCommand(p, act);
            return true;
        });
        Bukkit.getPluginManager().registerEvents(new BridgeListeners(this), this);
        getServer().getMessenger().registerIncomingPluginChannel(this, "gmate:hello", (ch, pl, data) -> modUsers.add(pl.getUniqueId()));
        getServer().getMessenger().registerIncomingPluginChannel(this, "gmate:cosmetic", (ch, pl, data) -> {
            String msg = readMcUtf(data);
            Bukkit.getScheduler().runTask(this, () -> cosmetics.applySync(pl, msg));
        });
        runHandshake(null);

        long preTicks = Math.max(15, getConfig().getLong("prefixes.refresh-seconds", 30)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> prefixes.refreshOnlinePrefixes(), 60L, preTicks);

        long teleTicks = Math.max(30, getConfig().getLong("telemetry.sync-seconds", 60)) * 20L;
        Bukkit.getScheduler().runTaskTimer(this, () -> pushTelemetryNow(null), 100L, teleTicks);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, this::flushSmpChat, 60L, 60L);
        getLogger().info("gMate-Bridge v1.0.02 enabled! Use /gmate & /vc in-game.");
    }

    @Override public void onDisable() { if (cosmetics != null) cosmetics.shutdown(); if (sessions != null) sessions.save(); }
    public ApiClient api() { return api; }
    public SessionManager sessions() { return sessions; }
    public PrefixManager prefixes() { return prefixes; }
    public GuiManager gui() { return gui; }
    public CosmeticManager cosmetics() { return cosmetics; }
    private static String readMcUtf(byte[] data) {
        if (data == null || data.length == 0) return "";
        int i = 0, len = 0, sh = 0;
        while (i < data.length) { byte b = data[i++]; len |= (b & 0x7F) << sh; if ((b & 0x80) == 0) break; sh += 7; }
        if (len > 0 && i + len <= data.length) return new String(data, i, len, java.nio.charset.StandardCharsets.UTF_8).trim();
        return new String(data, java.nio.charset.StandardCharsets.UTF_8).trim();
    }
    public boolean isModUser(UUID id) { return modUsers.contains(id); }
    public void clearModUser(UUID id) { modUsers.remove(id); uiPackUsers.remove(id); if (cosmetics != null) cosmetics.clearPlayer(id); }
    public void setUiPackLoaded(UUID id, boolean loaded) { if (loaded) uiPackUsers.add(id); else uiPackUsers.remove(id); }
    public boolean hasUiPack(Player p) { return false; }
    public boolean isModUserByName(String name) {
        if (name == null || name.isBlank()) return false;
        for (Player op : Bukkit.getOnlinePlayers()) {
            if (isModUser(op.getUniqueId()) && (op.getName().equalsIgnoreCase(name) || sessions.cleanUsername(op).equalsIgnoreCase(name))) return true;
        }
        return false;
    }
    public String coloredName(String name) {
        return isModUserByName(name) ? ("&b⚡ " + name) : ("&f" + name);
    }
    public boolean isPartner() { return partner; }
    public String getPartnerServerName() { return partnerServerName; }

    public void reloadBridge(CommandSender notify) {
        reloadConfig();
        api.updateConfig(API_URL,
                getConfig().getString("partner-api-key", ""));
        prefixes.reload();
        runHandshake(notify);
    }

    public void runHandshake(CommandSender notify) {
        api.get("/v1/bridge/handshake", null).thenAccept(res -> {
            this.partner = res.has("partner") && res.get("partner").getAsBoolean();
            this.partnerServerName = (partner && res.has("server") && res.get("server").isJsonObject())
                    ? res.getAsJsonObject("server").get("displayName").getAsString() : "Free Non-Partner Mode";
            String msg = partner
                    ? "[gMate-Bridge] Partner Verified: " + partnerServerName + " (All features UNLOCKED)"
                    : "[gMate-Bridge] Free Mode (Chat + Friends). Apply free Partner at https://elitecraft.live";
            getLogger().info(msg);
            if (notify != null) Bukkit.getScheduler().runTask(this, () -> notify.sendMessage(ChatColor.AQUA + msg));
            if (partner) Bukkit.getScheduler().runTask(this, () -> prefixes.refreshOnlinePrefixes());
        });
    }

    public void pushTelemetryNow(CommandSender notify) {
        if (!partner || !getConfig().getBoolean("telemetry.enabled", true)) {
            if (notify != null) notify.sendMessage(ChatColor.YELLOW + "[gMate] Telemetry requires Free Partner status.");
            return;
        }
        JsonObject body = new JsonObject();
        body.addProperty("onlinePlayers", Bukkit.getOnlinePlayers().size());
        body.addProperty("maxPlayers", Bukkit.getMaxPlayers());
        JsonArray stats = new JsonArray();
        for (Player p : Bukkit.getOnlinePlayers()) {
      int kills = sessions.drainKills(p.getUniqueId());
      double mins = sessions.drainPlaytimeMinutes(p.getUniqueId());
      String bal = economy != null ? economy.getBalanceDisplay(p) : "";
      if (kills > 0 || mins > 0.01 || !bal.isEmpty()) {
        JsonObject s = new JsonObject();
        s.addProperty("username", sessions.getUsername(p));
        s.addProperty("killsDelta", kills);
        s.addProperty("playtimeDeltaMinutes", Math.round(mins * 100.0) / 100.0);
        if (!bal.isEmpty()) s.addProperty("balanceDisplay", bal);
        stats.add(s);
      }
    }
        body.add("stats", stats);
        api.post("/v1/bridge/telemetry", body, null).thenAccept(res -> {
            if (notify != null) {
                boolean ok = res.has("ok") && res.get("ok").getAsBoolean();
                Bukkit.getScheduler().runTask(this, () -> notify.sendMessage(ok
                        ? ChatColor.GREEN + "[gMate] Telemetry synced!"
                        : ChatColor.RED + "[gMate] Telemetry error: " + res.get("error")));
            }
        });
    }

    public void doLogin(Player p, String username, String password) {
        JsonObject b = new JsonObject(); b.addProperty("username", username); b.addProperty("password", password);
        api.post("/v1/auth/login", b, null).thenAccept(res -> Bukkit.getScheduler().runTask(this, () -> {
            if (res.has("ok") && res.get("ok").getAsBoolean() && res.has("token")) {
                sessions.setSession(p.getUniqueId(), res.get("token").getAsString(), username);
                p.sendMessage(ChatColor.GREEN + "[gMate] Logged in as " + username + "!");
                gui.openMainMenu(p);
                prefixes.refreshOnlinePrefixes();
            } else {
                p.sendMessage(ChatColor.RED + "[gMate] Login failed: " + (res.has("error") ? res.get("error").getAsString() : "Error"));
            }
        }));
    }


    public List<String> getSquadMembers(Player p) {
        String me = sessions.cleanUsername(p);
        String sid = playerSquad.get(me.toLowerCase());
        if (sid == null) return List.of(me);
        return squads.getOrDefault(sid, List.of(me));
    }
    public boolean isInSquad(Player p) { return playerSquad.containsKey(sessions.cleanUsername(p).toLowerCase()); }
    public void inviteToSquad(Player leader, String targetName) {
        String cleanTarget = targetName == null ? "" : targetName.trim();
        Player onlineTarget = Bukkit.getPlayerExact(cleanTarget);
        if (onlineTarget == null || !onlineTarget.isOnline()) {
            leader.sendMessage(ChatColor.RED + "[gMate] " + cleanTarget + " is offline. Team invites only work for online players (DMs & friend requests still work).");
            return;
        }
        final String finalTarget = sessions.cleanUsername(onlineTarget);
        String me = sessions.cleanUsername(leader);
        String sid = playerSquad.computeIfAbsent(me.toLowerCase(), k -> {
            String id = "sq_" + me.toLowerCase();
            squads.put(id, new ArrayList<>(List.of(me)));
            return id;
        });
        List<String> mem = squads.computeIfAbsent(sid, k -> new ArrayList<>(List.of(me)));
        if (mem.size() >= 4) { leader.sendMessage(ChatColor.RED + "[gMate] Squad is full (max 4)."); return; }
        if (mem.stream().noneMatch(n -> n.equalsIgnoreCase(finalTarget))) mem.add(finalTarget);
        playerSquad.put(finalTarget.toLowerCase(), sid);
        leader.sendMessage(ChatColor.GREEN + "[gMate] Added " + finalTarget + " to your Team!");
    }
    public void leaveSquad(Player p) {
        String me = sessions.cleanUsername(p);
        String sid = playerSquad.remove(me.toLowerCase());
        if (sid != null && squads.containsKey(sid)) {
            List<String> mem = squads.get(sid);
            mem.removeIf(n -> n.equalsIgnoreCase(me));
            if (mem.isEmpty()) { squads.remove(sid); teamChats.remove(sid); }
        }
    }
    public List<String> getTeamChat(Player p) {
        String sid = playerSquad.get(sessions.cleanUsername(p).toLowerCase());
        return sid == null ? List.of() : teamChats.getOrDefault(sid, List.of());
    }
    public void sendTeamChat(Player p, String text) {
        String me = sessions.cleanUsername(p);
        String sid = playerSquad.computeIfAbsent(me.toLowerCase(), k -> {
            String id = "sq_" + me.toLowerCase();
            squads.put(id, new ArrayList<>(List.of(me)));
            return id;
        });
        List<String> list = teamChats.computeIfAbsent(sid, k -> Collections.synchronizedList(new ArrayList<>()));
        list.add(coloredName(me) + "&7: &f" + text);
        if (list.size() > 36) list.remove(0);
        Bukkit.getScheduler().runTask(this, () -> gui.openChatViewer(p, "TEAM", ""));
    }

    public void showWorldChat(Player p) { gui.openChatViewer(p, "WORLD", ""); }
    private void unusedWorld(Player p) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        api.get("/v1/bridge/world-chat", token).thenAccept(res -> {
            if (!res.has("ok") || !res.get("ok").getAsBoolean()) { p.sendMessage(ChatColor.RED + "[gMate] Error: " + res.get("error")); return; }
            p.sendMessage(ChatColor.AQUA + "=== gMate World Chat ===");
            JsonArray arr = res.getAsJsonArray("messages");
            if (arr.isEmpty()) { p.sendMessage(ChatColor.GRAY + "No recent messages."); return; }
            for (JsonElement el : arr) {
                JsonObject m = el.getAsJsonObject();
                String tag = m.has("guildTag") && !m.get("guildTag").getAsString().isEmpty() ? ChatColor.GOLD + "[" + m.get("guildTag").getAsString() + "] " : "";
                p.sendMessage(tag + ChatColor.WHITE + m.get("sender").getAsString() + ChatColor.GRAY + ": " + ChatColor.WHITE + m.get("text").getAsString());
            }
        });
    }

    public void sendWorldChat(Player p, String text) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        if (sessions.checkChatCooldownMs(p.getUniqueId()) > 0) { p.sendMessage(ChatColor.YELLOW + "[gMate] Wait 1s between messages."); return; }
        JsonObject b = new JsonObject(); b.addProperty("text", text);
        api.post("/v1/bridge/world-chat", b, token).thenAccept(res -> Bukkit.getScheduler().runTask(this, () -> {
            if (res.has("ok") && res.get("ok").getAsBoolean()) gui.openChatViewer(p, "WORLD", "");
            else p.sendMessage(ChatColor.RED + "[gMate] " + res.get("error"));
        }));
    }

    public void showGuildChat(Player p) { gui.openChatViewer(p, "GUILD", ""); }
    private void unusedGuild(Player p) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        api.get("/v1/chat/guild", token).thenAccept(res -> {
            if (!res.has("ok") || !res.get("ok").getAsBoolean()) { p.sendMessage(ChatColor.RED + "[gMate] Error: " + res.get("error")); return; }
            p.sendMessage(ChatColor.GOLD + "=== gMate Guild Chat ===");
            JsonArray arr = res.getAsJsonArray("messages");
            if (arr.isEmpty()) { p.sendMessage(ChatColor.GRAY + "No recent guild messages."); return; }
            for (JsonElement el : arr) {
                JsonObject m = el.getAsJsonObject();
                String s = m.has("sender_name") ? m.get("sender_name").getAsString() : (m.has("sender") ? m.get("sender").getAsString() : "Member");
                String t = m.has("body") ? m.get("body").getAsString() : (m.has("text") ? m.get("text").getAsString() : "");
                p.sendMessage(ChatColor.YELLOW + s + ChatColor.GRAY + ": " + ChatColor.WHITE + t);
            }
        });
    }

    public void sendGuildChat(Player p, String text) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        if (sessions.checkChatCooldownMs(p.getUniqueId()) > 0) { p.sendMessage(ChatColor.YELLOW + "[gMate] Wait 1s between messages."); return; }
        JsonObject b = new JsonObject(); b.addProperty("text", text);
        api.post("/v1/chat/guild", b, token).thenAccept(res -> Bukkit.getScheduler().runTask(this, () -> {
            if (res.has("ok") && res.get("ok").getAsBoolean()) gui.openChatViewer(p, "GUILD", "");
            else p.sendMessage(ChatColor.RED + "[gMate] " + res.get("error"));
        }));
    }

    public void showDmHistory(Player p, String peer) { gui.openChatViewer(p, "DM", peer); }
    private void unusedDm(Player p, String peer) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        api.get("/v1/chat/dm?peer=" + ApiClient.enc(peer), token).thenAccept(res -> {
            if (!res.has("ok") || !res.get("ok").getAsBoolean()) { p.sendMessage(ChatColor.RED + "[gMate] Error: " + res.get("error")); return; }
            p.sendMessage(ChatColor.LIGHT_PURPLE + "=== DM with " + peer + " ===");
            JsonArray arr = res.getAsJsonArray("messages");
            if (arr.isEmpty()) { p.sendMessage(ChatColor.GRAY + "No messages yet."); return; }
            for (JsonElement el : arr) {
                JsonObject m = el.getAsJsonObject();
                String s = m.has("sender_name") ? m.get("sender_name").getAsString() : (m.has("sender") ? m.get("sender").getAsString() : "User");
                String t = m.has("body") ? m.get("body").getAsString() : (m.has("text") ? m.get("text").getAsString() : "");
                p.sendMessage(ChatColor.LIGHT_PURPLE + s + ChatColor.GRAY + ": " + ChatColor.WHITE + t);
            }
        });
    }

    public void sendDm(Player p, String peer, String text) {
        String token = sessions.getToken(p.getUniqueId());
        if (token == null) { gui.openAuthMenu(p); return; }
        if (sessions.checkChatCooldownMs(p.getUniqueId()) > 0) { p.sendMessage(ChatColor.YELLOW + "[gMate] Wait 1s between messages."); return; }
        JsonObject b = new JsonObject(); b.addProperty("peer", peer); b.addProperty("text", text);
        api.post("/v1/chat/dm", b, token).thenAccept(res -> Bukkit.getScheduler().runTask(this, () -> {
            if (res.has("ok") && res.get("ok").getAsBoolean()) gui.openChatViewer(p, "DM", peer);
            else p.sendMessage(ChatColor.RED + "[gMate] DM failed: " + res.get("error"));
        }));
    }

    public void queueSmpChat(Player p, String text) {
        if (p == null || text == null || text.isBlank() || smpChatQueue.size() > 200) return;
        JsonObject o = new JsonObject();
        o.addProperty("sender", sessions.cleanUsername(p));
        o.addProperty("guildTag", prefixes.getTag(p));
        o.addProperty("text", text.trim());
        o.addProperty("ts", System.currentTimeMillis());
        smpChatQueue.add(o);
    }

    private void flushSmpChat() {
        if (smpChatQueue.isEmpty()) return;
        JsonArray arr = new JsonArray();
        JsonObject item;
        while (arr.size() < 25 && (item = smpChatQueue.poll()) != null) arr.add(item);
        if (arr.size() == 0) return;
        JsonObject body = new JsonObject();
        body.add("messages", arr);
        api.post("/v1/bridge/smp-chat", body, null);
    }

    public void linkMinecraftAccount(Player p, String code) {
        String cleanName = sessions.cleanUsername(p);
        String platform = !p.getName().equals(cleanName) || p.getUniqueId().version() != 4 ? "BEDROCK" : "JAVA";
        JsonObject b = new JsonObject();
        b.addProperty("code", code.trim().toUpperCase());
        b.addProperty("mcUuid", p.getUniqueId().toString());
        b.addProperty("mcUsername", cleanName);
        b.addProperty("platform", platform);
        api.post("/v1/link/complete", b, null).thenAccept(r -> Bukkit.getScheduler().runTask(this, () -> {
            if (r.has("ok") && r.get("ok").getAsBoolean()) {
                p.sendMessage(ChatColor.GREEN + "[gMate] Linked " + cleanName + " (" + platform + ") to your Companion App!");
            } else {
                p.sendMessage(ChatColor.RED + "[gMate] Link failed: " + (r.has("error") ? r.get("error").getAsString() : "Invalid code"));
            }
        }));
    }

    public void sendVcCommand(Player p, String action) {
        JsonObject b = new JsonObject();
        b.addProperty("mcUuid", p.getUniqueId().toString());
        b.addProperty("action", action);
        api.post("/v1/bridge/vc-cmd", b, null).thenAccept(r -> Bukkit.getScheduler().runTask(this, () -> {
            if (r.has("ok") && r.get("ok").getAsBoolean()) {
                p.sendMessage(ChatColor.AQUA + "[gMate VC] Sent " + action + " to your Companion App.");
            } else {
                p.sendMessage(ChatColor.RED + "[gMate VC] " + (r.has("error") ? r.get("error").getAsString() : "Link account & start VC in Companion App first."));
            }
        }));
    }
}
