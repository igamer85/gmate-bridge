package live.elitecraft.gmatebridge;

import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;

public class BridgeListeners implements Listener {
    private final GMateBridgePlugin plugin;
    public BridgeListeners(GMateBridgePlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.sessions().recordJoin(p.getUniqueId());
        if (plugin.prefixes().isEnabled()) {
            plugin.prefixes().applyToPlayer(p);
            Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.prefixes().refreshOnlinePrefixes(), 40L);
        }
    }


    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent e) {
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            plugin.setUiPackLoaded(e.getPlayer().getUniqueId(), true);
        } else if (e.getStatus() == PlayerResourcePackStatusEvent.Status.DECLINED
                || e.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) {
            plugin.setUiPackLoaded(e.getPlayer().getUniqueId(), false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.sessions().clearRuntime(e.getPlayer().getUniqueId());
        plugin.clearModUser(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        if (e.getEntity().getKiller() != null) plugin.sessions().recordKill(e.getEntity().getKiller().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        if (plugin.sessions().hasPrompt(p.getUniqueId())) {
            e.setCancelled(true);
            SessionManager.PromptState st = plugin.sessions().consumePrompt(p.getUniqueId());
            String input = e.getMessage().trim();
            if ("cancel".equalsIgnoreCase(input)) { p.sendMessage(ChatColor.YELLOW + "[gMate] Cancelled."); return; }
            handlePrompt(p, st, input);
            return;
        }
        plugin.queueSmpChat(p, e.getMessage());
        if (plugin.prefixes().isEnabled()) {
            String tag = plugin.prefixes().getTag(p);
            if (!tag.isEmpty()) {
                String pre = plugin.prefixes().formatPrefix(tag);
                if (!e.getFormat().startsWith(pre)) e.setFormat(pre + e.getFormat());
            }
        }
    }

    private void handlePrompt(Player p, SessionManager.PromptState st, String in) {
        String token = plugin.sessions().getToken(p.getUniqueId());
        switch (st.type) {
            case LOGIN_PASSWORD -> plugin.doLogin(p, plugin.sessions().cleanUsername(p), in);
            case ADD_FRIEND -> {
                JsonObject b = new JsonObject(); b.addProperty("username", in);
                plugin.api().post("/v1/friends/request", b, token).thenAccept(r -> p.sendMessage(
                        r.has("ok") && r.get("ok").getAsBoolean()
                                ? ChatColor.GREEN + "[gMate] Friend request sent to " + in + "!"
                                : ChatColor.RED + "[gMate] Error: " + r.get("error")));
            }
            case SEND_DM_TARGET -> {
                plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.SEND_DM_TEXT, in);
                p.sendMessage(ChatColor.AQUA + "[gMate] Type DM for " + in + " (or 'cancel'):");
            }
            case SEND_DM_TEXT -> plugin.sendDm(p, st.extra, in);
            case SEND_WORLD_CHAT -> plugin.sendWorldChat(p, in);
            case SEND_GUILD_CHAT -> plugin.sendGuildChat(p, in);
            case SEND_TEAM_CHAT -> plugin.sendTeamChat(p, in);
            case INVITE_TEAM -> Bukkit.getScheduler().runTask(plugin, () -> {
                plugin.inviteToSquad(p, in);
                plugin.gui().openTeamMenu(p);
            });
            case CREATE_GUILD_NAME -> {
                plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.CREATE_GUILD_TAG, in);
                p.sendMessage(ChatColor.GOLD + "[gMate] Now type Guild [TAG] (2-5 chars, or 'cancel'):");
            }
            case CREATE_GUILD_TAG -> {
                JsonObject b = new JsonObject(); b.addProperty("name", st.extra); b.addProperty("tag", in.toUpperCase());
                plugin.api().post("/v1/guilds/create", b, token).thenAccept(r -> {
                    if (r.has("ok") && r.get("ok").getAsBoolean()) {
                        p.sendMessage(ChatColor.GREEN + "[gMate] Guild [" + in.toUpperCase() + "] created!");
                        plugin.prefixes().refreshOnlinePrefixes();
                    } else p.sendMessage(ChatColor.RED + "[gMate] Failed: " + r.get("error"));
                });
            }
            case JOIN_GUILD_ID -> {
                JsonObject b = new JsonObject();
                b.addProperty("guildId", in.trim());
                plugin.api().post("/v1/guilds/join", b, token).thenAccept(r -> {
                    boolean ok = r.has("ok") && r.get("ok").getAsBoolean();
                    String stRes = r.has("status") ? r.get("status").getAsString() : "SENT";
                    if (ok) {
                        p.sendMessage(ChatColor.GREEN + "[gMate] Guild join status: " + stRes);
                        plugin.prefixes().refreshOnlinePrefixes();
                    } else {
                        p.sendMessage(ChatColor.RED + "[gMate] Join failed: " + (r.has("error") ? r.get("error").getAsString() : "Unable to join"));
                    }
                });
            }
            case SEARCH_GUILD -> plugin.api().get("/v1/guilds/search?q=" + ApiClient.enc(in), token).thenAccept(r -> {
                if (!r.has("ok") || !r.get("ok").getAsBoolean()) { p.sendMessage(ChatColor.RED + "[gMate] Search failed."); return; }
                JsonArray arr = r.getAsJsonArray("guilds");
                p.sendMessage(ChatColor.GOLD + "--- Guild Search: " + in + " ---");
                if (arr.isEmpty()) { p.sendMessage(ChatColor.GRAY + "No guilds found."); return; }
                for (JsonElement el : arr) {
                    JsonObject g = el.getAsJsonObject();
                    p.sendMessage(ChatColor.YELLOW + "[" + g.get("tag").getAsString() + "] " + ChatColor.WHITE
                            + g.get("name").getAsString() + ChatColor.GRAY + " (" + g.get("member_count").getAsInt() + "/15)");
                }
            });
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (!(e.getInventory().getHolder() instanceof GuiManager.GuiHolder h)) return;
        e.setCancelled(true);
        if (e.getCurrentItem() == null) return;
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= e.getInventory().getSize()) return;

        switch (h.type) {
            case AUTH -> {
                if (slot == 11) {
                    p.closeInventory();
                    plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.LOGIN_PASSWORD, "");
                    p.sendMessage(ChatColor.AQUA + "[gMate] Type your password privately in chat (or 'cancel'):");
                } else if (slot == 15) p.closeInventory();
            }
            case MAIN -> {
                if (slot == 10) plugin.gui().openFriendsMenu(p);
                else if (slot == 11) plugin.gui().openChatMenu(p);
                else if (slot == 12) plugin.gui().openTeamMenu(p);
                else if (slot == 13) plugin.gui().openStyleMenu(p);
                else if (slot == 14) plugin.gui().openGuildsMenu(p);
                else if (slot == 15) plugin.gui().openVcMenu(p);
                else if (slot == 16 && (p.hasPermission("gmate.owner") || p.isOp())) plugin.gui().openOwnerMenu(p);
                else if (slot == 22) { plugin.sessions().logout(p.getUniqueId()); p.closeInventory(); p.sendMessage(ChatColor.YELLOW + "[gMate] Logged out."); }
            }
            case TEAM -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                if (slot == 15) {
                    p.closeInventory();
                    plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.INVITE_TEAM, "");
                    p.sendMessage(ChatColor.GREEN + "[gMate] Type player username to invite to Team (or 'cancel'):");
                } else if (slot == 16) plugin.gui().openChatViewer(p, "TEAM", "");
                else if (slot == 21) { plugin.leaveSquad(p); plugin.gui().openMainMenu(p); }
            }
            case FRIENDS -> {
                if (slot == 49) { plugin.gui().openMainMenu(p); return; }
                if (slot == 47) { p.closeInventory(); plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.ADD_FRIEND, ""); p.sendMessage(ChatColor.GREEN + "[gMate] Type username to add (or 'cancel'):"); return; }
                if (slot == 51) { p.closeInventory(); plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.SEND_DM_TARGET, ""); p.sendMessage(ChatColor.AQUA + "[gMate] Type username for DM (or 'cancel'):"); return; }
                for (String m : h.slotMeta) {
                    String[] parts = m.split(":", 4);
                    if (parts.length >= 3 && Integer.parseInt(parts[1]) == slot) {
                        if ("FRIEND".equals(parts[0])) {
                            if (e.getClick() == ClickType.RIGHT) plugin.showDmHistory(p, parts[2]);
                            else { p.closeInventory(); plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.SEND_DM_TEXT, parts[2]); p.sendMessage(ChatColor.AQUA + "[gMate] Type DM for " + parts[2] + " (or 'cancel'):"); }
                        } else if ("REQ".equals(parts[0]) && parts.length == 4) {
                            boolean acc = e.getClick() != ClickType.RIGHT;
                            JsonObject b = new JsonObject(); b.addProperty("requestId", parts[2]); b.addProperty("accept", acc);
                            plugin.api().post("/v1/friends/respond", b, plugin.sessions().getToken(p.getUniqueId())).thenAccept(r -> {
                                p.sendMessage((acc ? ChatColor.GREEN + "[gMate] Accepted " : ChatColor.YELLOW + "[gMate] Declined ") + parts[3]);
                                Bukkit.getScheduler().runTask(plugin, () -> plugin.gui().openFriendsMenu(p));
                            });
                        }
                        break;
                    }
                }
            }
            case CHAT -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                if (slot == 10) plugin.gui().openChatViewer(p, "WORLD", "");
                else if (slot == 12) plugin.gui().openChatViewer(p, "TEAM", "");
                else if (slot == 14) plugin.gui().openChatViewer(p, "GUILD", "");
                else if (slot == 16) { p.closeInventory(); plugin.sessions().setPrompt(p.getUniqueId(), SessionManager.PromptType.SEND_DM_TARGET, ""); p.sendMessage(ChatColor.AQUA + "[gMate] Type username for DM (or 'cancel'):"); }
            }
            case CHAT_VIEW -> {
                String[] parts = h.extra.split(":", 2);
                String ch = parts.length > 0 ? parts[0] : "WORLD";
                String peer = parts.length > 1 ? parts[1] : "";
                if (slot == 45) { plugin.gui().openChatBook(p, ch, peer); return; }
                if (slot == 49) { plugin.gui().openChatMenu(p); return; }
                if (slot == 51) { plugin.gui().openChatViewer(p, ch, peer); return; }
                if (slot == 47) {
                    p.closeInventory();
                    SessionManager.PromptType pt = switch (ch) {
                        case "TEAM" -> SessionManager.PromptType.SEND_TEAM_CHAT;
                        case "GUILD" -> SessionManager.PromptType.SEND_GUILD_CHAT;
                        case "DM" -> SessionManager.PromptType.SEND_DM_TEXT;
                        default -> SessionManager.PromptType.SEND_WORLD_CHAT;
                    };
                    plugin.sessions().setPrompt(p.getUniqueId(), pt, peer);
                    p.sendMessage(ChatColor.AQUA + "[gMate] Type " + ch + " message (or 'cancel'):");
                }
            }
            case STYLE -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                String em = switch (slot) { case 1 -> "emote_hiii"; case 2 -> "emote_namaste"; case 3 -> "emote_salute"; case 5 -> "emote_clap"; case 6 -> "emote_victory"; default -> ""; };
                if (!em.isEmpty()) { p.closeInventory(); plugin.cosmetics().playEmote(p, em); return; }
                String hat = switch (slot) { case 10 -> "hat_crown"; case 11 -> "hat_wizard"; case 12 -> "hat_halo"; default -> ""; };
                if (!hat.isEmpty()) { String cur = plugin.cosmetics().getHat(p.getUniqueId()); plugin.cosmetics().setHat(p, hat.equals(cur) ? "" : hat); plugin.gui().openStyleMenu(p); return; }
                String cape = switch (slot) { case 14 -> "cape_obsidian"; case 15 -> "cape_solar"; default -> ""; };
                if (!cape.isEmpty()) { String cur = plugin.cosmetics().getCape(p.getUniqueId()); plugin.cosmetics().setCape(p, cape.equals(cur) ? "" : cape); plugin.gui().openStyleMenu(p); }
            }
            case GUILDS -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                String name = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName());
                if (name.contains("Create Guild")) { plugin.gui().openAnvilInput(p, SessionManager.PromptType.CREATE_GUILD_NAME, "", "Guild Name", "Enter new Guild Name"); }
                else if (name.contains("Join Guild")) { plugin.gui().openAnvilInput(p, SessionManager.PromptType.JOIN_GUILD_ID, "", "Guild ID", "Enter Guild ID to join"); }
                else if (name.contains("Search")) { plugin.gui().openAnvilInput(p, SessionManager.PromptType.SEARCH_GUILD, "", "Search Guild", "Enter Guild name or tag"); }
                else if (name.contains("Guild Chat")) plugin.gui().openChatViewer(p, "GUILD", "");
                else if (name.contains("Leave Guild")) {
                    p.closeInventory();
                    JsonObject b = new JsonObject(); b.addProperty("action", "LEAVE");
                    plugin.api().post("/v1/guilds/manage", b, plugin.sessions().getToken(p.getUniqueId())).thenAccept(r -> {
                        p.sendMessage(ChatColor.YELLOW + "[gMate] Left guild."); plugin.prefixes().refreshOnlinePrefixes();
                    });
                }
            }
            case VC -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                SessionManager.VcState vc = plugin.sessions().getVcState(p.getUniqueId());
                if (slot == 10) { vc.channel = "TEAM"; plugin.gui().openVcMenu(p); }
                else if (slot == 11) { vc.channel = "GUILD"; plugin.gui().openVcMenu(p); }
                else if (slot == 12) { vc.channel = "OFF"; plugin.gui().openVcMenu(p); }
                else if (slot == 14) { vc.muted = !vc.muted; plugin.gui().openVcMenu(p); }
                else if (slot == 15) plugin.gui().openTeamMenu(p);
                else if (slot == 16) {
                    p.closeInventory();
                    p.sendMessage(ChatColor.LIGHT_PURPLE + "[gMate VC] " + ChatColor.WHITE + "Channel: " + vc.channel
                            + " | Open " + ChatColor.AQUA + "https://lobby.elitecraft.live" + ChatColor.WHITE + " for live audio.");
                }
            }
            case OWNER -> {
                if (slot == 22) { plugin.gui().openMainMenu(p); return; }
                if (slot == 12) { plugin.prefixes().setEnabled(!plugin.prefixes().isEnabled()); plugin.gui().openOwnerMenu(p); }
                else if (slot == 14) { p.closeInventory(); plugin.pushTelemetryNow(p); }
                else if (slot == 16) { p.closeInventory(); plugin.reloadBridge(p); }
            }
        }
    }

    @EventHandler
    public void onAnvilClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getInventory().getType() != InventoryType.ANVIL) return;
        if (!plugin.sessions().hasPrompt(p.getUniqueId())) return;
        e.setCancelled(true);
        if (e.getRawSlot() != 2) return;
        String renamed = "";
        if (e.getInventory() instanceof org.bukkit.inventory.AnvilInventory ai) {
            @SuppressWarnings("removal")
            String rawText = ai.getRenameText();
            if (rawText != null) renamed = rawText.trim();
        } else if (e.getCurrentItem() != null && e.getCurrentItem().hasItemMeta()) {
            renamed = ChatColor.stripColor(e.getCurrentItem().getItemMeta().getDisplayName()).trim();
        }
        SessionManager.PromptState st = plugin.sessions().consumePrompt(p.getUniqueId());
        p.closeInventory();
        if (renamed.isEmpty() || "cancel".equalsIgnoreCase(renamed)) {
            p.sendMessage(ChatColor.YELLOW + "[gMate] Cancelled.");
            return;
        }
        handlePrompt(p, st, renamed);
    }
}
