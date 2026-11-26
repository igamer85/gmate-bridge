package live.elitecraft.gmatebridge;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.*;

public class CosmeticManager {
    private static class State {
        String hatId = "", capeId = "";
        ItemDisplay hatEnt, capeEnt;
        TextDisplay emoteEnt;
        long emoteUntil = 0L;
    }

    private final GMateBridgePlugin plugin;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    public CosmeticManager(GMateBridgePlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    public String getHat(UUID id) { State s = states.get(id); return s == null ? "" : s.hatId; }
    public String getCape(UUID id) { State s = states.get(id); return s == null ? "" : s.capeId; }

    public void applySync(Player p, String raw) {
        if (p == null || !p.isOnline() || raw == null) return;
        String[] parts = raw.split("\\|", -1);
        setHat(p, parts.length > 0 ? parts[0].trim() : "");
        setCape(p, parts.length > 1 ? parts[1].trim() : "");
        if (parts.length > 2 && !parts[2].isBlank()) playEmote(p, parts[2].trim());
    }

    public void setHat(Player p, String hatId) {
        State st = states.computeIfAbsent(p.getUniqueId(), k -> new State());
        st.hatId = hatId == null ? "" : hatId;
        if (st.hatEnt != null && st.hatEnt.isValid()) st.hatEnt.remove();
        st.hatEnt = null;
        Material mat = switch (st.hatId) {
            case "hat_crown" -> Material.GOLDEN_HELMET;
            case "hat_wizard" -> Material.AMETHYST_CLUSTER;
            case "hat_halo" -> Material.GLOWSTONE;
            default -> null;
        };
        if (mat == null) return;
        float sc = "hat_halo".equals(st.hatId) ? 0.42f : 0.62f;
        st.hatEnt = p.getWorld().spawn(hatLoc(p, st.hatId), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(mat));
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(new Vector3f(0, 0, 0), new AxisAngle4f(), new Vector3f(sc, "hat_halo".equals(st.hatId) ? 0.12f : sc, sc), new AxisAngle4f()));
        });
    }

    public void setCape(Player p, String capeId) {
        State st = states.computeIfAbsent(p.getUniqueId(), k -> new State());
        st.capeId = capeId == null ? "" : capeId;
        if (st.capeEnt != null && st.capeEnt.isValid()) st.capeEnt.remove();
        st.capeEnt = null;
        Material mat = switch (st.capeId) {
            case "cape_obsidian" -> Material.PURPLE_BANNER;
            case "cape_solar" -> Material.ORANGE_BANNER;
            default -> null;
        };
        if (mat == null) return;
        st.capeEnt = p.getWorld().spawn(capeLoc(p), ItemDisplay.class, d -> {
            d.setItemStack(new ItemStack(mat));
            d.setPersistent(false);
            d.setTeleportDuration(2);
            d.setTransformation(new Transformation(new Vector3f(0, 0, 0), new AxisAngle4f(0.22f, 1, 0, 0), new Vector3f(0.75f, 0.95f, 0.15f), new AxisAngle4f()));
        });
    }

    public void playEmote(Player p, String emoteId) {
        if (p == null || !p.isOnline() || emoteId == null || emoteId.isBlank()) return;
        State st = states.computeIfAbsent(p.getUniqueId(), k -> new State());
        if (st.emoteEnt != null && st.emoteEnt.isValid()) st.emoteEnt.remove();
        String label = switch (emoteId) {
            case "emote_hiii" -> ChatColor.YELLOW + "👋 Hiii!";
            case "emote_namaste" -> ChatColor.GOLD + "🙏 Namaste!";
            case "emote_salute" -> ChatColor.AQUA + "🫡 Salute!";
            case "emote_clap" -> ChatColor.GREEN + "👏 Clap!";
            case "emote_victory" -> ChatColor.GOLD + "★ Victory!";
            default -> ChatColor.WHITE + "✨ " + emoteId;
        };
        p.swingMainHand();
        if ("emote_namaste".equals(emoteId) || "emote_clap".equals(emoteId) || "emote_victory".equals(emoteId)) p.swingOffHand();
        Particle pt = switch (emoteId) {
            case "emote_namaste" -> Particle.END_ROD;
            case "emote_victory" -> Particle.HAPPY_VILLAGER;
            case "emote_clap" -> Particle.NOTE;
            default -> Particle.HEART;
        };
        p.getWorld().spawnParticle(pt, p.getLocation().add(0, 2.0, 0), 8, 0.35, 0.25, 0.35, 0.02);
        st.emoteEnt = p.getWorld().spawn(p.getLocation().add(0, 2.38, 0), TextDisplay.class, td -> {
            td.setText(label);
            td.setBillboard(Display.Billboard.CENTER);
            td.setPersistent(false);
            td.setTeleportDuration(2);
            td.setSeeThrough(false);
        });
        st.emoteUntil = System.currentTimeMillis() + 3000L;
    }

    private Location hatLoc(Player p, String hatId) {
        Location l = p.getEyeLocation().clone().add(0, "hat_halo".equals(hatId) ? 0.56 : 0.34, 0);
        l.setPitch(0f); return l;
    }

    private Location capeLoc(Player p) {
        Location l = p.getLocation().clone();
        l.setPitch(0f);
        Vector back = l.getDirection().setY(0).normalize().multiply(-0.34);
        return l.add(back).add(0, 1.02, 0);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (var it = states.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Player p = Bukkit.getPlayer(e.getKey());
            State st = e.getValue();
            if (p == null || !p.isOnline()) { removeAll(st); it.remove(); continue; }
            if (st.hatEnt != null && st.hatEnt.isValid()) {
                if (st.hatEnt.getWorld() != p.getWorld()) setHat(p, st.hatId);
                else st.hatEnt.teleport(hatLoc(p, st.hatId));
            }
            if (st.capeEnt != null && st.capeEnt.isValid()) {
                if (st.capeEnt.getWorld() != p.getWorld()) setCape(p, st.capeId);
                else st.capeEnt.teleport(capeLoc(p));
            }
            if (st.emoteEnt != null) {
                if (now >= st.emoteUntil || !st.emoteEnt.isValid() || st.emoteEnt.getWorld() != p.getWorld()) {
                    if (st.emoteEnt.isValid()) st.emoteEnt.remove();
                    st.emoteEnt = null;
                } else st.emoteEnt.teleport(p.getLocation().add(0, 2.38, 0));
            }
        }
    }

    public void clearPlayer(UUID id) { State s = states.remove(id); if (s != null) removeAll(s); }
    public void shutdown() { for (State s : states.values()) removeAll(s); states.clear(); }
    private void removeAll(State s) {
        if (s.hatEnt != null && s.hatEnt.isValid()) s.hatEnt.remove();
        if (s.capeEnt != null && s.capeEnt.isValid()) s.capeEnt.remove();
        if (s.emoteEnt != null && s.emoteEnt.isValid()) s.emoteEnt.remove();
    }
}
