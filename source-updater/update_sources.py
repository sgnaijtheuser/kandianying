#!/usr/bin/env python3
"""
看电影 (KanDianYing) - Automated TVBox VOD / 4K Netdisk / Live IPTV Source Crawler & Health Checker.
Scrapes public hubs (zoo.ink/tvbox.html, youhunwl/TVAPP, and curated seeds),
verifies real reachability & config validity concurrently, and generates:
  - sources/vod_lines.json   (Multi-line TVBox config: {"urls": [...]})
  - sources/depot.json       (Multi-repo TVBox config: {"storeHouse": [...]})
  - sources/live.m3u         (Aggregated M3U live IPTV playlist)
  - sources/status.json      (Live health summary for the app UI & dashboard)
"""

from __future__ import annotations

import concurrent.futures
import datetime
import html as html_mod
import json
import os
import re
import ssl
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT / "sources"
OUT_DIR.mkdir(parents=True, exist_ok=True)

REPO_SLUG = os.environ.get("KANDIANYING_REPO", "sgnaijtheuser/kandianying")
RAW_BASE = f"https://raw.githubusercontent.com/{REPO_SLUG}/main/sources"

# TVBox-compatible User-Agent (many TVBox endpoints require okhttp/3.x or TVBox UA)
TVBOX_UA = "okhttp/3.15"
BROWSER_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

SSL_CTX = ssl.create_default_context()
SSL_CTX.check_hostname = False
SSL_CTX.verify_mode = ssl.CERT_NONE

# Curated high-reliability VOD / 4K Netdisk seeds (always included in probe pool)
SEED_VOD_SOURCES = [
    {"name": "王二小 · 4K网盘", "url": "https://9280.kstore.vip/newwex.json", "tag": "4K网盘"},
    {"name": "饭太硬 · 综合优选", "url": "http://www.饭太硬.net/tv", "tag": "综合"},
    {"name": "肥猫 · 热门线路", "url": "http://肥猫.net/", "tag": "综合"},
    {"name": "菜妮丝 · 极速直连", "url": "https://tv.xn--yhqu5zs87a.top", "tag": "直连"},
    {"name": "摸鱼儿 · 精选线路", "url": "http://我不是.摸鱼儿.top", "tag": "综合"},
    {"name": "潇洒 · 4K高清", "url": "https://9877.kstore.space/AnotherDS/api.json", "tag": "4K网盘"},
    {"name": "OK线路 · 稳定通用", "url": "https://raw.liucn.cc/box/m.json", "tag": "综合"},
    {"name": "小盒子 · 4K线路", "url": "http://xhztv.top/4k.json", "tag": "4K"},
    {"name": "小盒子 · 综合线路", "url": "http://xhztv.top/xhz", "tag": "综合"},
    {"name": "欧歌 · 综合线路", "url": "https://tv.nxog.top/m/111.php?ou=公众号欧歌app&mz=index&jar=index&123&b=tv", "tag": "综合"},
    {"name": "俊佬 · 经典直连", "url": "http://home.jundie.top:81/top98.json", "tag": "直连"},
    {"name": "南风 · 影视源", "url": "https://raw.githubusercontent.com/yoursmile66/TVBox/main/XC.json", "tag": "综合"},
    {"name": "香雅情 · 影视源", "url": "https://raw.githubusercontent.com/xyq254245/xyqonlinerule/main/XYQTVBox.json", "tag": "综合"},
    {"name": "真心 · 4K网盘", "url": "https://www.252035.xyz/z/FongMi.json", "tag": "4K网盘"},
    {"name": "少儿频道 · 启蒙教育", "url": "https://jihulab.com/ymz1231/xymz/-/raw/main/ymshaoer", "tag": "少儿"},
]

