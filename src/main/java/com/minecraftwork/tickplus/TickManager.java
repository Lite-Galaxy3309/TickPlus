package com.minecraftwork.tickplus;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

/**
 * 真正干活的地方: 维护随机刻速度与时间流逝倍率。
 *
 * <h2>随机刻</h2>
 * 直接写世界的 {@code randomTickSpeed} 游戏规则。原版每秒随机刻 = 20 × randomTickSpeed
 * (每个区块每 tick 抽 randomTickSpeed 次), 所以把它调大就等于加速作物生长 / 树叶腐烂 /
 * 火焰蔓延等一切依赖随机刻的行为。
 *
 * <h2>时间流逝</h2>
 * 1.20.1 的服务端 tick 速率(20 TPS)无法通过 API 修改, 所以这里用"补时间"的方式实现加速:
 * 每个服务端 tick 额外把世界的 fullTime 往前推进 {@code multiplier - 1} 刻。
 * 总效果 = 现实 1 秒推进 {@code 20 × multiplier} 刻世界时间, 例如 multiplier=60 时,
 * 现实 1 分钟 = 世界 1 小时, 昼夜、月相都会按倍率飞快变化。
 */
public final class TickManager {

    /** 原版 randomTickSpeed 的默认值。 */
    public static final int VANILLA_RANDOM_TICK_SPEED = 3;

    private final TickPlusPlugin plugin;

    private int defaultRandomTickSpeed = VANILLA_RANDOM_TICK_SPEED;
    private double defaultTimeMultiplier = 1.0D;
    private double maxTimeMultiplier = 1000.0D;
    private int maxRandomTickSpeed = 100_000;
    private boolean restoreOnDisable = true;
    private boolean logChanges = true;

    private double timeMultiplier = 1.0D;
    private double timeCarry = 0.0D;
    private BukkitTask timeTask;

