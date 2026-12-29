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

    @Autowired private org.springframework.jdbc.core.JdbcTemplate db;

    @Test
    void invalidReadBatchRollsBack() throws Exception {
        String key="batch-9812345-1";
        int status=mvc.perform(post("/api/desk/read").header("Authorization","Bearer "+login())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(java.util.Arrays.asList(key,"invalid"))))
                .andReturn().getResponse().getStatus();
        assertEquals(400,status);
        assertEquals(0,db.queryForObject("select count(*) from t_seen where event_key=?",Integer.class,key));
    }

    @Test
    void onlyOneDecisionClosesReview() throws Exception {
        String id=java.util.UUID.randomUUID().toString(), token=login();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch go=new CountDownLatch(1);
        db.update("insert into t_request(id,kind,applicant,handler,subject,reason,state) values(?,'review','20230101','T0012','课程','核查','pending')",id);
        try {
            Callable<Integer> reject=() -> {
                go.await();
                return mvc.perform(post("/api/requests/"+id+"/decision").header("Authorization","Bearer "+token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsBytes(om.createObjectNode().put("state","rejected").put("answer","已核查"))))
                        .andReturn().getResponse().getStatus();
            };
            Future<Integer> a=pool.submit(reject), b=pool.submit(reject);
            go.countDown();
            assertEquals(java.util.Arrays.asList(200,409),java.util.stream.Stream.of(a.get(),b.get()).sorted().collect(java.util.stream.Collectors.toList()));
            assertEquals("rejected",db.queryForObject("select state from t_request where id=?",String.class,id));
        } finally {
            pool.shutdownNow();
            db.update("delete from t_request where id=?",id);
        }
    }

    @Test
    void lastSeatGoesToOnlyOneStudent() throws Exception {
        long id=9812345L;
        db.update("insert into t_batch(id,course_id,class_id,semester_id,class_name,status) select ?,min(course_id),(select class_id from t_student where student_no='20230101'),'test-seat','并发班','empty' from t_batch",id);
        db.update("insert into t_offering values(?,1)",id);
        ExecutorService pool=Executors.newFixedThreadPool(2);
        CountDownLatch go=new CountDownLatch(1);
        List<Future<Integer>> attempts=new ArrayList<>();
        try {
            for (String no : new String[]{"20230101","20230102"}) {
                String token=loginAs(no);
                attempts.add(pool.submit(() -> {
                    go.await();
                    return mvc.perform(post("/api/registration/"+id).header("Authorization","Bearer "+token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"op\":\"join\"}")).andReturn().getResponse().getStatus();
                }));
            }
            go.countDown();
            List<Integer> statuses=new ArrayList<>();
            for (Future<Integer> attempt:attempts) statuses.add(attempt.get());
            java.util.Collections.sort(statuses);
            assertEquals(java.util.Arrays.asList(200,409),statuses);
            assertEquals(1,db.queryForObject("select count(*) from t_grade where batch_id=?",Integer.class,id));
        } finally {
            pool.shutdownNow();
            for (String table:new String[]{"t_elective","t_grade","t_offering"}) db.update("delete from "+table+" where batch_id=?",id);
            db.update("delete from t_batch where id=?",id);
        }
    }

    private String login() throws Exception { return loginAs("T0012"); }

    private String loginAs(String account) throws Exception {
        ObjectNode body = om.createObjectNode();
        body.put("username", account);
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
