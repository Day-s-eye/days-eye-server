package com.dayseye.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayseye.server.support.ApiClient;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;

/**
 * 명세 대조: 서버가 만든 API 문서(springdoc /api/v3/api-docs)와 docs/api/openapi.yaml을 비교한다.
 * 구현한 API마다 경로·메서드·operationId·성공 상태 코드·인증 필요 여부·요청/응답 필드 이름이 명세와 같아야 한다.
 * 명세에 없는 API를 만들면 실패한다. 아직 구현하지 않은 API는 건너뛴다 (단계별로 늘어남).
 */
@IntegrationTest
class ApiSpecConformanceTest {

    private static final String BASE_PATH = "/api/v1";
    private static final Set<String> METHODS = Set.of("get", "post", "put", "patch", "delete");

    @Autowired
    Environment environment;

    @Test
    @SuppressWarnings("unchecked")
    void 구현한_API는_명세와_같다() throws Exception {
        JsonNode docs = ApiClient.json(new ApiClient(environment).get("/api/v3/api-docs"));
        Map<String, Object> spec;
        try (Reader reader = Files.newBufferedReader(Path.of("docs/api/openapi.yaml"))) {
            spec = new Yaml().load(reader);
        }
        Map<String, Object> specPaths = (Map<String, Object>) spec.get("paths");

        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, JsonNode> pathEntry : docs.get("paths").properties()) {
            String docPath = pathEntry.getKey();
            if (docPath.contains("/test-support")) {
                continue;
            }
            String path = docPath.startsWith(BASE_PATH) ? docPath.substring(BASE_PATH.length()) : docPath;
            for (Map.Entry<String, JsonNode> methodEntry : pathEntry.getValue().properties()) {
                if (!METHODS.contains(methodEntry.getKey())) {
                    continue;
                }
                String label = methodEntry.getKey().toUpperCase() + " " + path;
                Map<String, Object> specPath = (Map<String, Object>) specPaths.get(path);
                Map<String, Object> specOp = specPath == null ? null : (Map<String, Object>) specPath.get(methodEntry.getKey());
                if (specOp == null) {
                    problems.add(label + ": 명세에 없는 API");
                    continue;
                }
                checked++;
                compareOperation(label, specOp, methodEntry.getValue(), spec, docs, problems);
            }
        }

