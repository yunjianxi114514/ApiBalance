import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Local balance + platform usage mock for the debug build only.
 * Start: java tools/MockBalanceServer.java
 */
public final class MockBalanceServer {
    private static final String API_KEY = "sk-test-valid-123456";
    private static final String USAGE_TOKEN = "user-token-test-1234567890";
    private static final String INVALID_TOKEN_JSON =
            "{\"code\":40003,\"msg\":\"Authorization Failed (invalid token)\","
                    + "\"data\":{\"biz_code\":40003,\"biz_msg\":\"Authorization Failed (invalid token)\"}}";

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8787), 0);
        server.createContext("/user/balance", MockBalanceServer::handleBalance);
        server.createContext("/api/v0/usage/by_api_key/amount", MockBalanceServer::handleAmount);
        server.createContext("/api/v0/usage/by_api_key/cost", MockBalanceServer::handleCost);
        server.createContext("/api/v0/users/get_user_summary", MockBalanceServer::handleSummary);
        server.start();
        System.out.println("Mock balance + usage server listening on http://127.0.0.1:8787");
    }

    private static void send(HttpExchange exchange, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static boolean validUsage(HttpExchange exchange) throws IOException {
        if (("Bearer " + USAGE_TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            return true;
        }
        send(exchange, INVALID_TOKEN_JSON);
        return false;
    }

    private static long startSeconds(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        if (query == null) {
            return 0L;
        }
        for (String part : query.split("&")) {
            if (part.startsWith("start=")) {
                try {
                    return Long.parseLong(part.substring("start=".length()));
                } catch (NumberFormatException ignored) {
                    return 0L;
                }
            }
        }
        return 0L;
    }

    private static void handleBalance(HttpExchange exchange) throws IOException {
        boolean valid = "GET".equals(exchange.getRequestMethod())
                && ("Bearer " + API_KEY).equals(exchange.getRequestHeaders().getFirst("Authorization"));
        if (!valid) {
            send(exchange, "{\"error\":{\"message\":\"Authentication Fails\"}}");
            return;
        }
        send(exchange, "{\"is_available\":true,\"balance_infos\":["
                + "{\"currency\":\"CNY\",\"total_balance\":\"88.88\","
                + "\"granted_balance\":\"8.88\",\"topped_up_balance\":\"80.00\"}]}");
    }

    private static void handleAmount(HttpExchange exchange) throws IOException {
        if (!validUsage(exchange)) {
            return;
        }
        long start = startSeconds(exchange);
        send(exchange, "{\"code\":0,\"msg\":\"\",\"data\":{\"biz_code\":0,\"biz_msg\":\"\",\"biz_data\":{"
                + "\"series\":[{\"model\":\"deepseek-flash\",\"api_key\":{\"tracking_id\":\"mock-key\",\"name\":\"Mock key\"},"
                + "\"buckets\":[{\"time\":" + start + ",\"usage\":{"
                + "\"REQUEST\":{\"value\":\"1200\"},"
                + "\"PROMPT_CACHE_HIT_TOKEN\":{\"value\":\"2000000\"},"
                + "\"PROMPT_CACHE_MISS_TOKEN\":{\"value\":\"3000000\"},"
                + "\"RESPONSE_TOKEN\":{\"value\":\"678901\"}}}]}],"
                + "\"function_series\":["
                + "{\"model\":\"tool-search\",\"buckets\":[{\"time\":" + start
                + ",\"usage\":{\"FUNCTION_CALL\":{\"value\":\"30\"}}}]},"
                + "{\"model\":\"tool-fetch\",\"buckets\":[{\"time\":" + start
                + ",\"usage\":{\"FUNCTION_CALL\":{\"value\":\"4\"}}}]}]}}}");
    }

    private static void handleCost(HttpExchange exchange) throws IOException {
        if (!validUsage(exchange)) {
            return;
        }
        long start = startSeconds(exchange);
        send(exchange, "{\"code\":0,\"msg\":\"\",\"data\":{\"biz_code\":0,\"biz_msg\":\"\",\"biz_data\":[{"
                + "\"currency\":\"CNY\",\"series\":[{\"model\":\"deepseek-flash\",\"buckets\":[{\"time\":"
                + start + ",\"cost\":{\"value\":\"1.68\"}}]}]}]}}");
    }

    private static void handleSummary(HttpExchange exchange) throws IOException {
        if (!validUsage(exchange)) {
            return;
        }
        send(exchange, "{\"code\":0,\"msg\":\"\",\"data\":{\"biz_code\":0,\"biz_msg\":\"\",\"biz_data\":{"
                + "\"normal_wallets\":[{\"currency\":\"CNY\",\"balance\":\"80.00\"}],"
                + "\"bonus_wallets\":[{\"currency\":\"CNY\",\"balance\":\"8.88\"}],"
                + "\"monthly_costs\":[{\"amount\":\"10.00\"},{\"amount\":\"2.84\"}]}}}");
    }
}
