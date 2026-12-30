package app.mibox.launcher.server;

import org.json.JSONException;
import org.json.JSONObject;

import app.mibox.launcher.core.BuildMetadata;
import app.mibox.launcher.domain.LauncherController;
import app.mibox.launcher.domain.LauncherState;

/**
 * Pure-JVM Streamable HTTP MCP Server (JSON-RPC 2.0) protocol handler.
 * Tool/resource schemas live in {@link McpToolSchemas}; execution lives in {@link McpToolDispatcher}.
 */
public final class McpHandler {

    public static final String PROTOCOL_VERSION = "2025-03-26";
    public static final String SERVER_NAME = "rj-super-launcher";

    private final BuildMetadata build;
    private final McpToolDispatcher dispatcher;

    public McpHandler(LauncherState state, LauncherController controller, BuildMetadata build) {
        this.build = build;
        this.dispatcher = new McpToolDispatcher(state, controller, build);
    }

    public HttpResponse handle(HttpRequest req) {
        if (!"POST".equals(req.method)) {
            return HttpResponse.problem(405, "method_not_allowed", "Method Not Allowed", "MCP endpoint requires POST");
        }
        if (!AuthGuard.isAllowedOrigin(req)) {
            return HttpResponse.problem(403, "forbidden_origin", "Forbidden Origin",
                    "Origin is not permitted for LAN MCP access");
        }
        if (req.body.trim().isEmpty()) {
            return rpcError(JSONObject.NULL, -32700, "Parse error: empty request body");
        }

        JSONObject rpc;
        try {
            rpc = new JSONObject(req.body);
        } catch (JSONException e) {
            return rpcError(JSONObject.NULL, -32700, "Parse error: invalid JSON");
        }

        Object id = rpc.has("id") ? rpc.opt("id") : null;
        String method = rpc.optString("method", "");
        JSONObject params = rpc.optJSONObject("params");
        if (params == null) params = new JSONObject();

        try {
            if ("notifications/initialized".equals(method) || "notifications/cancelled".equals(method)) {
                return HttpResponse.noContent();
            }
            if (method.isEmpty()) {
                return rpcError(id != null ? id : JSONObject.NULL, -32600, "Invalid Request: missing method");
            }
            switch (method) {
                case "initialize":
                    return rpcResult(id, handleInitialize());
                case "ping":
                    return rpcResult(id, new JSONObject());
                case "tools/list":
                    return rpcResult(id, McpToolSchemas.buildToolsList());
                case "tools/call":
                    return rpcResult(id, dispatcher.callTool(params));
                case "resources/list":
                    return rpcResult(id, McpToolSchemas.buildResourcesList());
                case "resources/read":
                    return rpcResult(id, dispatcher.readResource(params));
                default:
                    return rpcError(id != null ? id : JSONObject.NULL, -32601, "Method not found: " + method);
            }
        } catch (IllegalArgumentException e) {
            return rpcError(id != null ? id : JSONObject.NULL, -32602, e.getMessage());
        } catch (Exception e) {
            return rpcError(id != null ? id : JSONObject.NULL, -32603, "Internal error: " + e.getMessage());
        }
    }

    private JSONObject handleInitialize() throws JSONException {
        JSONObject capabilities = new JSONObject()
                .put("tools", new JSONObject().put("listChanged", false))
                .put("resources", new JSONObject().put("subscribe", false).put("listChanged", false));
        JSONObject serverInfo = new JSONObject().put("name", SERVER_NAME).put("version", build.versionName);
        return new JSONObject()
                .put("protocolVersion", PROTOCOL_VERSION)
                .put("capabilities", capabilities)
                .put("serverInfo", serverInfo)
                .put("instructions",
                        "Control Xiaomi Mi Box 4 RJ Super Launcher: inspect/launch/install/uninstall apps, "
                                + "manage pins/hidden apps/themes/assets/live config, show TV notifications, and inspect/push telemetry.");
    }

    private static HttpResponse rpcResult(Object id, JSONObject result) throws JSONException {
        return HttpResponse.json(200, new JSONObject()
                .put("jsonrpc", "2.0").put("id", id != null ? id : JSONObject.NULL).put("result", result));
    }

    private static HttpResponse rpcError(Object id, int code, String message) {
        JSONObject resp = new JSONObject();
        try {
            resp.put("jsonrpc", "2.0").put("id", id != null ? id : JSONObject.NULL)
                    .put("error", new JSONObject().put("code", code).put("message", message));
        } catch (JSONException ignored) {
            // safe
        }
        return HttpResponse.json(200, resp);
    }
}
