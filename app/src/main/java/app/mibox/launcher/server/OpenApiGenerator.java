package app.mibox.launcher.server;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

import app.mibox.launcher.core.BuildMetadata;

/**
 * Auto-generates a complete OpenAPI 3.1.0 specification directly from the live registered
 * {@link EndpointSpec} routes in {@link ApiRouter}, guaranteeing zero spec/code drift.
 */
public final class OpenApiGenerator {

    public static final class EndpointSpec {
        public final String method;
        public final String pathTemplate;
        public final String operationId;
        public final String tag;
        public final String summary;
        public final boolean requiresAuth;
        public final int successStatus;
        public final String responseContentType;
        public final JSONObject requestSchema;
        public final String pathParamName;

        public EndpointSpec(
                String method,
                String pathTemplate,
                String operationId,
                String tag,
                String summary,
                boolean requiresAuth,
                int successStatus,
                String responseContentType,
                JSONObject requestSchema,
                String pathParamName) {
            this.method = method;
            this.pathTemplate = pathTemplate;
            this.operationId = operationId;
            this.tag = tag;
            this.summary = summary;
            this.requiresAuth = requiresAuth;
            this.successStatus = successStatus;
            this.responseContentType = responseContentType != null ? responseContentType : "application/json";
            this.requestSchema = requestSchema;
            this.pathParamName = pathParamName;
        }
    }

    private OpenApiGenerator() {}

    public static JSONObject generate(List<EndpointSpec> endpoints, BuildMetadata build) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("openapi", "3.1.0");

        JSONObject info = new JSONObject();
        info.put("title", "RJ Super Launcher API");
        info.put("version", build != null ? build.versionName : "2.0.0");
        info.put("description",
                "Auto-generated OpenAPI 3.1 spec for RJ Super Launcher's embedded NanoHTTPD LAN REST API, "
                        + "Design System Theme Engine, GitHub Releases Auto-Updater, and Streamable HTTP MCP Server.");
        root.put("info", info);

        JSONObject paths = new JSONObject();
        for (EndpointSpec ep : endpoints) {
            JSONObject pathItem = paths.optJSONObject(ep.pathTemplate);
            if (pathItem == null) {
                pathItem = new JSONObject();
                paths.put(ep.pathTemplate, pathItem);
            }
            JSONObject op = new JSONObject();
            op.put("operationId", ep.operationId);
            op.put("tags", new JSONArray().put(ep.tag));
            op.put("summary", ep.summary);
            if (ep.requiresAuth) {
                op.put("security", new JSONArray().put(new JSONObject().put("bearerAuth", new JSONArray())));
            }
            if (ep.pathParamName != null && !ep.pathParamName.isEmpty()) {
                JSONObject param = new JSONObject()
                        .put("name", ep.pathParamName)
                        .put("in", "path")
                        .put("required", true)
                        .put("schema", new JSONObject().put("type", "string"));
                op.put("parameters", new JSONArray().put(param));
            }
            if (ep.requestSchema != null) {
                JSONObject content = new JSONObject().put("application/json",
                        new JSONObject().put("schema", ep.requestSchema));
                op.put("requestBody", new JSONObject().put("required", true).put("content", content));
            }

            JSONObject responses = new JSONObject();
            responses.put(String.valueOf(ep.successStatus), new JSONObject()
                    .put("description", HttpResponse.reasonPhrase(ep.successStatus))
                    .put("content", new JSONObject().put(ep.responseContentType,
                            new JSONObject().put("schema", new JSONObject().put("type",
                                    ep.responseContentType.contains("json") ? "object" : "string")))));
            if (ep.requiresAuth) {
                responses.put("401", problemRef("Missing or invalid Bearer token"));
                responses.put("403", problemRef("Forbidden Origin"));
            }
            responses.put("400", problemRef("Validation or JSON parse error"));
            op.put("responses", responses);

            pathItem.put(ep.method.toLowerCase(Locale.US), op);
        }
        root.put("paths", paths);

        JSONObject problemProps = new JSONObject()
                .put("type", new JSONObject().put("type", "string"))
                .put("code", new JSONObject().put("type", "string"))
                .put("title", new JSONObject().put("type", "string"))
                .put("status", new JSONObject().put("type", "integer"))
                .put("detail", new JSONObject().put("type", "string"));
        JSONObject problemSchema = new JSONObject()
                .put("type", "object")
                .put("properties", problemProps);

        JSONObject bearerScheme = new JSONObject()
                .put("type", "http")
                .put("scheme", "bearer");

        JSONObject components = new JSONObject()
                .put("securitySchemes", new JSONObject().put("bearerAuth", bearerScheme))
                .put("schemas", new JSONObject().put("ProblemDetails", problemSchema));
        root.put("components", components);
        return root;
    }

    public static JSONObject objectSchema(JSONObject properties, String... required) throws JSONException {
        JSONObject s = new JSONObject();
        s.put("type", "object");
        s.put("properties", properties != null ? properties : new JSONObject());
        if (required != null && required.length > 0) {
            JSONArray req = new JSONArray();
            for (String r : required) req.put(r);
            s.put("required", req);
        }
        return s;
    }

    public static JSONObject prop(String type, String description) throws JSONException {
        return new JSONObject().put("type", type).put("description", description);
    }

    private static JSONObject problemRef(String desc) throws JSONException {
        return new JSONObject()
                .put("description", desc)
                .put("content", new JSONObject().put("application/problem+json",
                        new JSONObject().put("schema",
                                new JSONObject().put("$ref", "#/components/schemas/ProblemDetails"))));
    }
}
