package com.outlands.pvpstaff;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.Material;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.BanList;
import org.bukkit.OfflinePlayer;
import java.util.Date;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class PvPStaff extends JavaPlugin implements Listener, CommandExecutor, TabCompleter {
    private final Map<UUID, StaffRank> ranks = new HashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private final Set<UUID> staffChat = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> mutedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, Map<String, Integer>> offences = new HashMap<>();
    private final Map<UUID, PunishmentMenu> openMenus = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadRanks();
        loadPunishments();
        for (String command : List.of("staff", "staffrank", "staffchat", "stafflist", "staffreload", "tempban", "mute")) {
            PluginCommand pc = getCommand(command);
            if (pc != null) {
                pc.setExecutor(this);
                pc.setTabCompleter(this);
            }
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        for (Player player : Bukkit.getOnlinePlayers()) applyPermissions(player);
        getLogger().info("PvPStaff enabled. Loaded " + ranks.size() + " staff ranks.");
    }

    @Override
    public void onDisable() {
        saveRanks();
        savePunishments();
        for (PermissionAttachment attachment : attachments.values()) {
            try { attachment.remove(); } catch (IllegalArgumentException ignored) {}
        }
        attachments.clear();
    }

    private void loadRanks() {
        ranks.clear();
        var section = getConfig().getConfigurationSection("staff-ranks");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                StaffRank rank = StaffRank.fromString(section.getString(key, ""));
                ranks.put(uuid, rank);
            } catch (IllegalArgumentException ex) {
                getLogger().warning("Skipping invalid staff-rank entry: " + key);
            }
        }
    }

    private void saveRanks() {
        getConfig().set("staff-ranks", null);
        for (Map.Entry<UUID, StaffRank> entry : ranks.entrySet()) {
            getConfig().set("staff-ranks." + entry.getKey(), entry.getValue().name());
        }
        saveConfig();
    }

    public StaffRank getRank(UUID uuid) { return ranks.get(uuid); }

    private String msg(String key) {
        return color(getConfig().getString("messages." + key, "&cMissing message: " + key));
    }

    private String prefix() {
        return color(getConfig().getString("settings.prefix", "&8[&cPvPStaff&8] &7"));
    }

    private String color(String input) {
        return ChatColor.translateAlternateColorCodes('&', input == null ? "" : input);
    }

    private void send(CommandSender sender, String message) {
        sender.sendMessage(prefix() + message);
    }

    private boolean hasRank(Player player, StaffRank minimum) {
        StaffRank rank = getRank(player.getUniqueId());
        return rank != null && rank.isAtLeast(minimum);
    }

    private boolean requireRank(CommandSender sender, StaffRank minimum) {
        if (!(sender instanceof Player player)) return true;
        if (hasRank(player, minimum)) return true;
        send(sender, msg("no-permission"));
        return false;
    }

    private void applyPermissions(Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            try { old.remove(); } catch (IllegalArgumentException ignored) {}
        }
        StaffRank rank = ranks.get(player.getUniqueId());
        if (rank == null) return;

        PermissionAttachment attachment = player.addAttachment(this);
        ConfigurationSection section = getConfig().getConfigurationSection("rank-permissions");
        if (section != null) {
            for (StaffRank configuredRank : StaffRank.values()) {
                if (configuredRank.weight() > rank.weight()) continue;
                List<String> nodes = section.getStringList(configuredRank.name());
                for (String node : nodes) attachment.setPermission(node, true);
            }
        }
        // Internal rank node for integrations and permission checks.
        attachment.setPermission("pvpstaff.rank." + rank.name().toLowerCase(Locale.ROOT), true);
        attachments.put(player.getUniqueId(), attachment);
        player.recalculatePermissions();
    }

    private void loadPunishments() {
        var data = new org.bukkit.configuration.file.YamlConfiguration();
        try {
            java.io.File file = new java.io.File(getDataFolder(), "punishments.yml");
            if (file.exists()) data.load(file);
        } catch (Exception ex) {
            getLogger().warning("Could not load punishments.yml: " + ex.getMessage());
        }
        mutedUntil.clear();
        offences.clear();
        var muteSection = data.getConfigurationSection("mutes");
        if (muteSection != null) {
            for (String key : muteSection.getKeys(false)) {
                try { mutedUntil.put(UUID.fromString(key), muteSection.getLong(key)); }
                catch (IllegalArgumentException ignored) {}
            }
        }
        var offenceSection = data.getConfigurationSection("offences");
        if (offenceSection != null) {
            for (String uuidText : offenceSection.getKeys(false)) {
                try {
                    UUID uuid = UUID.fromString(uuidText);
                    Map<String, Integer> counts = new HashMap<>();
                    var perPlayer = offenceSection.getConfigurationSection(uuidText);
                    if (perPlayer != null) for (String reason : perPlayer.getKeys(false))
                        counts.put(reason, perPlayer.getInt(reason));
                    offences.put(uuid, counts);
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    private void savePunishments() {
        var data = new org.bukkit.configuration.file.YamlConfiguration();
        mutedUntil.forEach((uuid, until) -> data.set("mutes." + uuid, until));
        offences.forEach((uuid, counts) -> counts.forEach((reason, count) ->
                data.set("offences." + uuid + "." + reason, count)));
        try { data.save(new java.io.File(getDataFolder(), "punishments.yml")); }
        catch (java.io.IOException ex) { getLogger().severe("Could not save punishments.yml: " + ex.getMessage()); }
    }

    private void openPunishmentMenu(Player staff, Player target, PunishmentLadder.Type type) {
        String path = type == PunishmentLadder.Type.BAN ? "punishment-ladder.bans" : "punishment-ladder.mutes";
        ConfigurationSection section = getConfig().getConfigurationSection(path);
        if (section == null || section.getKeys(false).isEmpty()) {
            send(staff, "&cNo punishment reasons are configured.");
            return;
        }
        PunishmentMenu holder = new PunishmentMenu(target.getUniqueId(), target.getName(), type);
        Inventory inventory = Bukkit.createInventory(holder, 27,
                color("&8Select " + (type == PunishmentLadder.Type.BAN ? "ban" : "mute") + " reason"));
        holder.inventory(inventory);
        int slot = 10;
        for (String id : section.getKeys(false)) {
            if (slot > 16) break;
            String name = section.getString(id + ".name", id);
            ItemStack item = new ItemStack(type == PunishmentLadder.Type.BAN ? Material.BARRIER : Material.PAPER);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(color("&c" + name));
            meta.setLore(List.of(color("&7Click to apply the next step"), color("&8Reason: " + id)));
            item.setItemMeta(meta);
            inventory.setItem(slot++, item);
        }
        openMenus.put(staff.getUniqueId(), holder);
        staff.openInventory(inventory);
    }

    private void applyLadder(Player staff, UUID targetId, String targetName,
                             PunishmentLadder.Type type, String reasonId) {
        String path = (type == PunishmentLadder.Type.BAN ? "punishment-ladder.bans." : "punishment-ladder.mutes.") + reasonId;
        ConfigurationSection reason = getConfig().getConfigurationSection(path);
        if (reason == null) { send(staff, "&cThat punishment reason no longer exists."); return; }
        List<String> steps = reason.getStringList("steps");
        if (steps.isEmpty()) { send(staff, "&cNo punishment steps configured for this reason."); return; }

        Map<String, Integer> counts = offences.computeIfAbsent(targetId, k -> new HashMap<>());
        int offence = counts.getOrDefault(reasonId, 0) + 1;
        counts.put(reasonId, offence);
        String step = steps.get(Math.min(offence - 1, steps.size() - 1)).toLowerCase(Locale.ROOT);
        String reasonName = reason.getString("name", reasonId);
        boolean isBan = type == PunishmentLadder.Type.BAN;
        boolean warning = step.equals("warning");
        boolean permanent = step.equals("permanent");
        String[] split = step.split("\\+");
        String mainDuration = split[0];
        long duration = parseDuration(mainDuration);
        long extraBan = split.length > 1 ? parseDuration(split[1]) : 0L;

        if (warning) {
            send(staff, "&e" + targetName + " received a warning for " + reasonName + " (offence " + offence + ").");
            Player online = Bukkit.getPlayer(targetId);
            if (online != null) send(online, "&eYou have received a warning: " + reasonName + ".");
        } else if (isBan) {
            Date expiry = permanent ? null : new Date(System.currentTimeMillis() + duration);
            Bukkit.getBanList(BanList.Type.NAME).addBan(targetName,
                    reasonName + " (offence " + offence + ")", expiry, staff.getName());
            Player online = Bukkit.getPlayer(targetId);
            if (online != null) online.kickPlayer(color("&cBanned: &f" + reasonName + "\\n&7Offence: " + offence));
            send(staff, "&aBanned " + targetName + " for " + (permanent ? "permanently" : formatDuration(duration))
                    + " | " + reasonName + " | Offence #" + offence + ".");
        } else {
            if (permanent) {
                // Mute ladders currently use timed steps; this is a safe fallback if configured later.
                mutedUntil.put(targetId, Long.MAX_VALUE);
            } else {
                mutedUntil.put(targetId, System.currentTimeMillis() + duration);
            }
            if (extraBan > 0) {
                Bukkit.getBanList(BanList.Type.NAME).addBan(targetName,
                        reasonName + " (offence " + offence + ")", new Date(System.currentTimeMillis() + extraBan), staff.getName());
                Player online = Bukkit.getPlayer(targetId);
                if (online != null) online.kickPlayer(color("&cBanned: &f" + reasonName));
            }
            send(staff, "&aMuted " + targetName + " for " + formatDuration(duration)
                    + " | " + reasonName + " | Offence #" + offence
                    + (extraBan > 0 ? " | Additional ban: " + formatDuration(extraBan) : "") + ".");
            Player online = Bukkit.getPlayer(targetId);
            if (online != null) send(online, "&cYou have been muted for " + formatDuration(duration) + ": " + reasonName + ".");
        }
        savePunishments();
    }

    private long parseDuration(String input) {
        if (input == null || input.isBlank() || input.equalsIgnoreCase("permanent")) return 0L;
        long total = 0L;
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)([smhd])").matcher(input.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total += amount * switch (matcher.group(2)) {
                case "s" -> 1_000L;
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                default -> 0L;
            };
        }
        return total;
    }

    private String formatDuration(long millis) {
        if (millis <= 0) return "permanently";
        long seconds = millis / 1000;
        long days = seconds / 86400; seconds %= 86400;
        long hours = seconds / 3600; seconds %= 3600;
        long minutes = seconds / 60;
        List<String> parts = new ArrayList<>();
        if (days > 0) parts.add(days + "d");
        if (hours > 0) parts.add(hours + "h");
        if (minutes > 0) parts.add(minutes + "m");
        if (parts.isEmpty()) parts.add(Math.max(1, seconds) + "s");
        return String.join(" ", parts);
    }

    @EventHandler
    public void onPunishmentMenuClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof PunishmentMenu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player staff)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta() || clicked.getItemMeta().getLore() == null) return;
        String reasonLine = clicked.getItemMeta().getLore().stream()
                .map(ChatColor::stripColor).filter(line -> line.startsWith("Reason: ")).findFirst().orElse(null);
        if (reasonLine == null) return;
        String reasonId = reasonLine.substring("Reason: ".length()).trim();
        staff.closeInventory();
        openMenus.remove(staff.getUniqueId());
        applyLadder(staff, menu.target(), menu.targetName(), menu.type(), reasonId);
    }

    @EventHandler
    public void onPunishmentMenuClose(InventoryCloseEvent event) {
        if (event.getPlayer() instanceof Player player
                && event.getInventory().getHolder() instanceof PunishmentMenu) {
            openMenus.remove(player.getUniqueId());
        }
    }

    @EventHandler
    public void onMutedChat(AsyncPlayerChatEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Long until = mutedUntil.get(uuid);
        if (until == null) return;
        if (until != Long.MAX_VALUE && System.currentTimeMillis() >= until) {
            mutedUntil.remove(uuid);
            Bukkit.getScheduler().runTask(this, this::savePunishments);
            return;
        }
        event.setCancelled(true);
        event.getPlayer().sendMessage(color("&cYou are muted for another " +
                (until == Long.MAX_VALUE ? "an indefinite period" : formatDuration(until - System.currentTimeMillis())) + "."));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        applyPermissions(event.getPlayer());
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        if (!staffChat.contains(player.getUniqueId())) return;
        event.setCancelled(true);
        String format = getConfig().getString("settings.staff-chat-format", "&8[&cStaff&8] &f{player}&7: &f{message}");
        String rendered = color(format.replace("{player}", player.getName()).replace("{message}", event.getMessage()));
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (ranks.containsKey(online.getUniqueId())) online.sendMessage(rendered);
        }
        if (Bukkit.getConsoleSender() != null) Bukkit.getConsoleSender().sendMessage(rendered);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "staff" -> {
                if (!sender.hasPermission("pvpstaff.command.staff")) return deny(sender);
                sender.sendMessage(color("&8&m----------&r &cPvPStaff &8&m----------"));
                if (sender instanceof Player p) {
                    StaffRank rank = getRank(p.getUniqueId());
                    send(sender, "&7Your rank: " + (rank == null ? msg("no-rank") : "&c" + rank.display()));
                }
                send(sender, "&f/staffrank [player] &7- View a staff rank");
                send(sender, "&f/staffchat [message] &7- Toggle/send staff chat");
                send(sender, "&f/stafflist &7- Online staff");
                if (sender.hasPermission("pvpstaff.command.staffrank")) {
                    send(sender, "&f/staffrank set <player> <rank> &7- Set rank");
                    send(sender, "&f/staffrank remove <player> &7- Remove rank");
                }
                return true;
            }
            case "staffrank" -> {
                if (!sender.hasPermission("pvpstaff.command.staffrank")) return deny(sender);
                if (args.length == 1) {
                    Player target = Bukkit.getPlayerExact(args[0]);
                    if (target == null) { send(sender, msg("player-not-found")); return true; }
                    StaffRank rank = getRank(target.getUniqueId());
                    send(sender, "&f" + target.getName() + "&7: " + (rank == null ? msg("no-rank") : "&c" + rank.display()));
                    return true;
                }
                if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { send(sender, msg("player-not-found")); return true; }
                    if (!canManage(sender, target)) return true;
                    ranks.remove(target.getUniqueId());
                    applyPermissions(target);
                    saveRanks();
                    send(sender, msg("rank-removed").replace("{player}", target.getName()));
                    return true;
                }
                if (args.length >= 3 && args[0].equalsIgnoreCase("set")) {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) { send(sender, msg("player-not-found")); return true; }
                    StaffRank newRank;
                    try { newRank = StaffRank.fromString(String.join("_", Arrays.copyOfRange(args, 2, args.length))); }
                    catch (IllegalArgumentException ex) { send(sender, "&cUnknown rank. Use Helper, JrModerator, SrModerator, Admin, Manager or Owner."); return true; }
                    if (!canManage(sender, target)) return true;
                    if (newRank == StaffRank.OWNER && sender instanceof Player p && !hasRank(p, StaffRank.OWNER)) {
                        send(sender, msg("cannot-set-owner")); return true;
                    }
                    ranks.put(target.getUniqueId(), newRank);
                    applyPermissions(target);
                    saveRanks();
                    send(sender, msg("rank-set").replace("{player}", target.getName()).replace("{rank}", newRank.display()));
                    send(target, "&7Your staff rank is now &c" + newRank.display() + "&7.");
                    return true;
                }
                send(sender, "&cUsage: /staffrank <player> | /staffrank set <player> <rank> | /staffrank remove <player>");
                send(sender, "&7Rank names: Helper, JrModerator, SrModerator, Admin, Manager, Owner");
                return true;
            }
            case "staffchat" -> {
                if (!sender.hasPermission("pvpstaff.command.staffchat")) return deny(sender);
                if (!(sender instanceof Player player)) { send(sender, msg("player-only")); return true; }
                if (getConfig().getBoolean("settings.require-staff-rank-for-chat", true)
                        && !ranks.containsKey(player.getUniqueId())) {
                    send(sender, msg("staffchat-disabled")); return true;
                }
                if (args.length > 0) {
                    String message = String.join(" ", args);
                    String format = getConfig().getString("settings.staff-chat-format", "&8[&cStaff&8] &f{player}&7: &f{message}");
                    String rendered = color(format.replace("{player}", player.getName()).replace("{message}", message));
                    for (Player online : Bukkit.getOnlinePlayers()) if (ranks.containsKey(online.getUniqueId())) online.sendMessage(rendered);
                    Bukkit.getConsoleSender().sendMessage(rendered);
                    return true;
                }
                if (staffChat.remove(player.getUniqueId())) send(sender, msg("staffchat-toggled-off"));
                else { staffChat.add(player.getUniqueId()); send(sender, msg("staffchat-toggled-on")); }
                return true;
            }
            case "stafflist" -> {
                if (!sender.hasPermission("pvpstaff.command.stafflist")) return deny(sender);
                List<String> onlineStaff = Bukkit.getOnlinePlayers().stream()
                        .filter(p -> ranks.containsKey(p.getUniqueId()))
                        .sorted(Comparator.comparingInt((Player p) -> ranks.get(p.getUniqueId()).weight()).reversed())
                        .map(p -> "&c" + ranks.get(p.getUniqueId()).display() + " &7- &f" + p.getName())
                        .toList();
                send(sender, "&7Online staff (" + onlineStaff.size() + "):");
                if (onlineStaff.isEmpty()) send(sender, "&8No staff online.");
                else onlineStaff.forEach(line -> send(sender, line));
                return true;
            }
            case "staffreload" -> {
                if (!sender.hasPermission("pvpstaff.command.staffreload")) return deny(sender);
                reloadConfig();
                loadRanks();
                loadPunishments();
                for (Player online : Bukkit.getOnlinePlayers()) applyPermissions(online);
                send(sender, msg("reloaded"));
                return true;
            }
            case "tempban", "mute" -> {
                boolean ban = command.getName().equalsIgnoreCase("tempban");
                String permission = ban ? "pvpstaff.punish.tempban" : "pvpstaff.punish.mute";
                if (!sender.hasPermission(permission)) return deny(sender);
                if (args.length != 1) {
                    send(sender, "&cUsage: /" + command.getName() + " <online-player>");
                    return true;
                }
                Player target = Bukkit.getPlayerExact(args[0]);
                if (target == null) { send(sender, msg("player-not-found")); return true; }
                if (!(sender instanceof Player staff)) {
                    send(sender, "&cUse this command in-game to select a reason from the menu.");
                    return true;
                }
                openPunishmentMenu(staff, target, ban ? PunishmentLadder.Type.BAN : PunishmentLadder.Type.MUTE);
                return true;
            }
            default -> { return false; }
        }
    }

    private boolean canManage(CommandSender sender, Player target) {
        if (!(sender instanceof Player actor)) return true;
        StaffRank actorRank = getRank(actor.getUniqueId());
        StaffRank targetRank = getRank(target.getUniqueId());
        if (actorRank == null || !actorRank.isAtLeast(StaffRank.MANAGER)) {
            send(sender, msg("no-permission")); return false;
        }
        if (actorRank != StaffRank.OWNER && targetRank == StaffRank.OWNER) {
            send(sender, msg("cannot-manage")); return false;
        }
        if (actorRank != StaffRank.OWNER && targetRank != null && targetRank.weight() >= actorRank.weight()) {
            send(sender, msg("cannot-manage")); return false;
        }
        return true;
    }

    private boolean deny(CommandSender sender) {
        send(sender, msg("no-permission"));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (command.getName().equalsIgnoreCase("staffrank")) {
            if (args.length == 1) return filter(List.of("set", "remove"), args[0]);
            if (args.length == 2 && (args[0].equalsIgnoreCase("set") || args[0].equalsIgnoreCase("remove")))
                return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
            if (args.length == 3 && args[0].equalsIgnoreCase("set"))
                return filter(List.of("Helper", "JrModerator", "SrModerator", "Admin", "Manager", "Owner"), args[2]);
        }
        return Collections.emptyList();
    }

    private List<String> filter(List<String> options, String token) {
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(token.toLowerCase(Locale.ROOT))).collect(Collectors.toList());
    }
}
