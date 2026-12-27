package pi6.f1xal.ru;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

public final class PiReferendum extends JavaPlugin implements CommandExecutor, Listener, TabCompleter {

    private static final Pattern CANDIDATE_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");

    private boolean active;
    private long endTime;

    private final Map<String, Integer> votes = new LinkedHashMap<>();
    private final Map<UUID, String> playerVotes = new HashMap<>();
    private final Set<String> votedIps = new HashSet<>();
    private final Map<UUID, Integer> pages = new HashMap<>();
    private final List<HistoryEntry> history = new ArrayList<>();

    private boolean antiAlt;

    private VoteStorage voteStorage;

    private BossBar bossBar;
    private BukkitTask bossBarTask;
    private long totalDuration;

    private BukkitTask endTask;

    private NamespacedKey candidateKey;
    private NamespacedKey actionKey;

    private DialogVoteMenu dialogMenu;
    private boolean dialogMode;

    private static final class HistoryEntry {
        final long timestamp;
        final boolean cancelled;
        final String result;
        final int total;
        final Map<String, Integer> results;

        HistoryEntry(long timestamp, boolean cancelled, String result, int total, Map<String, Integer> results) {
            this.timestamp = timestamp;
            this.cancelled = cancelled;
            this.result = result;
            this.total = total;
            this.results = results;
        }
    }

    @Override
    public void onEnable() {
        candidateKey = new NamespacedKey(this, "candidate");
        actionKey = new NamespacedKey(this, "action");

        saveDefaultConfig();

        dialogMenu = new DialogVoteMenu(this);
        dialogMode = getConfig().getString("menu-mode", "dialog-api").equalsIgnoreCase("dialog-api");
        antiAlt = getConfig().getBoolean("anti-alt", true);

        loadHistory();
        voteStorage = new VoteStorage(this);
        loadActiveVote();

        if (getCommand("referendum") != null) {
            getCommand("referendum").setExecutor(this);
            getCommand("referendum").setTabCompleter(this);
        }

        
        
        
        Bukkit.getPluginManager().registerEvents(this, this);

        pi6.f1xal.lib.Startup.printManaged(this, "PiReferendum", new String[]{});
    }

