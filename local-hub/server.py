#!/usr/bin/env python3
"""
看电影 (KanDianYing) - 可选本地 Windows 轻量化管理后台。
即使本电脑关机或重启，坚果投影仪上的「看电影」APP 也会自动使用 GitHub 云端定时测活源与本地缓存，完全不受影响。
本工具仅用于方便你在电脑/手机浏览器查看源健康状态、一键触发重新测活，或局域网扫码下载最新 APK。
"""

from __future__ import annotations

import http.server
import json
import socket
import subprocess
import sys
import threading
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCES_DIR = ROOT / "sources"
LOGS_DIR = ROOT / "logs"
LOGS_DIR.mkdir(parents=True, exist_ok=True)
PORT = 8787

updating_lock = threading.Lock()
is_updating = False


def get_lan_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def run_updater_bg() -> None:
    global is_updating
    try:
        subprocess.run(
            [sys.executable, str(ROOT / "source-updater" / "update_sources.py")],
            cwd=str(ROOT),
            check=False,
        )
    finally:
        with updating_lock:
            is_updating = False


HTML_PAGE = """<!DOCTYPE html>
<html lang="zh-CN">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>看电影 · 本地源管理控制台</title>
  <style>
    body { margin: 0; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: #0b0e16; color: #f4f6fb; padding: 24px; }
    .wrap { max-width: 960px; margin: 0 auto; }
    .card { background: #141a29; border: 1px solid #26304a; border-radius: 14px; padding: 18px 20px; margin-bottom: 16px; }
    h1 { margin: 0 0 6px; font-size: 22px; }
    .muted { color: #94a3b8; font-size: 13px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; margin-top: 14px; }
    .stat { background: #0e1320; border: 1px solid #1f2940; border-radius: 10px; padding: 14px; }
    .stat .num { font-size: 24px; font-weight: 700; color: #38bdf8; }
    button { background: #ffffff; color: #0b0e16; border: none; border-radius: 999px; padding: 9px 18px; font-weight: 600; cursor: pointer; }
    button:disabled { opacity: 0.5; cursor: not-allowed; }
    table { width: 100%; border-collapse: collapse; font-size: 13px; margin-top: 10px; }
    th, td { text-align: left; padding: 8px 10px; border-bottom: 1px solid #1f2940; }
    th { color: #94a3b8; }
    a { color: #60a5fa; text-decoration: none; }
    .badge { display: inline-block; padding: 2px 8px; border-radius: 999px; background: rgba(16,185,129,0.18); color: #34d399; font-size: 12px; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="card" style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px;">
      <div>
        <h1>▶ 看电影 · 源健康与管理控制台</h1>
        <div class="muted">本电脑重启或关机时，坚果投影仪 APP 会自动连接 GitHub 云端镜像源，不影响观影。</div>
      </div>
      <button id="btnSync" onclick="triggerSync()">↻ 立即重新抓源测活</button>
    </div>

    <div class="card">
      <div style="display:flex;justify-content:space-between;align-items:center;">
        <strong>实时状态</strong>
        <span id="updatedAt" class="badge">加载中...</span>
      </div>
      <div class="grid">
        <div class="stat"><div class="num" id="vodOk">-</div><div class="muted">可用点播 / 4K网盘源</div></div>
        <div class="stat"><div class="num" id="liveCount">-</div><div class="muted">聚合直播频道数</div></div>
        <div class="stat"><div class="num" id="livePl">-</div><div class="muted">可用直播源合集</div></div>
      </div>
    </div>

    <div class="card">
      <strong>直连接口地址（已内置在「看电影」APP 中）</strong>
      <ul class="muted" style="line-height:1.9;">
        <li>多线路点播源：<a href="/sources/vod_lines.json" target="_blank">/sources/vod_lines.json</a></li>
        <li>多仓配置：<a href="/sources/depot.json" target="_blank">/sources/depot.json</a></li>
        <li>全量直播 M3U：<a href="/sources/live.m3u" target="_blank">/sources/live.m3u</a></li>
      </ul>
    </div>

    <div class="card">
      <strong>优选可用源（按延迟排序）</strong>
      <table>
        <thead><tr><th>名称</th><th>标签</th><th>延迟</th><th>接口地址</th></tr></thead>
        <tbody id="srcTable"></tbody>
      </table>
    </div>
  </div>

  <script>
    async function loadStatus() {
      const res = await fetch('/api/status');
      const d = await res.json();
      document.getElementById('updatedAt').textContent = (d.updating ? '正在测活中...' : '更新于 ' + (d.updated_at || '-'));
      document.getElementById('btnSync').disabled = !!d.updating;
      document.getElementById('vodOk').textContent = (d.vod_working_count ?? '-') + ' / ' + (d.vod_total_probed ?? '-');
      document.getElementById('liveCount').textContent = d.live_channels_count ?? '-';
      document.getElementById('livePl').textContent = d.live_playlists_working ?? '-';
      const rows = (d.top_sources || []).map(s =>
        `<tr><td>${s.name}</td><td>${s.tag}</td><td>${s.latency_ms} ms</td><td style="word-break:break-all;color:#94a3b8;">${s.url}</td></tr>`
      ).join('');
      document.getElementById('srcTable').innerHTML = rows || '<tr><td colspan="4">暂无数据</td></tr>';
    }
    async function triggerSync() {
      await fetch('/api/sync', { method: 'POST' });
      loadStatus();
    }
    loadStatus();
    setInterval(loadStatus, 4000);
  </script>
</body>
</html>
"""


