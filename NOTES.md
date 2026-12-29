# 露老师安卓客户端 MVP — 状态与阻塞（2026-12-30）

> 注：本文件暂放在仓库目录外（~/workspace/lulaoshi-android-NOTES.md），原因是克隆的
> v2rayNG 源码触发了系统执行风险检查，在 Adam 明确批准处理该源码前，不往仓库里写文件、
> 不运行其中任何代码/构建/git 命令。批准后应把本文件移入 ~/workspace/lulaoshi-android/NOTES.md。

## 路线（已定）
- fork 2dust/v2rayNG（GPL-3.0，商用须公开源码+保留版权声明），不 fork Hiddify（NonCommercial 条款与付费产品冲突）。
- 上游 master/tag 2.4.9（49a17b3d）已完整克隆到 ~/workspace/lulaoshi-android/（.git 267M）。
  **更正（子代理调研）**：2.4.0–2.4.9 均为 pre-release，最新稳定版是 **2.3.15**（2026-11-01）。
  fork 基线建议切到 tag 2.3.15，不要跟 master 预发布版；批准处理源码后第一步即切基线。
- 目标公开仓库 sangokvip/lulaoshi-android，用 GitHub Actions 编译（本地 VM 无 Java/Android SDK，且批量连新域名会弹审批卡）。
- 包名 cc.lulaoshi.app，应用名「露老师」，图标线条狗大脸版+品牌粉 #E86FA4（素材在 ~/workspace/lulaoshi-android-assets/，含 512 图、五档 mipmap、adaptive 前景/背景）。

## 两个阻塞（都需要 Adam 本人动作）
1. **源码执行风险批准**：克隆内容未通过系统执行风险检查。改名/换包名/加 scheme/编译 APK 都属于运行或处理该源码，必须 Adam 明确说「可以处理/构建这份 v2rayNG 源码」后才能继续。
2. **GitHub 建仓审批过期**：create_repository（公开仓 lulaoshi-android）审批卡超时未点，仓库未建。按规则不能自行重试，需 Adam 重新授权后再发一次，他点批准即可。

## 上游构建结构（已只读核实 build.yml / app/build.gradle.kts）
- 工程在 V2rayNG/，Kotlin+Compose，namespace/applicationId 现为 com.v2ray.ang，versionName 2.4.9，minSdk 24，compileSdk 37.1，JDK 21（CI），NDK 30.0.16248370。
- CI 流程：checkout（含子模块 recursive）→ setup-android（platforms;android-37.1, build-tools;37.0.0）→ 装 NDK → bash compile-hevtun.sh 编 libhevtun 并 cp 到 V2rayNG/app/libs → 按 AndroidLibXrayLite 子模块的 exact tag 从 2dust/AndroidLibXrayLite release 下载 libv2ray.aar 到 V2rayNG/app/libs/ → gradlew assembleRelease（注入签名 secrets）。
- ABI splits 已内置：arm64-v8a / armeabi-v7a / x86_64 / x86 + universal，产物名 v2rayNG_<版本>_<abi>.apk。
- flavor：playstore（无后缀）/ fdroid（.fdroid 后缀）。MVP 用 playstore debug 即可（debug 签名，免 keystore secrets）：assemblePlaystoreDebug。
- 我们的 workflow 需改：去掉 keystore 解码与 release 签名注入，改 assemblePlaystoreDebug，上传 arm64-v8a + universal 两个 APK artifact；sign-and-release job 删除。

## 计划改动清单（批准后执行，逐项记录以便 merge upstream）
1. applicationId/namespace com.v2ray.ang → cc.lulaoshi.app（注意：源码包路径 com/v2ray/ang 是否同步改名待评估，改包路径 diff 巨大、伤 upstream 合并，倾向只改 applicationId+namespace、保留源码包名）。
2. app_name → 露老师；图标换 lulaoshi-android-assets 素材（mipmap 五档 + adaptive foreground/background #E86FA4）。
3. 主题色对齐品牌粉 #E86FA4 / 深粉 #D94F8C。
4. 默认中文、默认规则模式（国内直连）、订阅自动更新开（改默认值定义处，不动结构）。
5. 去掉检查更新指向 v2rayNG 的入口与上游推广；关于页保留 GPL+上游致谢，加 bot @Lusvpnbot_bot / 频道 @lulaoshicc / 主站 lulaoshi.cc 链接。
6. 一键导入 scheme：lulaoshi://import/<URL编码的订阅URL>（App 侧注册 intent-filter 并复用上游订阅导入解析；本轮不改生产 bot/导入页）。格式定稿后写进本文件供 bot 侧加按钮。
7. 文案红线：不提分线、不写固定节点数，用「多地区节点」；App 内不内置任何订阅链接/UUID/token。

## Release 签名方案（待 Adam 确认后执行）
- 正式版生成独立 keystore（RSA 4096，有效期 30 年），私钥只存两处：GitHub Actions secrets（base64+密码，仓库公开但 secrets 不公开）+ Adam 离线备份（如夸克网盘加密包/密码管理器）。
- 密钥绝不进公开仓库、绝不进聊天。debug APK 与 release APK 签名不同，用户从测试版升正式版需卸载重装——所以正式分发前必须切 release 签名并固定，之后永不更换（换签名=用户无法覆盖升级）。

