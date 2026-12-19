# 看电影 (KanDianYing)

专为 **坚果 N3 Ultra** 等宽屏智能投影仪及大屏电视打造的现代化极简影视 APP（基于开源 `XMBOX / FongMi/TV` 引擎深度定制）。

## 核心特性

1. **极简影院风 + 智能流光头图**：
   - 自动提取推荐影片竖版海报营造宽屏氛围背景 + 右侧原生竖版海报，**无需影视源提供横版 Banner 图**，100% 适配所有源。
   - 响应式自适应各种投影/电视/宽屏比例与尺寸。
2. **全自动找源、测活与失效切换（不怕电脑重启）**：
   - 由 **GitHub Actions 每 6 小时自动运行** `source-updater/update_sources.py`，从 `zoo.ink/tvbox.html`、`youhunwl/TVAPP` 等渠道采集最新点播、4K 网盘与全量直播源，并发测活排序后自动更新至本仓库 `sources/` 目录。
   - APP 内置国内多镜像加速直连（`ghfast.top` / `gh-proxy.com` / `jsDelivr` / GitHub Raw），**首次安装即自动拉取全部可用源与直播**，遇到源失效自动切换下一个可用源。
3. **100% 兼容 TVBox / OK影视 / 影视仓生态**：
   - 完整支持 `.jar` / `.js` / `.py` 爬虫源、多仓多线路、聚合搜索、换源、弹幕、外挂字幕、跳过片头片尾、历史与收藏。
   - 支持夸克 / 阿里云盘 / UC / 天翼 / 115 等网盘扫码绑定与 4K 原画秒播（网盘 Token 仅保存在设备本地，不会上传到 GitHub）。
4. **APP 内自动检测与在线升级**：
   - 指向本仓库 GitHub Releases（自带国内镜像加速），后续发新版本 tag（如 `v1.0.1`）后，投影仪打开 APP 即可一键升级。

## 目录结构

- `android/`：Android TV APP 源码（`com.kandianying.tv`）
- `source-updater/`：Python 自动找源与并发测活脚本
- `sources/`：自动生成的可用多线路点播源（`vod_lines.json`）、多仓配置（`depot.json`）、全量直播源（`live.m3u`）与健康报告（`status.json`）
- `local-hub/`：可选的 Windows 本地管理控制台（`python local-hub/server.py`，访问 `http://127.0.0.1:8787`）
- `.github/workflows/`：云端定时更新源（`update-sources.yml`）与自动编译发布 APK（`build-apk.yml`）

## 坚果 N3 Ultra 安装步骤

1. 从本机 `android/app/build/outputs/apk/` 或 GitHub Releases 获取 APK（优先安装 `1.0.0-leanback-arm64_v8a.apk`，如遇架构不兼容则装 `1.0.0-leanback-armeabi_v7a.apk`）。
2. 用 U 盘插到坚果 N3 Ultra 或通过坚果局域网传应用安装即可。
3. 打开 **「看电影」** 后无需手动输入接口，APP 会自动拉取云端测活的最新点播、4K 网盘与全量直播源。
4. 如需观看 4K 网盘原画线路，可在「设置 → 网盘 / 扫码配置」中用手机一次性绑定夸克、阿里等网盘账号。
