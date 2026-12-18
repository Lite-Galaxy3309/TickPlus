# TickPlus — Paper 1.20.1 加速插件

通过 `/tick` 指令加速 **随机刻速度（randomTickSpeed）** 与 **世界时间流逝（昼夜循环）**。

---

## 指令

| 指令 | 说明 |
| --- | --- |
| `/tick rate <数值>` | 设置随机刻速度（写入所有世界的 `randomTickSpeed` 游戏规则） |
| `/tick rate default` | 恢复随机刻速度的默认值（原版为 `3`） |
| `/tick time <倍率>` | 设置时间流逝倍率，`1.0` = 原版速度，`10` = 十倍速 |
| `/tick time default` | 恢复时间流逝倍率为默认（`1.0`） |
| `/tick status` | 查看当前随机刻、倍率、TPS / MSPT、世界列表 |
| `/tick reset` | 随机刻 + 时间倍率一起恢复默认 |
| `/tick reload` | 重新读取 `config.yml`（不会重置当前生效值） |
| `/tick help` | 帮助 |

指令别名：`/tickplus`、`/tplus`、`/acceltick`

> 也接受 `reset` / `vanilla` / `默认` 作为 `default` 的同义词。

## 它到底做了什么

### 1. 随机刻速度

原版每个区块每游戏刻会做 `randomTickSpeed` 次随机抽取，控制**作物生长、树苗长树、树叶腐烂、草蔓延、火焰蔓延、冰块融化、蘑菇扩散**等。

* 原版默认值：`3`（即每秒 20 × 3 = 60 次随机刻）
* `/tick rate 100` → 每秒 2000 次随机刻，作物几乎瞬间成熟

### 2. 时间流逝倍率

Paper 1.20.1 的**服务端 tick 速率（固定 20 TPS）无法通过插件 API 修改**（`/tick rate` 是 1.20.3+ 才有的原版功能，`TickRateManager` 在 1.20.1 里不存在）。

所以这里用「补时间」的方式实现加速：每个服务端 tick 额外把世界的完整时间 `fullTime` 往前推进，让世界时间以 N 倍速度流逝。

* `/tick time 60` → 现实 1 分钟 = 世界 1 小时，昼夜飞速交替
* 带小数的倍率（如 `2.5`）会用进位累加器平滑处理，不会抖动
* 世界关闭了「昼夜循环」（`doDaylightCycle=false`）时会自动改为全量推进
* 只支持 **≥ 1.0** 的加速，不支持减速

## 权限

| 权限 | 默认 | 说明 |
| --- | --- | --- |
| `tickplus.use` | op | 使用 `/tick`（默认已包含下面全部子权限） |
| `tickplus.rate` | op | 修改随机刻速度 |
| `tickplus.time` | op | 修改时间流逝倍率 |
| `tickplus.status` | op | 查看状态 |
| `tickplus.reset` | op | `reset` / `reload` |

## 配置（`plugins/TickPlus/config.yml`）

```yaml
default-random-tick-speed: 3      # /tick rate default 恢复到的值
default-time-multiplier: 1.0      # /tick time default 恢复到的倍率
max-time-multiplier: 1000.0       # 倍率上限
max-random-tick-speed: 100000     # 随机刻上限
restore-on-disable: true          # 卸载/关服时自动把随机刻恢复默认
log-changes: true                 # 控制台记录每次修改
```

## 安装

1. 把 `TickPlus-1.0.0.jar` 丢进服务器的 `plugins/` 目录
2. 重启服务器（Paper 1.20.1，Java 17+）

## 从源码构建

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
mvn -B clean package
# 产物: target/TickPlus-1.0.0.jar
```

依赖 `io.papermc.paper:paper-api:1.20.1-R0.1-SNAPSHOT`（来自 `https://repo.papermc.io/repository/maven-public/`），
编译目标为 Java 17（`maven-compiler-plugin` 的 `<release>17</release>`）。

## 注意事项

* 随机刻速度设得过大（比如几十万）会让服务器瞬间卡死，`config.yml` 里可以调低上限。
* 时间倍率过高时昼夜变化会非常快，怪物刷新、村庄判定等都会跟着加速。
* 插件停用/服务器关闭时（`restore-on-disable: true`）会自动把随机刻写回默认值，
  避免下次开服残留一个夸张的数值。