SEED_LIVE_SOURCES = [
    # 海外/新加坡可直连源（标明 region="global"）
    {"name": "新加坡本地频道", "url": "https://epg.pw/test_channels_singapore.m3u", "region": "sg"},
    {"name": "海外可看 · 央卫视", "url": "https://epg.pw/test_channels.m3u", "region": "global"},
    {"name": "香港频道 · 海外可看", "url": "https://epg.pw/test_channels_hong_kong.m3u", "region": "global"},
    {"name": "台湾频道 · 海外可看", "url": "https://epg.pw/test_channels_taiwan.m3u", "region": "global"},
    {"name": "马来西亚频道", "url": "https://epg.pw/test_channels_malaysia.m3u", "region": "global"},
    {"name": "FreeTV · 全球直播", "url": "https://freetv.us.ci/live.m3u", "region": "global"},
    {"name": "YanG · 综合聚合", "url": "https://raw.githubusercontent.com/YanG-1989/m3u/main/Gather.m3u", "region": "global"},
    # 国内源（全部保留，清晰标注 [仅国内]，切回国 Wi-Fi 即可观看）
    {"name": "IPTV-API 默认聚合", "url": "https://raw.githubusercontent.com/Guovin/iptv-api/gd/output/result.m3u", "region": "cn"},
    {"name": "范明明 · IPv6超清", "url": "https://live.fanmingming.cn/tv/m3u/ipv6.m3u", "region": "cn"},
    {"name": "直播电视 · IPv4", "url": "https://live.zbds.top/tv/iptv4.m3u", "region": "cn"},
    {"name": "直播电视 · IPv6", "url": "https://live.zbds.top/tv/iptv6.m3u", "region": "cn"},
    {"name": "YueChan · 直播源", "url": "https://raw.githubusercontent.com/YueChan/Live/main/IPTV.m3u", "region": "cn"},
    {"name": "myIPTV · IPv4", "url": "https://raw.githubusercontent.com/suxuang/myIPTV/refs/heads/main/ipv4.m3u", "region": "cn"},
]


def encode_idna_url(url: str) -> str:
    """Safely encode internationalized domain names (e.g., 饭太硬.net, 肥猫.net) and Chinese paths."""
    parsed = urllib.parse.urlsplit(url.strip())
    host = parsed.hostname or ""
    try:
        ascii_host = host.encode("idna").decode("ascii")
    except Exception:
        ascii_host = host
    netloc = ascii_host
    if parsed.port:
        netloc += f":{parsed.port}"
    path = urllib.parse.quote(urllib.parse.unquote(parsed.path), safe="/:@!$&'()*+,;=-._~")
    query = urllib.parse.quote(urllib.parse.unquote(parsed.query), safe="=&/:@!$()*+,;=-._~")
    return urllib.parse.urlunsplit((parsed.scheme, netloc, path, query, ""))


def http_get(url: str, ua: str = TVBOX_UA, timeout: float = 10.0, max_bytes: int = 2_000_000) -> tuple[int, bytes, float]:
    t0 = time.perf_counter()
    safe_url = encode_idna_url(url)
    req = urllib.request.Request(safe_url, headers={"User-Agent": ua, "Accept": "*/*"})
    with urllib.request.urlopen(req, timeout=timeout, context=SSL_CTX) as resp:
        data = resp.read(max_bytes)
        elapsed_ms = (time.perf_counter() - t0) * 1000.0
        return resp.status, data, elapsed_ms


def scrape_zoo_ink() -> list[dict]:
    """Scrape VOD interface URLs and names from https://zoo.ink/tvbox.html."""
    found: list[dict] = []
    try:
        _, raw, _ = http_get("https://zoo.ink/tvbox.html", ua=BROWSER_UA, timeout=15.0)
        text = raw.decode("utf-8", errors="replace")
        # Strip scripts/styles and convert tags to newlines
        cleaned = re.sub(r"<(script|style)[^>]*>.*?</\1>", "", text, flags=re.S | re.I)
        plain = html_mod.unescape(re.sub(r"<[^>]+>", "\n", cleaned))
        lines = [ln.strip() for ln in plain.splitlines() if ln.strip()]
        for i, line in enumerate(lines):
            if re.match(r"^https?://\S+$", line):
                # Skip site assets / unrelated links
                if any(bad in line for bad in ["zoo.ink", "alicdn.com", "w3.org", "wordpress", "beian"]):
                    continue
                # Find nearest short label before "检测中..."
                name = "精选线路"
                for back in range(1, 5):
                    if i - back >= 0:
                        cand = lines[i - back]
                        if cand not in ("↻", "检测中...") and not cand.startswith("http") and len(cand) <= 24:
                            name = cand
                found.append({"name": name, "url": line, "tag": "zoo.ink"})
    except Exception as e:
        print(f"[warn] scrape_zoo_ink failed: {e}")
    return found


