package com.liquidtv.launcher.service;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.util.Base64;

import com.liquidtv.launcher.model.AppItem;
import com.liquidtv.launcher.model.LiquidTheme;
import com.liquidtv.launcher.util.ColorUtil;
import com.liquidtv.launcher.util.Prefs;
import com.liquidtv.launcher.util.SystemInfo;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Built-in local Wi-Fi Phone Remote HTTP server (inspired by Couch TV Option C).
 * Runs directly on the Fire TV at http://<TV_IP>:8787 with zero external computer bridge needed.
 */
public final class PhoneRemoteServer {
    public static final int PORT = 8787;

    public interface RemoteBridge {
        List<AppItem> getApps();
        void launchApp(String pkg);
        void sendNavKey(String key);
        void setTheme(String themeId);
        void setTileStyle(String style);
        void openSettings(String target);
        void refreshApps();
        String getCurrentThemeId();
        String getCurrentTileStyle();
    }

    private final Context ctx;
    private final Prefs prefs;
    private final RemoteBridge bridge;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Map<String, byte[]> iconCache = new ConcurrentHashMap<>();
    private volatile boolean running = false;
    private ServerSocket serverSocket;

    public PhoneRemoteServer(Context ctx, Prefs prefs, RemoteBridge bridge) {
        this.ctx = ctx.getApplicationContext();
        this.prefs = prefs;
        this.bridge = bridge;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        Thread acceptThread = new Thread(this::acceptLoop, "LiquidTV-PhoneRemote");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public synchronized void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Throwable ignored) {}
        serverSocket = null;
    }

    public void clearIconCache() {
        iconCache.clear();
    }

    private void acceptLoop() {
        try {
            ServerSocket ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(PORT));
            this.serverSocket = ss;
            while (running) {
                try {
                    Socket sock = ss.accept();
                    sock.setSoTimeout(5000);
                    pool.submit(() -> handleClient(sock));
                } catch (Throwable ignored) {
                    if (!running) break;
                }
            }
        } catch (Throwable ignored) {
            running = false;
        }
    }

    private void handleClient(Socket sock) {
        try (Socket s = sock;
             BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
             OutputStream out = s.getOutputStream()) {

            String requestLine = in.readLine();
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String fullPath = parts[1];

            // Drain headers
            String pinHeader = "";
            String line;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                if (line.regionMatches(true, 0, "X-Liquid-Pin:", 0, 13)) {
                    pinHeader = line.substring(13).trim();
                }
            }

            if ("OPTIONS".equalsIgnoreCase(method)) {
                sendResponse(out, 204, "text/plain", new byte[0]);
                return;
            }

            String path = fullPath;
            String query = "";
            int qIdx = fullPath.indexOf('?');
            if (qIdx >= 0) {
                path = fullPath.substring(0, qIdx);
                query = fullPath.substring(qIdx + 1);
            }
            Map<String, String> params = parseQuery(query);
            String providedPin = !pinHeader.isEmpty() ? pinHeader : params.getOrDefault("pin", "");

            if ("/".equals(path) || "/index.html".equals(path)) {
                sendResponse(out, 200, "text/html; charset=utf-8", REMOTE_HTML.getBytes(StandardCharsets.UTF_8));
                return;
            }

            if ("/api/ping".equals(path)) {
                String json = "{\"ok\":true,\"name\":\"LiquidTV\",\"pinRequired\":" + prefs.isPinRequired() + "}";
                sendResponse(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
                return;
            }

            // Require PIN for API calls only if user turned PIN lock ON in Control Center
            if (prefs.isPinRequired() && !prefs.getRemotePin().equals(providedPin)) {
                String err = "{\"ok\":false,\"error\":\"PIN required\",\"pinRequired\":true}";
                sendResponse(out, 401, "application/json; charset=utf-8", err.getBytes(StandardCharsets.UTF_8));
                return;
            }

            switch (path) {
                case "/api/state": {
                    StringBuilder sb = new StringBuilder();
                    sb.append("{\"ok\":true");
                    sb.append(",\"theme\":").append(jsonStr(bridge.getCurrentThemeId()));
                    sb.append(",\"tileStyle\":").append(jsonStr(bridge.getCurrentTileStyle()));
                    sb.append(",\"network\":").append(jsonStr(SystemInfo.getNetworkLabel(ctx)));
                    sb.append(",\"storage\":").append(jsonStr(SystemInfo.getFreeStorage()));
                    sb.append(",\"ram\":").append(jsonStr(SystemInfo.getFreeRam(ctx)));
                    sb.append(",\"themes\":[");
                    for (int i = 0; i < LiquidTheme.ALL.length; i++) {
                        LiquidTheme t = LiquidTheme.ALL[i];
                        if (i > 0) sb.append(',');
                        sb.append("{\"id\":").append(jsonStr(t.id))
                          .append(",\"name\":").append(jsonStr(t.name))
                          .append(",\"c1\":").append(jsonStr(hexColor(t.orb1)))
                          .append(",\"c2\":").append(jsonStr(hexColor(t.orb2)))
                          .append("}");
                    }
                    sb.append("]}");
                    sendResponse(out, 200, "application/json; charset=utf-8", sb.toString().getBytes(StandardCharsets.UTF_8));
                    break;
                }
                case "/api/apps": {
                    List<AppItem> apps = bridge.getApps();
                    StringBuilder sb = new StringBuilder("[");
                    boolean first = true;
                    for (AppItem a : apps) {
                        if (a.isHidden) continue;
                        if (!first) sb.append(',');
                        first = false;
                        sb.append("{\"pkg\":").append(jsonStr(a.packageName))
                          .append(",\"label\":").append(jsonStr(a.label))
                          .append(",\"cat\":").append(jsonStr(a.category))
                          .append(",\"pinned\":").append(a.isPinned)
                          .append(",\"accent\":").append(jsonStr(hexColor(a.accentColor)))
                          .append("}");
                    }
                    sb.append("]");
                    sendResponse(out, 200, "application/json; charset=utf-8", sb.toString().getBytes(StandardCharsets.UTF_8));
                    break;
                }
                case "/api/icon": {
                    String pkg = params.getOrDefault("pkg", "");
                    byte[] png = getAppIconPng(pkg);
                    if (png != null) {
                        sendResponse(out, 200, "image/png", png);
                    } else {
                        sendResponse(out, 404, "text/plain", new byte[0]);
                    }
                    break;
                }
                case "/api/launch": {
                    String pkg = params.getOrDefault("pkg", "");
                    if (!pkg.isEmpty()) bridge.launchApp(pkg);
                    sendOk(out);
                    break;
                }
                case "/api/key": {
                    String k = params.getOrDefault("k", "");
                    if ("vol_up".equals(k) || "vol_down".equals(k) || "mute".equals(k)) {
                        adjustVolume(k);
                    } else {
                        bridge.sendNavKey(k);
                    }
                    sendOk(out);
                    break;
                }
                case "/api/theme": {
                    String id = params.getOrDefault("id", "obsidian");
                    bridge.setTheme(id);
                    sendOk(out);
                    break;
                }
                case "/api/style": {
                    String style = params.getOrDefault("s", "card");
                    bridge.setTileStyle(style);
                    sendOk(out);
                    break;
                }
                case "/api/settings": {
                    String target = params.getOrDefault("t", "main");
                    bridge.openSettings(target);
                    sendOk(out);
                    break;
                }
                case "/api/refresh": {
                    clearIconCache();
                    bridge.refreshApps();
                    sendOk(out);
                    break;
                }
                default:
                    sendResponse(out, 404, "application/json", "{\"ok\":false}".getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    private void adjustVolume(String cmd) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            if ("vol_up".equals(cmd)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            } else if ("vol_down".equals(cmd)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            } else if ("mute".equals(cmd)) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
            }
        } catch (Throwable ignored) {}
    }

    private byte[] getAppIconPng(String pkg) {
        byte[] cached = iconCache.get(pkg);
        if (cached != null) return cached;
        for (AppItem a : bridge.getApps()) {
            if (a.packageName.equals(pkg)) {
                Drawable d = a.icon != null ? a.icon : a.banner;
                if (d == null) return null;
                try {
                    Bitmap bm = ColorUtil.drawableToBitmap(d, 96, 96);
                    if (bm == null) return null;
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    bm.compress(Bitmap.CompressFormat.PNG, 90, bos);
                    bm.recycle();
                    byte[] bytes = bos.toByteArray();
                    iconCache.put(pkg, bytes);
                    return bytes;
                } catch (Throwable ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private void sendOk(OutputStream out) throws Exception {
        sendResponse(out, 200, "application/json; charset=utf-8", "{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
    }

    private void sendResponse(OutputStream out, int code, String contentType, byte[] body) throws Exception {
        String status = code == 200 ? "OK" : (code == 204 ? "No Content" : (code == 401 ? "Unauthorized" : "Not Found"));
        String headers = "HTTP/1.1 " + code + " " + status + "\r\n"
            + "Content-Type: " + contentType + "\r\n"
            + "Content-Length: " + body.length + "\r\n"
            + "Access-Control-Allow-Origin: *\r\n"
            + "Access-Control-Allow-Headers: X-Liquid-Pin\r\n"
            + "Cache-Control: no-store\r\n"
            + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.UTF_8));
        if (body.length > 0) out.write(body);
        out.flush();
    }

    private static Map<String, String> parseQuery(String q) {
        Map<String, String> map = new HashMap<>();
        if (q == null || q.isEmpty()) return map;
        for (String pair : q.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                try {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    map.put(k, v);
                } catch (Throwable ignored) {}
            }
        }
        return map;
    }

    private static String jsonStr(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ") + "\"";
    }

    private static String hexColor(int c) {
        return String.format("#%06X", (c & 0xFFFFFF));
    }

    private static final String REMOTE_HTML =
        "<!doctype html><html lang='en'><head><meta charset='utf-8'>"
        + "<meta name='viewport' content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'>"
        + "<title>LiquidTV Remote</title>"
        + "<style>"
        + ":root{--bg:#060911;--c1:#38bdf8;--c2:#818cf8;--glass:rgba(255,255,255,.11);--rim:rgba(255,255,255,.28)}"
        + "*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;user-select:none}"
        + "body{margin:0;min-height:100vh;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#fff;"
        + "background:radial-gradient(ellipse at 18% 12%,rgba(56,189,248,.34),transparent 52%),"
        + "radial-gradient(ellipse at 85% 22%,rgba(129,140,248,.30),transparent 52%),"
        + "radial-gradient(ellipse at 50% 96%,rgba(236,72,153,.20),transparent 55%),#060911;padding:18px 16px 36px}"
        + ".wrap{max-width:440px;margin:0 auto}"
        + ".top{display:flex;align-items:center;justify-content:space-between;margin-bottom:16px}"
        + ".brand{display:flex;align-items:center;gap:10px;font-weight:700;font-size:20px;letter-spacing:-.3px}"
        + ".dot{width:10px;height:10px;border-radius:99px;background:#34d399;box-shadow:0 0 12px #34d399}"
        + ".pill{background:var(--glass);backdrop-filter:blur(22px);-webkit-backdrop-filter:blur(22px);"
        + "border:1px solid var(--rim);border-radius:999px;padding:7px 14px;font-size:12px;color:#dbeafe}"
        + ".card{background:linear-gradient(155deg,rgba(255,255,255,.15),rgba(255,255,255,.05));"
        + "backdrop-filter:blur(28px);-webkit-backdrop-filter:blur(28px);border:1px solid rgba(255,255,255,.26);"
        + "border-radius:28px;padding:18px;margin-bottom:14px;box-shadow:0 20px 50px rgba(0,0,0,.42),inset 0 1px 0 rgba(255,255,255,.35)}"
        + ".dpad{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;max-width:250px;margin:0 auto 14px}"
        + "button{font:inherit;color:#fff;border:1px solid rgba(255,255,255,.22);background:linear-gradient(160deg,rgba(255,255,255,.16),rgba(255,255,255,.06));"
        + "border-radius:20px;padding:14px 10px;font-size:15px;font-weight:600;cursor:pointer;transition:transform .12s,background .15s}"
        + "button:active{transform:scale(.93);background:rgba(255,255,255,.28)}"
        + ".ok{border-radius:999px;height:68px;background:linear-gradient(145deg,rgba(255,255,255,.32),rgba(56,189,248,.22));border-color:rgba(255,255,255,.55);font-size:16px}"
        + ".row{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}"
        + ".row button{padding:11px 6px;font-size:13px;border-radius:16px}"
        + ".sec{font-size:12px;text-transform:uppercase;letter-spacing:.9px;color:rgba(255,255,255,.62);margin:0 0 10px 4px;font-weight:600}"
        + ".themes{display:flex;gap:10px;overflow-x:auto;padding-bottom:4px}"
        + ".sw{min-width:92px;padding:10px;border-radius:18px;font-size:12px;text-align:center}"
        + ".sw i{display:block;width:30px;height:30px;border-radius:99px;margin:0 auto 6px;border:1.5px solid rgba(255,255,255,.65)}"
        + ".sw.active{border-color:#fff;box-shadow:0 0 0 2px rgba(255,255,255,.35)}"
        + ".apps{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}"
        + ".app{padding:10px 6px;border-radius:18px;display:flex;flex-direction:column;align-items:center;gap:6px;font-size:11.5px;min-height:86px;justify-content:center}"
        + ".app img{width:42px;height:42px;border-radius:12px;object-fit:cover;background:rgba(255,255,255,.08)}"
        + ".app span{max-width:100%;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;opacity:.92}"
        + ".note{font-size:11.5px;color:rgba(255,255,255,.58);text-align:center;line-height:1.45;margin-top:8px}"
        + "#pinBox{display:none;position:fixed;inset:0;background:rgba(5,8,16,.88);backdrop-filter:blur(24px);align-items:center;justify-content:center;padding:24px;z-index:20}"
        + "#pinBox input{width:100%;padding:14px;border-radius:16px;border:1px solid rgba(255,255,255,.3);background:rgba(255,255,255,.1);color:#fff;font-size:22px;text-align:center;letter-spacing:6px;margin:12px 0}"
        + "</style></head><body><div class='wrap'>"
        + "<div class='top'><div class='brand'><span class='dot'></span>LiquidTV</div><div class='pill' id='net'>Fire TV</div></div>"
        + "<div class='card'><div class='sec'>Remote</div>"
        + "<div class='dpad'>"
        + "<div></div><button onclick=\"key('up')\">▲</button><div></div>"
        + "<button onclick=\"key('left')\">◀</button><button class='ok' onclick=\"key('ok')\">OK</button><button onclick=\"key('right')\">▶</button>"
        + "<div></div><button onclick=\"key('down')\">▼</button><div></div></div>"
        + "<div class='row'>"
        + "<button onclick=\"key('back')\">↩ Back</button>"
        + "<button onclick=\"key('home')\">⌂ Home</button>"
        + "<button onclick=\"key('menu')\">☰ Menu</button>"
        + "</div><div class='row' style='margin-top:10px'>"
        + "<button onclick=\"key('vol_down')\">− Vol</button>"
        + "<button onclick=\"key('mute')\">🔇 Mute</button>"
        + "<button onclick=\"key('vol_up')\">+ Vol</button>"
        + "</div></div>"
        + "<div class='card'><div class='sec'>Liquid Glass Themes</div><div class='themes' id='themes'></div></div>"
        + "<div class='card'><div class='sec'>Launch Apps on Fire TV</div><div class='apps' id='apps'></div></div>"
        + "<div class='card'><div class='row'>"
        + "<button onclick=\"api('/api/settings?t=wifi')\">Wi-Fi</button>"
        + "<button onclick=\"api('/api/settings?t=main')\">TV Settings</button>"
        + "<button onclick=\"refreshAll()\">↻ Refresh</button>"
        + "</div></div>"
        + "<div class='note'>Runs directly on your Fire TV — no PC needed.<br>Arrows control LiquidTV; volume & app launch work across Fire OS.</div>"
        + "</div>"
        + "<div id='pinBox'><div class='card' style='width:100%;max-width:320px;text-align:center'>"
        + "<h3 style='margin:0 0 6px'>Enter TV PIN</h3><div style='font-size:13px;opacity:.72'>Check LiquidTV Control Center on your TV</div>"
        + "<input id='pinIn' type='number' maxlength='6' placeholder='••••••'>"
        + "<button class='ok' style='width:100%;height:50px' onclick='savePin()'>Connect</button></div></div>"
        + "<script>"
        + "let pin=localStorage.getItem('ltv_pin')||'';"
        + "function q(u){return u+(u.includes('?')?'&':'?')+'pin='+encodeURIComponent(pin)}"
        + "async function api(u){const r=await fetch(q(u),{headers:{'X-Liquid-Pin':pin}});if(r.status===401){document.getElementById('pinBox').style.display='flex';throw new Error('401')}return r}"
        + "function savePin(){pin=document.getElementById('pinIn').value.trim();localStorage.setItem('ltv_pin',pin);document.getElementById('pinBox').style.display='none';loadAll()}"
        + "function key(k){if(navigator.vibrate)navigator.vibrate(10);api('/api/key?k='+k).catch(()=>{})}"
        + "async function setTheme(id){await api('/api/theme?id='+id);loadState()}"
        + "async function launch(pkg){await api('/api/launch?pkg='+encodeURIComponent(pkg))}"
        + "async function refreshAll(){await api('/api/refresh');setTimeout(loadApps,500)}"
        + "async function loadState(){try{const s=await (await api('/api/state')).json();"
        + "document.getElementById('net').textContent=s.network||'Connected';"
        + "const tb=document.getElementById('themes');tb.innerHTML='';"
        + "(s.themes||[]).forEach(t=>{const b=document.createElement('button');b.className='sw'+(t.id===s.theme?' active':'');"
        + "b.innerHTML=`<i style=\"background:linear-gradient(135deg,${t.c1},${t.c2})\"></i>${t.name.split(' ')[1]||t.name}`;"
        + "b.onclick=()=>setTheme(t.id);tb.appendChild(b)});}catch(e){}}"
        + "async function loadApps(){try{const list=await (await api('/api/apps')).json();"
        + "const ab=document.getElementById('apps');ab.innerHTML='';"
        + "list.forEach(a=>{const b=document.createElement('button');b.className='app';"
        + "b.innerHTML=`<img src=\"${q('/api/icon?pkg='+encodeURIComponent(a.pkg))}\" loading=\"lazy\"><span>${a.label}</span>`;"
        + "b.onclick=()=>launch(a.pkg);ab.appendChild(b)});}catch(e){}}"
        + "function loadAll(){loadState();loadApps()}loadAll();"
        + "</script></body></html>";
}