    @Override
    public void onDisable() {
        if (endTask != null) {
            endTask.cancel();
        }

        stopBossBar();

        saveActiveVote();

        if (voteStorage != null) {
            voteStorage.close();
        }

        pi6.f1xal.lib.Startup.printDisable("PiReferendum");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("referendum")) {
            return false;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "menu": {
                if (!(sender instanceof Player player)) {
                    sendMessage(sender, "messages.player-only", "&cТолько игрок может использовать эту команду.");
                    return true;
                }

                if (!checkPermission(sender, "pireferendum.menu")) {
                    return true;
                }

                openVoteMenu(player, 0);
                return true;
            }

            case "time": {
                if (!checkPermission(sender, "pireferendum.time")) {
                    return true;
                }

                if (!active) {
                    sendError(sender, "messages.no-active", "&cВыборы сейчас не идут.");
                    return true;
                }

                sendMessage(sender, "messages.time-active", "&aДо конца выборов: &f%time%", "%time%", timeLeft());
                return true;
            }

            case "info":
            case "inf": {
                if (!checkPermission(sender, "pireferendum.info")) {
                    return true;
                }

                sendInfo(sender);
                return true;
            }

            case "stop": {
                if (!checkPermission(sender, "pireferendum.stop")) {
                    return true;
                }

                stopReferendum(sender);
                return true;
            }

            case "end": {
                if (!checkPermission(sender, "pireferendum.end")) {
                    return true;
                }

                if (!active) {
                    sendError(sender, "messages.no-active", "&cВыборы сейчас не идут.");
                    return true;
                }

                finishReferendum(true);
                return true;
            }

            case "reload": {
                if (!checkPermission(sender, "pireferendum.reload")) {
                    return true;
                }

                reloadConfig();
                dialogMode = getConfig().getString("menu-mode", "dialog-api").equalsIgnoreCase("dialog-api");
                antiAlt = getConfig().getBoolean("anti-alt", true);
                closeOpenMenus();
                sendMessage(sender, "messages.reloaded", "&aКонфиг перезагружен.");
                return true;
            }

            case "history": {
                if (!checkPermission(sender, "pireferendum.history")) {
                    return true;
                }

                sendHistory(sender);
                return true;
            }

            case "start": {
                if (!checkPermission(sender, "pireferendum.start")) {
                    return true;
                }

                if (active) {
                    sendError(sender, "messages.already-active", "&cВыборы уже идут.");
                    return true;
                }

                if (args.length < 3) {
                    sendError(sender, "messages.usage", "&eИспользование: &a/referendum start <минуты> <ник1> <ник2> ...");
                    return true;
                }

                int minutes;

                try {
                    minutes = Integer.parseInt(args[1]);
                } catch (NumberFormatException exception) {
                    sendError(sender, "messages.invalid-time", "&cВремя должно быть числом больше 0.");
                    return true;
                }

                if (minutes <= 0) {
                    sendError(sender, "messages.invalid-time", "&cВремя должно быть числом больше 0.");
                    return true;
                }

                List<String> rawCandidates = new ArrayList<>();

                for (int i = 2; i < args.length; i++) {
                    rawCandidates.add(args[i]);
                }

                List<String> candidates = validateCandidates(sender, rawCandidates);

                if (candidates == null) {
                    return true;
                }

                startReferendum(candidates, minutes, sender.getName());
                return true;
            }

            default: {
                if (args.length >= 3) {
                    if (!checkPermission(sender, "pireferendum.start")) {
                        return true;
                    }

                    try {
                        int minutes = Integer.parseInt(args[args.length - 1]);

                        if (minutes <= 0) {
                            sendError(sender, "messages.invalid-time", "&cВремя должно быть числом больше 0.");
                            return true;
                        }

                        if (active) {
                            sendError(sender, "messages.already-active", "&cВыборы уже идут.");
                            return true;
                        }

                        List<String> rawCandidates = new ArrayList<>();

                        for (int i = 0; i < args.length - 1; i++) {
                            rawCandidates.add(args[i]);
                        }

                        List<String> candidates = validateCandidates(sender, rawCandidates);

                        if (candidates == null) {
                            return true;
                        }

                        startReferendum(candidates, minutes, sender.getName());
                        return true;
                    } catch (NumberFormatException ignored) {
                    }
                }

                sendHelp(sender);
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = new ArrayList<>();
            String token = args[0].toLowerCase(Locale.ROOT);

            String[] subs = {
                    "start",
                    "menu",
                    "time",
                    "info",
                    "inf",
                    "stop",
                    "end",
                    "reload",
                    "history"
            };

            for (String sub : subs) {
                if (sub.startsWith(token) && canUseSub(sender, sub)) {
                    completions.add(sub);
                }
            }

            return completions;
        }

        if (args[0].equalsIgnoreCase("start") && sender.hasPermission("pireferendum.start")) {
            if (args.length == 2) {
                return filter(Arrays.asList("1", "5", "10", "15", "30"), args[1]);
            }

            if (args.length > 2) {
                List<String> names = new ArrayList<>();

                for (Player player : Bukkit.getOnlinePlayers()) {
                    names.add(player.getName());
                }

                return filter(names, args[args.length - 1]);
            }
        }

        return Collections.emptyList();
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        String title = color(getConfig().getString("menu-title", "&6&lВЫБОРЫ"));

        if (!title.equals(event.getView().getTitle())) {
            return;
        }

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
            return;
        }

        ItemStack clicked = event.getCurrentItem();

        if (clicked == null || clicked.getType() == Material.AIR) {
            return;
        }

        ItemMeta meta = clicked.getItemMeta();

        if (meta == null) {
            return;
        }

