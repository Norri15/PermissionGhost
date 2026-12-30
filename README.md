# 权限动态隐身器（PermissionGhost）

基于 **LSPosed / Xposed** 的 Android 隐私模块：不做全局固定伪装，而是按**用户操作行为**动态控制定位、相机、麦克风权限——平时隐身，点击「附近商家」「扫一扫」「按住说话」这类按钮的瞬间才临时放行真实权限，倒计时结束自动收回。

- 模块包名：`com.dynperm.ghost`
- 版本：`1.0.1`（versionCode 2）
- 更新日志：**v1.0.1** 修复首版中各卡片内多个子控件叠在同一位置、导致文字重叠的问题，并新增卡片布局回归测试；**v1.0.0** 首个版本
- 适用环境：Android 8.0+（minSdk 26，targetSdk 34），LSPosed（API 93+，使用 New XSharedPreferences）
- 源码仓库：<https://github.com/Norri15/PermissionGhost>
- 已构建 APK：[GitHub Releases v1.0.1](https://github.com/Norri15/PermissionGhost/releases/tag/v1.0.1)（文件名 `PermissionGhost-v1.0.1.apk`）
  - 直接下载：<https://github.com/Norri15/PermissionGhost/releases/download/v1.0.1/PermissionGhost-v1.0.1.apk>
  - 备用镜像（jsDelivr，国内更快）：<https://cdn.jsdelivr.net/gh/Norri15/PermissionGhost@main/dist/PermissionGhost-v1.0.1.apk>
  - 大小 4,650,225 字节；SHA-256：`4707CECD9C6B21D29D8A0207D9C8E0B5D429FE59540F91EC53207D6E99FC603A`

---

## 1. 核心特性

| 能力 | 说明 |
| --- | --- |
| 定位按需临时授权 | 平时返回空值；点击「附近商家」等命中触发词的按钮瞬间，临时放行 N 秒真实定位（默认 10 秒）；倒计时结束自动切断，返回配置的假位置（智能模式：授权前空值 → 点击瞬间真实 → 超时后假位置） |
| 相机按需临时授权 | 应用退到后台时直接返回「摄像头被占用」；前台时可选择「前台即放行」或「仅点击触发按钮后放行」（如「扫一扫」） |
| 麦克风按需临时授权 | 同上：后台返回「麦克风被占用」；前台放行或点击「按住说话 / 语音」后临时放行 |
| 行为触发引擎 | Hook `View.performClick / performLongClick`，采集按钮文字、contentDescription、资源条目名与两级子容器文字，与关键词匹配后立即开启授权窗口（不注入界面、不读取输入法、不需要无障碍） |
| 三种守护模式 | 放行 / 始终隐身 / 按需授予，按应用、按权限独立配置 |
| 配置热更新 | 规则保存后 Hook 进程 1 秒内自动重新加载，无需重启目标应用（首次启用后需重启一次让 LSPosed 加载模块） |
| 行为模拟器 | 首页「动态演示」不依赖 LSPosed，直接运行真实策略核心 `PolicyEngine`，可点击模拟按钮观察 10 秒倒计时与自动收回 |
| 零网络权限 | 不申请 `INTERNET`，配置、关键词与假坐标只保存在本机 |
| 本地日志 | 触发命中、临时授权、拦截原因写入 LSPosed 日志（关键字 `PermissionGhost`） |

---

## 2. 一次动态授权的完整过程（以定位为例）

```
平时：
  App 读取定位
    ├─ LocationManager.getLastKnownLocation()  → null
    ├─ LocationManager.isProviderEnabled()     → false
    ├─ 定位回调                                 → 被丢弃
    └─ Location.getLatitude()/getLongitude()   → 0.0 / 0.0（即使来自 FusedLocationProvider 也被净化）

用户点击「附近商家」：
  View.performClick → collectText() → 命中关键词「附近商家 / 附近」
    → PolicyEngine.arm(LOCATION) → armedUntil = now + 10s
    → 10 秒内所有 Location getter / getLastKnownLocation 直接透传真实定位

t = 10s：
  armedUntil 到期 → 自动切换为假位置（全局配置的 fakeLat/fakeLng；若选「空值」则继续返回空值）
  应用再次读取定位 → 只能拿到假坐标
```

相机 / 麦克风（按需授予模式）：

```
应用在后台（没有处于 onResume 的 Activity）：
  Camera.open()                → 抛 RuntimeException("Fail to connect to camera service")
  CameraManager.openCamera()   → 回调 onError(camera, ERROR_CAMERA_IN_USE)
  AudioRecord.startRecording() → 跳过原方法，状态保持 STOPPED，read() 返回 ERROR_INVALID_OPERATION
  MediaRecorder.start()        → 抛 RuntimeException("start failed: -19")

应用在前台：
  默认「前台即放行」；若开启「需点击触发按钮后才放行」，则需在触发窗口内才放行
```

---

## 3. 权限模式矩阵

| 权限 | 放行（ALLOW） | 始终隐身（STEALTH） | 按需授予（DYNAMIC） |
| --- | --- | --- | --- |
| 定位 | 真实定位 | 按「隐身时返回」：空值 / 假位置（智能等同假位置） | 未授权：空值（智能：首次触发前空值，超时后假位置）；触发窗口内：真实定位；超时：自动收回 |
| 相机 | 直接可用 | 任何时刻返回「摄像头被占用」 | 后台：被占用；前台：可用（或开启「仅触发后放行」→ 点击关键词按钮后 N 秒内可用） |
| 麦克风 | 直接可用 | 任何时刻返回「麦克风被占用」 | 同上 |

每个应用的每个权限都可以独立设置：模式、触发关键词、临时放行时长（3～120 秒）、相机/麦克风是否需要点击触发、定位隐身返回策略（空值 / 假位置 / 智能）。

---

## 4. 架构与目录

```
┌─────────────────────────── 模块 App（配置端，com.dynperm.ghost） ───────────────────────────┐
│ MainActivity / AppRuleActivity / SettingsActivity / DemoActivity / HelpActivity            │
│ ConfigManager → ConfigCodec(JSON) → SharedPreferences("stealth_config", MODE_WORLD_READABLE)│
└───────────────────────────────────────┬────────────────────────────────────────────────────┘
                                        │ LSPosed New XSharedPreferences（每秒轮询文件变化热更新）
┌───────────────────────────────────────▼────────────────────────────────────────────────────┐
│                            目标应用进程（Hook 端，StealthEntry）                             │
│ HookRuntime → PolicyEngine（纯 Kotlin 策略核心，可单测）                                    │
│   ├─ ForegroundTracker   Activity onResume/onPause/onDestroy → 前后台判定                   │
│   ├─ TriggerHooks        View.performClick / performLongClick → 文本采集 → 关键词 → arm()   │
│   ├─ LocationHooks       Location getters 净化 + LocationManager + LocationListener 代理    │
│   ├─ CameraHooks         Camera.open + CameraManager.openCamera(ERROR_CAMERA_IN_USE)       │
│   └─ MicHooks            AudioRecord.startRecording / read / getRecordingState + MediaRecorder.start │
└─────────────────────────────────────────────────────────────────────────────────────────────┘
```

```
PermissionGhost/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml          # xposedmodule / xposedminversion=93 / xposedsharedprefs
│       │   ├── assets/xposed_init           # com.dynperm.ghost.hook.StealthEntry
│       │   ├── java/com/dynperm/ghost/
│       │   │   ├── GhostApp.kt
│       │   │   ├── core/                    # 纯 Kotlin，无 Android/Xposed 依赖
│       │   │   │   ├── Models.kt            # AppRule / PermRule / GlobalConfig / 默认关键词
│       │   │   │   └── PolicyEngine.kt      # 授权窗口状态机（定位 REAL/EMPTY/FAKE，媒体 ALLOW/BLOCK_*）
│       │   │   ├── data/
│       │   │   │   ├── ConfigCodec.kt       # 配置 JSON 编解码（容错）
│       │   │   │   └── ConfigManager.kt     # 模块端配置仓库（单例）
│       │   │   ├── hook/
│       │   │   │   ├── StealthEntry.kt      # LSPosed 入口
│       │   │   │   ├── HookRuntime.kt       # 配置热更新
│       │   │   │   ├── ForegroundTracker.kt
│       │   │   │   ├── TriggerHooks.kt
│       │   │   │   ├── LocationHooks.kt
│       │   │   │   ├── CameraHooks.kt
│       │   │   │   ├── MicHooks.kt
│       │   │   │   └── HookLog.kt
│       │   │   └── ui/                      # 全部界面（Kotlin 代码布局 + Material 3）
│       │   │       ├── MainActivity.kt      # 首页：总开关、统计、应用列表、搜索/筛选
│       │   │       ├── AppRuleActivity.kt   # 应用规则页：三种权限的模式、关键词、时长、假位置策略
│       │   │       ├── SettingsActivity.kt  # 全局参数：默认时长、假坐标、默认关键词、清空
│       │   │       ├── DemoActivity.kt      # 动态授权演示（行为模拟器）
│       │   │       ├── HelpActivity.kt      # 使用说明 / 限制说明
│       │   │       └── UiKit.kt             # 主题化控件（SegmentedControl、KeywordEditor 等）
│       │   └── res/                         # 颜色、主题、矢量图标、自适应启动图标
│       └── test/                            # 29 个单元测试（JVM + Robolectric）
├── dist/PermissionGhost-v1.0.1.apk         # 已签名安装包（与 Releases 资源、jsDelivr 镜像一致；debug 签名见 §8）
├── gradle/wrapper/                          # Gradle 8.7 Wrapper
├── build.gradle.kts / settings.gradle.kts / gradle.properties / gradlew(.bat)
└── README.md
```

---

## 5. 编译

环境要求：JDK 17、Android SDK（Platform 34、Build-Tools 34.0.0）、Gradle 8.7（仓库已带 Wrapper）。

```bash
# 本地已安装 Android SDK 时，在 local.properties 中写入 sdk.dir=/path/to/Android/Sdk
cd PermissionGhost

./gradlew :app:assembleRelease        # 生成 app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest      # 运行 29 个单元测试
```

也可以直接用 Android Studio（Ladybug 或更新版本）打开 `PermissionGhost/` 目录同步构建。

依赖说明：

- Xposed API：`compileOnly("de.robv.android.xposed:api:82")`（来自 `https://api.xposed.info/`，仅编译期，运行期由 LSPosed 提供）
- UI：`androidx.appcompat`、`com.google.android.material:material:1.12.0`、`androidx.core:core-ktx`
- 测试：`junit:4.13.2`、`org.robolectric:robolectric:4.12.2`

---

## 6. 安装与首次配置（5 步）

1. 安装 [Releases](https://github.com/Norri15/PermissionGhost/releases/tag/v1.0.1) 中的 `PermissionGhost-v1.0.1.apk`（若 GitHub 下载缓慢或失败，可用 [jsDelivr 镜像](https://cdn.jsdelivr.net/gh/Norri15/PermissionGhost@main/dist/PermissionGhost-v1.0.1.apk)；或按 §5 自行构建），打开一次模块应用（首次启动会生成默认配置文件，供 Hook 进程读取）。
2. 打开 **LSPosed 管理器 → 模块 → 权限动态隐身器**，启用模块。
3. 在模块的 **作用域** 中勾选需要保护的目标应用（建议先只勾 1 个应用测试，例如地图 / 外卖 / 社交类 App）。
4. **强行停止目标应用** 后重新打开（让 LSPosed 把模块加载进它的进程）。
5. 回到模块应用首页，打开该应用的开关（默认即定位 / 相机 / 麦克风「按需授予」），按需进入应用规则页微调。

> 说明：LSPosed 作用域决定模块能否进入目标应用进程；模块内的应用开关决定进入进程后是否按规则拦截。两者都打开才会生效。

### 界面导览

- **首页**：隐身总开关、已启用/按需保护应用数、默认放行时长；搜索与「仅看已启用」筛选；点击应用进入规则页。
- **应用规则页**：启用开关 + 定位 / 相机 / 麦克风三张卡片；模式分段选择（放行 / 始终隐身 / 按需授予）、定位的「隐身时返回」（空值 / 假位置 / 智能）、触发关键词 Chip 编辑器、时长滑块、「需点击触发按钮后才放行」开关；下方可一键「恢复默认规则」。
- **全局参数**：默认临时放行时长、假位置坐标（默认 `39.9042, 116.4074`，带合法性校验）、三类权限的默认触发关键词、清空所有应用规则。
- **动态演示**：模拟目标应用，按钮「附近商家 / 扫一扫 / 按住说话」驱动真实 `PolicyEngine`，可切换「前台运行 / 退到后台」，实时显示 10 秒倒计时与行为日志。
- **使用说明**：内置原理、步骤与限制说明。

---

## 7. 日志与验证

日志（LSPosed 管理器 → 日志，或 `adb logcat | grep PermissionGhost`）示例：

```
PermissionGhost: loaded in com.xxx.app (process=com.xxx.app, configured=true)
PermissionGhost: trigger hit kind=location duration=10s pkg=com.xxx.app text="附近商家 首页..."
PermissionGhost: Camera2 openCamera(0) blocked with ERROR_CAMERA_IN_USE (not-triggered), foreground=true
PermissionGhost: AudioRecord.startRecording blocked (background), foreground=false
PermissionGhost: config reload failed: ...
```

已执行的自动化测试（29 个，全部通过）：

| 测试类 | 数量 | 覆盖内容 |
| --- | --- | --- |
| `PolicyEngineTest` | 17 | 平时空值 → 点击放行 → 10 秒到期假位置；假位置/智能/空值策略；始终隐身；后台占用与授权窗口内仍被后台拦截；触发词大小写不敏感与空关键词；配置热更新清除/保留授权状态；自定义时长；总开关与未启用应用透传 |
| `ConfigCodecTest` | 2 | 配置 JSON 无损往返；非法 JSON / 未知枚举 / 重复关键词的容错回退 |
| `UiSmokeTest` | 7 | Robolectric 启动全部 5 个页面并推进主线程消息，验证主题、资源与布局不会崩溃；回归校验所有 MaterialCardView 卡片只有一个内容容器，防止子控件叠在一起 |
| `UiInteractionTest` | 3 | 演示页点击「附近商家」→ 真实定位 → 推进 10.5 秒 → 自动变假位置；点击「扫一扫」→ 放行 → 切后台立即被占用；规则页分段选择、假位置选择与启用开关即时落盘 |

---

## 8. 签名说明

`app/build.gradle.kts` 的 release 构建默认复用 debug 签名，方便直接侧载安装；正式分发前请替换为自己的 keystore：

```kotlin
signingConfigs {
    create("release") {
        storeFile = file("your.keystore")
        storePassword = "..."
        keyAlias = "..."
        keyPassword = "..."
    }
}
buildTypes {
    getByName("release") { signingConfig = signingConfigs.getByName("release") }
}
```

---

## 9. 兼容性与已知限制

- **LSPosed 作用域与重启**：必须先在作用域勾选目标应用并重启目标应用；规则修改会 1 秒内热更新，但首次加载 Hook 需要重启。
- **Compose / WebView / 小程序 / 游戏引擎**：触发识别依赖 Android `View` 文本。Jetpack Compose 按钮、WebView 内网页、小程序与自绘 UI 没有可读取的 View 文本，无法命中触发词——此时按需模式会**保持隐身**（安全优先）。可改用相机/麦克风的「前台即放行」、始终隐身或放行模式。
- **定位**：覆盖 `Location` 全部常用 getter（经纬度、精度、速度、方向、mock 标记等）与 `LocationManager` 常用入口；GMS FusedLocationProvider 返回的 `Location` 同样会被 getter 净化。但通过 NDK / 私有 SDK 直接读取 GNSS 原始数据的应用不在 Hook 范围内。
- **相机**：覆盖 Camera1 `Camera.open`、Camera2 / CameraX `CameraManager.openCamera`；被拦截时 `onError` 的 `CameraDevice` 参数为 `null`（多数相机库只依据 `ERROR_CAMERA_IN_USE` 处理被占用）。极少数直接调用隐藏 `openCameraForUid` 的应用未覆盖。
- **麦克风**：覆盖 `AudioRecord`（含 Builder 构造）与 `MediaRecorder`；使用 OpenSL ES / AAudio 在 native 层直接录音的应用不受影响。
- **多进程应用**：授权窗口状态按进程独立维护（触发点击发生在主进程，若实际定位/相机调用在独立子进程，则子进程需单独触发）。建议用于单进程应用，或为子进程同样配置规则并注意该限制。
- **系统应用**：不 Hook `android`（system_server）与 `com.android.systemui`；模块自身不 Hook。
- **应用分身 / 多用户 / 隔离进程**：取决于 LSPosed 是否把模块加载到对应进程；加载后逻辑一致。
- **首次配置前**：若目标应用先于模块 UI 启动，日志会提示 `prefs unreadable`；打开一次模块应用后重启目标应用即可。

---

## 10. 隐私

- 模块不申请 `INTERNET` 权限，无任何联网代码；仅申请 `QUERY_ALL_PACKAGES` 用于在首页列出已安装应用。
- Hook 逻辑只做权限结果的拦截/替换，不采集、不上传、不持久化真实位置、图像或音频。
- 所有配置与日志均留在本机：配置存于模块的 `SharedPreferences`（LSPosed 的 New XSharedPreferences 机制），日志输出到 LSPosed / logcat。