def scrape_tvapp_readme() -> tuple[list[dict], list[dict]]:
    """Scrape VOD single-line configs and Live M3U URLs from youhunwl/TVAPP README.md."""
    vods: list[dict] = []
    lives: list[dict] = []
    try:
        _, raw, _ = http_get(
            "https://raw.githubusercontent.com/youhunwl/TVAPP/main/README.md",
            ua=BROWSER_UA,
            timeout=15.0,
        )
        md = raw.decode("utf-8", errors="replace")
        vod_idx = md.find("## 接口源")
        live_idx = md.find("## 直播源")

        if vod_idx != -1:
            vod_sec = md[vod_idx : live_idx if live_idx != -1 else len(md)]
            # Only grab lines before "多仓："
            dc_idx = vod_sec.find("多仓：")
            single_sec = vod_sec[:dc_idx] if dc_idx != -1 else vod_sec
            for ln in single_sec.splitlines():
                m = re.search(r"(https?:/+[^\s#]+)(?:\s*#\s*(.+))?", ln)
                if m:
                    url = m.group(1).strip()
                    if url.startswith("https:/raw."):
                        url = url.replace("https:/raw.", "https://raw.")
                    if not url.startswith(("http://", "https://")):
                        continue
                    if any(skip in url for skip in ("iyouhun.com/help", "github.com/youhunwl/TVAPP")):
                        continue
                    name = (m.group(2) or "TVAPP源").strip()
                    vods.append({"name": name, "url": url, "tag": "TVAPP"})

        if live_idx != -1:
            live_sec = md[live_idx:]
            for ln in live_sec.splitlines():
                m = re.match(r"^\s*(https?://\S+)\s*(?:#\s*(.+))?$", ln)
                if m:
                    url = m.group(1).strip()
                    name = (m.group(2) or "直播源").strip()
                    if url.endswith((".m3u", ".m3u8", ".txt")) or "m3u" in url.lower() or "zb" in url.lower():
                        lives.append({"name": name, "url": url})
    except Exception as e:
        print(f"[warn] scrape_tvapp_readme failed: {e}")
    return vods, lives


def is_valid_tvbox_payload(data: bytes) -> bool:
    """
    Validate that the response looks like a real TVBox config:
    - Standard JSON containing 'sites' or 'urls' or 'storeHouse' or 'spider'
    - Or TVBox obfuscated/encrypted payload (often starts with valid base64/hex or image+JSON suffix)
    """
    if len(data) < 80:
        return False
    # Reject obvious HTML error / parking / cloudflare challenge pages
    head = data[:512].lstrip().lower()
    if head.startswith(b"<!doctype html") or head.startswith(b"<html") or b"<title>404" in head or b"cloudflare" in head:
        return False
    text = data.decode("utf-8", errors="ignore")
    markers = ('"sites"', '"spider"', '"urls"', '"storeHouse"', '"lives"', '"parses"', "**")
    if any(m in text for m in markers):
        return True
    # Some TVBox interfaces wrap encrypted JSON inside a fake PNG/JPG or pure hex/base64 (>500 bytes)
    if data[:4] in (b"\x89PNG", b"\xff\xd8\xff\xe0", b"\xff\xd8\xff\xe1") and len(data) > 500:
        return True
    if len(data) > 600 and re.fullmatch(r"[A-Za-z0-9+/=\s]+", text[:500]):
        return True
    return False


def classify_vod_region(url: str, name: str) -> str:
    """Label VOD sources so users in Singapore know at a glance whether China Wi-Fi is recommended."""
    u = url.lower()
    # China-only / mainland-hosted DDNS, raw China IPs, gitcode, jihulab, .cn mainland hosts
    cn_hints = (
        ".cn/", ".cn:", "gitcode.com", "jihulab.com", "vicp.fun", "nxog.top",
        "iyouhun.com", "xhztv.top", "jundie.top", "124.223.", "47.96.",
        "饭太硬", "肥猫", "摸鱼儿", "3vcn.work",
    )
    if any(h in u or h in name for h in cn_hints):
        return "仅国内"
    return "海外直连"


