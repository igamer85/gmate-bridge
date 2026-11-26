package live.elitecraft.gmatebridge;

import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import java.util.*;

public class GuiManager {
    public enum MenuType { AUTH, MAIN, FRIENDS, CHAT, CHAT_VIEW, TEAM, GUILDS, VC, OWNER, STYLE }

    public static class GuiHolder implements InventoryHolder {
        public final MenuType type;
        public final String extra;
        public final List<String> slotMeta = new ArrayList<>();
        public GuiHolder(MenuType type) { this(type, ""); }
        public GuiHolder(MenuType type, String extra) { this.type = type; this.extra = extra == null ? "" : extra; }
        @Override public Inventory getInventory() { return null; }
    }

    private final GMateBridgePlugin plugin;
    private final Map<UUID, List<String>> lastChatLines = new java.util.concurrent.ConcurrentHashMap<>();
    public GuiManager(GMateBridgePlugin plugin) { this.plugin = plugin; }

    public ItemStack item(Material mat, String name, String... loreLines) {
        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', name));
            if (loreLines.length > 0) {
                List<String> lore = new ArrayList<>();
                for (String l : loreLines) lore.add(ChatColor.translateAlternateColorCodes('&', l));
                meta.setLore(lore);
            }
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private Inventory obsidianInv(Player p, GuiHolder holder, int size, String title) {
        String finalTitle = plugin.hasUiPack(p)
                ? (ChatColor.WHITE + "\uE001" + (size >= 54 ? "\uE011" : "\uE010") + "\uE002" + title)
                : title;
        return Bukkit.createInventory(holder, size, finalTitle);
    }

    private void fillObsidian(Inventory inv, Player p) {
        if (plugin.hasUiPack(p)) return; // Pack PNG already draws clean Solid Obsidian Glass
        fillObsidian(inv);
    }

    // Solid Non-Transparent Obsidian Glass frame
    private void fillObsidian(Inventory inv) {
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack rim = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        int sz = inv.getSize();
        for (int i = 0; i < sz; i++) {
            if (inv.getItem(i) == null) {
                boolean topOrBot = (i < 9 || i >= sz - 9);
                inv.setItem(i, topOrBot ? rim : dark);
            }
        }
    }

    public void openEntry(Player p) {
        if (!plugin.sessions().isLoggedIn(p.getUniqueId())) openAuthMenu(p);
        else openMainMenu(p);
    }

    public void openAuthMenu(Player p) {
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.AUTH), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.GOLD + "gMate Login");
        inv.setItem(11, item(Material.LIME_CONCRETE, "&a&lLogin / Register",
                "&7Account: &f" + plugin.sessions().cleanUsername(p),
                "&7Tap to enter password privately."));
        inv.setItem(13, item(Material.BOOK, "&b&lgMate Ecosystem",
                "&7- Friends, Requests & DMs",
                "&7- World, Team & Guild Chat (In-GUI)",
                "&7- Syncs with &blobby.elitecraft.live"));
        inv.setItem(15, item(Material.RED_CONCRETE, "&c&lClose", "&7Close menu"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openMainMenu(Player p) {
        boolean partner = plugin.isPartner();
        String title = ChatColor.DARK_GRAY + "▪ " + ChatColor.GOLD + "gMate Hub " + (partner ? ChatColor.GREEN + "[PARTNER]" : ChatColor.GRAY + "[FREE]");
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.MAIN), 27, title);

        inv.setItem(10, item(Material.PLAYER_HEAD, "&a&lFriends & DMs", "&7Friends, requests & DMs"));
        inv.setItem(11, item(Material.WRITABLE_BOOK, "&b&lChats (WC / TC / GC)", "&7Read & send inside GUI"));
        inv.setItem(12, item(Material.IRON_SWORD, "&e&lTeam / Squad", "&7Members, HP, Mic & Team Chat"));
        inv.setItem(13, item(Material.NETHER_STAR, "&d&lStyle & Emotes", "&73D Hats, Capes & Emotes", "&7Visible to ALL players!"));
        inv.setItem(14, item(partner ? Material.SHIELD : Material.IRON_BARS,
                partner ? "&6&lGuilds & [TAG]" : "&c&lGuilds (Partner)",
                partner ? "&7Create/join guilds (max 15)" : "&7Free Partner Program required"));
        inv.setItem(15, item(partner ? Material.NOTE_BLOCK : Material.IRON_BARS,
                partner ? "&d&lVoice Chat (VC)" : "&c&lVoice Chat (Partner)",
                partner ? "&7TEAM / GUILD / OFF, Mute & Speaking" : "&7Free Partner Program required"));

        if (p.hasPermission("gmate.owner") || p.isOp()) {
            inv.setItem(16, item(Material.COMMAND_BLOCK, "&e&lOwner Panel", partner ? "&aPartner Active" : "&cFree Mode"));
        } else {
            inv.setItem(16, item(Material.NAME_TAG, plugin.coloredName(plugin.sessions().getUsername(p)),
                    "&7Status: &aLogged In", "&7Web: &blobby.elitecraft.live"));
        }
        inv.setItem(22, item(Material.RED_CONCRETE, "&c&lLogout", "&7Unlink gMate session"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openTeamMenu(Player p) {
        GuiHolder holder = new GuiHolder(MenuType.TEAM);
        Inventory inv = obsidianInv(p, holder, 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.GOLD + "gMate Team");
        List<String> members = plugin.getSquadMembers(p);
        int[] slots = {10, 11, 12, 13};
        for (int i = 0; i < Math.min(4, members.size()); i++) {
            String name = members.get(i);
            Player online = Bukkit.getPlayerExact(name);
            String hp = online != null ? ("&c❤ " + Math.round(online.getHealth()) + "/" + Math.round(online.getMaxHealth())) : "&8Offline";
            String vcLine = "&7VC: &8Off";
            if (online != null) {
                SessionManager.VcState vc = plugin.sessions().getVcState(online.getUniqueId());
                if (!"OFF".equals(vc.channel)) {
                    vcLine = vc.muted ? "&c✖ Muted &7(" + vc.channel + ")"
                            : (vc.speaking ? "&a● Speaking &7(" + vc.channel + ")" : "&a● Live &7(" + vc.channel + ")");
                }
            }
            inv.setItem(slots[i], item(Material.PLAYER_HEAD, plugin.coloredName(name), hp, vcLine));
        }
        inv.setItem(15, item(Material.EMERALD, "&a&l+ Invite Player", "&7Add player to your Team (max 4)"));
        inv.setItem(16, item(Material.BOOK, "&b&lTeam Chat (TC)", "&7Open Team Chat in GUI"));
        inv.setItem(21, item(Material.RED_CONCRETE, "&c&lLeave Team", "&7Leave current squad"));
        inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openFriendsMenu(Player p) {
        String token = plugin.sessions().getToken(p.getUniqueId());
        if (token == null) { openAuthMenu(p); return; }
        plugin.api().get("/v1/friends", token).thenAccept(res -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!res.has("ok") || !res.get("ok").getAsBoolean()) return;
            GuiHolder holder = new GuiHolder(MenuType.FRIENDS);
            Inventory inv = obsidianInv(p, holder, 54, ChatColor.DARK_GRAY + "▪ " + ChatColor.GREEN + "Friends & Requests");

            int slot = 0;
            JsonArray friends = res.has("friends") && res.get("friends").isJsonArray() ? res.getAsJsonArray("friends") : new JsonArray();
            for (JsonElement el : friends) {
                if (slot >= 27) break;
                JsonObject f = el.getAsJsonObject();
                String uname = f.has("username") ? f.get("username").getAsString() : "Player";
                int kills = f.has("smp_kills") && !f.get("smp_kills").isJsonNull() ? f.get("smp_kills").getAsInt() : 0;
        double mins = f.has("playtime_minutes") && !f.get("playtime_minutes").isJsonNull() ? f.get("playtime_minutes").getAsDouble() : 0;
        String bal = f.has("balance_display") && !f.get("balance_display").isJsonNull() ? f.get("balance_display").getAsString().trim() : "";
        int mInt = (int) Math.round(mins);
        String tStr = mInt >= 60 ? (mInt / 60) + "h " + (mInt % 60) + "m" : mInt + "m";
        List<String> lore = new ArrayList<>();
        lore.add("&7Kills: &f" + kills + " &8| &7Time: &f" + tStr);
        if (!bal.isEmpty()) lore.add("&7Balance: &a" + bal);
        lore.add("&eLeft-Click: &fSend DM");
        lore.add("&bRight-Click: &fView DMs");
        inv.setItem(slot, item(Material.PLAYER_HEAD, plugin.coloredName(uname), lore.toArray(new String[0])));
                holder.slotMeta.add("FRIEND:" + slot + ":" + uname);
                slot++;
            }
            int rSlot = 27;
            JsonArray reqs = res.has("requests") && res.get("requests").isJsonArray() ? res.getAsJsonArray("requests") : new JsonArray();
            for (JsonElement el : reqs) {
                if (rSlot >= 45) break;
                JsonObject r = el.getAsJsonObject();
                String reqId = r.has("id") ? r.get("id").getAsString() : "";
                String from = r.has("username") ? r.get("username").getAsString() : "Player";
                inv.setItem(rSlot, item(Material.PAPER, "&eRequest: " + plugin.coloredName(from), "&aLeft: Accept", "&cRight: Decline"));
                holder.slotMeta.add("REQ:" + rSlot + ":" + reqId + ":" + from);
                rSlot++;
            }
            inv.setItem(47, item(Material.EMERALD, "&a&l+ Add Friend", "&7Enter username"));
            inv.setItem(49, item(Material.ARROW, "&7Back to Hub"));
            inv.setItem(51, item(Material.WRITABLE_BOOK, "&b&lQuick DM", "&7DM any player"));
            fillObsidian(inv);
            p.openInventory(inv);
        }));
    }

    public void openChatMenu(Player p) {
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.CHAT), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.AQUA + "gMate Chats");
        inv.setItem(10, item(Material.ENDER_EYE, "&b&lWorld Chat (WC)", "&7Open World Chat in GUI"));
        inv.setItem(12, item(Material.LIME_DYE, "&a&lTeam Chat (TC)", "&7Open Team Chat in GUI"));
        inv.setItem(14, item(Material.GOLD_INGOT, "&6&lGuild Chat (GC)", "&7Open Guild Chat in GUI"));
        inv.setItem(16, item(Material.WRITABLE_BOOK, "&d&lQuick DM", "&7Message any gMate player"));
        inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openChatViewer(Player p, String channel, String peer) {
        if ("TEAM".equals(channel)) {
            renderChatGui(p, "TEAM", "", plugin.getTeamChat(p));
            return;
        }
        String token = plugin.sessions().getToken(p.getUniqueId());
        if (token == null) { openAuthMenu(p); return; }
        String ep = "WORLD".equals(channel) ? "/v1/bridge/world-chat"
                : ("GUILD".equals(channel) ? "/v1/chat/guild" : "/v1/chat/dm?peer=" + ApiClient.enc(peer));
        plugin.api().get(ep, token).thenAccept(res -> Bukkit.getScheduler().runTask(plugin, () -> {
            List<String> lines = new ArrayList<>();
            if (res.has("messages") && res.get("messages").isJsonArray()) {
                for (JsonElement el : res.getAsJsonArray("messages")) {
                    JsonObject m = el.getAsJsonObject();
                    String sender = m.has("sender_name") ? m.get("sender_name").getAsString()
                            : (m.has("sender") ? m.get("sender").getAsString() : "Player");
                    String body = m.has("body") ? m.get("body").getAsString()
                            : (m.has("text") ? m.get("text").getAsString() : "");
                    String tag = m.has("guildTag") && !m.get("guildTag").getAsString().isEmpty()
                            ? ("&6[" + m.get("guildTag").getAsString() + "] ") : "";
                    lines.add(tag + plugin.coloredName(sender) + "&7: &f" + body);
                }
            }
            renderChatGui(p, channel, peer, lines);
        }));
    }

