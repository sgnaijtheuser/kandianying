# 看电影 (KanDianYing)

专为 **坚果 N3 Ultra** 4K 激光投影仪及大屏电视 / 折叠屏打造的现代化极简影院 APP（基于开源 `XMBOX / FongMi/TV` 引擎深度定制，包名 `com.kandianying.tv`，当前版本 **`v1.6.5`**，仅构建 64 位 `arm64-v8a`）。

---

## 核心特性

1. **现代影院 UI + 5 套投影配色实时切换**：
   - 全局内嵌正版静态 **思源黑体 (Noto Sans SC Regular + Bold)**，关闭多余 CJK 纵向留白，3 米投影白墙边缘锐利清晰。
   - 设置 → **影院主题配色** 内置 5 套投影专属配色，点击即时生效、无需重启：
     - **暗夜流金**（深暖炭黑 + 香槟金聚焦）
     - **深海蓝曜**（午夜靛蓝 + 冰霜银白聚焦 + 冰蓝选中）
     - **琥珀暖影**（深烘焙暖灰黑 + 象牙白聚焦 + 暖琥珀）
     - **翡翠暗影**（深石墨青黑 + 玉白聚焦 + 极光翡翠青）
     - **胶片绯红**（影院黑 + 剧场绯红强聚焦）
   - 统一 Apple tvOS / Material 3 TV 焦点语言：按钮/Tab/抽屉/设置/弹窗聚焦为高对比度实心高亮，已选项为柔和浮层，海报卡片为 `3dp` 清晰外框。
   - 全新旗舰「黑曜石光学影院镜头」自适应图标与 `320×180` 投影仪桌面横幅。

2. **遥控器优先的流畅交互**：
   - 分类 Tab 支持方向键左右移动 `0.22s` 防抖自动切换（无需按 OK），焦点稳停当前 Tab 不跳回顶栏；无推荐列表的站点自动隐藏空「推荐」Tab。
   - **独立「最近观看」Tab** + **顶栏右侧「历史」抽屉**：支持跨数据源节点自动切回原片源续播，原站点下线时自动全网搜片兜底。
   - **左侧统一「片源与节点」抽屉**（数据源节点 / 站源列表双 Tab、星标默认源、节点刷新自动恢复空站、`[海外直连]` / `[仅国内]` / `P2P / 磁力` 清晰标注）。
   - **右侧影片详情抽屉**：全幅海报渐隐融合背景，自动补全豆瓣评分、年份、片长、导演、主演与可滚动剧情简介。
   - **统一返回键关闭**：所有抽屉均无多余 `×` 按钮，首页返回键支持从扫码配置页一键退回影片主页，或弹出退出确认框彻底关闭后台服务。

3. **24/7 云端自动找源、测活与失效切换**：
   - **GitHub Actions 每 6 小时自动运行** `source-updater/update_sources.py`，采集并深度校验 `.jar` 爬虫、统计站源数、标注海外直连与仅国内节点、聚合多地区直播源并自动更新至 `sources/`。
   - APP 内置官方直连与国内多镜像自动降级（GitHub Raw / jsDelivr / ghfast / gh-proxy），首次安装即自动拉取全部可用源，不依赖家中电脑开机。

4. **统一网盘凭证中心 + 局域网崩溃诊断 + APP 内升级**：
   - **统一网盘绑定**：在局域网浏览器访问 `http://<设备IP>:9978/cloud`（或扫码）一次绑定夸克 / 阿里 / UC / 115 / 天翼 / 百度网盘，所有主流源自动共享，凭证仅保存在设备本地绝不上传云端。
   - **崩溃诊断日志**：内置持久化异常捕获，在 **设置 → 崩溃诊断日志** 或局域网打开 `http://<设备IP>:9978/crash` 即可一键复制完整报错堆栈。
   - **APP 内在线升级**：直接对接本仓库 GitHub Releases，兼容坚果 Bonfire OS 系统安装器。

---

## 目录结构

- `android/`：Android TV APP 源码（`com.kandianying.tv`，`leanback` + `arm64_v8a`）
- `source-updater/`：Python 自动找源、`.jar` 深度验证与并发测活脚本
- `sources/`：自动更新的多线路点播源（`vod_lines.json`）、多仓配置（`depot.json`）、全量直播源（`live.m3u`）、更新清单（`update.json`）与健康报告（`status.json`）
- `local-hub/`：可选的 Windows 本地管理监控台（`python local-hub/server.py`，访问 `http://127.0.0.1:8787`）
- `dist/`：本地打包输出目录（已加入 `.gitignore`）
- `.github/workflows/`：云端定时更新源（`update-sources.yml`）与 ARM64 自动编译发布（`build-apk.yml`）

---

## 本地构建说明（仅 64 位 ARM64）

环境要求：JDK 17 + Android SDK（API 36 / Build-Tools 35）。

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android
.\gradlew.bat assembleLeanbackArm64_v8aRelease --no-daemon
```

产物位于 `android/app/build/outputs/apk/leanbackArm64_v8a/release/<version>-leanback-arm64_v8a.apk`。

---

## 安装与使用

1. 从 [GitHub Releases](https://github.com/sgnaijtheuser/kandianying/releases) 下载最新 `*-leanback-arm64_v8a.apk` 安装到坚果 N3 Ultra 或 OPPO Find N5。
2. 首次打开 **「看电影」** 会自动同步云端最新可用源与直播，无需手动输入接口。
3. 后续发布新版本后，打开 APP 会自动检测更新并一键安装。
