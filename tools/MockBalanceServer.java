import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * 仅用于本地调试（debug 构建）的余额接口模拟器。
 * 启动：java tools/MockBalanceServer.java
 */
public final class MockBalanceServer {
    private static final String VALID_KEY = "sk-test-valid-123456";

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8787), 0);
        server.createContext("/user/balance", MockBalanceServer::handleBalance);
        server.start();
        System.out.println("Mock balance server listening on http://127.0.0.1:8787");
    }

    private static void handleBalance(HttpExchange exchange) throws IOException {
        boolean valid = "GET".equals(exchange.getRequestMethod())
                && ("Bearer " + VALID_KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"));
        int status = valid ? 200 : 401;
        String json = valid
                ? "{\"is_available\":true,\"balance_infos\":[{\"currency\":\"CNY\",\"total_balance\":\"12.34\",\"granted_balance\":\"2.00\",\"topped_up_balance\":\"10.34\"}]}"
                : "{\"error\":{\"message\":\"Authentication Fails\"}}";
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
