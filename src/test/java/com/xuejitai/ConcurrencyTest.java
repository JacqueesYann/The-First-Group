package com.xuejitai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * 并发测试：必须真实提交事务，所以不能放进会回滚的 {@link ApiIntegrationTest}，
 * 单独使用一个内存库。
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:xjt_cc;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
        "logging.level.org.springframework.test.context.transaction=WARN"
})
class ConcurrencyTest {

    private static final String KLASS = "计算机2101";
    private static final String BATCH = "/api/courses/CS101/batches/{klass}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper om;

    @Test
    void onlyOneOfManyParallelSavesWithTheSameVersionWins() throws Exception {
        String token = login();
        JsonNode before = batch(token);
        int version = before.path("batch").path("version").asInt();
        String no = before.path("grades").get(0).path("no").asText();

        final int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        final CountDownLatch ready = new CountDownLatch(threads);
        final CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<Future<Integer>>();
        for (int i = 0; i < threads; i++) {
            final int score = 60 + i;
            final int v = version;
            final String t = token;
            final String studentNo = no;
            results.add(pool.submit(new Callable<Integer>() {
                @Override
                public Integer call() throws Exception {
                    ObjectNode body = om.createObjectNode();
                    body.put("version", v);
                    ArrayNode grades = body.putArray("grades");
                    ObjectNode item = grades.addObject();
                    item.put("no", studentNo);
                    item.put("score", score);
                    ready.countDown();
                    go.await();
                    return mvc.perform(put(BATCH + "/grades", KLASS)
                            .header("Authorization", "Bearer " + t)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(om.writeValueAsBytes(body))).andReturn().getResponse().getStatus();
                }
            }));
        }
        ready.await();
        go.countDown();

        int ok = 0;
        int conflict = 0;
        for (Future<Integer> f : results) {
            int status = f.get();
            if (status == 200) {
                ok++;
            } else if (status == 409) {
                conflict++;
            }
        }
        pool.shutdown();

        assertEquals(1, ok, "同一版本号并发保存只能有一个成功");
        assertEquals(threads - 1, conflict, "其余请求必须收到 409，而不是静默覆盖或 500");
        assertEquals(version + 1, batch(token).path("batch").path("version").asInt());
    }

    private String login() throws Exception {
        ObjectNode body = om.createObjectNode();
        body.put("username", "T0012");
        body.put("password", "123456");
        String json = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(body))).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return om.readTree(json).path("data").path("token").asText();
    }

    private JsonNode batch(String token) throws Exception {
        String json = mvc.perform(get(BATCH, KLASS).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return om.readTree(json).path("data");
    }
}