    private void renderChatGui(Player p, String channel, String peer, List<String> lines) {
        String title = ChatColor.DARK_GRAY + "▪ " + switch (channel) {
            case "TEAM" -> ChatColor.GREEN + "Team Chat";
            case "GUILD" -> ChatColor.GOLD + "Guild Chat";
            case "DM" -> ChatColor.LIGHT_PURPLE + "DM: " + peer;
            default -> ChatColor.AQUA + "World Chat";
        };
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.CHAT_VIEW, channel + ":" + peer), 54, title);
        int start = Math.max(0, lines.size() - 36);
        int slot = 0;
        for (int i = start; i < lines.size() && slot < 36; i++) {
            String ln = lines.get(i);
            inv.setItem(slot++, item(Material.PAPER, ln.length() > 48 ? ln.substring(0, 48) : ln,
                    ln.length() > 48 ? ("&f" + ln.substring(48)) : "&8gMate " + channel));
        }
        if (lines.isEmpty()) inv.setItem(13, item(Material.BARRIER, "&7No messages yet", "&8Send the first message below!"));
        lastChatLines.put(p.getUniqueId(), new ArrayList<>(lines));
        inv.setItem(45, item(Material.WRITTEN_BOOK, "&e&lRead in Book", "&7Clean Vanilla Book reader (No MC chat)"));
        inv.setItem(47, item(Material.LIME_CONCRETE, "&a&lSend Message", "&7Type message privately"));
        inv.setItem(49, item(Material.ARROW, "&7Back"));
        inv.setItem(51, item(Material.CLOCK, "&b&lRefresh", "&7Reload latest messages"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openGuildsMenu(Player p) {
        if (!plugin.isPartner()) { p.sendMessage(ChatColor.GOLD + "[gMate] Partner Program required (elitecraft.live)."); return; }
        String token = plugin.sessions().getToken(p.getUniqueId());
        if (token == null) { openAuthMenu(p); return; }
        plugin.api().get("/v1/guilds/me", token).thenAccept(res -> Bukkit.getScheduler().runTask(plugin, () -> {
            Inventory inv = obsidianInv(p, new GuiHolder(MenuType.GUILDS), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.GOLD + "gMate Guild");
            if (res.has("guild") && res.get("guild").isJsonObject()) {
                JsonObject g = res.getAsJsonObject("guild");
                String gTag = g.has("tag") ? g.get("tag").getAsString() : "";
                String gName = g.has("name") ? g.get("name").getAsString() : "Guild";
                int count = g.has("members") && g.get("members").isJsonArray() ? g.getAsJsonArray("members").size() : 1;
                inv.setItem(11, item(Material.SHIELD, "&6&l[" + gTag + "] " + gName, "&7Members: &f" + count + " / 15"));
                inv.setItem(13, item(Material.BOOK, "&e&lGuild Chat", "&7Open Guild Chat in GUI"));
                inv.setItem(15, item(Material.RED_CONCRETE, "&c&lLeave Guild", "&7Leave current guild"));
            } else {
                inv.setItem(11, item(Material.ANVIL, "&a&lCreate Guild", "&7New Guild (max 15)"));
                inv.setItem(13, item(Material.EMERALD, "&a&lJoin Guild", "&7Join by Guild ID or search"));
                inv.setItem(15, item(Material.COMPASS, "&b&lSearch Guilds", "&7Find guilds by name/tag"));
            }
            inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
            fillObsidian(inv);
            p.openInventory(inv);
        }));
    }

    public void openVcMenu(Player p) {
        if (!plugin.isPartner()) { p.sendMessage(ChatColor.GOLD + "[gMate] Voice Chat requires Free Partner Program."); return; }
        SessionManager.VcState vc = plugin.sessions().getVcState(p.getUniqueId());
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.VC), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.LIGHT_PURPLE + "Voice Chat");
        inv.setItem(10, item("TEAM".equals(vc.channel) ? Material.LIME_CONCRETE : Material.GRAY_CONCRETE, "&a&lTEAM VC", "&7Active: &f" + vc.channel));
        inv.setItem(11, item("GUILD".equals(vc.channel) ? Material.ORANGE_CONCRETE : Material.GRAY_CONCRETE, "&6&lGUILD VC", "&7Active: &f" + vc.channel));
        inv.setItem(12, item("OFF".equals(vc.channel) ? Material.RED_CONCRETE : Material.GRAY_CONCRETE, "&c&lVC OFF", "&7Disconnect VC"));
        inv.setItem(14, item(vc.muted ? Material.REDSTONE_TORCH : Material.TORCH, vc.muted ? "&c&lMic: MUTED" : "&a&lMic: LIVE", "&7Toggle Mute"));
        inv.setItem(15, item(Material.IRON_SWORD, "&e&lTeam VC Status", "&7See who is speaking / muted"));
        inv.setItem(16, item(Material.ENDER_PEARL, "&b&lAudio Bridge", "&7Open &blobby.elitecraft.live"));
        inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openOwnerMenu(Player p) {
        boolean partner = plugin.isPartner();
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.OWNER), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.YELLOW + "Owner Panel");
        inv.setItem(10, item(partner ? Material.EMERALD_BLOCK : Material.REDSTONE_BLOCK,
                partner ? "&a&lPartner: ACTIVE" : "&c&lPartner: FREE", "&7Server: &f" + plugin.getPartnerServerName()));
        inv.setItem(12, item(plugin.prefixes().isEnabled() ? Material.NAME_TAG : Material.BARRIER,
                "&6&l[TAG] Prefixes: " + (plugin.prefixes().isEnabled() ? "&aON" : "&cOFF"), "&7Toggle guild prefixes"));
        inv.setItem(14, item(Material.CLOCK, "&b&lSync Telemetry", "&7Push stats now"));
        inv.setItem(16, item(Material.REPEATER, "&e&lReload Config", "&7Reload config.yml"));
        inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openChatBook(Player p, String channel, String peer) {
        List<String> lines = lastChatLines.getOrDefault(p.getUniqueId(), Collections.emptyList());
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta bm = (BookMeta) book.getItemMeta();
        if (bm != null) {
            bm.setTitle("gMate " + channel);
            bm.setAuthor("ELITECRAFT");
            StringBuilder page = new StringBuilder(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "gMate " + channel + (peer.isEmpty() ? "" : " (" + peer + ")") + "\n\n");
            int cnt = 0;
            if (lines.isEmpty()) {
                page.append(ChatColor.GRAY + "No messages yet.");
            } else {
                for (String ln : lines) {
                    String colored = ChatColor.translateAlternateColorCodes('&', ln).replace(ChatColor.WHITE.toString(), ChatColor.DARK_GRAY.toString());
                    if (cnt >= 6) { bm.addPage(page.toString()); page = new StringBuilder(); cnt = 0; }
                    page.append(colored).append("\n");
                    cnt++;
                }
            }
            bm.addPage(page.toString());
            book.setItemMeta(bm);
        }
        p.closeInventory();
        p.openBook(book);
    }

    public void openStyleMenu(Player p) {
        Inventory inv = obsidianInv(p, new GuiHolder(MenuType.STYLE), 27, ChatColor.DARK_GRAY + "▪ " + ChatColor.LIGHT_PURPLE + "Style & Emotes");
        String curHat = plugin.cosmetics().getHat(p.getUniqueId());
        String curCape = plugin.cosmetics().getCape(p.getUniqueId());
        inv.setItem(1, item(Material.SUNFLOWER, "&e&lEmote: Hiii", "&7Wave hello to nearby players"));
        inv.setItem(2, item(Material.GOLD_NUGGET, "&6&lEmote: Namaste", "&7Respectful Namaste greeting"));
        inv.setItem(3, item(Material.IRON_INGOT, "&b&lEmote: Salute", "&7Sharp salute animation"));
        inv.setItem(5, item(Material.EMERALD, "&a&lEmote: Clap Cheer", "&7Cheer with notes"));
        inv.setItem(6, item(Material.FIREWORK_ROCKET, "&6&lEmote: Victory", "&7Victory celebration"));

        inv.setItem(10, item(Material.GOLDEN_HELMET, "&6&lHat: Royal Crown", "hat_crown".equals(curHat) ? "&a✔ Equipped (Click to remove)" : "&7Click to equip"));
        inv.setItem(11, item(Material.AMETHYST_CLUSTER, "&5&lHat: Arcane Hat", "hat_wizard".equals(curHat) ? "&a✔ Equipped (Click to remove)" : "&7Click to equip"));
        inv.setItem(12, item(Material.GLOWSTONE, "&e&lHat: Sunset Halo", "hat_halo".equals(curHat) ? "&a✔ Equipped (Click to remove)" : "&7Click to equip"));
        inv.setItem(14, item(Material.PURPLE_BANNER, "&5&lCape: Obsidian", "cape_obsidian".equals(curCape) ? "&a✔ Equipped (Click to remove)" : "&7Click to equip"));
        inv.setItem(15, item(Material.ORANGE_BANNER, "&6&lCape: Solar", "cape_solar".equals(curCape) ? "&a✔ Equipped (Click to remove)" : "&7Click to equip"));
        inv.setItem(22, item(Material.ARROW, "&7Back to Hub"));
        fillObsidian(inv);
        p.openInventory(inv);
    }

    public void openAnvilInput(Player p, SessionManager.PromptType type, String extra, String label, String promptMsg) {
        plugin.sessions().setPrompt(p.getUniqueId(), type, extra);
        try {
            Inventory anvil = Bukkit.createInventory(p, InventoryType.ANVIL, ChatColor.DARK_GRAY + "▪ " + ChatColor.GOLD + label);
            ItemStack paper = item(Material.NAME_TAG, label, "&7Rename to enter value", "&aClick output slot to confirm", "&8Or type 'cancel' in chat");
            anvil.setItem(0, paper);
            p.openInventory(anvil);
        } catch (Throwable ignored) {
            p.closeInventory();
            p.sendMessage(ChatColor.AQUA + "[gMate] " + promptMsg + " (or type 'cancel'):");
        }
    }
}
