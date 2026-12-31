# Box-Kotlin

基于 Kotlin 的 Android TV / 平板 / 手机影视聚合客户端，采用多模块 MVVM + Jetpack Compose 架构，支持订阅配置、爬虫（Jar/JS/Py）、直播与回看、弹幕、投屏、网盘与 ISO 原盘播放。

- 源码包名：`com.tvbox.kotlin`
- 应用 ID：`com.tvbox.kotlin.debug`（所有构建变体一致，覆盖安装须保持同一包名与签名）
- 最低版本：Android 7.0（API 24），targetSdk 36，compileSdk 37
- 内置播放内核：Media3 ExoPlayer（业务层直控），外置支持 MX / Reex / Kodi

## 功能特性

### 订阅与站点

- 单订阅地址与多仓（接口合集）订阅，多仓可保存多套线路并随时切换。
- 站点类型：XML 采集站（0）、JSON 采集站（1/4）、Jar/JS/Py 爬虫站（3）。
- 采集站首页分类直连获取，接口不可用时自动回退 JSON 分类。
- 支持站点筛选、聚合搜索、快速搜索与搜索分词。

### 点播

- 硬解优先 / 软解优先 / 仅硬解 / 仅软解四种解码模式，音频统一 FFmpeg 软解并支持音频透传。
- Anime4K 画质增强（仅硬解），参数实时生效。
- 画面比例支持适应 / 填充 / 拉伸 / 原始四种模式。
- 倍速、长按 2 倍速、片头片尾标记、跨集续播、播放进度记忆。
- 字幕搜索、在线字幕、字幕样式与时间轴微调。
- DLNA 投屏发送；接收端投屏服务可开关并自定义设备名。
- ISO / BDMV 原盘播放，支持 UDF、MPLS/CLPI、M2TS 与 PGS/LPCM/DTS/AC3 音轨。
- 可切换 MX Player、Reex Player、Kodi 等外置播放器（检测到安装后提供选项）。

### 直播

- 频道分组、频道密码、台标、EPG 节目单与回看。
- 横屏遥控：上下键换台、左右键换源/信息、数字键直达频道；竖屏节目单常驻并支持遥控浏览。
- 进入直播自动播放上次记忆的频道与线路；切台时清除上一路残留画面。

### 弹幕

- 自研 Polaris 弹幕引擎（`core/player/danmaku`），不依赖第三方渲染库。
- 滚动、顶部固定、底部固定三类独立行池。
- 支持位置、颜色、字号、描边、花式背景、图片弹幕（含 data URI）与高级弹幕。
- 精华弹幕：全片同文本高频出现自动高亮并优先占轨；跑火车：同段密集短弹幕首尾相接共用一行。
- 换源/换集自动加载源弹幕，加载幂等并带代际取消，旧任务结果与缓存写入作废。
- 仅使用进程内内存缓存（弹幕内容、表情图片、渲染位图），不做跨集落盘。

### 界面

- Compose 设计系统（`core/design`）：明暗模式、种子色与 HSL 动态配色，主题即时生效。
- 壁纸背景与模糊、玻璃质感弹窗，横竖屏分别适配。
- 遥控器全场景焦点管理，TV 遥控与触摸双交互。
- 尺寸基准：设计稿按 1280×720（横屏）与 720×1280（竖屏）标注，运行时折算到当前画布——竖屏 420dp、手机横屏 1024dp、平板与电视横屏 1280dp；View 层经 `PolarisMetrics` 使用同一公式换算，不依赖 mm/xdpi。
- 海报网格列数：竖屏 3 列、手机横屏 5 列、平板与电视 6 列（搜索类页面横屏统一 5 列）。
- 兼容 4:3、16:9、21:9 等屏幕比例。

### 投屏与推送

- 内置轻量自研收发一体投屏服务端，支持投屏播放与投屏接收。
- 支持 DLNA 投屏。
- 发送端支持携带弹幕投屏（DLNA 不支持），无需接收端有特定订阅源配置。
- 详情页支持推送当前播放的完整详情页到接收端（接收端需要有发送端相同的订阅源站点）。
- Web远程页支持直链、磁力、Base64等地址推送。

### 三端适配