        assertThat(problems).as("명세와 다른 곳").isEmpty();
        assertThat(checked).as("비교한 API 수").isGreaterThanOrEqualTo(10);
    }

    @SuppressWarnings("unchecked")
    private void compareOperation(String label, Map<String, Object> specOp, JsonNode docOp,
                                  Map<String, Object> spec, JsonNode docs, List<String> problems) {
        if (!specOp.get("operationId").equals(docOp.path("operationId").asString())) {
            problems.add(label + ": operationId 명세=" + specOp.get("operationId") + " 구현=" + docOp.path("operationId").asString());
        }

        boolean specPublic = specOp.containsKey("security") && ((List<?>) specOp.get("security")).isEmpty();
        boolean docPublic = docOp.has("security") && docOp.get("security").isEmpty();
        if (specPublic != docPublic) {
            problems.add(label + ": 인증 필요 여부 명세=" + (specPublic ? "없음" : "필요") + " 구현=" + (docPublic ? "없음" : "필요"));
        }

        Map<String, Object> specResponses = (Map<String, Object>) specOp.get("responses");
        Set<String> specSuccess = specResponses.keySet().stream().map(String::valueOf)
                .filter(code -> code.startsWith("2")).collect(Collectors.toCollection(TreeSet::new));
        Set<String> docSuccess = new TreeSet<>();
        docOp.get("responses").propertyNames().stream().filter(code -> code.startsWith("2")).forEach(docSuccess::add);
        if (!specSuccess.equals(docSuccess)) {
            problems.add(label + ": 성공 상태 코드 명세=" + specSuccess + " 구현=" + docSuccess);
        }

        Object specRequest = jsonSchema((Map<String, Object>) specOp.get("requestBody"));
        JsonNode docRequest = firstContentSchema(docOp.path("requestBody"));
        if (specRequest != null) {
            compareFields(label + " 요청", specRequest, docRequest, spec, docs, problems, 0);
        }

        for (String code : specSuccess) {
            Object specBody = jsonSchema((Map<String, Object>) specResponses.get(code));
            JsonNode docBody = firstContentSchema(docOp.path("responses").path(code));
            if (specBody != null) {
                compareFields(label + " " + code + " 응답", specBody, docBody, spec, docs, problems, 0);
            }
        }
    }

    /** 필드 이름 비교. 하위 객체(TokenResponse.user 등)도 같은 방식으로 내려가며 비교한다 */
    @SuppressWarnings("unchecked")
    private void compareFields(String label, Object specSchema, JsonNode docSchema, Map<String, Object> spec,
                               JsonNode docs, List<String> problems, int depth) {
        Map<String, Object> specResolved = resolve(specSchema, spec);
        JsonNode docResolved = resolve(docSchema, docs);
        if (specResolved == null || docResolved == null) {
            return;
        }
        Map<String, Object> specProps = (Map<String, Object>) specResolved.get("properties");
        JsonNode docProps = docResolved.get("properties");
        if (specProps == null || docProps == null) {
            if (specProps != null) {
                problems.add(label + ": 구현 문서에 필드 정보가 없음 (명세 필드 " + specProps.keySet() + ")");
            }
            return;
        }
        Set<String> specNames = new TreeSet<>(specProps.keySet());
        Set<String> docNames = new TreeSet<>(docProps.propertyNames());
        if (!specNames.equals(docNames)) {
            problems.add(label + ": 필드 명세=" + specNames + " 구현=" + docNames);
            return;
        }
        if (depth >= 3) {
            return;
        }
        for (String name : specNames) {
            Object specChild = specProps.get(name);
            JsonNode docChild = docProps.get(name);
            if (specChild instanceof Map<?, ?> childMap && childMap.containsKey("items") && docChild.has("items")) {
                compareFields(label + "." + name + "[]", childMap.get("items"), docChild.get("items"), spec, docs, problems, depth + 1);
            } else {
                compareFields(label + "." + name, specChild, docChild, spec, docs, problems, depth + 1);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Object jsonSchema(Map<String, Object> bodyOrResponse) {
        if (bodyOrResponse == null || !(bodyOrResponse.get("content") instanceof Map<?, ?> content)) {
            return null;
        }
        Object json = content.get("application/json");
        return json instanceof Map<?, ?> media ? ((Map<String, Object>) media).get("schema") : null;
    }

    private static JsonNode firstContentSchema(JsonNode bodyOrResponse) {
        JsonNode content = bodyOrResponse.path("content");
        for (Map.Entry<String, JsonNode> media : content.properties()) {
            return media.getValue().get("schema");
        }
        return null;
    }

    /** $ref를 따라가고, anyOf [객체, null] 같은 nullable 표기는 객체 쪽을, allOf는 필드를 합친다 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> resolve(Object schema, Map<String, Object> spec) {
        if (!(schema instanceof Map<?, ?> map)) {
            return null;
        }
        if (map.get("$ref") instanceof String ref) {
            Map<String, Object> schemas = (Map<String, Object>) ((Map<String, Object>) spec.get("components")).get("schemas");
            return resolve(schemas.get(ref.substring(ref.lastIndexOf('/') + 1)), spec);
        }
        if (map.get("allOf") instanceof List<?> parts) {
            Map<String, Object> merged = new java.util.LinkedHashMap<>();
            for (Object part : parts) {
                Map<String, Object> resolved = resolve(part, spec);
                if (resolved != null && resolved.get("properties") instanceof Map<?, ?> props) {
                    merged.putAll((Map<String, Object>) props);
                }
            }
            return Map.of("properties", merged);
        }
        if (map.get("anyOf") instanceof List<?> options) {
            for (Object option : options) {
                Map<String, Object> resolved = resolve(option, spec);
                if (resolved != null && resolved.containsKey("properties")) {
                    return resolved;
                }
            }
        }
        return (Map<String, Object>) map;
    }

    private static JsonNode resolve(JsonNode schema, JsonNode docs) {
        if (schema == null || schema.isMissingNode() || schema.isNull()) {
            return null;
        }
        if (schema.has("$ref")) {
            String ref = schema.get("$ref").asString();
            return resolve(docs.path("components").path("schemas").get(ref.substring(ref.lastIndexOf('/') + 1)), docs);
        }
        return schema;
    }
}
