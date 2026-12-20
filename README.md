# WorkBuddy 签到助手（Android）

WorkBuddy 多账号管理 + 每日签到 + 派小猫旅行的安卓 App。Token 只存本机（AES-256 加密），可设每日定时自动执行，完成后发通知。

**📦 下载安装**：到 [Releases](../../releases) 下载最新 `WorkBuddyCheckin-x.x.x-debug.apk` 直接安装即可。

**✨ 特性**：App 内网页扫码登录（免手动抓 Token）｜多账号并发签到｜派小猫旅行闭环｜每日定时 + 通知｜深色模式跟随系统｜凭据加密不出本机

> ⚠️ **合规提示**：请只对**你自己的账号**使用。平台活动条款写明「严禁刷量、多账号套利…非正常使用路径触发风控，平台有权取消领取资格并回收奖励」。多账号自动签到存在被风控的风险，请自行评估并承担。本项目**不含**任何自动向模型发起对话/刷活跃的功能。

## 功能

| 功能 | 说明 |
| --- | --- |
| 多账号管理 | 增删改查、启用/停用；Token 用 `EncryptedSharedPreferences`（AES-256）加密存储，不进日志、不进备份 |
| 一键签到 | 并发（4 线程）对所有启用账号执行每日签到；服务端返回「已签到」时自动回查复核，防日边界竞态假成功 |
| 派小猫旅行 | 闭环：已到达→领奖励；空闲→派遣（随机或固定地点）；达每日上限自动跳过；旅行中只报倒计时 |
| 每日定时 | WorkManager 每日定时执行（默认 09:00），App 未打开、设备重启后仍会执行 |
| 结果通知 | 运行结束推送汇总通知（成功/失败账号数） |
| 运行日志 | 最近 200 条运行明细，随时回看 |
| Token 到期提醒 | 账号列表直接显示 Token 有效期（离线解析 JWT exp），过期标红 |

## 接口说明（与开源 workbuddy-multi-checkin 的接口约定一致）

- 签到（`https://<domain>/v2`）：
  - `POST /billing/meter/checkin-activity-status` 状态查询（`data.today_checked_in` 等）
  - `POST /billing/meter/daily-checkin` 领取签到（`code=0` 成功；`code=10001`/msg 含「已签到」为幂等）
- 派小猫旅行（`https://www.workbuddy.cn`，路径**不带** `/v2`）：
  - `GET /activity/growth/buddy/travel/status`、`GET /activity/growth/buddy/travel/config`
  - `POST /activity/growth/buddy/travel/claim`、`POST /activity/growth/buddy/travel/depart`（body `{"location_id": id}`）
- 鉴权：`Authorization: Bearer <JWT>`；域名候选自动回退：`www.workbuddy.cn` → `www.codebuddy.cn` → `copilot.tencent.com`

## Token 怎么来

App 本身不做登录（平台登录方式可能变动），请手动把账号的 Access Token（JWT）粘贴进来，来源任选：

1. WorkBuddy 网页端（`https://www.workbuddy.cn`）登录后，F12 → Network → 任意 API 请求的 `Authorization: Bearer eyJ...`；
2. 桌面客户端本地登录态（如 `workbuddy-multi-checkin --capture` 提取出来的 Token）。

Token 有效期约 30 天，过期后在「编辑账号」里更新即可。

## 构建

### Android Studio（推荐）

1. 用 Android Studio（Hedgehog 及以上）打开项目根目录 `workbuddy-checkin-android/`
2. 等待 Gradle Sync 完成
3. Run ▶（或 `Build → Build APK(s)`），产物在 `app/build/outputs/apk/debug/`

### 命令行

前置：JDK 17 + Android SDK（API 34）+ 配置 `ANDROID_HOME`。

```bash
cd workbuddy-checkin-android
./gradlew assembleDebug        # 调试包
./gradlew assembleRelease      # 发布包（需自行配置签名）
```

已附带 `gradlew` 与 `gradle-wrapper.jar`（官方 Gradle 8.2），无需本地安装 Gradle。
如果克隆时丢了 wrapper，可执行 `gradle wrapper --gradle-version 8.2` 重新生成。

> ✅ 本项目已在 JDK 17 + Android SDK 34 环境下实测构建通过（`assembleDebug` BUILD SUCCESSFUL），产出约 7.7MB 的 debug APK。

## 使用

1. 打开 App → 右上角菜单 → **网页登录添加账号（扫码）** → 在内置浏览器里扫码/登录 WorkBuddy → 自动抓取凭证并验证保存（不用碰 F12）
2. 手动添加（备用）：右下角 **+** → 填备注名、粘贴 Token（域名留默认）→ 保存
3. 菜单 → **立即签到**（或「签到 + 派小猫旅行」）
4. 菜单 → **定时与设置** → 打开「每日自动签到」，设置执行时间
5. 系统设置里把本应用设为「不受省电限制 / 允许后台活动」，避免定时任务被系统杀掉

### 凭证获取的三种方式（优先级从高到低）

| 方式 | 操作 | 说明 |
| --- | --- | --- |
| App 内网页登录 | 菜单 → 网页登录添加账号 | 自动从 localStorage/IndexedDB 提取 JWT；找不到则自动改用会话 Cookie，登录后自动验证有效性 |
| 手动粘贴 Token | F12 → 控制台脚本 / 桌面工具 --capture | 约 30 天过期，列表会标红提醒 |
| 桌面工具提取 | workbuddy-multi-checkin --capture | 从本机客户端登录态提取，发到手机粘贴 |

## 目录结构

```
app/src/main/java/com/wbcheckin/app/
├─ MainActivity.kt          账号列表 + 手动触发
├─ AccountEditActivity.kt   添加/编辑账号
├─ LogActivity.kt           运行日志
├─ SettingsActivity.kt      定时与设置
├─ data/                    Account / AccountStore(加密) / LogStore
├─ net/WorkBuddyClient.kt   签到 & 旅行接口封装（含幂等复核、域名回退）
├─ net/CheckInRunner.kt     执行器（手动与定时共用一套逻辑）
├─ work/CheckInWorker.kt    WorkManager 每日任务 + 调度
├─ ui/AccountAdapter.kt     列表适配器
└─ util/                    JwtUtil(到期解析/脱敏) / Notifier
```

## 安全设计

- Token 使用 `EncryptedSharedPreferences`（AES-256-GCM/SIV）落盘，`allowBackup=false`
- 日志与通知中 Token 一律脱敏（`eyJxxxxxx...xxxx`），完整值不出现在任何输出
- App 仅请求 `INTERNET` 与 `POST_NOTIFICATIONS` 两个权限；不采集、不上传任何数据