- **TV**：1280dp 画布、6 列海报；遥控方向键 + 确认键全场景焦点（自研 `polarisFocus`，同时支持触摸），隐藏系统状态栏/导航栏，不做挖孔预留。
- **平板**：横屏 1280dp、竖屏 420dp；横屏使用侧边导航，竖屏使用底部导航；挖孔屏仅左右短边预留避让。
- **手机**：竖屏 420dp 画布 3 列并避让底部导航栏；横屏切换为 1024dp 画布 5 列的紧凑布局并隐藏状态栏；播放器支持 PiP、横竖屏切换与长按倍速。
- 断点判定：竖屏为 Compact；横屏按输入方式与窗口最短边（dp）区分，电视（电视 uiMode / Leanback / 无触摸）与最短边 ≥600dp 为 Expanded，其余手机横屏为 Medium。
- Android 16（targetSdk 36）大屏默认忽略方向锁定，Manifest 声明 `android.window.PROPERTY_COMPAT_ALLOW_ORIENTATION_OVERRIDE`，保证播放器与直播的横竖屏切换生效。

### 网络与存储

- 浏览器 UA 优先，401/403/406 时回退 okhttp UA。
- TLS 兼容层使用系统支持套件，支持 DoH、Hosts 直连与广告域名拦截。
- WebDAV 与 Alist 网盘浏览与播放（Alist 走账号密码登录并换取直链）；本地 HTTP 服务提供 `clan://` 配置读取。

## 技术栈

Kotlin、Coroutines、Hilt、OkHttp、XStream、Room 3、Jetpack Compose Material3、Media3 ExoPlayer、Coil 3、QuickJS（JS 爬虫）、Pyramid（Python 爬虫）、Sardine（WebDAV）、cling（DLNA）、FFmpeg（NDK r27+ 自编译 JNI）、自研 Polaris 弹幕引擎（`core/player/danmaku`）、zxing（二维码）。UI 采用 Compose，仅播放宿主（`MyVideoView`、`DanmakuView`、`SimpleSubtitleView`、播放/直播控制层 View 容器）保留平台 View。

## 项目结构

```
app                     应用壳与依赖注入实现
engine/quickjs          JS 爬虫运行时
engine/pyramid          Python 爬虫运行时
core/common             通用数据模型、工具、偏好设置
core/design             Compose 设计系统（主题、图标、焦点、玻璃组件、骨架屏）
core/ui                 通用 View 组件（播放宿主/音频波形）、Compose 弹窗宿主、PolarisMetrics 尺寸换算、PolarisToast 提示
core/network            网络封装（OkHttp、DoH、TLS 兼容、Hosts 映射）
core/data               数据持久化（Room / 配置快照）
core/spider             订阅配置解析与爬虫调度
core/player             播放内核装配、渲染增强、ISO/BDMV 与投屏
core/server             本地 HTTP 服务（clan 协议、代理、超级解析、投屏接收）
feature/splash          启动页
feature/home            首页（分类聚合、筛选、推荐、多仓入口）
feature/detail          详情页
feature/play            播放页（全屏 / 小窗）
feature/search          搜索（普通 / 聚合快速搜索）
feature/live            直播、EPG 与回看
feature/setting         设置（订阅、播放、弹幕、字幕、主题、投屏等）
feature/collect         收藏
feature/history         历史
feature/drive           网盘（WebDAV / Alist）
feature/push            推送
```

模块依赖方向：`feature:* → core:* → engine:*`，feature 之间禁止相互依赖。

## 构建

环境要求：JDK 21、Android SDK（compileSdk 37）。`gradle.properties` 中的 `org.gradle.java.home` 请按本机 JDK 路径修改。

构建工具链：Gradle 9.9.4、AGP 9.5.3、Kotlin 2.4.21（Compose 编译器插件）、KSP 2.3.16。KSP 增量处理已启用（`ksp.incremental=true`）：2.3.15 在 AGP 9.5 + Gradle 9.9.4 并行构建下会报 `Number of loaded files in snapshots differs`，该问题（google/ksp#3334）在 2.3.16 修复；AGP 9.5 对 KSP 的 `2.2.10-2.0.2` 属普通依赖声明，版本目录直接声明更高版本即可，无需 `strictly` 强制覆盖。

```bash
# 64 位 Release（arm64-v8a）
./gradlew.bat assembleArm64GenericRelease

# 32 位 Release（armeabi-v7a）
./gradlew.bat assembleArm32GenericRelease

# 同时构建 32/64 位
./gradlew.bat assembleRelease
```

产物位于 `app/build/outputs/apk/<flavor>/release/`，命名为 `TVBox_CloudDebug-<构建标识>-<abi>_beta.apk`，构建标识取全仓源码的最后修改时间，格式为 `yyyyMMdd-HHmm`。

