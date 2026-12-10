package com.codepath.academic.infrastructure.judge0;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP aislado hacia Judge0 CE Sandbox (base64_encoded=true&wait=true).
 * Nunca debe invocarse dentro de un bloque @Transactional para no retener conexiones HikariCP.
 */
@Component
public class Judge0Client {

    private static final Logger log = LoggerFactory.getLogger(Judge0Client.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final boolean perProcessLimits;

    public Judge0Client(
            @Value("${app.judge0.base-url:http://localhost:2358}") String baseUrl,
            @Value("${app.judge0.timeout-ms:15000}") int timeoutMs,
            @Value("${app.judge0.per-process-limits:true}") boolean perProcessLimits,
            ObjectMapper objectMapper
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
        this.objectMapper = objectMapper;
        this.perProcessLimits = perProcessLimits;
    }

    public ExecutionSummary executeTestCases(int languageId, String sourceCode, JsonNode testCasesNode) {
        if (testCasesNode == null || !testCasesNode.isArray() || testCasesNode.isEmpty()) {
            return executeSingle(languageId, sourceCode, "", null);
        }

        List<TestCaseResult> results = new ArrayList<>();
        int passed = 0;
        boolean sandboxError = false;
        int maxTimeMs = 0;
        int maxMemoryKb = 0;

        for (int i = 0; i < testCasesNode.size(); i++) {
            JsonNode tc = testCasesNode.get(i);
            String stdin = tc.path("stdin").asText("");
            String expectedOutput = tc.has("expectedOutput") && !tc.get("expectedOutput").isNull()
                    ? tc.get("expectedOutput").asText()
                    : null;

            ExecutionSingleResult single = runOne(languageId, sourceCode, stdin, expectedOutput);
            if (single.sandboxError()) {
                sandboxError = true;
            }
            if (single.passed()) {
                passed++;
            }
            if (single.timeMs() != null) {
                maxTimeMs = Math.max(maxTimeMs, single.timeMs());
            }
            if (single.memoryKb() != null) {
                maxMemoryKb = Math.max(maxMemoryKb, single.memoryKb());
            }
            results.add(new TestCaseResult(
                    i + 1,
                    single.passed(),
                    single.statusId(),
                    single.statusDescription(),
                    single.stdout(),
                    single.stderr(),
                    single.compileOutput()
            ));
        }

        return new ExecutionSummary(
                passed,
                testCasesNode.size(),
                !sandboxError && passed == testCasesNode.size(),
                sandboxError,
                maxTimeMs,
                maxMemoryKb,
                results
        );
    }

    private ExecutionSummary executeSingle(int languageId, String sourceCode, String stdin, String expectedOutput) {
        ExecutionSingleResult single = runOne(languageId, sourceCode, stdin, expectedOutput);
        return new ExecutionSummary(
                single.passed() ? 1 : 0,
                1,
                !single.sandboxError() && single.passed(),
                single.sandboxError(),
                single.timeMs() != null ? single.timeMs() : 0,
                single.memoryKb() != null ? single.memoryKb() : 0,
                List.of(new TestCaseResult(
                        1,
                        single.passed(),
                        single.statusId(),
                        single.statusDescription(),
                        single.stdout(),
                        single.stderr(),
                        single.compileOutput()
                ))
        );
    }

    private ExecutionSingleResult runOne(int languageId, String sourceCode, String stdin, String expectedOutput) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("language_id", languageId);
        body.put("source_code", encodeB64(sourceCode != null ? sourceCode : ""));
        body.put("stdin", encodeB64(stdin != null ? stdin : ""));
        if (expectedOutput != null) {
            body.put("expected_output", encodeB64(expectedOutput));
        }
        if (perProcessLimits) {
            body.put("enable_per_process_and_thread_time_limit", true);
            body.put("enable_per_process_and_thread_memory_limit", true);
        }

        try {
            byte[] payload = objectMapper.writeValueAsBytes(body);
            Judge0ApiResponse response = restClient.post()
                    .uri("/submissions?base64_encoded=true&wait=true")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .contentLength(payload.length)
                    .body(payload)
                    .retrieve()
                    .body(Judge0ApiResponse.class);

            if (response == null || response.status() == null) {
                return new ExecutionSingleResult(false, true, 13, "Internal Error", null, "Respuesta vacia de Judge0", null, null, null);
            }

            int statusId = response.status().id();
            String statusDesc = response.status().description();
            boolean passed = statusId == 3;
            boolean isSandboxError = statusId == 13 || statusId == 14;
            Integer timeMs = parseTimeMs(response.time());

            return new ExecutionSingleResult(
                    passed,
                    isSandboxError,
                    statusId,
                    statusDesc,
                    decodeB64(response.stdout()),
                    decodeB64(response.stderr()),
                    decodeB64(response.compile_output()),
                    timeMs,
                    response.memory()
            );
        } catch (Exception ex) {
            log.warn("Error invocando Judge0 sandbox: {}", ex.getMessage());
            return new ExecutionSingleResult(false, true, 13, "Sandbox Unavailable", null, ex.getMessage(), null, null, null);
        }
    }

    private Integer parseTimeMs(String timeSec) {
        if (timeSec == null || timeSec.isBlank()) {
            return null;
        }
        try {
            return (int) Math.round(Double.parseDouble(timeSec.trim()) * 1000.0);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String encodeB64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private String decodeB64(String b64) {
        if (b64 == null || b64.isBlank()) {
            return null;
        }
        try {
            String clean = b64.replaceAll("\\s", "");
            return new String(Base64.getDecoder().decode(clean), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return b64;
        }
    }

    private record ExecutionSingleResult(
            boolean passed,
            boolean sandboxError,
            int statusId,
            String statusDescription,
            String stdout,
            String stderr,
            String compileOutput,
            Integer timeMs,
            Integer memoryKb
    ) {
    }

    public record Judge0Status(int id, String description) {
    }

    public record Judge0ApiResponse(
            String stdout,
            String stderr,
            String compile_output,
            String message,
            String time,
            Integer memory,
            Judge0Status status
    ) {
    }

    public record TestCaseResult(
            int testNumber,
            boolean passed,
            int statusId,
            String statusDescription,
            String stdout,
            String stderr,
            String compileOutput
    ) {
    }

    public record ExecutionSummary(
            int passedTests,
            int totalTests,
            boolean allPassed,
            boolean sandboxError,
            int maxTimeMs,
            int maxMemoryKb,
            List<TestCaseResult> results
    ) {
    }
}
