package com.xuejitai;

import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Match actual MockMvc responses to Spring's route templates instead of counting test methods. */
final class ApiCoverage {
    private static final Map<String, Set<Integer>> observed = new TreeMap<>();

    static void record(MvcResult result) {
        Object path = result.getRequest().getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (path == null) return;
        String key = result.getRequest().getMethod() + " " + path;
        observed.computeIfAbsent(key, ignored -> new TreeSet<>()).add(result.getResponse().getStatus());
    }

    static void report(RequestMappingHandlerMapping mappings) throws IOException {
        Set<String> routes = new TreeSet<>();
        mappings.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(path -> path.startsWith("/api/")).forEach(path ->
                        info.getMethodsCondition().getMethods().forEach(method -> routes.add(method + " " + path))));
        List<String> report = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String route : routes) {
            Set<Integer> statuses = observed.getOrDefault(route, Collections.emptySet());
            if (statuses.stream().noneMatch(status -> status >= 200 && status < 300)) missing.add(route);
            report.add(route + " " + statuses);
        }
        report.add("2xx: " + (routes.size() - missing.size()) + "/" + routes.size());
        Files.write(Paths.get("target/api-coverage.txt"), report, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("verifyApiCoverage")) {
            assertTrue(!routes.isEmpty() && missing.isEmpty(), "Missing 2xx responses: " + missing);
        }
    }
}