## Adam 真机测试 3 步（APK 产出后）
1. 装 APK（允许「未知来源」安装）。
2. 粘贴订阅链接导入（或点一键导入链接），确认节点列表出现、订阅名正确。
3. 选一个节点连接，测延迟并打开外网页面确认通。

## 剩余风险
- GPL-3.0：分发 APK 必须公开对应源码（公开仓库即满足），保留上游版权与 LICENSE。
- 跟进上游：改动越小越好合并；上游发新版时 merge upstream/master 后重跑 CI。
- APK 直发：用户需手动允许未知来源安装，部分国产 ROM 有风险提示，需教程截图兜底。
- libv2ray.aar 必须与 AndroidLibXrayLite 子模块 tag 精确匹配，否则 CI 主动报错（上游已做校验）。

## 子代理调研补充（2026-12-30，修正上文改动清单）
- **只改 applicationId，不要改 namespace**（代码包名/R 类/JNI 依赖，compile-hevtun.sh 硬编码 PKGNAME=com/v2ray/ang/service）。改后全仓 grep com.v2ray.ang 逐个判断：类引用保留，包名语义（shortcuts.xml、provider authorities）改掉。APK 产物名 v2rayNG_<版本>_<abi>.apk 一并改。
- app_name 在 res/values/strings.xml（translatable=false，一处改全生效）；图标注意 ic_banner（TV）与抽屉 ic_launcher_foreground 也要换。
- 默认值位置：语言默认 AUTO（Utils.getLocale 兜底 Language.AUTO，改兜底为简中 code，看 dto/Language.kt）；路由默认已是「绕过局域网+大陆」规则模式，符合需求不用改；订阅自动更新为每订阅独立开关默认关（dto/SubscriptionItem.kt autoUpdate=false/1440分钟）改 true，只影响新建订阅，导入路径需实测。
- 检查更新必须改/禁用（handler/UpdateCheckerManager.kt 请求上游 releases，否则提示用户下上游包）；抽屉 Promotion 入口（AppConfig.APP_PROMOTION_URL）删或换自己链接；关于页 ui/AboutActivity.kt。
- **一键导入零代码方案**：上游已有 UrlSchemeActivity 注册 v2rayng://install-sub?url=... 且代码只看 host。只需 intent-filter 加 <data android:scheme="lulaoshi" android:host="install-sub"/>，链接格式定为 **lulaoshi://install-sub?url=<URL编码的订阅URL>**。
- debug 签名坑：GitHub runner 每次新机器，debug key 每次不同，新包无法覆盖安装旧包。给 Adam 测一版没问题；要可升级必须尽早固定 keystore（存 secrets）。
- 构建命令建议：./gradlew assemblePlaystoreDebug（可加 -PABI_FILTERS=arm64-v8a 只出 arm64；要 universal 就不加）。NDK 30.0.16248370 照抄上游；aar 与子模块 tag 必须 exact-match，不要单独更新 AndroidLibXrayLite 子模块。

## 2026-12-30 执行记录（Adam 03:37 批准处理/构建源码并重新建仓）
- 分支 lulaoshi，基线 tag 2.3.15（57907cf3）。
- 已做改动：applicationId=cc.lulaoshi.app（namespace 不动）、versionName 0.1.0/versionCode 1、
  APK 名 lulaoshi_<版本>_<abi>.apk、app_name=露老师、图标五档+adaptive+TV banner 换线条狗粉底、
  主题 primary 深粉 #D94F8C / secondary 粉 #E86FA4、默认简中（AppLocaleManager 兜底 CHINA +
  SettingsActivity 默认 zh-rCN）、订阅 autoUpdate 默认 true、manifest 加 lulaoshi scheme
  （lulaoshi://install-sub?url=<URL编码订阅URL>）、shortcuts targetPackage 改新包名、
  抽屉删 Promotion 入口、APP_URL/APP_API_URL/隐私政策指向 sangokvip/lulaoshi-android
  （检查更新查自家仓库，不再提示下上游包）、TG 频道改 @lulaoshicc、关于页加 bot 与官网入口。
- workflow 改为 push lulaoshi 分支触发、assemblePlaystoreDebug、上传 arm64+universal artifact，
  删除 keystore 解码与 sign-and-release job。
- debug 签名每次 CI 不同、不可覆盖安装；正式分发前切固定 release keystore（secrets+离线备份）。
- 多域名容灾已进 MVP（Adam 2026-12-30 03:38 补充需求）：域名组 go2/go6（国内快线）/go/
  go.910.lol/go.mlu.cam 写在 AppConfig.LULAOSHI_SUB_HOSTS；AngConfigManager.updateConfigViaSub
  单点改造——导入任意一条后，更新失败/超时（每域名 8 秒，代理+直连各一次）自动按序换其他
  域名重试同一 /sub/<uuid> 路径，成功后把订阅链接域名改写为可用域名（下次优先）。非自有
  域名订阅行为不变。已知边界：某域名返回非空但无法解析的内容（如劫持页）不会触发换域名，
  列 v1.1 再处理；真机验证时可把订阅域名临时改成不可用域名测容灾。
- 建仓审批卡 2026-12-30 04:09 再次超时未点，仓库未建、未推送、CI 未跑；需 Adam 重新授权
  并点卡后继续，不要自行重试。
