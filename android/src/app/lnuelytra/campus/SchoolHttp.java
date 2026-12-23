package app.lnuelytra.campus;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A single origin per login. Browser state belongs to the app's WebView. */
final class SchoolHttp implements CourseClient.Transport {
    interface Cookies {
        String get(String url);
        void put(String url, String header);
    }
    private final URL base;
    private final Cookies cookies;
    private final String userAgent;
    private final boolean vpn;
    private volatile boolean closed;
    private volatile HttpURLConnection current;

    SchoolHttp(boolean vpn, boolean httpsCampus, Cookies cookies, String userAgent) throws IOException {
        this.vpn = vpn;
        this.cookies = cookies;
        this.userAgent = userAgent;
        base = new URL(vpn ? Routes.GATEWAY : (httpsCampus ? Routes.DIRECT.replace("http:", "https:") : Routes.DIRECT));
    }
    void close() {
        closed = true;
        HttpURLConnection conn = current;
        if (conn != null) conn.disconnect();
    }
    static String encode(Map<String,String> form) throws IOException {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String,String> e : form.entrySet()) {
            if (out.length() != 0) out.append('&');
            out.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
                .append(URLEncoder.encode(e.getValue(), "UTF-8"));
        }
        return out.toString();
    }
    boolean allowed(URL url) {
        if (url.getUserInfo() != null || !base.getHost().equalsIgnoreCase(url.getHost())) return false;
        if (url.getPort() != -1 && url.getPort() != url.getDefaultPort()) return false;
        return url.getProtocol().equals(base.getProtocol()) ||
            (!vpn && base.getProtocol().equals("http") && url.getProtocol().equals("https"));
    }
    @Override public String request(String path, Map<String,String> form) throws IOException {
        URL url = new URL(base, path);
        byte[] post = form == null ? null : encode(form).getBytes(StandardCharsets.UTF_8);
        for (int count = 0; count <= 8; count++) {
            if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            if (!allowed(url)) throw CourseClient.expired();
            if (vpn && ("/login".equals(url.getPath()) || "/".equals(url.getPath()))) throw CourseClient.expired();
            HttpURLConnection conn = (HttpURLConnection)url.openConnection();
            current = conn;
            try {
                conn.setInstanceFollowRedirects(false);
                conn.setUseCaches(false);
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", userAgent);
                conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
                String cookie = cookies.get(url.toString());
                if (cookie != null && !cookie.isEmpty()) conn.setRequestProperty("Cookie", cookie);
                if (post != null) {
                    conn.setRequestMethod("POST");
                    conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");
                    conn.setRequestProperty("Referer", new URL(base, Routes.INDEX).toString());
                    conn.setRequestProperty("Origin", base.getProtocol()+"://"+base.getAuthority());
                    conn.setRequestProperty("X-Requested-With", "XMLHttpRequest");
                    conn.setDoOutput(true);
                    conn.setFixedLengthStreamingMode(post.length);
                    try (OutputStream stream = conn.getOutputStream()) { stream.write(post); }
                }
                int status = conn.getResponseCode();
                if (closed) throw new InterruptedIOException();
                for (Map.Entry<String,List<String>> h : conn.getHeaderFields().entrySet()) {
                    if ("Set-Cookie".equalsIgnoreCase(h.getKey()))
                        for (String value : h.getValue()) cookies.put(url.toString(), value);
                }
                if (status == 401 || status == 403) throw CourseClient.expired();
                if (status >= 300 && status < 400) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || (post != null && (status == 307 || status == 308)))
                        throw CourseClient.expired();
                    URL next = new URL(url, location);
                    if ("https".equals(url.getProtocol()) && !"https".equals(next.getProtocol())) throw CourseClient.expired();
                    url = next;
                    post = null;
                    continue;
                }
                if (status != 200) throw new IOException("HTTP " + status);
                try (InputStream in = conn.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] chunk = new byte[8192];
                    int n;
                    while ((n = in.read(chunk)) != -1) {
                        if (closed || bytes.size()+n > 6*1024*1024) throw new IOException();
                        bytes.write(chunk, 0, n);
                    }
                    return bytes.toString("UTF-8");
                }
            } finally {
                conn.disconnect();
                current = null;
            }
        }
        throw CourseClient.expired();
    }
}
