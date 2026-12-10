package com.mytv.lite.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import com.mytv.lite.App;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 手机扫码添加源用的局域网小服务：真的起端口、真的发一次 HTTP 表单，
 * 验证「手机提交 → 解析 → 回调主线程」这条链路。
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, application = App.class)
public class QrAddServerTest {

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int r;
        while ((r = in.read(buf)) > 0) {
            bos.write(buf, 0, r);
        }
        return new String(bos.toByteArray(), "UTF-8");
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(5000);
        return conn;
    }

    @Test
    public void tokenShouldBeStableAndSafe() {
        QrAddServer server = new QrAddServer(null);
        String token = server.token();
        assertEquals(6, token.length());
        assertEquals(token, server.token());
        assertFalse("token 里不要出现容易看错的字符", token.contains("0") || token.contains("1"));
    }

    @Test
    public void formDecodingShouldHandleChineseName() {
        Map<String, String> map = QrAddServer.parseForm(
                "url=http%3A%2F%2Fexample.com%2Flive.m3u&name=%E6%88%91%E7%9A%84%E6%BA%90");
        assertEquals("http://example.com/live.m3u", map.get("url"));
        assertEquals("我的源", map.get("name"));
    }

    @Test
    public void pageAndSubmitShouldWork() throws Exception {
        final AtomicReference<String> receivedUrl = new AtomicReference<String>();
        final AtomicReference<String> receivedName = new AtomicReference<String>();
        final AtomicInteger count = new AtomicInteger();

        QrAddServer server = new QrAddServer(new QrAddServer.Listener() {
            @Override
            public void onSource(String name, String url) {
                count.incrementAndGet();
                receivedName.set(name);
                receivedUrl.set(url);
            }
        });
        assertTrue(server.start());
        try {
            String base = "http://127.0.0.1:" + server.port() + "/" + server.token();

            // 1. 手机打开表单页
            HttpURLConnection page = open(base + "/");
            assertEquals(200, page.getResponseCode());
            String html = readAll(page.getInputStream());
            assertTrue("页面里要有地址输入框", html.contains("name=\"url\""));
            assertTrue("提交要打到 add", html.contains("action=\"add\""));

            // 2. 提交一条源
            HttpURLConnection post = open(base + "/add");
            post.setRequestMethod("POST");
            post.setDoOutput(true);
            post.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            byte[] body = ("url=" + java.net.URLEncoder.encode("http://example.com/a.m3u", "UTF-8")
                    + "&name=" + java.net.URLEncoder.encode("手机加的源", "UTF-8")).getBytes("UTF-8");
            post.setFixedLengthStreamingMode(body.length);
            OutputStream out = post.getOutputStream();
            out.write(body);
            out.flush();
            out.close();
            assertEquals(200, post.getResponseCode());
            assertTrue(readAll(post.getInputStream()).contains("已添加到电视"));

            // 回调走主线程 Handler，idle 一下才会执行
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, count.get());
            assertEquals("http://example.com/a.m3u", receivedUrl.get());
            assertEquals("手机加的源", receivedName.get());
        } finally {
            server.stop();
        }
    }

    @Test
    public void wrongTokenShouldBeRejected() throws Exception {
        QrAddServer server = new QrAddServer(null);
        assertTrue(server.start());
        try {
            HttpURLConnection conn = open("http://127.0.0.1:" + server.port() + "/abcdef/");
            assertEquals(403, conn.getResponseCode());
        } finally {
            server.stop();
        }
    }

    @Test
    public void badUrlShouldNotBeAccepted() throws Exception {
        final AtomicInteger count = new AtomicInteger();
        QrAddServer server = new QrAddServer(new QrAddServer.Listener() {
            @Override
            public void onSource(String name, String url) {
                count.incrementAndGet();
            }
        });
        assertTrue(server.start());
        try {
            String base = "http://127.0.0.1:" + server.port() + "/" + server.token();
            HttpURLConnection post = open(base + "/add");
            post.setRequestMethod("POST");
            post.setDoOutput(true);
            byte[] body = "url=ftp%3A%2F%2Fexample.com%2Fa.m3u".getBytes("UTF-8");
            post.setFixedLengthStreamingMode(body.length);
            post.getOutputStream().write(body);
            assertTrue(readAll(post.getInputStream()).contains("http://"));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("不是 http 开头的地址不能存", 0, count.get());
        } finally {
            server.stop();
        }
    }

    @Test
    public void pageUrlShouldBeNullWithoutLan() {
        QrAddServer server = new QrAddServer(null);
        String ip = QrAddServer.localIpv4();
        if (ip == null) {
            assertEquals(null, server.pageUrl());
        } else {
            assertNotNull(server.pageUrl());
            assertTrue(server.pageUrl().startsWith("http://" + ip + ":"));
        }
    }
}
