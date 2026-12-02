package com.csg.workbench.callbridge;

import java.io.IOException;
import javax.servlet.ServletException;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;

final class CallBridgeApiKeyValve extends ValveBase {
    private final CallBridgeProperties properties;

    CallBridgeApiKeyValve(CallBridgeProperties properties) {
        setAsyncSupported(true);
        this.properties = properties;
    }

    @Override
    public void invoke(Request request, Response response) throws IOException, ServletException {
        String path = pathOf(request.getRequestURI());
        if (protectedPath(path) && !CallBridgeApiKeys.allows(properties.getApiKey(), request.getHeader("X-API-Key"),
            CallBridgeApiKeys.queryParam(request.getQueryString(), "apiKey"), properties.isAllowAnonymous())) {
            response.setStatus(401);
            response.setCharacterEncoding("UTF-8");
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"ok\":false,\"error\":\"Unauthorized: invalid X-API-Key\"}");
            return;
        }
        getNext().invoke(request, response);
    }

    static boolean protectedPath(String path) {
        return path.startsWith("/api/") || "/dial".equals(path) || "/answer".equals(path) || "/hangup".equals(path)
            || "/ws".equals(path);
    }

    static String pathOf(String uri) {
        String path = uri == null || uri.isEmpty() ? "/" : uri;
        int semi = path.indexOf(';');
        if (semi >= 0) {
            path = path.substring(0, semi);
        }
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path;
    }
}