        String action = meta.getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);

        if (action != null) {
            int current = pages.getOrDefault(player.getUniqueId(), 0);

            if (action.equals("prev")) {
                current--;
            } else if (action.equals("next")) {
                current++;
            }

            playSound(player, "sounds.page", "UI_BUTTON_CLICK");
            openVoteMenu(player, current);
            return;
        }

        String candidate = meta.getPersistentDataContainer().get(candidateKey, PersistentDataType.STRING);

        if (candidate == null || !votes.containsKey(candidate)) {
            return;
        }

        if (!active) {
            player.closeInventory();
            sendError(player, "messages.no-active", "&cВыборы сейчас не идут.");
            return;
        }

        registerVote(player, candidate);

        player.closeInventory();
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        String title = color(getConfig().getString("menu-title", "&6&lВЫБОРЫ"));

        if (title.equals(event.getView().getTitle())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!active || bossBar == null) {
            return;
        }

        bossBar.addPlayer(event.getPlayer());
    }

    private void startReferendum(List<String> candidates, int minutes, String starter) {
        active = true;

        votes.clear();
        playerVotes.clear();
        votedIps.clear();
        pages.clear();

        if (voteStorage != null) {
            voteStorage.clearVotes();
        }

        closeOpenMenus();
        stopBossBar();

        for (String candidate : candidates) {
            votes.put(candidate, 0);
        }

        endTime = System.currentTimeMillis() + (minutes * 60_000L);
        totalDuration = minutes * 60_000L;

        if (endTask != null) {
            endTask.cancel();
        }

        endTask = Bukkit.getScheduler().runTaskLater(this, (Runnable) this::finishReferendum, minutes * 60L * 20L);

        saveActiveVote();

        startBossBar();

        String candidateNames = String.join(", ", candidates);

        broadcastList(
                "broadcast.start",
                "%starter%", starter,
                "%minutes%", String.valueOf(minutes),
                "%candidates%", candidateNames
        );

        broadcastVoteButton();

        titleAll(
                "titles.start",
                "&e&lВЫБОРЫ",
                "titles.start-subtitle",
                "&aГолосуй: /referendum menu",
                "%starter%", starter,
                "%minutes%", String.valueOf(minutes),
                "%candidates%", candidateNames
        );

        playGlobalSound("sounds.start", "BLOCK_NOTE_BLOCK_PLING");
    }

    private void stopReferendum(CommandSender sender) {
        if (!active) {
            sendError(sender, "messages.no-active", "&cВыборы сейчас не идут.");
            return;
        }

        active = false;

        if (endTask != null) {
            endTask.cancel();
            endTask = null;
        }

        closeOpenMenus();
        stopBossBar();
        deleteActiveVote();

        Map<String, Integer> snapshot = new LinkedHashMap<>(votes);

        broadcastMessage("broadcast.stopped", "&cВыборы отменены.");

        titleAll(
                "titles.stopped",
                "&cВыборы отменены",
                "titles.stopped-subtitle",
                "&7Голосование остановлено"
        );

        playGlobalSound("sounds.stop", "ENTITY_VILLAGER_NO");

        recordHistory(true, "Отменены", snapshot.values().stream().mapToInt(Integer::intValue).sum(), snapshot);

        votes.clear();
        playerVotes.clear();
        votedIps.clear();
        pages.clear();

        if (voteStorage != null) {
            voteStorage.clearVotes();
        }

        sendMessage(sender, "messages.stopped", "&cВыборы отменены.");
    }

    private void finishReferendum() {
        finishReferendum(false);
    }

    private void finishReferendum(boolean manual) {
        if (!active) {
            return;
        }

        active = false;

        if (endTask != null) {
            endTask.cancel();
            endTask = null;
        }

        closeOpenMenus();
        stopBossBar();

        deleteActiveVote();

        Map<String, Integer> snapshot = new LinkedHashMap<>(votes);

        if (manual) {
            broadcastMessage("broadcast.ended", "&aВыборы завершены досрочно.");
        }

        int total = votes.values().stream().mapToInt(Integer::intValue).sum();

        broadcastList("broadcast.results-header");

        for (Map.Entry<String, Integer> entry : votes.entrySet()) {
            broadcastMessage(
                    "broadcast.result-line",
                    "&e%candidate% &7- &a%votes%",
                    "%candidate%", entry.getKey(),
                    "%votes%", String.valueOf(entry.getValue())
            );
        }

        broadcastMessage("broadcast.results-total", "&7Всего голосов: &f%total%", "%total%", String.valueOf(total));
        broadcastMessage("broadcast.results-footer", "&6&m------------------------------------------------");

        if (total <= 0) {
            broadcastMessage("broadcast.no-votes", "&cНикто не проголосовал. Победителя нет.");

            titleAll(
                    "titles.no-votes",
                    "&eВыборы завершены!",
                    "titles.no-votes-subtitle",
                    "&cПобедителя нет"
            );

            playGlobalSound("sounds.end", "UI_TOAST_CHALLENGE_COMPLETE");

            recordHistory(false, "Победителя нет", total, snapshot);

            votes.clear();
            playerVotes.clear();
            votedIps.clear();
            pages.clear();

            if (voteStorage != null) {
                voteStorage.clearVotes();
            }

            return;
        }

        int max = votes.values().stream().mapToInt(Integer::intValue).max().orElse(0);

        List<String> winners = new ArrayList<>();

        for (Map.Entry<String, Integer> entry : votes.entrySet()) {
            if (entry.getValue() == max) {
                winners.add(entry.getKey());
            }
        }

        if (winners.size() == 1) {
            String winner = winners.get(0);

            broadcastMessage(
                    "broadcast.winner",
                    "&aПобедил: &e%winner% &aс количеством голосов: &e%votes%",
                    "%winner%", winner,
                    "%votes%", String.valueOf(max)
            );

            titleAll(
                    "titles.winner",
                    "&a%winner% победил!",
                    "titles.winner-subtitle",
                    "&7Голосов: &f%votes%",
                    "%winner%", winner,
                    "%votes%", String.valueOf(max)
            );

            recordHistory(false, winner, total, snapshot);
        } else {
            String winnersText = String.join(", ", winners);

            broadcastMessage(
                    "broadcast.tie",
                    "&eНичья! Победители: &f%winners%",
                    "%winners%", winnersText
            );

            titleAll(
                    "titles.tie",
                    "&eНичья!",
                    "titles.tie-subtitle",
                    "&f%winners%",
                    "%winners%", winnersText
            );

            recordHistory(false, "НИЧЬЯ: " + winnersText, total, snapshot);
        }

        playGlobalSound("sounds.end", "UI_TOAST_CHALLENGE_COMPLETE");

        votes.clear();
        playerVotes.clear();
        votedIps.clear();
        pages.clear();

        if (voteStorage != null) {
            voteStorage.clearVotes();
        }
    }

    private void openVoteMenu(Player player, int page) {
        if (!active) {
            sendError(player, "messages.no-active", "&cВыборы сейчас не идут.");
            return;
        }

        if (dialogMode) {
            dialogMenu.openVoteMenu(player);
            return;
        }

        List<String> candidates = new ArrayList<>(votes.keySet());

        int totalPages = Math.max(1, (candidates.size() + 44) / 45);

        if (page < 0) {
            page = totalPages - 1;
        }

        if (page >= totalPages) {
            page = 0;
        }

        pages.put(player.getUniqueId(), page);

        String title = color(getConfig().getString("menu-title", "&6&lВЫБОРЫ"));

        Inventory inventory = Bukkit.createInventory(null, 54, title);

        int startIndex = page * 45;
        int endIndex = Math.min(startIndex + 45, candidates.size());

        int slot = 0;

        for (int i = startIndex; i < endIndex; i++) {
            inventory.setItem(slot++, createCandidateItem(candidates.get(i)));
        }

        inventory.setItem(49, createInfoItem(page, totalPages));

        if (page > 0) {
            inventory.setItem(
                    45,
                    createButton(
                            Material.ARROW,
                            getConfig().getString("menu.previous-name", "&aНазад"),
                            getConfig().getStringList("menu.previous-lore"),
                            "prev"
                    )
            );
        }

        if (page < totalPages - 1) {
            inventory.setItem(
                    53,
                    createButton(
                            Material.ARROW,
                            getConfig().getString("menu.next-name", "&aВперёд"),
                            getConfig().getStringList("menu.next-lore"),
                            "next"
                    )
            );
        }

        player.openInventory(inventory);
        playSound(player, "sounds.open-menu", "BLOCK_NOTE_BLOCK_PLING");
    }

    private ItemStack createCandidateItem(String candidate) {
        ItemStack item = new ItemStack(Material.WRITABLE_BOOK);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.setDisplayName(format(getConfig().getString("menu.candidate-name", "&a%candidate%"), "%candidate%", candidate));

        List<String> lore = new ArrayList<>();

        for (String line : getConfig().getStringList("menu.candidate-lore")) {
            lore.add(format(line, "%candidate%", candidate, "%votes%", String.valueOf(votes.getOrDefault(candidate, 0))));
        }

        meta.setLore(lore);
        meta.getPersistentDataContainer().set(candidateKey, PersistentDataType.STRING, candidate);

        item.setItemMeta(meta);

        return item;
    }

    private ItemStack createInfoItem(int page, int totalPages) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        String time = timeLeft();
        int total = votes.values().stream().mapToInt(Integer::intValue).sum();

        meta.setDisplayName(format(getConfig().getString("menu.info-name", "&eИнформация")));

        List<String> lore = new ArrayList<>();

        for (String line : getConfig().getStringList("menu.info-lore")) {
            lore.add(
                    format(
                            line,
                            "%time%", time,
                            "%total%", String.valueOf(total),
                            "%page%", String.valueOf(page + 1),
                            "%pages%", String.valueOf(totalPages)
                    )
            );
        }

        meta.setLore(lore);

        item.setItemMeta(meta);

        return item;
    }

    private ItemStack createButton(Material material, String name, List<String> lore, String action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();

        if (meta == null) {
            return item;
        }

        meta.setDisplayName(color(name));

        List<String> coloredLore = new ArrayList<>();

        for (String line : lore) {
            coloredLore.add(color(line));
        }

        meta.setLore(coloredLore);
        meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);

        item.setItemMeta(meta);

        return item;
    }

    private List<String> validateCandidates(CommandSender sender, List<String> input) {
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (String name : input) {
            if (name == null || !CANDIDATE_PATTERN.matcher(name).matches()) {
                sendError(sender, "messages.invalid-candidate", "&cНедопустимый ник: &f%candidate%", "%candidate%", name == null ? "" : name);
                return null;
            }

            String lower = name.toLowerCase(Locale.ROOT);

            if (!seen.add(lower)) {
                sendError(sender, "messages.duplicate-candidate", "&cКандидат уже добавлен: &f%candidate%", "%candidate%", name);
                return null;
            }

            result.add(name);
        }

        if (result.size() < 2) {
            sendError(sender, "messages.not-enough-candidates", "&cНужно минимум 2 кандидата.");
            return null;
        }

        return result;
    }

    private void sendInfo(CommandSender sender) {
        sendMessage(sender, "messages.info-header", "&e&lИнформация о выборах");

        if (!active) {
            sendMessage(sender, "messages.info-not-active", "&cСтатус: &7не идут");
            return;
        }

        sendMessage(sender, "messages.info-active", "&aСтатус: &7идут");
        sendMessage(sender, "messages.info-time", "&aОсталось: &f%time%", "%time%", timeLeft());

        int total = votes.values().stream().mapToInt(Integer::intValue).sum();

        sendMessage(sender, "messages.info-total", "&aВсего голосов: &f%total%", "%total%", String.valueOf(total));

        for (Map.Entry<String, Integer> entry : votes.entrySet()) {
            sendMessage(
                    sender,
                    "messages.info-candidate",
                    "&e%candidate% &7- &a%votes%",
                    "%candidate%", entry.getKey(),
                    "%votes%", String.valueOf(entry.getValue())
            );
        }
    }

    private void sendHelp(CommandSender sender) {
        List<String> help = getConfig().getStringList("messages.help");

        if (help.isEmpty()) {
            sendMessage(sender, "messages.usage", "&eИспользование: &a/referendum start <минуты> <ник1> <ник2> ...");
            return;
        }

        for (String line : help) {
            sender.sendMessage(color(line));
        }
    }

    private boolean checkPermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }

        sendError(sender, "messages.no-permission", "&cУ вас нет прав.");
        return false;
    }

    private boolean canUseSub(CommandSender sender, String sub) {
        switch (sub) {
            case "start":
                return sender.hasPermission("pireferendum.start");
            case "menu":
                return sender.hasPermission("pireferendum.menu");
            case "time":
                return sender.hasPermission("pireferendum.time");
            case "info":
            case "inf":
                return sender.hasPermission("pireferendum.info");
            case "stop":
                return sender.hasPermission("pireferendum.stop");
            case "end":
                return sender.hasPermission("pireferendum.end");
            case "reload":
                return sender.hasPermission("pireferendum.reload");
            case "history":
                return sender.hasPermission("pireferendum.history");
            default:
                return false;
        }
    }

    private List<String> filter(List<String> input, String token) {
        List<String> output = new ArrayList<>();
        String lower = token.toLowerCase(Locale.ROOT);

        for (String value : input) {
            if (value.toLowerCase(Locale.ROOT).startsWith(lower)) {
                output.add(value);
            }
        }

        return output;
    }

    private void closeOpenMenus() {
        String title = color(getConfig().getString("menu-title", "&6&lВЫБОРЫ"));

        for (Player player : Bukkit.getOnlinePlayers()) {
            if (title.equals(player.getOpenInventory().getTitle())) {
                player.closeInventory();
            }

            player.closeDialog();
        }
    }

    private void startBossBar() {
        if (!getConfig().getBoolean("bossbar.enabled", true)) {
            return;
        }

        stopBossBar();

        bossBar = Bukkit.createBossBar("", barColor("PURPLE"), barStyle("SOLID"));
        bossBar.setVisible(true);

        for (Player player : Bukkit.getOnlinePlayers()) {
            bossBar.addPlayer(player);
        }

        bossBarTask = Bukkit.getScheduler().runTaskTimer(this, this::updateBossBar, 0L, 20L);
        updateBossBar();
    }

    private void updateBossBar() {
        if (!active || bossBar == null) {
            return;
        }

        long left = Math.max(0L, endTime - System.currentTimeMillis());
        float progress = totalDuration <= 0 ? 0F : (float) Math.min(1.0, Math.max(0.0, left / (double) totalDuration));

        bossBar.setProgress(progress);
        bossBar.setTitle(color(format(getConfig().getString("bossbar.title", "&6&lВЫБОРЫ &7| До конца: &f%time%"), "%time%", timeLeft())));
    }

    private void stopBossBar() {
        if (bossBarTask != null) {
            bossBarTask.cancel();
            bossBarTask = null;
        }

        if (bossBar != null) {
            bossBar.removeAll();
            bossBar = null;
        }
    }

    private BarColor barColor(String def) {
        try {
            return BarColor.valueOf(getConfig().getString("bossbar.color", def).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BarColor.valueOf(def);
        }
    }

    private BarStyle barStyle(String def) {
        try {
            return BarStyle.valueOf(getConfig().getString("bossbar.style", def).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return BarStyle.valueOf(def);
        }
    }

    private void loadHistory() {
        File file = new File(getDataFolder(), "history.yml");

        if (!file.exists()) {
            return;
        }

        YamlConfiguration conf = YamlConfiguration.loadConfiguration(file);
        List<?> list = conf.getList("history");

        if (list == null) {
            return;
        }

        history.clear();

        for (Object object : list) {
            if (!(object instanceof Map<?, ?> raw)) {
                continue;
            }

            Object ts = raw.get("timestamp");
            Object cancelled = raw.get("cancelled");
            Object result = raw.get("result");
            Object total = raw.get("total");
            Object rawResults = raw.get("results");

            if (!(ts instanceof Number) || !(total instanceof Number)) {
                continue;
            }

            Map<String, Integer> results = new LinkedHashMap<>();

            if (rawResults instanceof Map<?, ?> rr) {
                for (Map.Entry<?, ?> entry : rr.entrySet()) {
                    if (entry.getValue() instanceof Number number) {
                        results.put(String.valueOf(entry.getKey()), number.intValue());
                    }
                }
            }

            history.add(
                    new HistoryEntry(
                            ((Number) ts).longValue(),
                            Boolean.TRUE.equals(cancelled),
                            String.valueOf(result),
                            ((Number) total).intValue(),
                            results
                    )
            );
        }

        trimHistory();
    }

    private void recordHistory(boolean cancelled, String result, int total, Map<String, Integer> snapshot) {
        history.add(0, new HistoryEntry(System.currentTimeMillis(), cancelled, result, total, new LinkedHashMap<>(snapshot)));
        trimHistory();
        saveHistory();
    }

    private void trimHistory() {
        int max = Math.max(1, getConfig().getInt("history-size", 15));

        while (history.size() > max) {
            history.remove(history.size() - 1);
        }
    }

    private void saveHistory() {
        File file = new File(getDataFolder(), "history.yml");
        YamlConfiguration conf = new YamlConfiguration();

        List<Map<String, Object>> list = new ArrayList<>();

        for (HistoryEntry entry : history) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("timestamp", entry.timestamp);
            record.put("cancelled", entry.cancelled);
            record.put("result", entry.result);
            record.put("total", entry.total);
            record.put("results", new LinkedHashMap<>(entry.results));
            list.add(record);
        }

        conf.set("history", list);

        try {
            conf.save(file);
        } catch (IOException exception) {
            getLogger().warning("Не удалось сохранить историю выборов: " + exception.getMessage());
        }
    }

    private void sendHistory(CommandSender sender) {
        if (history.isEmpty()) {
            sendMessage(sender, "messages.history-empty", "&cИстория выборов пуста.");
            return;
        }

        SimpleDateFormat dateFormat = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault());

        sendMessage(sender, "messages.history-header", "&6&m----------&r &e&lИСТОРИЯ ВЫБОРОВ &6&m----------");

        int number = 1;

        for (HistoryEntry entry : history) {
            String date = dateFormat.format(new Date(entry.timestamp));

            if (entry.cancelled) {
                sendMessage(
                        sender,
                        "messages.history-cancelled",
                        "&7%number%. &f%date% &7| &cОТМЕНЕНЫ",
                        "%number%", String.valueOf(number),
                        "%date%", date
                );
            } else {
                sendMessage(
                        sender,
                        "messages.history-line",
                        "&7%number%. &f%date% &7| &aПобедитель: &f%result% &7| &e%total% &7голосов",
                        "%number%", String.valueOf(number),
                        "%date%", date,
                        "%result%", entry.result,
                        "%total%", String.valueOf(entry.total)
                );
            }

            number++;
        }
    }

    private void broadcastVoteButton() {
        Component base = component("&7Голосуйте в один клик: ");
        Component button = component(getConfig().getString("broadcast.start-button", "&a[&lПРОГОЛОСОВАТЬ&a]"))
                .clickEvent(ClickEvent.runCommand("/referendum menu"))
                .hoverEvent(HoverEvent.showText(component("&7Открыть меню голосования")));

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(base.append(button));
        }
    }

    Component dialogTitle() {
        if (getConfig().getBoolean("dialog.gradient-title", false)) {
            return gradient(
                    getConfig().getString("dialog.gradient-title-text", "ВЫБОРЫ"),
                    getConfig().getString("dialog.gradient-from", "#FFE57F"),
                    getConfig().getString("dialog.gradient-to", "#FF8F00")
            );
        }

        return configComponent("dialog.title", "&6&lВЫБОРЫ");
    }

    Component gradient(String text, String fromHex, String toHex) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }

        int from = Integer.parseInt(fromHex.replace("#", ""), 16);
        int to = Integer.parseInt(toHex.replace("#", ""), 16);
        int length = text.length();

        List<Component> parts = new ArrayList<>();

        for (int i = 0; i < length; i++) {
            float t = length == 1 ? 0F : (float) i / (length - 1);
            int r = (int) Math.round(lerp((from >> 16) & 0xFF, (to >> 16) & 0xFF, t));
            int g = (int) Math.round(lerp((from >> 8) & 0xFF, (to >> 8) & 0xFF, t));
            int b = (int) Math.round(lerp(from & 0xFF, to & 0xFF, t));
            parts.add(Component.text(String.valueOf(text.charAt(i))).color(TextColor.color(r, g, b)));
        }

        return Component.empty().append(parts.toArray(new Component[0]));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    String timeLeft() {
        long left = endTime - System.currentTimeMillis();

        if (left < 0) {
            left = 0;
        }

        long totalSeconds = left / 1000;
        long minutes = totalSeconds / 60;
        long seconds = totalSeconds % 60;

        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private void sendMessage(CommandSender sender, String path, String def, String... placeholders) {
        sender.sendMessage(format(getConfig().getString(path, def), placeholders));
    }

    void sendError(CommandSender sender, String path, String def, String... placeholders) {
        sendMessage(sender, path, def, placeholders);

        if (sender instanceof Player player) {
            playSound(player, "sounds.error", "ENTITY_VILLAGER_NO");
        }
    }

    void registerVote(Player player, String candidate) {
        if (!active) {
            sendError(player, "messages.no-active", "&cВыборы сейчас не идут.");
            return;
        }

        if (!votes.containsKey(candidate)) {
            return;
        }

        UUID playerId = player.getUniqueId();

        
        if (antiAlt && !playerVotes.containsKey(playerId)) {
            String ip = getIp(player);

            if (ip != null && votedIps.contains(ip)) {
                sendError(player, "messages.ip-already-voted", "&cС этого IP уже голосовали.");
                return;
            }
        }

        
        if (playerVotes.containsKey(playerId)) {
            String previous = playerVotes.get(playerId);

            if (previous.equals(candidate)) {
                sendError(player, "messages.same-vote", "&cВы уже голосуете за &f%candidate%&c.", "%candidate%", candidate);
                return;
            }

            votes.put(previous, votes.get(previous) - 1);
            votes.put(candidate, votes.get(candidate) + 1);
            playerVotes.put(playerId, candidate);

            if (voteStorage != null) {
                voteStorage.saveVote(playerId, player.getName(), candidate);
            }

            String changedTitle = format(getConfig().getString("titles.vote-changed", "&eГолос изменён!"), "%candidate%", candidate);
            String changedSubtitle = format(getConfig().getString("titles.vote-changed-subtitle", "&7Теперь вы голосуете за &f%candidate%"), "%candidate%", candidate);

            player.sendTitle(changedTitle, changedSubtitle, 10, 60, 20);
            sendMessage(player, "messages.vote-changed", "&eВы изменили голос на &f%candidate%&e.", "%candidate%", candidate);
            playSound(player, "sounds.vote-change", "ENTITY_PLAYER_LEVELUP");
            return;
        }

        if (antiAlt) {
            String ip = getIp(player);

            if (ip != null) {
                votedIps.add(ip);

                if (voteStorage != null) {
                    voteStorage.saveIp(ip);
                }
            }
        }

        votes.put(candidate, votes.get(candidate) + 1);
        playerVotes.put(playerId, candidate);

        if (voteStorage != null) {
            voteStorage.saveVote(playerId, player.getName(), candidate);
        }

        String voteTitle = format(getConfig().getString("titles.vote", "&aСпасибо что проголосовали!"), "%candidate%", candidate);
        String voteSubtitle = format(getConfig().getString("titles.vote-subtitle", "&7Ваш голос за &f%candidate%"), "%candidate%", candidate);

        player.sendTitle(voteTitle, voteSubtitle, 10, 60, 20);

        sendMessage(player, "messages.vote-success", "&aВы успешно проголосовали за &e%candidate%&a.", "%candidate%", candidate);
        playSound(player, "sounds.vote", "ENTITY_PLAYER_LEVELUP");
    }

    private String getIp(Player player) {
        InetSocketAddress address = player.getAddress();

        if (address == null) {
            return null;
        }

        return address.getAddress().getHostAddress();
    }

    Map<String, Integer> votes() {
        return votes;
    }

    String currentVote(Player player) {
        return playerVotes.get(player.getUniqueId());
    }

    Component component(String text, String... placeholders) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(rawFormat(text, placeholders));
    }

    Component configComponent(String path, String def, String... placeholders) {
        return component(rawFormat(getConfig().getString(path, def), placeholders));
    }

    private void broadcastMessage(String path, String def, String... placeholders) {
        Bukkit.broadcastMessage(format(getConfig().getString(path, def), placeholders));
    }

    private void broadcastList(String path, String... placeholders) {
        for (String line : getConfig().getStringList(path)) {
            Bukkit.broadcastMessage(format(line, placeholders));
        }
    }

    private void titleAll(String titlePath, String titleDef, String subtitlePath, String subtitleDef, String... placeholders) {
        String title = format(getConfig().getString(titlePath, titleDef), placeholders);
        String subtitle = format(getConfig().getString(subtitlePath, subtitleDef), placeholders);

        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendTitle(title, subtitle, 10, 70, 20);
        }
    }

    void playSound(Player player, String path, String def) {
        String name = getConfig().getString(path, def);

        if (name == null || name.isEmpty()) {
            return;
        }

        try {
            Sound sound = Sound.valueOf(name.toUpperCase(Locale.ROOT));
            player.playSound(player.getLocation(), sound, 1.0F, 1.0F);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void playGlobalSound(String path, String def) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            playSound(player, path, def);
        }
    }

    private String format(String text, String... placeholders) {
        return color(rawFormat(text, placeholders));
    }

    private String rawFormat(String text, String... placeholders) {
        if (text == null) {
            return "";
        }

        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            text = text.replace(placeholders[i], placeholders[i + 1]);
        }

        return text;
    }

    private String color(String text) {
        if (text == null) {
            return "";
        }

        return ChatColor.translateAlternateColorCodes('&', text);
    }

    
    
    

                                                                            
    private void saveActiveVote() {
        try {
            File file = new File(getDataFolder(), "active.yml");
            YamlConfiguration conf = new YamlConfiguration();

            conf.set("active", active);
            conf.set("endTime", endTime);
            conf.set("totalDuration", totalDuration);

            if (votes != null && !votes.isEmpty()) {
                for (Map.Entry<String, Integer> entry : votes.entrySet()) {
                    conf.set("votes." + sanitizeKey(entry.getKey()), entry.getValue());
                }
            }

            if (playerVotes != null && !playerVotes.isEmpty()) {
                for (Map.Entry<UUID, String> entry : playerVotes.entrySet()) {
                    conf.set("playerVotes." + entry.getKey().toString(), entry.getValue());
                }
            }

            if (votedIps != null && !votedIps.isEmpty()) {
                conf.set("votedIps", new ArrayList<>(votedIps));
            }

            conf.save(file);
        } catch (Throwable t) {
            getLogger().warning("Не удалось сохранить активное голосование: " + t.getMessage());
        }
    }

                                                                            
    private void loadActiveVote() {
        try {
            File file = new File(getDataFolder(), "active.yml");
            if (!file.exists()) {
                return;
            }

            YamlConfiguration conf = YamlConfiguration.loadConfiguration(file);

            if (!conf.getBoolean("active", false)) {
                file.delete();
                return;
            }

            long savedEnd = conf.getLong("endTime", 0);
            long now = System.currentTimeMillis();

            if (savedEnd <= now) {
                
                file.delete();
                return;
            }

Map<String, Integer> dbTally = voteStorage == null ? Map.of() : voteStorage.tally();
        Set<String> dbIps = voteStorage == null ? Set.of() : voteStorage.votedIps();

        votes.clear();
        playerVotes.clear();
        votedIps.clear();

        
        if (dbTally != null && !dbTally.isEmpty()) {
            for (Map.Entry<String, Integer> entry : dbTally.entrySet()) {
                votes.put(entry.getKey(), entry.getValue());
            }
        } else if (conf.getConfigurationSection("votes") != null) {
            for (String key : conf.getConfigurationSection("votes").getKeys(false)) {
                votes.put(key, conf.getInt("votes." + key, 0));
            }
        }

if (voteStorage != null) {
            
            playerVotes.putAll(voteStorage.allVotes());
            
            votedIps.addAll(voteStorage.votedIps());
        }

        List<String> ips = conf.getStringList("votedIps");
        votedIps.addAll(ips);

            active = true;
            endTime = savedEnd;
            totalDuration = conf.getLong("totalDuration", savedEnd - now);

            long remainingTicks = Math.max(1, (savedEnd - now) / 50);
            if (endTask != null) {
                endTask.cancel();
            }
            endTask = Bukkit.getScheduler().runTaskLater(this, (Runnable) this::finishReferendum, remainingTicks);

            startBossBar();

            getLogger().info("Восстановлено активное голосование: " + votes.keySet());
        } catch (Throwable t) {
            getLogger().warning("Не удалось восстановить голосование: " + t.getMessage());
        }
    }

    private void deleteActiveVote() {
        try {
            File file = new File(getDataFolder(), "active.yml");
            if (file.exists()) {
                file.delete();
            }
        } catch (Throwable ignored) {
        }
    }

    private static String sanitizeKey(String key) {
        return key == null ? "" : key.replace('.', '_').replace(':', '_');
    }
}