    TickManager(final TickPlusPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * 读取 config.yml。
     *
     * <p>只刷新配置项, 不会重置当前已生效的随机刻速度 / 时间倍率, 因此可以安全地
     * 用于 {@code /tick reload}。</p>
     */
    void load() {
        this.plugin.reloadConfig();

        this.defaultRandomTickSpeed = Math.max(0,
                this.plugin.getConfig().getInt("default-random-tick-speed", VANILLA_RANDOM_TICK_SPEED));
        this.defaultTimeMultiplier = Math.max(1.0D,
                this.plugin.getConfig().getDouble("default-time-multiplier", 1.0D));
        this.maxTimeMultiplier = Math.max(this.defaultTimeMultiplier,
                this.plugin.getConfig().getDouble("max-time-multiplier", 1000.0D));
        this.maxRandomTickSpeed = Math.max(1,
                this.plugin.getConfig().getInt("max-random-tick-speed", 100_000));
        this.restoreOnDisable = this.plugin.getConfig().getBoolean("restore-on-disable", true);
        this.logChanges = this.plugin.getConfig().getBoolean("log-changes", true);

        // 新的上限可能比当前值更小, 需要重新裁剪一次。
        this.timeMultiplier = Math.max(1.0D, Math.min(this.maxTimeMultiplier, this.timeMultiplier));
        restartTimeTask();
    }

    // ------------------------------------------------------------------
    // 随机刻
    // ------------------------------------------------------------------

    public int getDefaultRandomTickSpeed() {
        return this.defaultRandomTickSpeed;
    }

    public int getMaxRandomTickSpeed() {
        return this.maxRandomTickSpeed;
    }

    /** 读取当前实际的随机刻速度(以第一个已加载世界为准)。 */
    public int getCurrentRandomTickSpeed() {
        final List<World> worlds = Bukkit.getWorlds();
        if (worlds.isEmpty()) {
            return this.defaultRandomTickSpeed;
        }
        final Integer value = worlds.get(0).getGameRuleValue(GameRule.RANDOM_TICK_SPEED);
        return value == null ? this.defaultRandomTickSpeed : value;
    }

    /**
     * 把随机刻速度应用到所有已加载的世界。
     *
     * @param value 目标值, 会被裁剪到 [0, maxRandomTickSpeed]
     * @return 实际写入的值
     */
    public int applyRandomTickSpeed(final int value) {
        final int applied = Math.max(0, Math.min(this.maxRandomTickSpeed, value));
        for (final World world : Bukkit.getWorlds()) {
            world.setGameRule(GameRule.RANDOM_TICK_SPEED, applied);
        }
        if (this.logChanges) {
            this.plugin.getLogger().info("随机刻速度 -> " + applied);
        }
        return applied;
    }

    // ------------------------------------------------------------------
    // 时间流逝
    // ------------------------------------------------------------------

    public double getDefaultTimeMultiplier() {
        return this.defaultTimeMultiplier;
    }

    public double getMaxTimeMultiplier() {
        return this.maxTimeMultiplier;
    }

    public double getTimeMultiplier() {
        return this.timeMultiplier;
    }

    /**
     * 设置时间流逝倍率。
     *
     * @param multiplier 1.0 = 原版速度, 2.0 = 两倍速, 以此类推
     * @return 实际生效的倍率
     */
    public double setTimeMultiplier(final double multiplier) {
        final double applied = Math.max(1.0D, Math.min(this.maxTimeMultiplier, multiplier));
        this.timeMultiplier = applied;
        this.timeCarry = 0.0D;
        restartTimeTask();
        if (this.logChanges) {
            this.plugin.getLogger().info("时间流逝倍率 -> " + formatMultiplier(applied));
        }
        return applied;
    }

    /** 时间加速任务是否正在运行。 */
    public boolean isTimeTaskRunning() {
        return this.timeTask != null;
    }

    private void restartTimeTask() {
        if (this.timeTask != null) {
            this.timeTask.cancel();
            this.timeTask = null;
        }
        if (this.timeMultiplier > 1.0D) {
            // 每个服务端 tick 执行一次
            this.timeTask = Bukkit.getScheduler().runTaskTimer(this.plugin, this::advanceTime, 1L, 1L);
        }
    }

    /**
     * 每 tick 补时间。
     *
     * <p>目标: 每 tick 让世界时间前进 {@code timeMultiplier} 刻。服务端自己会走 1 刻
     * (doDaylightCycle=true 时), 所以这里只补差额。倍率带小数时用进位累加器平滑处理。</p>
     */
    private void advanceTime() {
        this.timeCarry += this.timeMultiplier;
        final long wholeTicks = (long) Math.floor(this.timeCarry);
        if (wholeTicks <= 0L) {
            return;
        }
        this.timeCarry -= wholeTicks;

        for (final World world : Bukkit.getWorlds()) {
            final long natural = isDaylightCycleRunning(world) ? 1L : 0L;
            final long extra = wholeTicks - natural;
            if (extra <= 0L) {
                continue;
            }
            long target = world.getFullTime() + extra;
            if (target < 0L) {
                target = 0L;
            }
            try {
                world.setFullTime(target);
            } catch (final RuntimeException ex) {
                // 某些实现会在时间越界时抛异常, 忽略即可, 下个 tick 会继续。
                this.plugin.getLogger().warning("推进世界时间失败(" + world.getName() + "): " + ex.getMessage());
            }
        }
    }

    private boolean isDaylightCycleRunning(final World world) {
        try {
            final Boolean value = world.getGameRuleValue(GameRule.DO_DAYLIGHT_CYCLE);
            return value == null || value;
        } catch (final Throwable ignored) {
            return true;
        }
    }

    // ------------------------------------------------------------------
    // 恢复 / 状态
    // ------------------------------------------------------------------

    /** 全部恢复默认(随机刻 + 时间倍率)。 */
    public void resetAll() {
        applyRandomTickSpeed(this.defaultRandomTickSpeed);
        setTimeMultiplier(this.defaultTimeMultiplier);
    }

    /** 插件卸载 / 服务器关闭时的清理。 */
    void shutdown() {
        if (this.timeTask != null) {
            this.timeTask.cancel();
            this.timeTask = null;
        }
        if (this.restoreOnDisable) {
            try {
                applyRandomTickSpeed(this.defaultRandomTickSpeed);
            } catch (final Throwable ignored) {
                // 关闭过程中世界可能已经卸载, 忽略。
            }
        }
        this.timeMultiplier = 1.0D;
        this.timeCarry = 0.0D;
    }

    public static String formatMultiplier(final double multiplier) {
        if (multiplier == Math.rint(multiplier)) {
            return String.valueOf((long) multiplier);
        }
        return String.format(java.util.Locale.ROOT, "%.2f", multiplier);
    }
}
