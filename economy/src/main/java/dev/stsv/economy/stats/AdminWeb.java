package dev.stsv.economy.stats;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The admin dashboard over HTTP (config admin-web): one page and its JSON, read-only, behind the token. The JDK's own
 * small HTTP server on two threads of its own: nothing runs on the server's main thread here (the data is computed
 * from the database off it). GET / HEAD only; every request is rate limited and checks the token.
 */
public final class AdminWeb {

    private final String bind;
    private final int port;
    private final WebAuth auth;
    private final IntFunction<CompletableFuture<String>> data;
    private final Supplier<String> page;
    private final Logger log;
    private HttpServer server;
    private ExecutorService pool;
    /** more JSON addresses (the 자산 tab): path -> what answers it, given the raw query */
    private final java.util.Map<String, java.util.function.Function<String, CompletableFuture<String>>> routes = new java.util.concurrent.ConcurrentHashMap<>();

    public AdminWeb(String bind, int port, WebAuth auth, IntFunction<CompletableFuture<String>> data, Supplier<String> page, Logger log) {
        this.bind = bind;
        this.port = port;
        this.auth = auth;
        this.data = data;
        this.page = page;
        this.log = log;
    }

    /** Adds a read-only JSON address (before {@link #start}). A handler answering null means 404. */
    public AdminWeb route(String path, java.util.function.Function<String, CompletableFuture<String>> handler) {
        routes.put(path, handler);
        return this;
    }

    public void start() throws IOException {
        InetSocketAddress at = bind == null || bind.isBlank() || bind.equals("*") ? new InetSocketAddress(port) : new InetSocketAddress(bind, port);
        server = HttpServer.create(at, 16);
        pool = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "STSV-AdminWeb");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(pool);
        server.createContext("/", this::handle);
        server.start();
    }

    public void stop() {
        if (server != null) server.stop(0);
        if (pool != null) pool.shutdownNow();
        server = null;
        pool = null;
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String method = ex.getRequestMethod();
            String ip = ex.getRemoteAddress() == null ? "?" : ex.getRemoteAddress().getAddress().getHostAddress();
            long now = System.currentTimeMillis();
            if (!auth.allow(ip, now)) {
                send(ex, 429, "text/plain; charset=utf-8", "요청이 너무 많습니다. 잠시 뒤에 다시 시도하세요.");
                return;
            }
            if (!method.equals("GET") && !method.equals("HEAD")) {
                ex.getResponseHeaders().set("Allow", "GET, HEAD");
                send(ex, 405, "text/plain; charset=utf-8", "읽기 전용입니다.");
                return;
            }
            String path = ex.getRequestURI().getPath();
            String query = ex.getRequestURI().getRawQuery();
            String given = WebAuth.given(query, ex.getRequestHeaders().getFirst("Cookie"));
            boolean ok = auth.ok(given);
            if (!ok) {
                if (given != null) auth.failed(ip, now);
                send(ex, 401, "text/html; charset=utf-8", LOGIN);
                return;
            }
            String fromQuery = WebAuth.param(query, "token");
            if ((path.equals("/") || path.equals("/login") || path.equals("/index.html")) && fromQuery != null) {
                // logged in: keep the token in a cookie and take it out of the address bar (and of the history)
                ex.getResponseHeaders().add("Set-Cookie", WebAuth.COOKIE + "=" + given + "; Path=/; Max-Age=2592000; HttpOnly; SameSite=Strict");
                ex.getResponseHeaders().set("Location", "/");
                send(ex, 303, "text/plain; charset=utf-8", "");
                return;
            }
            switch (path) {
                case "/", "/index.html", "/login" -> send(ex, 200, "text/html; charset=utf-8", page.get());
                case "/data.json" -> {
                    int days = days(WebAuth.param(query, "days"));
                    String json;
                    try {
                        json = data.apply(days).get(30, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        log.log(Level.WARNING, "[관리자 웹] 자료 만들기 실패", e);
                        send(ex, 503, "application/json; charset=utf-8", "{\"error\":\"자료를 만들지 못했습니다\"}");
                        return;
                    }
                    send(ex, 200, "application/json; charset=utf-8", json);
                }
                default -> {
                    var r = routes.get(path);
                    if (r == null) {
                        send(ex, 404, "text/plain; charset=utf-8", "없는 주소");
                        return;
                    }
                    String json;
                    try {
                        CompletableFuture<String> f = r.apply(query);
                        json = f == null ? null : f.get(60, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        log.log(Level.WARNING, "[관리자 웹] 자료 만들기 실패 (" + path + ")", e);
                        send(ex, 503, "application/json; charset=utf-8", "{\"error\":\"자료를 만들지 못했습니다\"}");
                        return;
                    }
                    if (json == null) send(ex, 404, "application/json; charset=utf-8", "{\"error\":\"없음\"}");
                    else send(ex, 200, "application/json; charset=utf-8", json);
                }
            }
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "[관리자 웹] 요청 처리 오류", e);
        }
    }

    /** 7, 14 or 30 (anything else: 7). */
    public static int days(String s) {
        if (s == null) return 7;
        return switch (s.trim()) {
            case "14" -> 14;
            case "30" -> 30;
            default -> 7;
        };
    }

    private static void send(HttpExchange ex, int code, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        var h = ex.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("Cache-Control", "no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Content-Security-Policy", "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; "
                + "connect-src 'self'; img-src data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'");
        boolean head = ex.getRequestMethod().equals("HEAD");
        if (head || b.length == 0) {
            ex.sendResponseHeaders(code, -1);
            return;
        }
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(b);
        }
    }

    static final String LOGIN = """
            <!doctype html><html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>관리자 성적</title><style>
            body{font-family:system-ui,sans-serif;background:#f6f6f4;color:#191919;display:flex;min-height:100vh;align-items:center;justify-content:center;margin:0;padding:16px}
            @media (prefers-color-scheme:dark){body{background:#191919;color:#efefef}input{background:#262626;color:#efefef;border-color:#444}}
            form{max-width:360px;width:100%}h1{font-size:20px}input{width:100%;box-sizing:border-box;padding:10px;font-size:16px;border:1px solid #ccc;border-radius:8px}
            button{margin-top:10px;width:100%;padding:10px;font-size:16px;border:0;border-radius:8px;background:#257de0;color:#fff}p{color:#888;font-size:14px}
            </style></head><body><form method="get" action="/login"><h1>STSV 관리자 성적</h1>
            <p>토큰이 필요합니다. 게임에서 <b>/관리자 성적 웹</b> 으로 주소와 토큰을 볼 수 있습니다.</p>
            <input name="token" type="password" autocomplete="current-password" placeholder="토큰" required><button>들어가기</button></form></body></html>
            """;
}