def verify_spider_jar(config_url: str, data: bytes) -> tuple[bool, bool]:
    """
    Deep health check: if the config has a plaintext 'spider' URL, verify that the .jar
    is actually downloadable (HTTP 200) and starts with ZIP/JAR magic bytes (PK\\x03\\x04)
    or valid embedded image-jar.
    Returns (is_ok, verified_jar).
    """
    text = data.decode("utf-8", errors="ignore")
    m = re.search(r'"spider"\s*:\s*"([^"]+)"', text)
    if not m:
        # Encrypted / image-wrapped config (e.g. 饭太硬/肥猫) — allow it but mark unverified_jar
        return True, False
    spider_raw = m.group(1).split(";")[0].strip()
    if not spider_raw:
        return True, False
    spider_url = urllib.parse.urljoin(config_url, spider_raw)
    try:
        st, head, _ = http_get(spider_url, ua=TVBOX_UA, timeout=8.0, max_bytes=128)
        if 200 <= st < 300 and (head[:4] == b"PK\x03\x04" or head[:4] in (b"\x89PNG", b"\xff\xd8\xff\xe0", b"\xff\xd8\xff\xe1")):
            return True, True
        return False, False
    except Exception:
        return False, False


def count_sites_in_payload(data: bytes) -> int:
    text = data.decode("utf-8", errors="ignore")
    # Count unique "key": occurrences inside sites list
    cnt = len(re.findall(r'"key"\s*:\s*"[^"]+"', text))
    return cnt


def probe_vod(item: dict) -> dict | None:
    url = item["url"].strip()
    try:
        status, data, ms = http_get(url, ua=TVBOX_UA, timeout=8.0, max_bytes=400_000)
        if 200 <= status < 300 and is_valid_tvbox_payload(data):
            spider_ok, verified_jar = verify_spider_jar(url, data)
            if not spider_ok:
                return None
            region = classify_vod_region(url, item["name"])
            site_count = count_sites_in_payload(data)
            return {
                "name": item["name"],
                "url": url,
                "tag": item.get("tag", "自动"),
                "region": region,
                "verified_jar": verified_jar,
                "site_count": site_count,
                "latency_ms": round(ms),
                "size_bytes": len(data),
            }
    except Exception:
        return None
    return None


def parse_m3u_or_txt(content: str) -> list[tuple[str, str, str]]:
    """
    Parse M3U or TVBox TXT live channel format.
    Returns list of (group, channel_name, stream_url).
    """
    channels: list[tuple[str, str, str]] = []
    lines = [ln.strip() for ln in content.splitlines() if ln.strip()]
    if not lines:
        return channels

    # M3U format
    if any(ln.startswith("#EXTINF") for ln in lines[:20]):
        cur_group = "精选频道"
        cur_name = ""
        for ln in lines:
            if ln.startswith("#EXTINF"):
                gm = re.search(r'group-title="([^"]+)"', ln)
                cur_group = gm.group(1).strip() if gm else "精选频道"
                cur_name = ln.split(",")[-1].strip() if "," in ln else "未知频道"
            elif ln.startswith(("http://", "https://", "rtmp://", "rtsp://")) and cur_name:
                channels.append((cur_group, cur_name, ln))
                cur_name = ""
    else:
        # TVBox TXT genre format: Group,#genre# \n Name,URL
        cur_group = "精选频道"
        for ln in lines:
            if ",#genre#" in ln:
                cur_group = ln.split(",#genre#")[0].strip() or "精选频道"
            elif "," in ln:
                name, url = ln.split(",", 1)
                url = url.strip()
                if url.startswith(("http://", "https://")):
                    channels.append((cur_group, name.strip(), url))
    return channels


def fetch_live_source(item: dict) -> tuple[str, str, list[tuple[str, str, str]]]:
    region = item.get("region")
    if not region:
        u = item["url"].lower()
        if any(k in u for k in ("epg.pw", "iptv-org", "free-tv", "freetv", "jacktv")):
            region = "global"
        else:
            region = "cn"
    try:
        status, data, _ = http_get(item["url"], ua=BROWSER_UA, timeout=10.0, max_bytes=3_000_000)
        if 200 <= status < 300:
            text = data.decode("utf-8", errors="ignore")
            ch = parse_m3u_or_txt(text)
            return item["name"], region, ch
    except Exception:
        pass
    return item["name"], region, []


