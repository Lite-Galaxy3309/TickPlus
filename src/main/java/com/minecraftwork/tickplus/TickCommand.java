package com.minecraftwork.tickplus;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * {@code /tick} 指令。
 *
 * <pre>
 * /tick rate &lt;值|default&gt;    设置随机刻速度
 * /tick time &lt;倍率|default&gt;   设置时间流逝倍率
 * /tick status                查看当前状态
 * /tick reset                 全部恢复默认
 * /tick reload                重新加载 config.yml
 * </pre>
 */
public final class TickCommand implements CommandExecutor, TabCompleter {

    private static final String PREFIX = ChatColor.DARK_AQUA + "[TickPlus] " + ChatColor.RESET;

    private static final List<String> SUB_COMMANDS =
            Arrays.asList("help", "rate", "time", "status", "reset", "reload");
    private static final List<String> RATE_SUGGESTIONS =
            Arrays.asList("default", "3", "10", "30", "100", "500");
    private static final List<String> TIME_SUGGESTIONS =
            Arrays.asList("default", "2", "5", "10", "60", "240");

    private final TickPlusPlugin plugin;
    private final TickManager manager;

    TickCommand(final TickPlusPlugin plugin, final TickManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command,
                             final String label, final String[] args) {
        if (!sender.hasPermission("tickplus.use")) {
            error(sender, "你没有权限使用该指令。");
            return true;
        }
        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "rate":
            case "random":
            case "randomtick":
                return handleRate(sender, label, args);
            case "time":
            case "timescale":
            case "speed":
                return handleTime(sender, label, args);
            case "status":
            case "info":
                if (!sender.hasPermission("tickplus.status")) {
                    error(sender, "你没有权限查看状态。");
                    return true;
                }
                sendStatus(sender);
                return true;
            case "reset":
            case "clear":
                if (!sender.hasPermission("tickplus.reset")) {
                    error(sender, "你没有权限执行该操作。");
                    return true;
                }
                manager.resetAll();
                success(sender, "已全部恢复默认: 随机刻速度 = " + manager.getCurrentRandomTickSpeed()
                        + ", 时间流逝倍率 = " + TickManager.formatMultiplier(manager.getTimeMultiplier()) + "x");
                return true;
            case "reload":
                if (!sender.hasPermission("tickplus.reset")) {
                    error(sender, "你没有权限执行该操作。");
                    return true;
                }
                manager.load();
                success(sender, "config.yml 已重新加载。");
                return true;
            case "help":
            default:
                sendHelp(sender, label);
                return true;
        }
    }

    // ------------------------------------------------------------------
    // /tick rate <值|default>
    // ------------------------------------------------------------------

    private boolean handleRate(final CommandSender sender, final String label, final String[] args) {
        if (!sender.hasPermission("tickplus.rate")) {
            error(sender, "你没有权限修改随机刻速度。");
            return true;
        }
        if (args.length < 2) {
            error(sender, "用法: /" + label + " rate <数值|default>");
            return true;
        }

        final String raw = args[1];
        final int applied;
        if (isDefault(raw)) {
            applied = manager.applyRandomTickSpeed(manager.getDefaultRandomTickSpeed());
            success(sender, "随机刻速度已恢复默认值: " + ChatColor.YELLOW + applied
                    + ChatColor.RESET + " (原版默认 " + TickManager.VANILLA_RANDOM_TICK_SPEED + ")");
        } else {
            final int value;
            try {
                value = Integer.parseInt(raw.trim());
            } catch (final NumberFormatException ex) {
                error(sender, "“" + raw + "”不是有效的整数, 例如: /" + label + " rate 20");
                return true;
            }
            if (value < 0) {
                error(sender, "随机刻速度不能为负数。");
                return true;
            }
            if (value > manager.getMaxRandomTickSpeed()) {
                error(sender, "数值过大, 上限为 " + manager.getMaxRandomTickSpeed()
                        + " (可在 config.yml 中调整 max-random-tick-speed)。");
                return true;
            }
            applied = manager.applyRandomTickSpeed(value);
            success(sender, "随机刻速度: " + ChatColor.YELLOW + applied + ChatColor.RESET
                    + "  (每秒随机刻次数 = 20 × " + applied + " = " + (20L * applied) + ")");
            if (applied > 500) {
                warn(sender, "数值偏高, 可能会造成服务器卡顿。");
            }
        }

        broadcastIfNeeded(sender, "随机刻速度被设置为 " + applied);
        return true;
    }

    // ------------------------------------------------------------------
    // /tick time <倍率|default>
    // ------------------------------------------------------------------

    private boolean handleTime(final CommandSender sender, final String label, final String[] args) {
        if (!sender.hasPermission("tickplus.time")) {
            error(sender, "你没有权限修改时间流逝倍率。");
            return true;
        }
        if (args.length < 2) {
            error(sender, "用法: /" + label + " time <倍率|default>");
            return true;
        }

        final String raw = args[1];
        final double applied;
        if (isDefault(raw)) {
            applied = manager.setTimeMultiplier(manager.getDefaultTimeMultiplier());
            success(sender, "时间流逝倍率已恢复默认: " + ChatColor.YELLOW
                    + TickManager.formatMultiplier(applied) + "x");
        } else {
            final double value;
            try {
                value = Double.parseDouble(raw.trim());
            } catch (final NumberFormatException ex) {
                error(sender, "“" + raw + "”不是有效的数字, 例如: /" + label + " time 10");
                return true;
            }
            if (Double.isNaN(value) || value < 1.0D) {
                error(sender, "倍率必须 ≥ 1.0 (1.0 即原版速度)。");
                return true;
            }
            if (value > manager.getMaxTimeMultiplier()) {
                error(sender, "倍率过大, 上限为 " + TickManager.formatMultiplier(manager.getMaxTimeMultiplier())
                        + "x (可在 config.yml 中调整 max-time-multiplier)。");
                return true;
            }
            applied = manager.setTimeMultiplier(value);
            success(sender, "时间流逝倍率: " + ChatColor.YELLOW + TickManager.formatMultiplier(applied)
                    + "x" + ChatColor.RESET + "  (现实 1 秒 ≈ 世界 " + (20L * (long) Math.ceil(applied))
                    + " 刻, 现实中 1 分钟 ≈ 世界 " + TickManager.formatMultiplier(applied) + " 分钟)");
        }

        broadcastIfNeeded(sender, "时间流逝倍率被设置为 " + TickManager.formatMultiplier(applied) + "x");
        return true;
    }

    // ------------------------------------------------------------------
    // /tick status
    // ------------------------------------------------------------------

    private void sendStatus(final CommandSender sender) {
        sender.sendMessage(ChatColor.DARK_AQUA + "===== TickPlus 状态 =====");
        sender.sendMessage(ChatColor.GRAY + "随机刻速度: " + ChatColor.YELLOW
                + manager.getCurrentRandomTickSpeed()
                + ChatColor.GRAY + "  (默认 " + manager.getDefaultRandomTickSpeed()
                + ", 原版 " + TickManager.VANILLA_RANDOM_TICK_SPEED + ")");
        sender.sendMessage(ChatColor.GRAY + "时间流逝倍率: " + ChatColor.YELLOW
                + TickManager.formatMultiplier(manager.getTimeMultiplier()) + "x"
                + ChatColor.GRAY + "  (默认 " + TickManager.formatMultiplier(manager.getDefaultTimeMultiplier())
                + "x, 加速任务" + (manager.isTimeTaskRunning() ? "运行中" : "未运行") + ")");

        try {
            final double[] tps = Bukkit.getTPS();
            sender.sendMessage(ChatColor.GRAY + "服务器 TPS: " + ChatColor.YELLOW
                    + String.format(Locale.ROOT, "%.2f / %.2f / %.2f", tps[0], tps[1], tps[2])
                    + ChatColor.GRAY + "  MSPT: " + ChatColor.YELLOW
                    + String.format(Locale.ROOT, "%.2f", Bukkit.getAverageTickTime()));
        } catch (final Throwable ignored) {
            // 非 Paper 端 / API 变动时忽略
        }

        final StringBuilder worlds = new StringBuilder();
        for (final World world : Bukkit.getWorlds()) {
            if (worlds.length() > 0) {
                worlds.append(", ");
            }
            worlds.append(world.getName());
            final Boolean cycle = world.getGameRuleValue(org.bukkit.GameRule.DO_DAYLIGHT_CYCLE);
            if (cycle != null && !cycle) {
                worlds.append("(昼夜循环已关闭)");
            }
        }
        sender.sendMessage(ChatColor.GRAY + "世界: " + ChatColor.WHITE + worlds);
    }

    private void sendHelp(final CommandSender sender, final String label) {
        sender.sendMessage(ChatColor.DARK_AQUA + "===== TickPlus 帮助 =====");
        sender.sendMessage(ChatColor.YELLOW + "/" + label + " rate <数值|default>"
                + ChatColor.GRAY + "  设置随机刻速度 (作物/树叶/火焰等)");
        sender.sendMessage(ChatColor.YELLOW + "/" + label + " time <倍率|default>"
                + ChatColor.GRAY + "  加速时间流逝 (昼夜循环), 1.0 = 原版");
        sender.sendMessage(ChatColor.YELLOW + "/" + label + " status"
                + ChatColor.GRAY + "  查看当前状态");
        sender.sendMessage(ChatColor.YELLOW + "/" + label + " reset"
                + ChatColor.GRAY + "  全部恢复默认");
        sender.sendMessage(ChatColor.YELLOW + "/" + label + " reload"
                + ChatColor.GRAY + "  重新加载 config.yml");
    }

    // ------------------------------------------------------------------
    // Tab 补全
    // ------------------------------------------------------------------

    @Override
    public List<String> onTabComplete(final CommandSender sender, final Command command,
                                      final String alias, final String[] args) {
        final List<String> result = new ArrayList<>();
        if (!sender.hasPermission("tickplus.use")) {
            return result;
        }

        if (args.length == 1) {
            final String prefix = args[0].toLowerCase(Locale.ROOT);
            for (final String sub : SUB_COMMANDS) {
                if (sub.startsWith(prefix)) {
                    result.add(sub);
                }
            }
            return result;
        }

        if (args.length == 2) {
            final String sub = args[0].toLowerCase(Locale.ROOT);
            final String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> source = null;
            if (sub.equals("rate") || sub.equals("random") || sub.equals("randomtick")) {
                source = RATE_SUGGESTIONS;
            } else if (sub.equals("time") || sub.equals("timescale") || sub.equals("speed")) {
                source = TIME_SUGGESTIONS;
            }
            if (source != null) {
                for (final String candidate : source) {
                    if (candidate.startsWith(prefix)) {
                        result.add(candidate);
                    }
                }
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 工具方法
    // ------------------------------------------------------------------

    private static boolean isDefault(final String raw) {
        return raw.equalsIgnoreCase("default") || raw.equalsIgnoreCase("reset")
                || raw.equalsIgnoreCase("vanilla") || raw.equalsIgnoreCase("默认");
    }

    private void broadcastIfNeeded(final CommandSender sender, final String action) {
        if (sender instanceof org.bukkit.command.ConsoleCommandSender) {
            Bukkit.getOnlinePlayers().stream()
                    .filter(player -> player.hasPermission("tickplus.status"))
                    .forEach(player -> player.sendMessage(PREFIX + ChatColor.GRAY
                            + "控制台把" + action));
        }
    }

    private static void success(final CommandSender sender, final String message) {
        sender.sendMessage(PREFIX + ChatColor.GREEN + message);
    }

    private static void warn(final CommandSender sender, final String message) {
        sender.sendMessage(PREFIX + ChatColor.GOLD + message);
    }

    private static void error(final CommandSender sender, final String message) {
        sender.sendMessage(PREFIX + ChatColor.RED + message);
    }
}
