package com.arsenal.web;

import com.arsenal.service.ArsenalService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * 用 JDK 自带的 {@link HttpServer} 暴露一组 JSON 接口 + 静态页面。
 *
 * <p>没有引 Spring/Netty：这个系统的重点在装备模型与数值计算，Web 层只是"把结果端出来"。
 * 用 JDK 内置服务器意味着零框架、零配置、{@code java -jar} 就能跑，
 * 读者可以把注意力全部放在 core/engine 两个包里。
 *
 * <h3>接口</h3>
 * <pre>
 * GET  /api/catalog           全量目录：属性元数据、枪械、配件、评分配置
 * POST /api/build/evaluate    评估一套方案：最终属性 + 计算流水线 + 校验结果
 * POST /api/build/options     某个槽位的候选配件及各自是否可用
 * </pre>
 */
public final class ApiServer {

    private final HttpServer server;
    private final ArsenalService service;
    private final ObjectMapper mapper = new ObjectMapper();
    /** 可选：从文件系统目录读前端资源（开发时改完刷新即可，不用重新打包）。 */
    private final java.nio.file.Path webDir;

    public ApiServer(int port, ArsenalService service) throws IOException {
        this(port, service, null);
    }

    public ApiServer(int port, ArsenalService service, java.nio.file.Path webDir) throws IOException {
        this.service = service;
        this.webDir = webDir;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.createContext("/api/catalog", this::handleCatalog);
        this.server.createContext("/api/build/evaluate", this::handleEvaluate);
        this.server.createContext("/api/build/options", this::handleOptions);
        this.server.createContext("/api/build/random", this::handleRandom);
        this.server.createContext("/", this::handleStatic);
        this.server.setExecutor(Executors.newFixedThreadPool(8));
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    // ------------------------------------------------------------ 接口

    private void handleCatalog(HttpExchange ex) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod())) {
                sendError(ex, 405, "只支持 GET");
                return;
            }
            sendJson(ex, 200, Views.catalog(service.catalog()));
        } catch (Exception e) {
            sendError(ex, 500, e.getMessage());
        } finally {
            ex.close();
        }
    }

    private void handleEvaluate(HttpExchange ex) throws IOException {
        try {
            Map<String, Object> body = readBody(ex);
            String weaponId = str(body.get("weaponId"));
            Map<String, String> slots = strMap(body.get("slots"));
            double budget = num(body.get("budget"), 0);
            boolean autoResolve = !Boolean.FALSE.equals(body.get("autoResolve"));

            ArsenalService.Evaluation evaluation = service.evaluate(weaponId, slots, budget, autoResolve);
            sendJson(ex, 200, Views.evaluation(evaluation));
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
        } catch (Exception e) {
            sendError(ex, 500, "评估失败: " + e.getMessage());
        } finally {
            ex.close();
        }
    }

    private void handleOptions(HttpExchange ex) throws IOException {
        try {
            Map<String, Object> body = readBody(ex);
            String weaponId = str(body.get("weaponId"));
            String slotId = str(body.get("slotId"));
            Map<String, String> slots = strMap(body.get("slots"));

            List<ArsenalService.SlotOption> opts = service.options(weaponId, slots, slotId);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("slotId", slotId);
            out.put("options", Views.options(opts));
            sendJson(ex, 200, out);
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
        } catch (Exception e) {
            sendError(ex, 500, "查询候选配件失败: " + e.getMessage());
        } finally {
            ex.close();
        }
    }

    private void handleRandom(HttpExchange ex) throws IOException {
        try {
            String weaponId = null;
            String query = ex.getRequestURI().getRawQuery();
            if (query != null) {
                for (String kv : query.split("&")) {
                    if (kv.startsWith("weaponId=")) {
                        weaponId = java.net.URLDecoder.decode(kv.substring("weaponId=".length()),
                                java.nio.charset.StandardCharsets.UTF_8);
                    }
                }
            }
            if (weaponId == null || weaponId.isBlank()) {
                throw new IllegalArgumentException("缺少 weaponId 参数");
            }
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("weaponId", weaponId);
            out.put("slots", service.randomBuild(weaponId));
            sendJson(ex, 200, out);
        } catch (IllegalArgumentException e) {
            sendError(ex, 400, e.getMessage());
        } catch (Exception e) {
            sendError(ex, 500, "生成随机方案失败: " + e.getMessage());
        } finally {
            ex.close();
        }
    }

    // ------------------------------------------------------------ 静态资源

    private void handleStatic(HttpExchange ex) throws IOException {
        try {
            String path = ex.getRequestURI().getPath();
            if (path.equals("/") || path.isEmpty()) {
                path = "/index.html";
            }
            byte[] content = readWeb(path);
            if (content == null) {
                sendText(ex, 404, "text/plain; charset=utf-8", "404 Not Found");
                return;
            }
            String type = switch (extension(path)) {
                case "html" -> "text/html; charset=utf-8";
                case "js" -> "application/javascript; charset=utf-8";
                case "css" -> "text/css; charset=utf-8";
                case "svg" -> "image/svg+xml";
                case "json" -> "application/json; charset=utf-8";
                default -> "application/octet-stream";
            };
            sendBytes(ex, 200, type, content);
        } finally {
            ex.close();
        }
    }

    private static String extension(String path) {
        int i = path.lastIndexOf('.');
        return i < 0 ? "" : path.substring(i + 1).toLowerCase();
    }

    /** 先看外部 web 目录，再回退到 classpath。带目录穿越防护。 */
    private byte[] readWeb(String path) throws IOException {
        if (webDir != null) {
            java.nio.file.Path base = webDir.toAbsolutePath().normalize();
            java.nio.file.Path p = base.resolve(path.substring(1)).normalize();
            if (p.startsWith(base) && java.nio.file.Files.isRegularFile(p)) {
                return java.nio.file.Files.readAllBytes(p);
            }
        }
        return readResource("/web" + path);
    }

    private static byte[] readResource(String resourcePath) throws IOException {
        try (InputStream in = ApiServer.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }

    // ------------------------------------------------------------ 工具

    @SuppressWarnings("unchecked")
    private Map<String, Object> readBody(HttpExchange ex) throws IOException {
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            throw new IllegalArgumentException("该接口只支持 POST");
        }
        byte[] bytes = ex.getRequestBody().readAllBytes();
        if (bytes.length == 0) {
            return Map.of();
        }
        return mapper.readValue(bytes, Map.class);
    }

    private static String str(Object o) {
        if (o == null) {
            throw new IllegalArgumentException("缺少必填字段");
        }
        return String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> strMap(Object o) {
        Map<String, String> out = new LinkedHashMap<>();
        if (o instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    out.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
                }
            }
        }
        return out;
    }

    private static double num(Object o, double def) {
        return o instanceof Number n ? n.doubleValue() : def;
    }

    private void sendJson(HttpExchange ex, int status, Object body) throws IOException {
        sendBytes(ex, status, "application/json; charset=utf-8", mapper.writeValueAsBytes(body));
    }

    private void sendError(HttpExchange ex, int status, String message) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("error", message == null ? "未知错误" : message);
        sendJson(ex, status, m);
    }

    private void sendText(HttpExchange ex, int status, String type, String text) throws IOException {
        sendBytes(ex, status, type, text.getBytes(StandardCharsets.UTF_8));
    }

    private void sendBytes(HttpExchange ex, int status, String type, byte[] bytes) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }
}