def normalize_group(group: str, name: str, region: str) -> str:
    if region == "sg":
        return "新加坡本地频道 [海外可看]"
    g = f"{group} {name}".upper()
    if region == "global":
        if "CCTV" in g or "央视" in group or "中央" in group or "卫视" in g:
            return "央卫视 [海外可看]"
        if any(k in g for k in ("港澳", "香港", "台湾", "翡翠", "明珠", "凤凰", "TVB", "HBO")):
            return "港澳台 [海外可看]"
        if any(k in g for k in ("体育", "NBA", "足球")):
            return "体育赛事 [海外可看]"
        return "国际/海外频道 [海外可看]"

    # China-routed streams (clearly tagged [仅国内] so user knows when to switch Wi-Fi)
    if "CCTV" in g or "央视" in group or "中央" in group:
        return "央视超清 [仅国内]"
    if "卫视" in g:
        return "各省卫视 [仅国内]"
    if any(k in g for k in ("4K", "8K", "UHD")):
        return "4K超高清 [仅国内]"
    if any(k in g for k in ("港澳", "香港", "台湾", "翡翠", "明珠", "凤凰", "TVB", "HBO")):
        return "港澳台 [仅国内]"
    if any(k in g for k in ("体育", "NBA", "足球", "五星体育", "劲爆")):
        return "体育赛事 [仅国内]"
    if any(k in g for k in ("电影", "轮播", "影院", "剧场")):
        return "电影轮播 [仅国内]"
    if any(k in g for k in ("少儿", "卡通", "动漫", "动画")):
        return "少儿动漫 [仅国内]"
    base = group[:10] if group else "地方/其他"
    return f"{base} [仅国内]"