签名配置：复制 `keystore.properties.example` 为 `keystore.properties`（已被 `.gitignore` 忽略），填入 keystore 路径与密码；也可通过 `SIGNING_KEYSTORE_FILE`、`SIGNING_STORE_PASSWORD`、`SIGNING_KEY_ALIAS`、`SIGNING_KEY_PASSWORD` 环境变量注入。

自编译 `libffmpegJNI.so` 需使用 NDK r27+ 并添加 `-Wl,-z,max-page-size=16384`，以兼容 Android 15+ 的 16KB 页设备。

## 订阅配置格式

订阅地址返回 JSON；本地配置支持 `clan://localhost/<路径>`（经 App 内嵌 HTTP 服务读取），局域网可用 `clan://<局域网IP>/<路径>`。

### 多仓（接口合集）

订阅地址可返回多仓线路列表，App 会保存各来源的线路并弹出选择：

```json
{
  "urls": [
    "https://example.com/config-a.json",
    "https://example.com/config-b.json"
  ]
}
```

每条线路本身仍是下方描述的完整配置。多仓入口在首页与设置页均可打开，切换线路后保留多仓来源绑定。

### 完整示例

```json
{
  "spider": "https://example.com/spider.jar;md5;xxxxx",
  "wallpaper": "https://example.com/wallpaper.jpg",
  "jarCache": "true",
  "livePlayHeaders": [],
  "sites": [
    {
      "key": "csp_Demo",
      "name": "演示源",
      "type": 3,
      "api": "csp_Demo",
      "searchable": 1,
      "quickSearch": 1,
      "filterable": 1,
      "hide": 0,
      "playUrl": "",
      "ext": "",
      "jar": "",
      "playerType": -1,
      "categories": ["电影", "电视剧", "综艺", "动漫"],
      "click": "",
      "style": ""
    },
    {
      "key": "cms_Demo",
      "name": "采集源",
      "type": 1,
      "api": "https://example.com/api.php/provide/vod/"
    }
  ],
  "parses": [
    { "name": "解析A", "type": 0, "url": "https://example.com/parse?url=" },
    { "name": "解析B", "type": 1, "url": "https://example.com/jsonparse",
      "ext": { "flag": ["qq", "iqiyi", "youku"] } },
    { "name": "超级解析", "url": "SuperParse" }
  ],
  "flags": ["qq", "iqiyi", "qiyi", "youku", "mgtv"],
  "lives": [
    { "type": "0", "url": "http://example.com/live.txt",
      "epg": "http://example.com/epg.xml",
      "logo": "https://logo.example.com/{name}.png" }
  ],
  "rules": [
    { "host": "example.com", "rule": ["mp4", "m3u8"], "filter": ["直链"] },
    { "hosts": ["ad1.com", "ad2.com"], "regex": ["ad", "advertisement"] },
    { "hosts": ["example3.com"], "script": ["document.querySelector('.play').click()"] }
  ],
  "ads": ["ad.example.com"],
  "hosts": ["example.com=1.2.3.4"]
}
```

### 全局字段

| 字段                       | 类型     | 说明                               |
| ------------------------ | ------ | -------------------------------- |
| `spider`                 | string | 爬虫 Jar 地址，可附加 `;md5;校验值`         |
| `wallpaper`              | string | 背景壁纸地址                           |
| `jarCache`               | string | 是否复用 Jar 缓存，`"true"` / `"false"` |
| `livePlayHeaders`        | array  | 直播播放附加请求头                        |
| `sites`（或 `video.sites`） | array  | 站点列表                             |
| `parses`                 | array  | 解析器列表                            |
| `flags`                  | array  | 需要 VIP 解析的播放标识                   |
| `lives`                  | array  | 直播源配置                            |
| `rules`                  | array  | 嗅探与广告规则                          |
| `ads`                    | array  | 广告域名黑名单                          |
| `hosts`                  | array  | 域名→IP 直连映射，格式 `"域名=IP"`          |

### 站点（sites）