class Handler(http.server.BaseHTTPRequestHandler):
    def _send(self, code: int, body: bytes, ctype: str = "application/json; charset=utf-8") -> None:
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self) -> None:
        if self.path in ("/", "/index.html"):
            self._send(200, HTML_PAGE.encode("utf-8"), "text/html; charset=utf-8")
            return
        if self.path == "/api/status":
            status_file = SOURCES_DIR / "status.json"
            data = json.loads(status_file.read_text("utf-8")) if status_file.exists() else {}
            data["updating"] = is_updating
            self._send(200, json.dumps(data, ensure_ascii=False).encode("utf-8"))
            return
        if self.path == "/api/logs":
            files = sorted(LOGS_DIR.glob("*.log"), key=lambda p: p.stat().st_mtime, reverse=True)[:20]
            items = [{"name": f.name, "size": f.stat().st_size} for f in files]
            self._send(200, json.dumps({"logs": items}, ensure_ascii=False).encode("utf-8"))
            return
        if self.path.startswith("/sources/"):
            fname = Path(self.path).name
            fpath = SOURCES_DIR / fname
            if fpath.exists() and fpath.is_file():
                ctype = "audio/x-mpegurl; charset=utf-8" if fname.endswith(".m3u") else "application/json; charset=utf-8"
                self._send(200, fpath.read_bytes(), ctype)
                return
        self._send(404, b'{"error":"not found"}')

    def do_POST(self) -> None:
        global is_updating
        if self.path == "/api/sync":
            with updating_lock:
                if not is_updating:
                    is_updating = True
                    threading.Thread(target=run_updater_bg, daemon=True).start()
            self._send(200, b'{"ok":true}')
            return
        if self.path == "/api/logs":
            try:
                length = int(self.headers.get("Content-Length", "0"))
                raw = self.rfile.read(min(length, 512 * 1024)) if length > 0 else b""
                text = raw.decode("utf-8", errors="replace")
                reason = self.headers.get("X-Log-Reason", "diag").strip() or "diag"
                safe_reason = "".join(c if c.isalnum() or c in "-_" else "_" for c in reason)[:32]
                from datetime import datetime
                ts = datetime.now().strftime("%Y%m%d_%H%M%S")
                fname = f"kdy_{ts}_{safe_reason}.log"
                (LOGS_DIR / fname).write_text(text, encoding="utf-8")
                (LOGS_DIR / "latest.log").write_text(text, encoding="utf-8")
                print(f"[LOG RECEIVED] saved {LOGS_DIR / fname} ({len(text)} chars)", flush=True)
                self._send(200, json.dumps({"ok": True, "file": fname}).encode("utf-8"))
            except Exception as e:
                self._send(500, json.dumps({"ok": False, "error": str(e)}).encode("utf-8"))
            return
        self._send(404, b'{"error":"not found"}')

    def log_message(self, format: str, *args) -> None:
        return


if __name__ == "__main__":
    ip = get_lan_ip()
    print(f"看电影 本地管理后台已启动: http://127.0.0.1:{PORT}  (局域网: http://{ip}:{PORT})")
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
