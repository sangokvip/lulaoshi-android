# 露老师（Lulaoshi）安卓客户端

露老师 VPN 的安卓专属客户端，多地区节点，订阅一键导入。

- 机器人：[@Lusvpnbot_bot](https://t.me/Lusvpnbot_bot)
- 官方频道：[@lulaoshicc](https://t.me/lulaoshicc)
- 官网：[lulaoshi.cc](https://lulaoshi.cc)

## 一键导入

```
lulaoshi://install-sub?url=<URL 编码的订阅链接>
```

也支持粘贴订阅链接、扫码导入。订阅默认自动更新；更新时若当前订阅域名连不上，
会自动换备用域名重试同一条订阅，并记住能用的那个，下次优先用它。

## 来源与许可证

本项目 fork 自 [2dust/v2rayNG](https://github.com/2dust/v2rayNG)（基线 2.3.15），
核心为 Xray-core（经 AndroidLibXrayLite）。改动仅限品牌（名称/图标/主题色）、
包名 `cc.lulaoshi.app`、默认中文、订阅自动更新默认开、一键导入 scheme 与链接指向，
详见 [NOTES.md](NOTES.md)。

本项目以 **GPL-3.0** 许可证发布，与上游一致，见 [LICENSE](LICENSE)。
感谢 v2rayNG 与 Xray-core 的作者和贡献者。

## 构建

GitHub Actions 自动编译（`.github/workflows/build.yml`）：push 到 `lulaoshi` 分支或手动触发，
产出 arm64-v8a 与 universal 两个 debug APK artifact。
本地构建需要 JDK 21、Android SDK/NDK，流程与上游 v2rayNG 相同：
先 `bash compile-hevtun.sh`，再按 AndroidLibXrayLite 子模块 tag 下载 `libv2ray.aar`
到 `V2rayNG/app/libs/`，然后在 `V2rayNG/` 下执行 `./gradlew assemblePlaystoreDebug`。
