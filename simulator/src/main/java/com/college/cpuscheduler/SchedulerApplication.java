package com.college.cpuscheduler;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executors;

public final class SchedulerApplication {
  private static final String JSON_CONTENT_TYPE = "application/json; charset=utf-8";
  private static final String HTML_CONTENT_TYPE = "text/html; charset=utf-8";
  private static final String CSS_CONTENT_TYPE = "text/css; charset=utf-8";
  private static final String JS_CONTENT_TYPE = "application/javascript; charset=utf-8";
  private static final String TEXT_CONTENT_TYPE = "text/plain; charset=utf-8";

  private SchedulerApplication() {
  }

  public static void main(String[] args) throws IOException {
    int port = resolvePort(args);
    HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
    server.createContext("/api/config", SchedulerApplication::handleConfig);
    server.createContext("/api/simulate", SchedulerApplication::handleSimulate);
    server.createContext("/run", SchedulerApplication::handleLegacyRun);
    server.createContext("/", SchedulerApplication::handleStaticRequest);
    server.setExecutor(Executors.newCachedThreadPool());
    server.start();

    System.out.println("CPU Scheduling Simulator running at http://localhost:" + port);
  }

  private static int resolvePort(String[] args) {
    if (args != null && args.length > 0) {
      try {
        return Integer.parseInt(args[0]);
      } catch (NumberFormatException ignored) {
      }
    }

    String envPort = System.getenv("PORT");
    if (envPort != null && !envPort.trim().isEmpty()) {
      try {
        return Integer.parseInt(envPort.trim());
      } catch (NumberFormatException ignored) {
      }
    }

    return 3000;
  }

  private static void handleConfig(HttpExchange exchange) throws IOException {
    if (!allowMethod(exchange, "GET")) {
      return;
    }

    try {
      sendJson(exchange, 200, SchedulerEngine.buildConfigResponse());
    } catch (IllegalArgumentException error) {
      sendJson(exchange, 400, errorResponse(error.getMessage()));
    } catch (Exception error) {
      sendJson(exchange, 500, errorResponse("Unable to load application configuration."));
    }
  }

  private static void handleSimulate(HttpExchange exchange) throws IOException {
    if (!allowMethod(exchange, "POST")) {
      return;
    }

    try {
      Map<String, Object> request = JsonUtil.parseObject(readRequestBody(exchange));
      sendJson(exchange, 200, SchedulerEngine.simulateRequest(request));
    } catch (IllegalArgumentException error) {
      sendJson(exchange, 400, errorResponse(error.getMessage()));
    } catch (Exception error) {
      sendJson(exchange, 500, errorResponse("Unable to run the simulation."));
    }
  }

  private static void handleLegacyRun(HttpExchange exchange) throws IOException {
    if (!allowMethod(exchange, "POST")) {
      return;
    }

    try {
      Map<String, Object> request = JsonUtil.parseObject(readRequestBody(exchange));
      sendJson(exchange, 200, SchedulerEngine.simulateLegacyRun(request));
    } catch (IllegalArgumentException error) {
      sendJson(exchange, 400, errorResponse(error.getMessage()));
    } catch (Exception error) {
      sendJson(exchange, 500, errorResponse("Unable to run the simulation."));
    }
  }

  private static void handleStaticRequest(HttpExchange exchange) throws IOException {
    if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
      sendNoContent(exchange);
      return;
    }

    if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
      sendText(exchange, 405, "Method Not Allowed", TEXT_CONTENT_TYPE);
      return;
    }

    String path = exchange.getRequestURI().getPath();
    if (path == null || "/".equals(path) || "/index.html".equals(path)) {
      sendResource(exchange, "static/index.html", HTML_CONTENT_TYPE);
      return;
    }

    if ("/styles.css".equals(path)) {
      sendResource(exchange, "static/styles.css", CSS_CONTENT_TYPE);
      return;
    }

    if ("/app.js".equals(path)) {
      sendResource(exchange, "static/app.js", JS_CONTENT_TYPE);
      return;
    }

    sendText(exchange, 404, "Not Found", TEXT_CONTENT_TYPE);
  }

  private static boolean allowMethod(HttpExchange exchange, String expectedMethod) throws IOException {
    if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
      sendNoContent(exchange);
      return false;
    }

    if (!expectedMethod.equalsIgnoreCase(exchange.getRequestMethod())) {
      sendText(exchange, 405, "Method Not Allowed", TEXT_CONTENT_TYPE);
      return false;
    }

    return true;
  }

  private static String readRequestBody(HttpExchange exchange) throws IOException {
    byte[] body = exchange.getRequestBody().readAllBytes();
    return new String(body, StandardCharsets.UTF_8);
  }

  private static void sendResource(HttpExchange exchange, String resourcePath, String contentType) throws IOException {
    try (InputStream inputStream = SchedulerApplication.class.getClassLoader().getResourceAsStream(resourcePath)) {
      if (inputStream == null) {
        sendText(exchange, 404, "Not Found", TEXT_CONTENT_TYPE);
        return;
      }
      sendBytes(exchange, 200, inputStream.readAllBytes(), contentType);
    }
  }

  private static void sendJson(HttpExchange exchange, int statusCode, Object payload) throws IOException {
    sendBytes(exchange, statusCode, JsonUtil.stringify(payload).getBytes(StandardCharsets.UTF_8), JSON_CONTENT_TYPE);
  }

  private static void sendText(HttpExchange exchange, int statusCode, String payload, String contentType) throws IOException {
    sendBytes(exchange, statusCode, payload.getBytes(StandardCharsets.UTF_8), contentType);
  }

  private static void sendNoContent(HttpExchange exchange) throws IOException {
    applyHeaders(exchange, TEXT_CONTENT_TYPE);
    exchange.sendResponseHeaders(204, -1);
    exchange.close();
  }

  private static void sendBytes(HttpExchange exchange, int statusCode, byte[] payload, String contentType) throws IOException {
    applyHeaders(exchange, contentType);
    exchange.sendResponseHeaders(statusCode, payload.length);
    exchange.getResponseBody().write(payload);
    exchange.getResponseBody().flush();
    exchange.close();
  }

  private static void applyHeaders(HttpExchange exchange, String contentType) {
    Headers headers = exchange.getResponseHeaders();
    headers.set("Content-Type", contentType);
    headers.set("Access-Control-Allow-Origin", "*");
    headers.set("Access-Control-Allow-Headers", "Content-Type");
    headers.set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
  }

  private static Map<String, Object> errorResponse(String message) {
    return Map.of("error", message == null ? "Unknown error." : message);
  }
}
