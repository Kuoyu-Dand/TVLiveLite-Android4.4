package com.mytv.lite.net;

import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/**
 * 局域网小服务：电视上开一个手机能打开的网页，手机扫码后填源名称和地址，
 * 提交回来直接存进订阅源。
 *
 * 只用 ServerSocket 手写 HTTP/1.1，不引第三方框架——老盒子上少一个依赖少一分风险。
 * 页面地址里带随机 token：同一网段的人不知道 token 就打不开，也提交不了。
 */
public final class QrAddServer {

    public interface Listener {
        /** 手机提交了一条源。回调在主线程。 */
        void onSource(String name, String url);
    }

    private static final int MAX_HEAD = 8 * 1024;
    private static final int MAX_BODY = 8 * 1024;

    private final Listener listener;
    private final String token;
    private final Handler main = new Handler(Looper.getMainLooper());

    private ServerSocket server;
    private Thread worker;
    private volatile boolean running;
    private int port;

    public QrAddServer(Listener listener) {
        this.listener = listener;
        this.token = randomToken();
    }

    /** 起服务；返回 false 说明端口占不上（极少见，让系统随便挑的端口）。 */
    public boolean start() {
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(0));
            port = server.getLocalPort();
        } catch (IOException e) {
            closeQuietly(null, null);
            return false;
        }
        running = true;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "qr-add");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    public int port() {
        return port;
    }

    public String token() {
        return token;
    }

    /** 手机该访问的地址，例如 http://192.168.1.7:41234/ab12cd/ */
    public String pageUrl() {
        String ip = localIpv4();
        if (ip == null) {
            return null;
        }
        return "http://" + ip + ":" + port + "/" + token + "/";
    }

    public void stop() {
        running = false;
        ServerSocket s = server;
        server = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    // ---------------- 服务循环 ----------------

    private void loop() {
        while (running) {
            ServerSocket s = server;
            if (s == null) {
                return;
            }
            Socket client = null;
            try {
                client = s.accept();
            } catch (IOException e) {
                if (!running) {
                    return;
                }
                continue;
            }
            try {
                handle(client);
            } catch (Throwable ignored) {
                // 单个请求出错不影响后面，continue 即可
            } finally {
                if (client != null) {
                    try {
                        client.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }
    }

    private void handle(Socket client) throws IOException {
        client.setSoTimeout(6000);
        InputStream in = client.getInputStream();
        String head = readHead(in);
        if (head == null) {
            return;
        }
        String[] lines = head.split("\r\n");
        if (lines.length == 0) {
            return;
        }
        String[] requestLine = lines[0].split(" ");
        if (requestLine.length < 2) {
            return;
        }
        String method = requestLine[0];
        String target = requestLine[1];
        int q = target.indexOf('?');
        String path = q >= 0 ? target.substring(0, q) : target;
        String query = q >= 0 ? target.substring(q + 1) : "";

        int contentLength = 0;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) {
                continue;
            }
            if (lines[i].substring(0, colon).trim().equalsIgnoreCase("Content-Length")) {
                contentLength = parseInt(lines[i].substring(colon + 1).trim(), 0);
            }
        }
        if (contentLength > MAX_BODY) {
            respond(client, 413, page("内容太大", "<p>提交的内容太大了。</p>"));
            return;
        }
        String body = "";
        if (contentLength > 0) {
            byte[] buf = new byte[contentLength];
            int read = 0;
            while (read < contentLength) {
                int r = in.read(buf, read, contentLength - read);
                if (r <= 0) {
                    break;
                }
                read += r;
            }
            body = new String(buf, 0, read, "UTF-8");
        }

        String base = "/" + token;
        if (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        if (!path.equals(base) && !path.equals(base + "/add")) {
            respond(client, 403, page("地址不对", "<p>这个链接已经失效，请在电视上重新生成。</p>"));
            return;
        }
        if (path.equals(base)) {
            respond(client, 200, formPage());
            return;
        }
        if (!"POST".equals(method)) {
            respond(client, 405, page("方法不对", "<p>请从电视上的页面提交。</p>"));
            return;
        }
        Map<String, String> params = parseForm(body.isEmpty() ? query : body);
        String url = trim(params.get("url"));
        String name = trim(params.get("name"));
        if (url.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) {
            respond(client, 200, page("地址不对",
                    "<p>地址要以 <b>http://</b> 或 <b>https://</b> 开头。</p>"
                            + "<p><a href=\"./\">返回重填</a></p>"));
            return;
        }
        String finalName = name.isEmpty() ? shortName(url) : name;
        notifySource(finalName, url);
        respond(client, 200, page("已添加到电视",
                "<p>已把 <b>" + escape(finalName) + "</b> 加进电视的订阅源。</p>"
                        + "<p>电视上会自动刷新频道列表，这个页面可以关掉了。</p>"
                        + "<p><a href=\"./\">再添加一个</a></p>"));
    }

    private void notifySource(final String name, final String url) {
        if (listener == null) {
            return;
        }
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onSource(name, url);
            }
        });
    }

    // ---------------- HTTP 读写 ----------------

    private String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(512);
        int last = -1;
        int c;
        while ((c = in.read()) != -1) {
            bos.write(c);
            if (last == '\r' && c == '\n' && bos.size() >= 4) {
                byte[] b = bos.toByteArray();
                int n = b.length;
                if (b[n - 4] == '\r' && b[n - 3] == '\n') {
                    return new String(b, 0, n, "UTF-8");
                }
            }
            last = c;
            if (bos.size() > MAX_HEAD) {
                return null;
            }
        }
        return null;
    }

    private void respond(Socket client, int code, String html) throws IOException {
        byte[] body = html.getBytes("UTF-8");
        String header = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : "Error") + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(header.getBytes("UTF-8"));
        out.write(body);
        out.flush();
    }

    /** 表单解码，包内可见是为了单测能直接验，不用真开端口。 */
    static Map<String, String> parseForm(String body) {
        Map<String, String> map = new LinkedHashMap<String, String>();
        if (body == null || body.isEmpty()) {
            return map;
        }
        for (String pair : body.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String k = eq > 0 ? pair.substring(0, eq) : pair;
            String v = eq > 0 ? pair.substring(eq + 1) : "";
            try {
                map.put(URLDecoder.decode(k, "UTF-8"), URLDecoder.decode(v, "UTF-8"));
            } catch (Exception ignored) {
                map.put(k, v);
            }
        }
        return map;
    }

    // ---------------- 页面 ----------------

    private static final String STYLE = ""
            + "<style>"
            + "body{margin:0;padding:24px 18px 40px;background:#141417;color:#e8e8ec;"
            + "font:16px/1.6 -apple-system,'PingFang SC','Microsoft YaHei',sans-serif}"
            + "h1{font-size:21px;margin:0 0 6px}"
            + "p{color:#a9a9b3;font-size:14px;margin:8px 0}"
            + "label{display:block;margin:18px 0 6px;font-size:14px;color:#cfcfd6}"
            + "input{width:100%;box-sizing:border-box;padding:13px 14px;border-radius:10px;"
            + "border:1px solid #34343c;background:#1d1d22;color:#f2f2f5;font-size:16px}"
            + "input:focus{outline:none;border-color:#3a7bfd}"
            + "button{width:100%;margin-top:22px;padding:15px;border:0;border-radius:10px;"
            + "background:#3a7bfd;color:#fff;font-size:17px;font-weight:600}"
            + "button:active{background:#2f66d0}"
            + "a{color:#6ea8ff}"
            + ".tip{margin-top:26px;font-size:13px;color:#7c7c88}"
            + "</style>";

    private String formPage() {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>添加播放源</title>" + STYLE + "</head><body>"
                + "<h1>给电视添加播放源</h1>"
                + "<p>电视直播 Lite · 手机填好后点「添加到电视」即可</p>"
                + "<form method=\"post\" action=\"add\">"
                + "<label>源地址（m3u / txt 链接）</label>"
                + "<input name=\"url\" type=\"url\" inputmode=\"url\" autocapitalize=\"off\" "
                + "autocorrect=\"off\" placeholder=\"http://example.com/live.m3u\" required>"
                + "<label>名称（可留空）</label>"
                + "<input name=\"name\" type=\"text\" maxlength=\"40\" placeholder=\"例如：我的直播源\">"
                + "<button type=\"submit\">添加到电视</button>"
                + "</form>"
                + "<p class=\"tip\">手机要和电视连同一个路由器；添加后电视会自动刷新频道。</p>"
                + "</body></html>";
    }

    private String page(String title, String body) {
        return "<!DOCTYPE html><html lang=\"zh-CN\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>" + escape(title) + "</title>" + STYLE + "</head><body>"
                + "<h1>" + escape(title) + "</h1>" + body
                + "</body></html>";
    }

    // ---------------- 小工具 ----------------

    /** 当前局域网 IPv4，没有联网返回 null。有线 / WiFi 都能拿到。 */
    public static String localIpv4() {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (nif == null || nif.isLoopback() || !nif.isUp()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(nif.getInetAddresses())) {
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String randomToken() {
        String chars = "abcdefghijkmnpqrstuvwxyz23456789";
        Random random = new Random();
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static String shortName(String url) {
        String s = url.replace("http://", "").replace("https://", "");
        return s.length() > 28 ? s.substring(0, 28) + "…" : s;
    }

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private void closeQuietly(ServerSocket s, Socket c) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }
}
