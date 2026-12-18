package com.minecraftwork.tickplus;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * TickPlus —— 通过 {@code /tick} 指令加速随机刻速度与时间流逝。
 *
 * <p>目标平台: Paper 1.20.1 (Java 17)</p>
 *
 * <ul>
 *     <li>{@code /tick rate <值|default>} —— 修改 randomTickSpeed 游戏规则</li>
 *     <li>{@code /tick time <倍率|default>} —— 按倍率推进世界时间</li>
 * </ul>
 */
public final class TickPlusPlugin extends JavaPlugin {

    private TickManager tickManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.tickManager = new TickManager(this);
        this.tickManager.load();

        final TickCommand executor = new TickCommand(this, this.tickManager);
        final PluginCommand command = getCommand("tick");
        if (command == null) {
            getLogger().severe("plugin.yml 中没有注册 tick 指令, 插件无法工作!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        command.setExecutor(executor);
        command.setTabCompleter(executor);

        getLogger().info("TickPlus 已启用 | 随机刻默认值=" + this.tickManager.getDefaultRandomTickSpeed()
                + " | 当前随机刻=" + this.tickManager.getCurrentRandomTickSpeed()
                + " | 时间倍率上限=" + this.tickManager.getMaxTimeMultiplier());
    }

    @Override
    public void onDisable() {
        if (this.tickManager != null) {
            this.tickManager.shutdown();
        }
        getLogger().info("TickPlus 已停用");
    }
}