def main() -> None:
    print("===> [看电影] 开始自动采集与测活...")
    zoo_vods = scrape_zoo_ink()
    tvapp_vods, tvapp_lives = scrape_tvapp_readme()
    print(f"Scraped: zoo.ink={len(zoo_vods)}, TVAPP vod={len(tvapp_vods)}, TVAPP live={len(tvapp_lives)}")

    # Deduplicate VOD candidates by normalized URL (preserve seed priority)
    vod_pool: list[dict] = []
    seen_urls: set[str] = set()
    for item in SEED_VOD_SOURCES + zoo_vods + tvapp_vods:
        norm = item["url"].strip().rstrip("/")
        if norm and norm not in seen_urls:
            seen_urls.add(norm)
            vod_pool.append(item)

    print(f"Probing {len(vod_pool)} unique VOD/Netdisk sources concurrently...")
    verified_vods: list[dict] = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=20) as ex:
        for res in ex.map(probe_vod, vod_pool):
            if res is not None:
                verified_vods.append(res)

    # Sort: Actively daily-updated high-quality nodes first (王二小 / 神秘大佬 / 潇洒 / 拾光 > aging static lists)!
    def vod_sort_key(v: dict) -> tuple[int, int, int, int]:
        jar_rank = 0 if v.get("verified_jar") else 1
        overseas_rank = 0 if v.get("region") == "海外直连" else 1
        name = v["name"]
        if "王二小" in name and "4K" in name:
            tier = 0
        elif "神秘大佬" in name or "潇洒" in name:
            tier = 1
        elif "拾光" in name or "王二小" in name:
            tier = 2
        elif "4K" in name or "网盘" in name:
            tier = 3
        elif "OK线路" in name:
            tier = 4
        else:
            tier = 5
        return (jar_rank, overseas_rank, tier, v["latency_ms"])

    verified_vods.sort(key=vod_sort_key)
    print(f"Verified working VOD/Netdisk sources: {len(verified_vods)}")

    # Aggregate Live IPTV sources
    live_pool: list[dict] = []
    seen_live_src: set[str] = set()
    for item in SEED_LIVE_SOURCES + tvapp_lives:
        norm = item["url"].strip()
        if norm and norm not in seen_live_src:
            seen_live_src.add(norm)
            live_pool.append(item)

    print(f"Fetching {len(live_pool)} live IPTV playlists...")
    all_channels: list[tuple[str, str, str]] = []
    seen_stream_urls: set[str] = set()
    working_live_playlists = 0

    with concurrent.futures.ThreadPoolExecutor(max_workers=12) as ex:
        for src_name, region, ch_list in ex.map(fetch_live_source, live_pool):
            if ch_list:
                working_live_playlists += 1
                for grp, name, url in ch_list:
                    if url not in seen_stream_urls:
                        seen_stream_urls.add(url)
                        all_channels.append((normalize_group(grp, name, region), name, url))

    # Order live groups cleanly: Overseas-reachable first, then China-labeled groups
    group_order = [
        "央卫视 [海外可看]",
        "新加坡本地频道 [海外可看]",
        "港澳台 [海外可看]",
        "体育赛事 [海外可看]",
        "央视超清 [仅国内]",
        "各省卫视 [仅国内]",
        "4K超高清 [仅国内]",
        "电影轮播 [仅国内]",
        "体育赛事 [仅国内]",
        "少儿动漫 [仅国内]",
        "港澳台 [仅国内]",
        "国际/海外频道 [海外可看]",
    ]
    def grp_rank(item: tuple[str, str, str]) -> tuple[int, str, str]:
        g = item[0]
        r = group_order.index(g) if g in group_order else 99
        return (r, g, item[1])

    all_channels.sort(key=grp_rank)
    # Keep at most 4 backup streams per channel name so switching is snappy
    ch_counts: dict[str, int] = {}
    pruned_channels: list[tuple[str, str, str]] = []
    for grp, name, url in all_channels:
        c = ch_counts.get(name, 0)
        if c < 4:
            ch_counts[name] = c + 1
            pruned_channels.append((grp, name, url))

    # Write sources/live.m3u
    m3u_lines = ['#EXTM3U x-tvg-url="https://live.fanmingming.cn/e.xml"']
    for grp, name, url in pruned_channels:
        safe_name = name.replace(",", " ")
        m3u_lines.append(f'#EXTINF:-1 group-title="{grp}",{safe_name}')
        m3u_lines.append(url)
    (OUT_DIR / "live.m3u").write_text("\n".join(m3u_lines) + "\n", encoding="utf-8")

    # Write sources/vod_lines.json (TVBox / FongMi / XMBOX multi-line format, includes site count!)
    def format_vod_name(v: dict) -> str:
        cnt = v.get("site_count", 0)
        cnt_part = f" · {cnt}站" if cnt > 0 else ""
        return f"[{v['region']}] {v['name']}{cnt_part} ({v['latency_ms']}ms)"

    vod_lines_payload = {
        "urls": [
            {
                "url": v["url"],
                "name": format_vod_name(v),
            }
            for v in verified_vods
        ]
    }
    (OUT_DIR / "vod_lines.json").write_text(
        json.dumps(vod_lines_payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    # Write sources/depot.json (Multi-repo format for easy switching in TVBox/XMBOX)
    depot_payload = {
        "storeHouse": [
            {
                "sourceName": "看电影 · 自动精选仓（全网测活）",
                "sourceUrl": f"{RAW_BASE}/vod_lines.json",
            },
            {
                "sourceName": "看电影 · 国内加速镜像仓",
                "sourceUrl": f"https://ghfast.top/{RAW_BASE}/vod_lines.json",
            },
        ]
    }
    (OUT_DIR / "depot.json").write_text(
        json.dumps(depot_payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    # Write sources/status.json (Read by KanDianYing APK UI & local Windows dashboard)
    now_str = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=8))).strftime("%Y-%m-%d %H:%M:%S")
    status_payload = {
        "app": "看电影",
        "updated_at": now_str,
        "vod_total_probed": len(vod_pool),
        "vod_working_count": len(verified_vods),
        "live_playlists_working": working_live_playlists,
        "live_channels_count": len(pruned_channels),
        "unique_live_channels": len(ch_counts),
        "depot_url": f"{RAW_BASE}/depot.json",
        "vod_lines_url": f"{RAW_BASE}/vod_lines.json",
        "live_m3u_url": f"{RAW_BASE}/live.m3u",
        "mirrors": [
            f"https://ghfast.top/{RAW_BASE}/vod_lines.json",
            f"https://gh-proxy.com/{RAW_BASE}/vod_lines.json",
            f"{RAW_BASE}/vod_lines.json",
        ],
        "top_sources": verified_vods[:15],
    }
    (OUT_DIR / "status.json").write_text(
        json.dumps(status_payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )

    print(
        f"Done! VOD working={len(verified_vods)}/{len(vod_pool)}, "
        f"Live channels={len(pruned_channels)} ({len(ch_counts)} unique) from {working_live_playlists} playlists."
    )


if __name__ == "__main__":
    main()