| 字段            | 类型     | 必填 | 说明                                                              |
| ------------- | ------ | -- | --------------------------------------------------------------- |
| `key`         | string | 是  | 站点唯一标识                                                          |
| `name`        | string | 是  | 站点显示名称                                                          |
| `type`        | int    | 是  | `0`=XML 采集站，`1`=JSON 采集站，`3`=爬虫（Jar/JS/Py），`4`=JSON 采集站（支持筛选扩展） |
| `api`         | string | 是  | 采集站接口地址或爬虫类名                                                    |
| `searchable`  | int    | 否  | 是否参与搜索，默认 1                                                     |
| `quickSearch` | int    | 否  | 是否参与快速搜索，默认 1                                                   |
| `filterable`  | int    | 否  | 是否支持筛选，默认 1                                                     |
| `hide`        | int    | 否  | 是否在列表隐藏，默认 0                                                    |
| `playUrl`     | string | 否  | 播放解析地址                                                          |
| `ext`         | string | 否  | 站点扩展参数                                                          |
| `jar`         | string | 否  | 站点独立 Jar 地址                                                     |
| `playerType`  | int    | 否  | `-1` 跟随全局；`0/1/2` 统一归为内置 Exo；`3`=MX，`4`=Reex，`5`=Kodi           |
| `categories`  | array  | 否  | 首页分类排序，未列出的分类追加到末尾                                              |
| `click`       | string | 否  | 嗅探点击选择器                                                         |
| `style`       | string | 否  | 展示风格                                                            |

采集站（type 0/1/4）的首页分类由 App 直连获取：优先请求苹果CMS 的 `at/xml/?ac=list` 解析 `<class>` 节点，接口不可用时回退为 JSON 列表中的分类去重。

### 解析器（parses）

| 字段     | 类型     | 必填 | 说明                                      |
| ------ | ------ | -- | --------------------------------------- |
| `name` | string | 是  | 解析器名称                                   |
| `type` | int    | 否  | `0`=普通嗅探，`1`=JSON 解析，`2`=JSON 扩展，`3`=聚合 |
| `url`  | string | 是  | 解析地址；填 `SuperParse` 表示启用超级解析，本身不出现在解析列表 |
| `ext`  | object | 否  | type=1 时需包含 `flag` 数组声明支持的播放源           |

超级解析：在 `parses` 中加入 `{"name": "超级解析", "url": "SuperParse"}`，App 会聚合所有可用解析器并行竞速。

### 直播（lives）

支持两种格式。

格式一：详细频道列表

```json
[
  {
    "group": "央视",
    "channels": [
      { "name": "CCTV-1", "urls": ["http://example.com/cctv1.m3u8$高清"] }
    ]
  }
]
```

格式二：FongMi 格式

```json
[
  {
    "type": "0",
    "url": "http://example.com/live.txt",
    "epg": "http://example.com/epg.xml",
    "logo": "https://logo.example.com/{name}.png",
    "playerType": 1
  }
]
```

| 字段                | 类型     | 说明                                               |
| ----------------- | ------ | ------------------------------------------------ |
| `group`           | string | 分组名称，可附加密码 `分组名_密码`                              |
| `channels[].name` | string | 频道名称                                             |
| `channels[].urls` | array  | 播放地址列表，格式 `url$源名称`                              |
| `type`            | string | FongMi 格式固定 `"0"`（txt 直播源）                       |
| `url`             | string | 直播源地址                                            |
| `epg`             | string | EPG 节目单地址，支持xml和gz压缩格式                           |
| `logo`            | string | 台标地址，占位符 `{name}`（频道名）或 `{epgid}`（EPG ID），二者不可混用 |

直播内置播放内核恒为 Exo，配置中的 `playerType` 会被忽略。

### 嗅探规则（rules）

| 字段       | 类型     | 说明                          |
| -------- | ------ | --------------------------- |
| `host`   | string | 单个域名（与 `rule`/`filter` 搭配）  |
| `hosts`  | array  | 多个域名（与 `regex`/`script` 搭配） |
| `rule`   | array  | 嗅探规则                        |
| `filter` | array  | 结果过滤规则                      |
| `regex`  | array  | 广告匹配规则，含 `ad` 的规则按广告处理      |
| `script` | array  | 注入脚本（自动点击等）                 |

### 其它

- `ads`：广告域名黑名单，命中后拦截请求。
- `flags`：需要 VIP 解析的播放标识（如 `qq`、`iqiyi`、`youku`）。
- `hosts`：DNS 直连映射，格式 `"域名=IP"`，用于绕过 DNS 污染。

## 免责声明

本项目仅用于技术学习与交流，自身不提供任何影视内容。订阅配置与媒体资源均由用户自行提供，请遵守当地法律法规。
