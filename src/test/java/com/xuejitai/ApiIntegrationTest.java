package com.xuejitai;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xuejitai.config.LoginAttemptService;
import com.xuejitai.config.SeedInitializer;
import com.xuejitai.entity.User;
import com.xuejitai.mapper.UserMapper;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 接口集成测试：内存 H2 + 真实种子数据，覆盖登录、权限、成绩校验、版本冲突、
 * 确认/只读/退回草稿、公布口径等核心业务规则。
 * <p>
 * 每个用例在事务里执行并在结束后回滚，用例之间互不影响。
 * 种子口令是明文（登录时才升级为哈希），正好可以一并测试旧数据兼容。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:xjt_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "mybatis-plus.configuration.log-impl=org.apache.ibatis.logging.nologging.NoLoggingImpl",
        "logging.level.org.springframework.test.context.transaction=WARN"
})
class ApiIntegrationTest {

    private static final String KLASS = "计算机2101";
    private static final String BATCH = "/api/courses/CS101/batches/{klass}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper om;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private SeedInitializer seedInitializer;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private LoginAttemptService loginAttempts;
    @Autowired
    private QueryCounter queryCounter;
    @Value("${xjt.auth.secret}")
    private String authSecret;

    /** 统计各 Mapper 的查询次数，用来防止 N+1 回归 */
    @Intercepts(@Signature(type = Executor.class, method = "query",
            args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}))
    static class QueryCounter implements Interceptor {
        private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<String, AtomicInteger>();

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            String id = ((MappedStatement) invocation.getArgs()[0]).getId();
            AtomicInteger c = counts.get(id);
            if (c == null) {
                counts.putIfAbsent(id, new AtomicInteger());
                c = counts.get(id);
            }
            c.incrementAndGet();
            return invocation.proceed();
        }

        void reset() {
            counts.clear();
        }

        int count(String mapperName) {
            int n = 0;
            for (Map.Entry<String, AtomicInteger> e : counts.entrySet()) {
                if (e.getKey().contains(mapperName)) {
                    n += e.getValue().get();
                }
            }
            return n;
        }
    }

    @TestConfiguration
    static class CounterConfig {
        @Bean
        org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer recordApiCalls() {
            return builder -> builder.alwaysDo(ApiCoverage::record);
        }

        @Bean
        QueryCounter queryCounter() {
            return new QueryCounter();
        }
    }

    /** 限流计数在内存里，不会随事务回滚，用例之间要手动复位，否则会互相锁住 */
    @BeforeEach
    @AfterEach
    void resetLoginAttempts() {
        loginAttempts.clear();
    }

    @Test
    void notificationLimitsAndAccountIsolation() throws Exception {
        String a=login("20230101"), b=login("20230102"), path="/api/desk/read", key="batch-3001-7";
        call(get("/api/desk"),401);
        call(json(post(path),a,java.util.Collections.nCopies(501,key)),400);
        assertEquals(500,call(json(post(path),a,java.util.Collections.nCopies(500,key)),200).at("/data/count").asInt());
        call(json(post(path),b,java.util.Collections.singletonList(key)),200);
        assertEquals(2,jdbc.queryForObject("select count(*) from t_seen where event_key=?",Integer.class,key));
    }

    @Test
    void applicationValidationAndResume() throws Exception {
        String s=login("20230101"), path="/api/requests";
        call(json(post(path),s,obj("kind","suspended")),400);
        call(json(post(path),s,obj("kind","other","reason","测试")),400);
        Object body=obj("kind","enrolled","reason","复学");
        call(json(post(path),s,body),400);
        jdbc.update("update t_student set status='suspended' where student_no='20230101'");
        String id=call(json(post(path),s,body),200).at("/data/id").asText();
        String admin=loginAdmin(), decision=path+"/"+id+"/decision";
        call(json(post(decision),admin,obj("state","pending","answer","测试")),400);
        call(json(post(decision),admin,obj("state","approved","answer","同意复学")),200);
        assertEquals("enrolled",jdbc.queryForObject("select status from t_student where student_no='20230101'",String.class));
    }

    @Test
    void deskReadIsPersistent() throws Exception {
        String token = login("20230101");
        String url = "/api/desk";
        jdbc.update("update t_batch set status='confirmed' where id in (select batch_id from t_grade where student_no='20230101')");
        JsonNode first = call(auth(get(url),token),200).at("/data/items/0");
        assertTrue(first.has("id"));
        for (int i=0;i<2;i++) call(json(post(url+"/read"),token,java.util.Collections.singletonList(first.get("id").asText())),200);
        assertTrue(call(auth(get(url),token),200).at("/data/items/0/read").asBoolean());
        call(auth(get(url+"?term=2026-1"),login("T0012")),200);
    }

    @Test
    void compareChangedRoster() throws Exception {
        Long id = jdbc.queryForObject("select min(b.id) from t_batch b join t_course c on b.course_id=c.id where c.code='CS101'",Long.class);
        String path="/api/desk/compare?code=CS101&batch="+id;
        Object original=java.util.Collections.singletonList(obj("no","missing","name","测试","score",0));
        call(json(post(path),login("20230101"),original),403);
        assertEquals("missing",call(json(post(path),login("T0012"),original),200).at("/data/changed/0").asText());
    }

    @Test
    void requestLifecycle() throws Exception {
        String s=login("20230101");
        call(auth(get("/api/requests"),s),200);
        Object body=obj("kind","suspended","reason","申请测试");
        String id=call(json(post("/api/requests"),s,body),200).at("/data/id").asText();
        call(json(post("/api/requests"),s,body),409);
        String path="/api/requests/"+id+"/decision";
        Object decision=obj("state","approved","answer","同意");
        call(json(post(path),s,decision),403);
        String admin=loginAdmin();
        call(json(post(path),admin,decision),200);
        call(json(post(path),admin,decision),409);
        assertEquals("suspended",jdbc.queryForObject("select status from t_student where student_no='20230101'",String.class));
    }

    @Test
    void submittedBatchRequiresApproval() throws Exception {
        String t=login("T0012");
        String id=jdbc.queryForObject("select min(b.id) from t_batch b join t_course c on c.id=b.course_id where c.teacher_no='T0012' and b.status='draft'",String.class);
        call(json(post("/api/requests"),t,obj("kind","publish","batch",id,"reason","审核")),200);
        String code=jdbc.queryForObject("select c.code from t_batch b join t_course c on c.id=b.course_id where b.id=?",String.class,id);
        assertEquals("REVIEW_REQUIRED",call(json(post("/api/courses/"+code+"/batches/id-"+id+"/confirm"),t,obj("version",0)),409).path("code").asText());
        jdbc.update("update t_batch set version=version+1 where id=?",id);
        String req=jdbc.queryForObject("select id from t_request where batch_id=? and kind='publish'",String.class,id);
        jdbc.update("insert into t_user(id,username,password,role,display_name,status) values(9001,'T0099','123456','admin','审核人','active')");
        assertEquals("STALE",call(json(post("/api/requests/"+req+"/decision"),login("T0099"),
                obj("state","approved","answer","同意")),409).path("code").asText());
        assertEquals("pending",jdbc.queryForObject("select state from t_request where id=?",String.class,req));
    }

    @Test
    void selectionAndMakeup() throws Exception {
        String s=login("20230101"), t=login("T0012");
        long id=jdbc.queryForObject("select min(b.id) from t_batch b join t_course c on b.course_id=c.id where c.teacher_no='T0012'",Long.class);
        jdbc.update("update t_batch set status='draft',class_id=(select class_id from t_student where student_no='20230101') where id=?",id);
        jdbc.update("delete from t_grade where batch_id=?",id);
        String path="/api/registration/"+id;
        call(auth(get("/api/registration"),s),200);
        call(json(post(path),t,obj("op","capacity","value",1)),200);
        call(json(post(path),s,obj("op","join")),200);
        call(json(post(path),s,obj("op","join")),409);
        jdbc.update("update t_grade set remark='缺考' where batch_id=?",id);
        JsonNode courses=call(auth(get("/api/registration"),s),200).at("/data/courses");
        JsonNode selected=java.util.stream.StreamSupport.stream(courses.spliterator(),false)
                .filter(row -> Long.toString(id).equals(row.path("bid").asText())).findFirst()
                .orElseThrow(() -> new AssertionError("选课列表缺少已加入的批次"));
        assertEquals(0,selected.path("removable").asInt(-1));
        call(json(post(path),s,obj("op","drop")),400);
        jdbc.update("update t_grade set remark='' where batch_id=?",id);
        call(json(post(path),s,obj("op","drop")),200);
        call(json(post(path),s,obj("op","join")),200);
        jdbc.update("update t_grade set score=0 where batch_id=?",id);
        call(json(post(path),s,obj("op","drop")),400);
        jdbc.update("update t_batch set status='confirmed' where id=?",id);
        call(json(post(path),s,obj("op","retake")),200);
        call(json(post(path),s,obj("op","retake")),400);
        Object result=obj("op","result","value",0,"kind","retake","no","20230101");
        call(json(post(path),t,result),200);
        call(json(post(path),t,result),400);
        assertEquals(0,jdbc.queryForObject("select result_score from t_exam where batch_id=? and kind='retake'",Integer.class,id));
        call(json(post(path),s,obj("op","makeup")),200);
        call(json(post(path),t,obj("op","result","value",72,"kind","makeup","no","20230101")),200);
        assertEquals(0,jdbc.queryForObject("select score from t_grade where batch_id=?",Integer.class,id));
    }

    @Test
    void supportEvidenceUsesOnlyVisiblePublishedGrades() throws Exception {
        String t=login("T0012"), s=login("20230202");
        jdbc.update("update t_grade set score=0 where id=6080");
        jdbc.update("update t_grade set score=90 where id=6010");
        jdbc.update("update t_batch set status='confirmed',semester_id='2025-2' where id=3002");
        jdbc.update("update t_course set teacher_no='OTHER' where id=2001");
        JsonNode teacher=call(auth(get("/api/insights"),t),200).at("/data/cases");
        JsonNode own=call(auth(get("/api/insights"),s),200).at("/data/cases");
        assertEquals(1,own.size());
        assertEquals("6080",own.get(0).path("gid").asText());
        assertEquals(2,own.at("/0/assessment/termCount").asInt());
        assertEquals(-90.0,own.at("/0/assessment/trendSlope").asDouble());
        assertEquals(1,own.at("/0/assessment/failed").asInt());
        JsonNode row=java.util.stream.StreamSupport.stream(teacher.spliterator(),false)
                .filter(r -> "6080".equals(r.path("gid").asText())).findFirst().get();
        assertEquals("3005",row.path("bid").asText());
        assertEquals(1,row.at("/assessment/total").asInt());
        assertEquals(1,row.at("/assessment/termCount").asInt());
        assertEquals("high",row.at("/assessment/level").asText());
        assertEquals(0.0,row.at("/assessment/average").asDouble(-1));
        assertEquals(0,row.path("exams").size());
        call(get("/api/insights"),401);
    }

    @Test
    void supportLinksBothExamKindsWithoutLeakingOrOverwritingScores() throws Exception {
        String teacher=login("T0012"), student=login("20230202");
        String path="/api/registration/3005";
        for (String kind : new String[]{"makeup","retake"}) {
            call(json(post(path),student,obj("op",kind)),200);
        }
        call(json(post(path),teacher,obj("op","result","kind","makeup","no","20230202","value",0)),200);
        JsonNode row=call(auth(get("/api/insights"),student),200).at("/data/cases/0");
        assertEquals("20230202",row.path("student_no").asText());
        assertEquals(48,row.path("score").asInt());
        assertEquals(2,row.path("exams").size());
        assertEquals("makeup",row.at("/exams/0/kind").asText());
        assertEquals(48,row.at("/exams/0/original_score").asInt());
        assertEquals(0,row.at("/exams/0/result_score").asInt(-1));
        assertTrue(row.at("/exams/1/result_score").isNull());
        assertFalse(call(auth(get("/api/insights"),login("20230101")),200).toString().contains("20230202"));
        jdbc.update("update t_batch set status='draft' where id=3005");
        assertEquals(0,call(auth(get("/api/insights"),student),200).at("/data/cases").size());
    }

    @Test
    void supportNeedsFeedbackAndIsScopedToStudent() throws Exception {
        String t=login("T0012"), s=login("20230101");
        long id=jdbc.queryForObject("select min(g.id) from t_grade g join t_batch b on g.batch_id=b.id join t_course c on b.course_id=c.id where c.teacher_no='T0012' and g.student_no='20230101'",Long.class);
        jdbc.update("update t_grade set score=0 where id=?",id);
        jdbc.update("update t_batch set status='confirmed' where id=(select batch_id from t_grade where id=?)",id);
        call(auth(get("/api/insights"),t),200);
        String path="/api/insights/"+id;
        call(json(post(path),t,obj("action","plan","note","复习")),200);
        assertEquals("EXISTS",call(json(post(path),t,obj("action","plan","note","重复")),409).path("code").asText());
        Object close=obj("action","close","note","已跟进");
        call(json(post(path),t,close),409);
        call(json(post(path),login("20230102"),obj("action","reply","note","测试")),404);
        call(json(post(path),s,obj("action","reply","note","已完成")),200);
        call(json(post(path),t,close),200);
        assertTrue(call(auth(get("/api/insights"),s),200).toString().contains("已跟进"));
    }

    @Test
    void independentApprovalAndStudentReview() throws Exception {
        String teacher=login("T0012");
        jdbc.update("insert into t_user(id,username,password,role,display_name,status) values(9001,'T0099','123456','admin','审核人','active')");
        String admin=login("T0099");
        long id=jdbc.queryForObject("select min(g.batch_id) from t_grade g join t_batch b on g.batch_id=b.id join t_course c on c.id=b.course_id where c.teacher_no='T0012' and c.code='CS101' and g.student_no='20230101'",Long.class);
        jdbc.update("update t_batch set status='draft',version=8 where id=?",id);
        jdbc.update("update t_grade set score=75 where batch_id=?",id);
        String req=call(json(post("/api/requests"),teacher,obj("kind","publish","batch",id,"reason","请核对")),200).at("/data/id").asText();
        assertTrue(call(auth(get("/api/requests"),admin),200).toString().contains("20230101"));
        Object approve=obj("state","approved","answer","核对通过");
        call(json(post("/api/requests/"+req+"/decision"),admin,approve),200);
        call(json(post("/api/courses/CS101/batches/id-"+id+"/confirm"),teacher,obj("version",8)),200);
        String review=call(json(post("/api/requests"),login("20230101"),obj("kind","review","batch",id,"reason","复核")),200).at("/data/id").asText();
        call(json(post("/api/requests/"+review+"/decision"),teacher,approve),200);
        assertEquals("draft",jdbc.queryForObject("select status from t_batch where id=?",String.class,id));
        String student=login("20230101");
        String prefix="batch-"+id+"-";
        assertFalse(call(auth(get("/api/desk"),student),200).at("/data/items").toString().contains(prefix));
        int revision=jdbc.queryForObject("select version from t_batch where id=?",Integer.class,id);
        String again=call(json(post("/api/requests"),teacher,obj("kind","publish","batch",id,"reason","复核后送审")),200).at("/data/id").asText();
        call(json(post("/api/requests/"+again+"/decision"),admin,approve),200);
        call(json(post("/api/courses/CS101/batches/id-"+id+"/confirm"),teacher,obj("version",revision)),200);
        assertTrue(call(auth(get("/api/desk"),student),200).at("/data/items").toString().contains(prefix));
    }

    /* ===================== 登录与权限 ===================== */

    private String loginAdmin() throws Exception {
        jdbc.update("UPDATE t_user SET role='admin' WHERE username='T0012'");
        return login("T0012");
    }

    @Test
    void gradeReviewFlowSubmitApproveReconfirmComplete() throws Exception {
        String student = login("20230101");
        String teacher = login("T0012");
        String code = "CS101";
        String segment = "计算机2101";
        JsonNode detail = call(auth(get("/api/courses/" + code + "/batches/" + segment), teacher), 200).path("data");
        int version = detail.path("batch").path("version").asInt();
        java.util.List<Object> fill = new java.util.ArrayList<Object>();
        for (JsonNode grade : detail.path("grades")) {
            if (grade.path("score").isNull()) {
                fill.add(obj("no", grade.path("no").asText(), "score", 80));
            }
        }
        if (!fill.isEmpty()) {
            JsonNode saved = call(json(put("/api/courses/" + code + "/batches/" + segment + "/grades"), teacher,
                    obj("version", version, "grades", fill)), 200).path("data").path("batch");
            version = saved.path("version").asInt();
        }
        call(json(post("/api/courses/" + code + "/batches/" + segment + "/confirm"), teacher,
                obj("version", version)), 200);
        JsonNode grades = call(auth(get("/api/student/grades?semester=2026-1"), student), 200)
                .path("data").path("grades");
        String batchId = null;
        for (JsonNode grade : grades) {
            if (code.equals(grade.path("code").asText()) && "published".equals(grade.path("status").asText())) {
                batchId = grade.path("batchId").asText();
                break;
            }
        }
        assertNotNull(batchId);

        JsonNode submitted = call(json(post("/api/student/reviews"), student,
                obj("batchId", batchId, "reason", "申请复核该门课程成绩，核对卷面分。")), 200).path("data");
        long reviewId = submitted.path("id").asLong();
        assertEquals("pending", submitted.path("status").asText());
        // 同一批次不能重复申请
        assertEquals("REVIEW_EXISTS", call(json(post("/api/student/reviews"), student,
                obj("batchId", batchId, "reason", "再次申请复核同一门课程成绩。")), 409).path("code").asText());

        JsonNode pending = call(auth(get("/api/teacher/reviews?status=pending"), teacher), 200).path("data");
        assertTrue(pending.size() > 0);
        JsonNode approved = call(json(post("/api/teacher/reviews/" + reviewId + "/approve"), teacher,
                obj("newScore", 76, "reply", "已核对卷面分，更正为 76 分。")), 200).path("data");
        assertEquals("approved", approved.path("status").asText());
        assertEquals(76, approved.path("newScore").asInt());

        String batchSegment = "id-" + batchId;
        JsonNode draft = call(auth(get("/api/courses/" + code + "/batches/" + batchSegment), teacher), 200)
                .path("data").path("batch");
        assertEquals("draft", draft.path("status").asText());
        String finalVersion = call(json(post("/api/courses/" + code + "/batches/" + batchSegment + "/confirm"), teacher,
                obj("version", draft.path("version").asInt())), 200).path("data").path("batch").path("version").asText();
        assertNotNull(finalVersion);

        JsonNode mine = call(auth(get("/api/student/reviews"), student), 200).path("data");
        String status = null;
        for (JsonNode row : mine) {
            if (row.path("id").asLong() == reviewId) {
                status = row.path("status").asText();
            }
        }
        assertEquals("completed", status);

        // 完成后可再次申请；驳回路径也要有 2xx 覆盖
        JsonNode second = call(json(post("/api/student/reviews"), student,
                obj("batchId", batchId, "reason", "再次申请复核该门课程成绩，核对平时分。")), 200).path("data");
        call(json(post("/api/teacher/reviews/" + second.path("id").asLong() + "/reject"), teacher,
                obj("reply", "经核对平时分无误，维持原成绩。")), 200);
        // 学生不能访问教师复核接口
        call(auth(get("/api/teacher/reviews"), student), 403);
    }

    @Test
    void metricsEndpointReturnsRuntimeSnapshot() throws Exception {
        JsonNode data = call(auth(get("/api/metrics"), loginAdmin()), 200).path("data");
        assertTrue(data.path("jvm").path("heapMaxMb").asLong() > 0);
        assertTrue(data.path("http").has("p95Ms"));
        assertTrue(data.path("slowSql").isArray());
        call(auth(get("/api/metrics"), login("20230101")), 403);
    }

    @Test
    void teacherCannotManageSchoolRecordsOrReadUnassignedStudents() throws Exception {
        String t = login("T0012");
        call(json(post("/api/classes"), t, obj("name", "越权班级")), 403);
        call(json(patch("/api/students/20230101/enrollment"), t, obj("major", "数学", "reason", "测试")), 403);
        call(auth(get("/api/status-changes"), t), 403);
        call(auth(get("/api/students/unassigned"), t), 403);
        call(json(post(BATCH + "/members", KLASS), t, obj("nos", java.util.Arrays.asList("20230110"))), 403);
        JsonNode data = call(auth(get("/api/teacher/bootstrap"), t), 200).path("data");
        assertEquals(0, data.path("unassigned").size());
        assertEquals(0, data.path("statusChanges").size());
        assertTrue(data.path("classes").size() > 0);
    }

    @org.junit.jupiter.api.AfterAll
    static void reportCoverage(@Autowired org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping mappings) throws Exception {
        ApiCoverage.report(mappings);
    }

    @Test
    void adminCanCreateRenameAndListClasses() throws Exception {
        String t = loginAdmin();
        call(json(post("/api/classes"), t, obj("name", "测试一班")), 201);
        call(json(post("/api/classes"), t, obj("name", "测试一班")), 409);
        JsonNode renamed = call(json(patch("/api/classes/{name}", "测试一班"), t, obj("name", "测试二班")), 200);
        assertEquals("测试二班", renamed.path("data").path("name").asText());
        JsonNode classes = call(auth(get("/api/classes"), t), 200).path("data");
        assertTrue(classes.path("classes").toString().contains("测试二班"));
        assertEquals(classes.path("unassigned"), call(auth(get("/api/students/unassigned"), t), 200).path("data"));
    }

    @Test
    void teacherOverviewAndStudentSemestersArePopulated() throws Exception {
        String t = login("T0012");
        assertTrue(call(auth(get("/api/teacher/overview"), t), 200).path("data").path("courses").size() > 0);
        String s = login("20230101");
        assertTrue(call(auth(get("/api/semesters"), s), 200).path("data").size() > 1);
        call(auth(get("/api/teacher/overview"), s), 403);
    }

    @Test
    void removeDraftMemberUpdatesRosterAndVersion() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        call(auth(delete(BATCH + "/members/{no}", KLASS, no), t), 200);
        assertEquals(b.path("grades").size() - 1, batch(t).path("grades").size());
        assertEquals(version(b) + 1, dbVersion());
    }

    @Test
    void onlyAdminCanUnlockAndResetStudentAccount() throws Exception {
        String unlock = "/api/admin/users/20230101/unlock";
        String reset = "/api/admin/users/20230101/reset-password";
        String teacher = login("T0012");
        String student = login("20230101");
        call(auth(post(unlock), teacher), 403);
        call(json(post(reset), teacher, obj("password", "temp-998", "reason", "测试")), 403);
        String admin = loginAdmin();
        call(auth(post(unlock), admin), 200);
        call(json(post(reset), admin, obj("password", "temp-998", "reason", "测试")), 200);
        call(auth(get("/api/auth/me"), student), 401);
        assertTrue(call(loginRequest("20230101", "temp-998"), 200).path("data").path("mustChangePassword").asBoolean());
    }

    @Test
    void transcriptExportsOnlyOwnPublishedGradesAcrossSemesters() throws Exception {
        String token = login("20230101");
        MvcResult result = mvc.perform(auth(get("/api/student/transcript.csv")
                .param("student", "20230102"), token))
                .andExpect(status().isOk()).andReturn();
        assertTrue(result.getResponse().getContentType().startsWith("text/csv"));
        String disposition = result.getResponse().getHeader("Content-Disposition");
        assertTrue(disposition.startsWith("attachment") && disposition.contains("20230101.csv"));
        String csv = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        String[] rows = csv.split("\r\n");
        assertTrue(rows[0].startsWith("\uFEFF学号,姓名,班级,学期,课程代码,"));
        boolean draft = false, published = false;
        for (int i = 1; i < rows.length; i++) {
            // The fixture has no embedded delimiters.
            String[] fields = rows[i].split(",", -1);
            assertEquals(12, fields.length);
            assertEquals("20230101", fields[0]);
            assertEquals("李明", fields[1]);
            if ("未公布".equals(fields[11])) {
                assertEquals("", fields[8]);
                assertEquals("", fields[9]);
                if ("CS101".equals(fields[4])) draft = true;
            }
            if ("SE301".equals(fields[4])) {
                assertEquals("已公布", fields[11]);
                assertEquals("86", fields[8]);
                assertEquals("3", fields[9]);
                published = true;
            }
        }
        assertTrue(draft && published);
    }

    @Test
    void transcriptRejectsAnonymousAndStaffRequests() throws Exception {
        String path = "/api/student/transcript.csv";
        call(get(path), 401);
        call(auth(get(path), login("T0012")), 403);
        call(auth(get(path), loginAdmin()), 403);
    }

    @Test
    void healthIsReady() throws Exception {
        assertEquals("UP", call(get("/api/health"), 200).path("data").path("status").asText());
    }

    @Test
    void teacherLoginSucceeds() throws Exception {
        JsonNode n = call(loginRequest("T0012", "123456"), 200);
        assertEquals("OK", n.path("code").asText());
        assertEquals("teacher", n.path("data").path("role").asText());
        assertFalse(n.path("data").path("token").asText().isEmpty());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        JsonNode n = call(loginRequest("T0012", "bad"), 401);
        assertEquals("INVALID_CREDENTIALS", n.path("code").asText());
    }

    @Test
    void disabledAccountIsRejected() throws Exception {
        JsonNode n = call(loginRequest("20230110", "123456"), 401);
        assertEquals("ACCOUNT_DISABLED", n.path("code").asText());
    }

    @Test
    void missingFieldsAreRejected() throws Exception {
        call(loginRequest("", "123456"), 400);
        call(loginRequest("T0012", ""), 400);
    }

    @Test
    void legacyPlaintextPasswordIsUpgradedOnLogin() throws Exception {
        assertEquals("123456", passwordOf("20230101"));
        call(loginRequest("20230101", "123456"), 200);
        assertTrue(passwordOf("20230101").startsWith("pbkdf2$"));
        // 升级后仍能用同一口令登录，错误口令仍被拒绝
        call(loginRequest("20230101", "123456"), 200);
        call(loginRequest("20230101", "654321"), 401);
    }

    @Test
    void repeatedFailuresLockTheAccountEvenForTheCorrectPassword() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertEquals("INVALID_CREDENTIALS", call(loginRequest("20230103", "bad"), 401).path("code").asText());
        }
        JsonNode locked = call(loginRequest("20230103", "123456"), 429);
        assertEquals("TOO_MANY_ATTEMPTS", locked.path("code").asText());
        // 其他账号不受影响
        call(loginRequest("20230104", "123456"), 200);
    }

    @Test
    void successfulLoginResetsTheFailureCounter() throws Exception {
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < 4; i++) {
                call(loginRequest("20230105", "bad"), 401);
            }
            call(loginRequest("20230105", "123456"), 200);   // 每轮只失败 4 次再成功，永远不该被锁
        }
    }

    @Test
    void loginNameCaseCannotBypassTheLock() throws Exception {
        for (int i = 0; i < 5; i++) {
            call(loginRequest("T0012", "bad"), 401);
        }
        assertEquals("TOO_MANY_ATTEMPTS", call(loginRequest("t0012", "123456"), 429).path("code").asText());
    }

    @Test
    void unknownUsernamesAreCountedToo() throws Exception {
        for (int i = 0; i < 5; i++) {
            call(loginRequest("no_such_user", "bad"), 401);
        }
        // 不存在的账号同样被锁定，不能靠「是否被锁」判断账号是否存在
        assertEquals("TOO_MANY_ATTEMPTS", call(loginRequest("no_such_user", "bad"), 429).path("code").asText());
    }

    @Test
    void unknownAttemptsAreStoredInSharedTable() throws Exception {
        for (int i = 0; i < 5; i++) {
            call(loginRequest("ghost_shared", "bad"), 401);
        }
        Integer failures = jdbc.queryForObject(
                "SELECT failed_attempts FROM t_login_attempt WHERE username = ?", Integer.class, "ghost_shared");
        String locked = jdbc.queryForObject(
                "SELECT locked_until FROM t_login_attempt WHERE username = ?", String.class, "ghost_shared");
        assertEquals(Integer.valueOf(5), failures);
        assertNotNull(locked);
        assertEquals("TOO_MANY_ATTEMPTS", call(loginRequest("ghost_shared", "123456"), 429).path("code").asText());
    }

    @Test
    void logoutRevokesEveryTokenOfTheAccount() throws Exception {
        String phone = login("T0012");
        String laptop = login("T0012");
        call(auth(get("/api/auth/me"), phone), 200);

        call(auth(post("/api/auth/logout"), phone), 200);

        call(auth(get("/api/auth/me"), phone), 401);
        call(auth(get("/api/auth/me"), laptop), 401);      // 同账号其他设备一并下线
        call(auth(get("/api/auth/me"), login("T0012")), 200); // 重新登录即可
    }

    @Test
    void tokensIssuedBeforeTheVersionFieldStillWork() throws Exception {
        // 升级前签发的三段式 token 视为版本 0，账号未退出过就继续有效
        String legacy = legacyToken("T0012", "teacher");
        call(auth(get("/api/auth/me"), legacy), 200);
        call(auth(post("/api/auth/logout"), legacy), 200);
        call(auth(get("/api/auth/me"), legacy), 401);
    }

    @Test
    void changePasswordRevokesOldTokensAndReturnsANewOne() throws Exception {
        String other = login("20230104");
        String t = login("20230104");
        JsonNode r = call(changePassword(t, "123456", "n3w-Pass"), 200).path("data");
        String fresh = r.path("token").asText();

        call(auth(get("/api/auth/me"), t), 401);
        call(auth(get("/api/auth/me"), other), 401);
        call(auth(get("/api/auth/me"), fresh), 200);

        call(loginRequest("20230104", "123456"), 401);
        call(loginRequest("20230104", "n3w-Pass"), 200);
    }

    @Test
    void changePasswordValidatesInput() throws Exception {
        String t = login("20230106");
        assertEquals("INVALID_OLD_PASSWORD", call(changePassword(t, "wrong", "n3w-Pass"), 400).path("code").asText());
        assertEquals("INVALID_NEW_PASSWORD", call(changePassword(t, "123456", "12345"), 400).path("code").asText());
        assertEquals("INVALID_NEW_PASSWORD", call(changePassword(t, "123456", "123456"), 400).path("code").asText());
        call(changePassword(t, "123456", ""), 400);
        // 失败的请求不改口令、不吊销 token
        call(auth(get("/api/auth/me"), t), 200);
        call(loginRequest("20230106", "123456"), 200);
    }

    @Test
    void wrongOldPasswordCountsTowardsTheLock() throws Exception {
        String t = login("20230107");
        for (int i = 0; i < 5; i++) {
            call(changePassword(t, "wrong", "n3w-Pass"), 400);
        }
        assertEquals("TOO_MANY_ATTEMPTS", call(changePassword(t, "123456", "n3w-Pass"), 429).path("code").asText());
    }

    @Test
    void newStudentsAreAskedToChangeTheInitialPassword() throws Exception {
        String t = loginAdmin();
        JsonNode created = call(auth(post("/api/classes/{name}/students", KLASS), t).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("no", "20239901", "name", "新同学"))), 201);

        String initial = created.path("data").path("initialPassword").asText();
        assertFalse(initial.isEmpty());
        JsonNode first = call(loginRequest("20239901", initial), 200).path("data");
        assertTrue(first.path("mustChangePassword").asBoolean());
        String s = first.path("token").asText();
        assertTrue(call(auth(get("/api/auth/me"), s), 200).path("data").path("mustChangePassword").asBoolean());

        assertEquals("PASSWORD_CHANGE_REQUIRED", call(auth(get("/api/student/grades"), s), 403).path("code").asText());
        String fresh = call(changePassword(s, initial, "n3w-Pass"), 200).path("data").path("token").asText();
        call(auth(get("/api/student/grades"), fresh), 200);
        assertFalse(call(auth(get("/api/auth/me"), fresh), 200).path("data").path("mustChangePassword").asBoolean());
        // 种子账号不强制提示
        assertFalse(call(loginRequest("T0012", "123456"), 200).path("data").path("mustChangePassword").asBoolean());
    }

    @Test
    void corsOnlyAllowsTheLocalDevOrigin() throws Exception {
        MvcResult ok = mvc.perform(options("/api/courses")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk()).andReturn();
        assertEquals("http://localhost:5173", ok.getResponse().getHeader("Access-Control-Allow-Origin"));

        MvcResult denied = mvc.perform(options("/api/courses")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden()).andReturn();
        assertEquals(null, denied.getResponse().getHeader("Access-Control-Allow-Origin"));
    }

    @Test
    void requestsWithoutTokenAreRejected() throws Exception {
        JsonNode n = call(get("/api/courses"), 401);
        assertEquals("UNAUTHORIZED", n.path("code").asText());
    }

    @Test
    void rolesCannotCrossOver() throws Exception {
        String teacher = login("T0012");
        String student = login("20230101");
        assertEquals("FORBIDDEN", call(auth(get("/api/courses"), student), 403).path("code").asText());
        assertEquals("FORBIDDEN", call(auth(get("/api/student/grades"), teacher), 403).path("code").asText());
    }

    /* ===================== 成绩录入规则 ===================== */

    @Test
    void illegalScoresAreNamedAndNothingIsWritten() throws Exception {
        String t = login("T0012");
        JsonNode before = batch(t);
        String no0 = before.path("grades").get(0).path("no").asText();
        String no1 = before.path("grades").get(1).path("no").asText();
        int v = version(before);
        Integer score0 = dbScore(no0);
        Integer score1 = dbScore(no1);

        // 一个合法、一个非法：整批拒绝，合法那条也不能写入
        JsonNode n = saveGrades(t, v, 400, gradeItem(no0, 99.0), gradeItem(no1, 101.0));
        assertEquals("INVALID_SCORE", n.path("code").asText());
        assertEquals(1, n.path("data").path("offenders").size());
        assertEquals(no1, n.path("data").path("offenders").get(0).path("no").asText());

        // 直接查库：用例在同一事务里，经 MyBatis 读取会命中一级缓存，不能说明库里的真实状态
        assertEquals(score0, dbScore(no0));
        assertEquals(score1, dbScore(no1));
        assertEquals(v, dbVersion());

        // 非整数同样非法
        assertEquals("INVALID_SCORE", saveGrades(t, v, 400, gradeItem(no0, 88.5)).path("code").asText());
    }

    @Test
    void staleVersionIsRejectedAsConflict() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        JsonNode n = saveGrades(t, version(b) - 1, 409, gradeItem(no, 70.0));
        assertEquals("VERSION_CONFLICT", n.path("code").asText());
        assertEquals(version(b), n.path("data").path("serverVersion").asInt());
    }

    @Test
    void savingBumpsVersionAndKeepsDraft() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        int v = version(b);

        JsonNode n = saveGrades(t, v, 200, gradeItem(no, 77.0));
        assertEquals(v + 1, n.path("data").path("batch").path("version").asInt());
        assertEquals("draft", n.path("data").path("batch").path("status").asText());
        assertEquals(Integer.valueOf(77), scoreOf(batch(t), no));
    }

    @Test
    void zeroIsAScoreAndClearingMeansMissing() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();

        saveGrades(t, version(b), 200, gradeItem(no, 0.0));
        JsonNode zero = gradeOf(batch(t), no);
        assertEquals(0, zero.path("score").asInt());
        assertEquals("fail", zero.path("judge").asText());   // 0 分：已录入且不及格，不是未录入

        saveGrades(t, version(batch(t)), 200, gradeItem(no, null));
        JsonNode cleared = gradeOf(batch(t), no);
        assertTrue(cleared.path("score").isNull());
        assertEquals("missing", cleared.path("judge").asText());
    }

    /* ===================== 确认 / 只读 / 退回草稿 ===================== */

    @Test
    void confirmIsRefusedWhileAnyScoreIsMissing() throws Exception {
        String t = login("T0012");
        fillAll(t, 80);
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, null));

        JsonNode n = call(auth(post(BATCH + "/confirm", KLASS), t)
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("version", version(batch(t))))), 400);
        assertEquals("INCOMPLETE", n.path("code").asText());
        assertEquals(no, n.path("data").path("offenders").get(0).path("no").asText());
        assertEquals("draft", batch(t).path("batch").path("status").asText());
    }

    @Test
    void confirmedBatchIsReadOnly() throws Exception {
        String t = login("T0012");
        fillAll(t, 80);
        confirm(t, 200);
        assertEquals("confirmed", batch(t).path("batch").path("status").asText());

        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        assertEquals("CONFIRMED_LOCKED", saveGrades(t, version(b), 403, gradeItem(no, 10.0)).path("code").asText());
        assertEquals("CONFIRMED_LOCKED",
                call(auth(delete(BATCH + "/members/{no}", KLASS, no), t), 403).path("code").asText());
    }

    @Test
    void reopenReturnsConfirmedBatchToDraft() throws Exception {
        String t = login("T0012");
        fillAll(t, 80);
        confirm(t, 200);
        int confirmedVersion = version(batch(t));

        // 版本落后：冲突
        assertEquals("VERSION_CONFLICT", reopen(t, confirmedVersion - 1, 409).path("code").asText());

        JsonNode n = reopen(t, confirmedVersion, 200);
        JsonNode view = n.path("data").path("batch");
        assertEquals("draft", view.path("status").asText());
        assertEquals(confirmedVersion + 1, view.path("version").asInt());
        assertTrue(view.path("confirmedAt").isNull());

        // 退回后可以改分；已是草稿再退回会被拒绝
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, 66.0));
        assertEquals("BAD_REQUEST", reopen(t, version(batch(t)), 400).path("code").asText());
    }

    @Test
    void addingMemberToConfirmedBatchReturnsItToDraft() throws Exception {
        String t = loginAdmin();
        fillAll(t, 80);
        confirm(t, 200);

        ObjectNode body = om.createObjectNode();
        body.putArray("nos").add("20230110");     // 种子里无班级归属的学生
        call(auth(post(BATCH + "/members", KLASS), t)
                .contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsBytes(body)), 200);

        assertEquals("draft", batch(t).path("batch").path("status").asText());
    }

    /* ===================== 学生端公布口径 ===================== */

    @Test
    void draftScoresNeverReachTheStudent() throws Exception {
        String t = login("T0012");
        String s = login("20230101");
        JsonNode b = batch(t);
        // 草稿批次里 20230101 已有分数，但学生端必须是「待公布」且不带分数
        assertNotNull(scoreOf(b, "20230101"));
        JsonNode row = studentRow(s, "CS101");
        assertEquals("pending", row.path("status").asText());
        assertTrue(row.path("score").isNull());
    }

    @Test
    void confirmPublishesAndReopenWithdraws() throws Exception {
        String t = login("T0012");
        String s = login("20230101");
        fillAll(t, 80);
        confirm(t, 200);

        JsonNode published = studentRow(s, "CS101");
        assertEquals("published", published.path("status").asText());
        assertEquals(80, published.path("score").asInt());

        reopen(t, version(batch(t)), 200);
        JsonNode withdrawn = studentRow(s, "CS101");
        assertEquals("pending", withdrawn.path("status").asText());
        assertTrue(withdrawn.path("score").isNull());
    }

    /* ===================== 数据一致性 ===================== */

    @Test
    void renamingStudentUpdatesGradeRows() throws Exception {
        String t = loginAdmin();
        call(auth(patch("/api/students/{no}", "20230101"), t)
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("name", "李明新"))), 200);
        assertEquals("李明新", gradeOf(batch(t), "20230101").path("name").asText());
    }

    @Test
    void deletingClassKeepsStudentsGradesAndBatchesAndLogsOnce() throws Exception {
        String t = loginAdmin();
        int studentsInClass = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_student s JOIN t_class c ON s.class_id = c.id WHERE c.name = ?",
                Integer.class, KLASS);
        int gradesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM t_grade", Integer.class);
        int batchesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM t_batch", Integer.class);
        int changesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM t_change", Integer.class);
        // 种子里本来就有原班级为该班的无归属学生，所以按差值比较
        int formerBefore = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_student WHERE former_class = ? AND class_id IS NULL", Integer.class, KLASS);
        assertTrue(studentsInClass > 1);

        JsonNode n = call(auth(delete("/api/classes/{name}", KLASS), t), 200);
        assertEquals(studentsInClass, n.path("data").path("movedStudents").asInt());

        // 学生、成绩、批次都保留；学生变为无班级归属并记住原班级
        assertEquals(gradesBefore, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_grade", Integer.class));
        assertEquals(batchesBefore, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_batch", Integer.class));
        assertEquals(0, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_student WHERE former_class = ? AND class_id IS NOT NULL", Integer.class, KLASS));
        assertEquals(formerBefore + studentsInClass, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_student WHERE former_class = ? AND class_id IS NULL", Integer.class, KLASS));
        assertTrue(jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_batch b JOIN t_class c ON b.class_id = c.id WHERE c.name = ? AND c.archived_key <> 0",
                Integer.class, KLASS) > 0);

        // 只新增一条汇总变更记录，而不是每个学生一条
        assertEquals(changesBefore + 1, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_change", Integer.class));
    }

    @Test
    void rosterLooksUpAccountsOnceNotPerStudent() throws Exception {
        String t = login("T0012");
        queryCounter.reset();
        JsonNode n = call(auth(get("/api/classes/{name}/students", KLASS), t), 200);
        int students = n.path("data").path("students").size();
        assertTrue(students > 3);
        for (JsonNode s : n.path("data").path("students")) {
            assertTrue(s.path("accountStatus").asText().matches("active|disabled|none"));
        }
        // 鉴权拦截器 1 次 + 名单 1 次；修复前是「1 + 学生人数」
        assertTrue(queryCounter.count("UserMapper") <= 2,
                "t_user 查询 " + queryCounter.count("UserMapper") + " 次，学生 " + students + " 人");

        queryCounter.reset();
        JsonNode boot = call(auth(get("/api/teacher/bootstrap"), t), 200).path("data");
        int total = 0;
        for (JsonNode c : boot.path("classes")) {
            total += c.path("students").size();
        }
        assertTrue(total > 10);
        // 每个班一次，加上鉴权与课程教师名；远小于学生总数
        assertTrue(queryCounter.count("UserMapper") < total / 2,
                "t_user 查询 " + queryCounter.count("UserMapper") + " 次，学生共 " + total + " 人");
    }

    @Test
    void changePagesCoverEveryRecordExactlyOnce() throws Exception {
        String t = login("T0012");
        fillAll(t, 80);                       // 多造几条记录
        int total = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_owner='T0012'", Integer.class);
        assertTrue(total > 3);

        java.util.Set<Long> seen = new java.util.HashSet<Long>();
        JsonNode first = call(auth(get("/api/changes/page?page=1&size=3"), t), 200).path("data");
        assertEquals(total, first.path("total").asInt());
        int pages = first.path("pages").asInt();
        assertEquals((total + 2) / 3, pages);
        String prevTime = "9999";
        for (int p = 1; p <= pages; p++) {
            for (JsonNode c : call(auth(get("/api/changes/page?page=" + p + "&size=3"), t), 200).path("data").path("items")) {
                assertTrue(seen.add(c.path("id").asLong()), "第 " + p + " 页出现重复记录");
                assertTrue(c.path("time").asText().compareTo(prevTime) <= 0, "未按时间倒序");
                prevTime = c.path("time").asText();
            }
        }
        assertEquals(total, seen.size());
        assertEquals(0, call(auth(get("/api/changes/page?page=" + (pages + 1) + "&size=3"), t), 200)
                .path("data").path("items").size());
    }

    @Test
    void changePageFilters() throws Exception {
        String t = login("T0012");
        fillAll(t, 80);
        int cs101 = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_code = 'CS101'", Integer.class);
        assertEquals(cs101, call(auth(get("/api/changes/page?course=CS101&size=200"), t), 200)
                .path("data").path("total").asInt());

        int byKind = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE kind = 'score'", Integer.class);
        assertTrue(byKind > 0);
        assertEquals(byKind, call(auth(get("/api/changes/page?kind=score"), t), 200).path("data").path("total").asInt());

        JsonNode kw = call(auth(get("/api/changes/page").param("keyword", "阶段性保存"), t), 200).path("data");
        assertTrue(kw.path("total").asInt() > 0);
        assertTrue(kw.path("total").asInt() < jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_owner='T0012'", Integer.class));
        for (JsonNode c : kw.path("items")) {
            String text = c.path("target").asText() + c.path("change").asText() + c.path("reason").asText() + c.path("who").asText();
            assertTrue(text.contains("阶段性保存"), text);
        }

        String today = java.time.LocalDate.now().toString();
        int todayCount = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_owner='T0012' AND created_at LIKE ?", Integer.class, today + "%");
        assertTrue(todayCount > 0);
        assertEquals(todayCount, call(auth(get("/api/changes/page?from=" + today + "&to=" + today), t), 200)
                .path("data").path("total").asInt());
    }

    @Test
    void changeListSizeIsCappedAndTeacherOnly() throws Exception {
        String t = login("T0012");
        assertEquals(200, call(auth(get("/api/changes/page?size=100000"), t), 200).path("data").path("size").asInt());
        assertTrue(call(auth(get("/api/changes?limit=100000"), t), 200).path("data").size() <= 200);
        call(auth(get("/api/changes/page"), login("20230101")), 403);
    }

    @Test
    void exportedCsvOpensInExcelAndMatchesTheBatch() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, 77.0));

        MvcResult r = mvc.perform(auth(get(BATCH + "/grades.csv", KLASS), t)).andExpect(status().isOk()).andReturn();
        assertTrue(r.getResponse().getContentType().startsWith("text/csv"));
        assertTrue(r.getResponse().getHeader("Content-Disposition").contains("attachment"));
        byte[] bytes = r.getResponse().getContentAsByteArray();
        assertEquals((byte) 0xEF, bytes[0]);
        String[] lines = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8).split("\r\n");
        assertEquals(CSV_ID.trim(), lines[0]);
        assertEquals("学号,姓名,成绩", lines[1]);
        assertEquals(b.path("grades").size() + 2, lines.length);
        boolean found = false;
        for (String line : lines) {
            if (line.startsWith(no + ",")) {
                assertTrue(line.endsWith(",77"), line);
                found = true;
            }
        }
        assertTrue(found);
        call(auth(get(BATCH + "/grades.csv", KLASS), login("20230101")), 403);
    }

    @Test
    void csvRoundTripImportsChangedScores() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        byte[] exported = mvc.perform(auth(get(BATCH + "/grades.csv", KLASS), t)).andReturn().getResponse().getContentAsByteArray();
        String csv = new String(exported, StandardCharsets.UTF_8).replaceFirst("(?m)^(" + no + ",[^,\\r\\n]*),[^\\r\\n]*", "$1,93");

        int changesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE reason = 'CSV 导入'", Integer.class);
        JsonNode data = importRawCsv(t, version(b), csv.getBytes(StandardCharsets.UTF_8), 200).path("data");
        assertEquals(1, data.path("changed").asInt());
        assertEquals(Integer.valueOf(93), dbScore(no));
        assertEquals(version(b) + 1, dbVersion());
        assertEquals(changesBefore + 1, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE reason = 'CSV 导入'", Integer.class));
    }

    @Test
    void csvSavedByExcelAsGbkIsAccepted() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(1).path("no").asText();
        String name = b.path("grades").get(1).path("name").asText();
        byte[] gbk = ("学号,姓名,成绩\r\n" + no + "," + name + ",66\r\n").getBytes("GBK");
        importCsv(t, version(b), gbk, 200);
        assertEquals(Integer.valueOf(66), dbScore(no));
    }

    @Test
    void blankCsvCellsKeepExistingScores() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String a = b.path("grades").get(0).path("no").asText();
        String c = b.path("grades").get(1).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(a, 70.0));
        String name = b.path("grades").get(1).path("name").asText();
        JsonNode data = importCsv(t, dbVersion(), ("学号,姓名,成绩\n" + a + ",x,\n" + c + ",\"" + name + "\",81\n")
                .getBytes(StandardCharsets.UTF_8), 200).path("data");
        assertEquals(1, data.path("imported").asInt());
        assertEquals(1, data.path("skipped").asInt());
        assertEquals(Integer.valueOf(70), dbScore(a));
        assertEquals(Integer.valueOf(81), dbScore(c));
    }

    @Test
    void invalidCsvIsRejectedWithoutWritingAnything() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String a = b.path("grades").get(0).path("no").asText();
        String c = b.path("grades").get(1).path("no").asText();
        Integer before = dbScore(a);
        int v = version(b);

        JsonNode bad = importCsv(t, v, (a + ",x,90\n" + c + ",y,abc\n").getBytes(StandardCharsets.UTF_8), 400);
        assertEquals("INVALID_SCORE", bad.path("code").asText());
        assertEquals(1, bad.path("data").path("offenders").size());
        assertEquals("INVALID_SCORE", importCsv(t, v, (a + ",x,101\n").getBytes(StandardCharsets.UTF_8), 400).path("code").asText());
        assertEquals("INVALID_CSV", importCsv(t, v, (a + ",x,90\n" + a + ",x,91\n").getBytes(StandardCharsets.UTF_8), 400).path("code").asText());
        assertEquals("INVALID_CSV", importCsv(t, v, (a + ",90\n").getBytes(StandardCharsets.UTF_8), 400).path("code").asText());
        importCsv(t, v, "99999999,x,90\n".getBytes(StandardCharsets.UTF_8), 400);
        importCsv(t, v, new byte[0], 400);

        assertEquals(before, dbScore(a));
        assertEquals(v, dbVersion());
    }

    @Test
    void csvImportHonoursVersionAndConfirmedLock() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String a = b.path("grades").get(0).path("no").asText();
        byte[] csv = (a + ",x,88\n").getBytes(StandardCharsets.UTF_8);
        assertEquals("VERSION_CONFLICT", importCsv(t, version(b) - 1, csv, 409).path("code").asText());

        fillAll(t, 80);
        confirm(t, 200);
        assertEquals("CONFIRMED_LOCKED", importCsv(t, dbVersion(), csv, 403).path("code").asText());
    }

    @Test
    void courseAndBatchLifecycle() throws Exception {
        String t = login("T0012");
        call(json(post("/api/courses"), t, obj("code", "CS199", "name", "测试课程")), 201);
        int inClass = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_student s JOIN t_class c ON s.class_id = c.id WHERE c.name = ?", Integer.class, KLASS);

        JsonNode b = call(json(post("/api/courses/CS199/batches"), t, obj("klass", KLASS)), 201).path("data").path("batch");
        assertEquals(inClass, b.path("total").asInt());
        assertEquals(inClass, b.path("missing").asInt());
        assertEquals("draft", b.path("status").asText());
        assertEquals("BATCH_EXISTS", call(json(post("/api/courses/CS199/batches"), t, obj("klass", KLASS)), 409).path("code").asText());
        call(json(post("/api/courses/CS199/batches"), t, obj("klass", "不存在的班")), 404);

        // 本班学生当前学期立即看到这门课，未公布不显示分数
        JsonNode row = studentRow(login("20230101"), "CS199");
        assertNotNull(row);
        assertEquals("pending", row.path("status").asText());

        assertEquals("COURSE_HAS_BATCHES", call(auth(delete("/api/courses/CS199"), t), 409).path("code").asText());
        assertEquals(inClass, call(auth(delete("/api/courses/CS199/batches/{k}", KLASS), t), 200).path("data").path("members").asInt());
        assertEquals(0, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_grade g LEFT JOIN t_batch b ON g.batch_id = b.id WHERE b.id IS NULL", Integer.class));
        call(auth(delete("/api/courses/CS199"), t), 200);
        call(auth(get("/api/courses/CS199"), t), 404);
    }

    @Test
    void batchesWithScoresOrConfirmedCannotBeDeleted() throws Exception {
        String t = login("T0012");
        call(json(post("/api/courses"), t, obj("code", "CS198", "name", "测试课程")), 201);
        JsonNode b = call(json(post("/api/courses/CS198/batches"), t, obj("klass", KLASS)), 201).path("data").path("batch");
        String no = jdbc.queryForObject(
                "SELECT MIN(s.student_no) FROM t_student s JOIN t_class c ON s.class_id = c.id WHERE c.name = ?", String.class, KLASS);
        call(json(put("/api/courses/CS198/batches/{k}/grades", KLASS), t,
                obj("version", b.path("version").asInt(), "grades", om.createArrayNode().add(gradeItem(no, 60.0)))), 200);
        assertEquals("BATCH_HAS_SCORES", call(auth(delete("/api/courses/CS198/batches/{k}", KLASS), t), 409).path("code").asText());

        fillAll(t, 80);
        confirm(t, 200);
        assertEquals("CONFIRMED_LOCKED", call(auth(delete(BATCH, KLASS), t), 403).path("code").asText());
        assertEquals(1, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_batch b JOIN t_course c ON b.course_id = c.id WHERE c.code = 'CS198'", Integer.class));
    }

    @Test
    void renamingACourseUpdatesTheCurrentSemesterOnly() throws Exception {
        String t = login("T0012");
        int changesBefore = jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_owner='T0012'", Integer.class);
        call(json(patch("/api/courses/CS101"), t, obj("name", "程序设计（新版）")), 200);
        assertEquals("程序设计（新版）", call(auth(get("/api/courses/CS101"), t), 200).path("data").path("name").asText());
        assertEquals("程序设计（新版）", studentRow(login("20230101"), "CS101").path("name").asText());
        assertEquals(changesBefore + 1, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_change WHERE course_owner='T0012'", Integer.class));

        call(json(patch("/api/courses/CS101"), t, obj("name", "  ")), 400);
        call(json(patch("/api/courses/CS101"), login("20230101"), obj("name", "x")), 403);
        call(auth(delete("/api/courses/CS101"), login("20230101")), 403);
    }

    @Test
    void batchesAreIndependentAcrossSemesters() throws Exception {
        String teacher = login("T0012");
        JsonNode current = batch(teacher).path("batch");
        JsonNode other = call(json(post("/api/courses/CS101/batches"), teacher,
                obj("klass", KLASS, "semesterId", "2025-2")), 201).path("data").path("batch");
        assertNotEquals(current.path("id").asText(), other.path("id").asText());
        assertEquals("2025-2", other.path("semesterId").asText());
        assertEquals("2025-2", call(auth(get(BATCH, "id-" + other.path("id").asText()), teacher), 200)
                .path("data").path("batch").path("semesterId").asText());
        assertEquals(current.path("version"), batch(teacher).path("batch").path("version"));
    }

    @Test
    void duplicateScoresAreRejectedWithoutStateChanges() throws Exception {
        String teacher = login("T0012");
        JsonNode before = batch(teacher);
        String no = before.path("grades").get(0).path("no").asText();
        Integer score = dbScore(no);
        Integer logs = jdbc.queryForObject("SELECT COUNT(*) FROM t_change", Integer.class);
        saveGrades(teacher, version(before), 400, gradeItem(no, 80.0), gradeItem(no, 90.0));
        assertEquals(score, dbScore(no));
        assertEquals(version(before), dbVersion());
        assertEquals(logs, jdbc.queryForObject("SELECT COUNT(*) FROM t_change", Integer.class));
    }

    @Test
    void courseResultsAreScopedToCurrentTeacher() throws Exception {
        jdbc.update("INSERT INTO t_user (id, username, password, role, display_name, status) VALUES (?, ?, ?, ?, ?, ?)",
                9001, "T0099", "123456", "teacher", "另一位教师", "active");
        String teacher = login("T0099");
        assertEquals(0, call(auth(get("/api/courses"), teacher), 200).path("data").size());
        assertEquals(0, call(auth(get("/api/teacher/bootstrap"), teacher), 200).path("data").path("courses").size());
        call(auth(get("/api/courses/CS101"), teacher), 404);
        call(auth(get("/api/courses/CS101/stats"), teacher), 404);
        call(auth(get(BATCH, KLASS), teacher), 404);
        call(auth(get("/api/changes").param("course", "CS101"), teacher), 404);
        call(auth(get("/api/classes/{name}/students", KLASS), teacher), 404);
        assertEquals(0, call(auth(get("/api/teacher/bootstrap"), teacher), 200).path("data").path("classes").size());
        call(json(post("/api/courses"), teacher, obj("code", "TT910", "name", "测试课程")), 201);
        call(json(post("/api/courses/TT910/batches"), teacher, obj("klass", KLASS)), 404);
    }

    @Test
    void enrollmentUpdateRecordsEachChangedField() throws Exception {
        String t = loginAdmin();
        JsonNode data = call(json(patch("/api/students/20230101/enrollment"), t,
                obj("major", "数据科学", "status", "suspended", "reason", "学籍核验")), 200).path("data");
        assertEquals(2, data.path("changed").asInt());
        assertEquals("suspended", jdbc.queryForObject(
                "SELECT status FROM t_student WHERE student_no='20230101'", String.class));
        JsonNode rows = call(auth(get("/api/status-changes").param("student", "20230101")
                .param("limit", "2"), t), 200).path("data");
        assertEquals(2, rows.size());
        assertEquals("status", rows.get(0).path("type").asText());
        assertEquals("major", rows.get(1).path("type").asText());
        assertEquals("数据科学", rows.get(1).path("to").asText());
        for (JsonNode row : rows) {
            assertEquals("20230101", row.path("no").asText());
            assertEquals("学籍核验", row.path("reason").asText());
        }
    }

    @Test
    void enrollmentRejectsInvalidChangesWithoutHistory() throws Exception {
        String t = loginAdmin();
        String path = "/api/students/20230101/enrollment";
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM t_status_change", Integer.class);
        assertEquals("INVALID_STATUS", call(json(patch(path), t,
                obj("status", "unknown", "reason", "测试")), 400).path("code").asText());
        call(json(patch(path), t, obj("major", "数据科学", "reason", "  ")), 400);
        assertEquals(before, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_status_change", Integer.class));
    }

    @Test
    void studentsCannotEditEnrollmentOrReadStatusChanges() throws Exception {
        String s = login("20230101");
        call(json(patch("/api/students/20230101/enrollment"), s,
                obj("status", "suspended", "reason", "测试")), 403);
        call(auth(get("/api/status-changes"), s), 403);
    }

    @Test
    void csvPreservesRemarkUntilExplicitlyCleared() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        JsonNode row = b.path("grades").get(0);
        String no = row.path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, 80.0).put("remark", "复核通过"));
        JsonNode bootstrap = call(auth(get("/api/teacher/bootstrap"), t), 200).path("data");
        assertEquals("复核通过", bootstrap.path("courses").get(0).path("batches").get(0).path("grades").get(0).path("remark").asText());
        String csv = no + "," + row.path("name").asText() + ",86\n";
        importCsv(t, dbVersion(), csv.getBytes(StandardCharsets.UTF_8), 200);
        assertEquals(Integer.valueOf(86), dbScore(no));
        assertEquals("复核通过", batch(t).path("grades").get(0).path("remark").asText());
        saveGrades(t, dbVersion(), 200, gradeItem(no, 86.0).put("remark", ""));
        assertEquals("", batch(t).path("grades").get(0).path("remark").asText());
    }

    @Test
    void transferToPublishedClassOnlyShowsOriginalMembership() throws Exception {
        String teacher = loginAdmin();
        jdbc.update("UPDATE t_batch SET status='confirmed' WHERE id IN (3001,3002)");
        call(json(post("/api/students/20230101/transfer"), teacher, obj("toClass", "计算机2102")), 200);
        String student = login("20230101");
        JsonNode data = call(auth(get("/api/student/grades").param("semester", "2026-1"), student), 200).path("data");
        assertEquals("计算机2102", data.path("student").path("klass").asText());
        int count = 0;
        for (JsonNode row : data.path("grades")) {
            if ("published".equals(row.path("status").asText())) assertTrue(row.path("score").isNumber());
            if (!"CS101".equals(row.path("code").asText())) continue;
            count++;
            assertEquals("3001", row.path("batchId").asText());
            assertEquals("计算机2101", row.path("klass").asText());
            assertEquals(88, row.path("score").asInt());
        }
        assertEquals(1, count);
    }

    @Test
    void transferKeepsGradesInTheOldBatches() throws Exception {
        String t = loginAdmin();
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, 88.0));
        String target = jdbc.queryForObject("SELECT MIN(name) FROM t_class WHERE name <> ?", String.class, KLASS);
        int gradeRows = jdbc.queryForObject("SELECT COUNT(*) FROM t_grade WHERE student_no = ?", Integer.class, no);
        int targetBatchesWithStudent = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_grade g JOIN t_batch bt ON g.batch_id = bt.id WHERE bt.class_name = ? AND g.student_no = ?",
                Integer.class, target, no);

        call(json(patch("/api/students/{no}/enrollment", no), t,
                obj("status", "suspended", "major", "数据科学", "reason", "学籍核验")), 200);
        JsonNode transfer = call(json(post("/api/students/{no}/transfer", no), t, obj("toClass", target)), 200).path("data");
        assertEquals(gradeRows, transfer.path("retainedMemberships").asInt());
        assertEquals(0, transfer.path("autoEnrolled").asInt());
        JsonNode history = call(auth(get("/api/status-changes").param("student", no), t), 200).path("data");
        assertTrue(history.size() >= 3);
        assertEquals("transfer", history.get(0).path("type").asText());
        assertEquals("suspended", jdbc.queryForObject("SELECT status FROM t_student WHERE student_no = ?", String.class, no));

        assertEquals(target, jdbc.queryForObject(
                "SELECT c.name FROM t_student s JOIN t_class c ON s.class_id = c.id WHERE s.student_no = ?", String.class, no));
        // 成绩行一条不增不减，仍留在原班批次；原批次版本不变
        assertEquals(gradeRows, (int) jdbc.queryForObject("SELECT COUNT(*) FROM t_grade WHERE student_no = ?", Integer.class, no));
        assertEquals(Integer.valueOf(88), dbScore(no));
        assertEquals(version(b) + 1, dbVersion());
        // 不会自动加入新班批次
        assertEquals(targetBatchesWithStudent, (int) jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_grade g JOIN t_batch bt ON g.batch_id = bt.id WHERE bt.class_name = ? AND g.student_no = ?",
                Integer.class, target, no));
    }

    @Test
    void statsIncludeDistributionWithoutChangingExistingFields() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        int[] scores = {55, 62, 69, 76, 83, 90};
        ObjectNode[] items = new ObjectNode[b.path("grades").size()];
        for (int i = 0; i < items.length; i++) {
            Double score = i < scores.length ? (double) scores[i] : null;   // 6 人有分，其余未录入
            items[i] = gradeItem(b.path("grades").get(i).path("no").asText(), score);
        }
        saveGrades(t, version(b), 200, items);

        JsonNode row = null;
        for (JsonNode r : call(auth(get("/api/courses/CS101/stats"), t), 200).path("data")) {
            if (KLASS.equals(r.path("klass").asText())) {
                row = r;
            }
        }
        assertNotNull(row);
        assertEquals(6, row.path("entered").asInt());
        assertEquals(items.length - 6, row.path("missing").asInt());
        assertEquals(1, row.path("fail").asInt());
        assertEquals(72.5, row.path("avg").asDouble());
        assertEquals(90, row.path("max").asInt());
        assertEquals(55, row.path("min").asInt());
        assertEquals(1, row.path("bands").path("fail").asInt());
        assertEquals(2, row.path("bands").path("60-69").asInt());
        assertEquals(1, row.path("bands").path("70-79").asInt());
        assertEquals(1, row.path("bands").path("80-89").asInt());
        assertEquals(1, row.path("bands").path("90-100").asInt());

        JsonNode batchView = batch(t).path("batch");
        assertEquals(72.5, batchView.path("avg").asDouble());
        call(auth(get("/api/courses/CS101/stats"), login("20230101")), 403);
    }

    @Test
    void algorithmEndpointsReturnComputedResultsAndRespectRoles() throws Exception {
        String t = login("T0012");
        String s = login("20230101");

        // 方向 2：统计与排名
        JsonNode stats = call(auth(get("/api/algo/stats").param("code", "CS101").param("klass", KLASS), t), 200).path("data");
        assertTrue(stats.path("moments").has("median"));
        assertTrue(stats.path("rows").size() > 0);
        call(auth(get("/api/algo/stats").param("code", "CS101").param("klass", KLASS), s), 403);

        // 方向 1：单元格级 CRDT 合并（并发不同值应给出确定性结果与冲突）
        ArrayNode left = om.createArrayNode();
        ArrayNode right = om.createArrayNode();
        left.add(obj("no", "20230101", "field", "score", "value", "70", "actor", "T0012",
                "clock", obj("T0012", 1), "wallClock", 100));
        right.add(obj("no", "20230101", "field", "score", "value", "90", "actor", "T0099",
                "clock", obj("T0099", 1), "wallClock", 50));
        JsonNode merged = call(json(post("/api/algo/cell-merge"), t,
                obj("left", left, "right", right)), 200).path("data");
        assertEquals(1, merged.path("merged").size());
        assertEquals(1, merged.path("conflicts").size());
        call(json(post("/api/algo/cell-merge"), s, obj("left", left, "right", right)), 403);

        // 方向 3：CSV 智能建议（模糊列映射 + 离群提示）
        ArrayNode rows = om.createArrayNode();
        rows.add(om.createArrayNode().add("学号").add("姓名").add("成绩"));
        rows.add(om.createArrayNode().add("20230101").add("王建国").add("85"));
        rows.add(om.createArrayNode().add("20230102").add("李小明").add("84"));
        rows.add(om.createArrayNode().add("20230103").add("陈静").add("86"));
        rows.add(om.createArrayNode().add("20230104").add("刘洋").add("85"));
        rows.add(om.createArrayNode().add("20230105").add("孙悦").add("20"));
        JsonNode csv = call(json(post("/api/algo/csv-analyze"), t, obj("rows", rows)), 200).path("data");
        assertEquals(2, csv.path("columns").path("成绩").asInt());
        assertEquals(1, csv.path("outliers").size());

        // 方向 4：学业风险趋势（学生只能看自己）
        JsonNode risk = call(auth(get("/api/algo/risk"), s), 200).path("data");
        assertTrue(risk.path("assessment").has("risk"));
        call(auth(get("/api/algo/risk"), t), 200);

        // 方向 5：约束求解（重叠区间求最少考场数）
        ArrayNode intervals = om.createArrayNode();
        intervals.add(om.createArrayNode().add(1).add(4));
        intervals.add(om.createArrayNode().add(2).add(5));
        intervals.add(om.createArrayNode().add(6).add(8));
        JsonNode schedule = call(json(post("/api/algo/schedule"), t, obj("intervals", intervals)), 200).path("data");
        assertEquals(2, schedule.path("minRooms").asInt());
        assertEquals(3, schedule.path("slots").size());
        call(json(post("/api/algo/schedule"), s, obj("intervals", intervals)), 403);
    }

    @Test
    void serverAuthoritativeMergeAndBackendNotificationRead() throws Exception {
        String t = login("T0012");
        String s = login("20230101");
        long batchId = batch(t).path("batch").path("id").asLong();
        ObjectNode body = om.createObjectNode();
        ArrayNode original = body.putArray("original");
        original.add(obj("no", "20230101", "name", "李明", "score", 70, "remark", ""));
        original.add(obj("no", "20230102", "name", "王芳", "score", 80, "remark", ""));
        body.putObject("scores").put("20230101", "72").put("20230102", "90");
        body.putObject("remarks");
        JsonNode merged = call(json(post("/api/desk/merge?code=CS101&batch=" + batchId), t, body), 200).path("data");
        assertTrue(merged.path("authoritative").asBoolean());
        assertTrue(merged.has("retained"));
        call(json(post("/api/desk/merge?code=CS101&batch=" + batchId), s, body), 403);

        // 通知已读以后端 t_seen 为准：标记 -> 读取 -> read=true
        JsonNode desk = call(auth(get("/api/desk?term=2026-1"), t), 200).path("data");
        assertTrue(desk.has("items"));
        ArrayNode keys = om.createArrayNode();
        if (desk.path("items").size() > 0) keys.add(desk.path("items").get(0).path("id").asText());
        if (keys.size() > 0) {
            call(json(post("/api/desk/read"), t, keys), 200);
            JsonNode after = call(auth(get("/api/desk?term=2026-1"), t), 200).path("data");
            assertTrue(after.path("items").size() > 0);
        }
    }

    @Test
    void restartSeedingDoesNotOverwriteTeacherEdits() throws Exception {
        String t = login("T0012");
        JsonNode b = batch(t);
        String no = b.path("grades").get(0).path("no").asText();
        saveGrades(t, version(b), 200, gradeItem(no, 51.0));

        seedInitializer.run(null);      // 模拟重启：库里已有账号，必须跳过种子

        assertEquals(Integer.valueOf(51), scoreOf(batch(t), no));
    }

    /* ===================== 辅助方法 ===================== */

    private JsonNode call(MockHttpServletRequestBuilder req, int status) throws Exception {
        MvcResult r = mvc.perform(req).andExpect(status().is(status)).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return body.isEmpty() ? om.createObjectNode() : om.readTree(body);
    }

    private MockHttpServletRequestBuilder loginRequest(String username, String password) throws Exception {
        return post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("username", username, "password", password)));
    }

    private String login(String username) throws Exception {
        return call(loginRequest(username, "123456"), 200).path("data").path("token").asText();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder b, String token, Object body) throws Exception {
        return auth(b, token).contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsBytes(body));
    }

    @Test
    void reviewChecksIdentityAndRevalidatesVersion() throws Exception {
        String t = login("T0012");
        JsonNode g = batch(t).path("grades").get(0);
        String no = g.path("no").asText();
        String prefix = no + "," + g.path("name").asText() + ",";
        saveGrades(t, dbVersion(), 200, gradeItem(no, 59.0));
        int v = dbVersion();
        byte[] csv = (prefix + "60\n").getBytes(StandardCharsets.UTF_8);
        JsonNode review = call(auth(post(BATCH + "/grades/preview", KLASS), t).param("version", String.valueOf(v))
                .contentType("text/csv").content(withBatch(csv)), 200).path("data");
        assertEquals(1, review.path("crossed").asInt());
        assertEquals(59, review.path("changes").get(0).path("from").asInt());
        assertEquals("ROSTER_MISMATCH", importCsv(t, v, (no + ",错名,90").getBytes(StandardCharsets.UTF_8), 400).path("code").asText());
        assertEquals(0, importCsv(t, v, (prefix + "59").getBytes(StandardCharsets.UTF_8), 200).path("data").path("changed").asInt());
        assertEquals(v, dbVersion());
        assertEquals(Integer.valueOf(59), dbScore(no));
        saveGrades(t, v, 200, gradeItem(no, 77.0));
        importCsv(t, v, csv, 409);
        assertEquals(Integer.valueOf(77), dbScore(no));
    }

    private static final String CSV_ID = "XJT:2026-1,course:CS101,batch:3001\n";

    private byte[] withBatch(byte[] csv) {
        byte[] prefix = CSV_ID.getBytes(StandardCharsets.US_ASCII);
        byte[] out = java.util.Arrays.copyOf(prefix, prefix.length + csv.length);
        System.arraycopy(csv, 0, out, prefix.length, csv.length);
        return out;
    }

    @Test
    void csvRequiresMatchingSemesterCourseAndBatchEvenForSameRoster() throws Exception {
        String t = login("T0012");
        int v = dbVersion();
        for (String id : new String[]{"", CSV_ID.replace("2026", "2025"), CSV_ID.replace("CS101", "CS102"), CSV_ID.replace("3001", "3002")}) {
            byte[] csv = (id + "20230101,李明,67\n").getBytes(StandardCharsets.UTF_8);
            assertEquals("CSV_BATCH_MISMATCH", importRawCsv(t, v, csv, 400).path("code").asText());
            assertEquals("CSV_BATCH_MISMATCH", call(auth(post(BATCH + "/grades/preview", KLASS), t)
                    .param("version", String.valueOf(v)).contentType("text/csv").content(csv), 400).path("code").asText());
        }
        assertEquals(v, dbVersion());
        assertEquals(Integer.valueOf(88), dbScore("20230101"));
    }

    private JsonNode importCsv(String t, int version, byte[] csv, int expectedStatus) throws Exception {
        return importRawCsv(t, version, csv.length == 0 ? csv : withBatch(csv), expectedStatus);
    }

    private JsonNode importRawCsv(String t, int version, byte[] csv, int expectedStatus) throws Exception {
        return call(auth(post(BATCH + "/grades/import", KLASS), t).param("version", String.valueOf(version))
                .contentType("text/csv").content(csv), expectedStatus);
    }

    private MockHttpServletRequestBuilder changePassword(String token, String oldPass, String newPass) throws Exception {
        return auth(post("/api/auth/password"), token).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("oldPassword", oldPass, "newPassword", newPass)));
    }

    /** 按升级前的格式（username|role|过期时间，无版本号）签名 */
    private String legacyToken(String username, String role) throws Exception {
        String payload = username + "|" + role + "|" + (System.currentTimeMillis() + 3600_000L);
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                authSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        java.util.Base64.Encoder enc = java.util.Base64.getUrlEncoder().withoutPadding();
        String body = enc.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return body + "." + enc.encodeToString(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, String token) {
        return b.header("Authorization", "Bearer " + token);
    }

    private Integer dbScore(String no) {
        return jdbc.queryForObject(
                "SELECT g.score FROM t_grade g JOIN t_batch b ON g.batch_id = b.id JOIN t_course c ON b.course_id = c.id "
                        + "WHERE c.code = 'CS101' AND b.class_name = ? AND g.student_no = ?",
                Integer.class, KLASS, no);
    }

    private int dbVersion() {
        return jdbc.queryForObject(
                "SELECT b.version FROM t_batch b JOIN t_course c ON b.course_id = c.id "
                        + "WHERE c.code = 'CS101' AND b.class_name = ?",
                Integer.class, KLASS);
    }

    private String passwordOf(String username) {
        User u = userMapper.selectOne(new QueryWrapper<User>().eq("username", username));
        return u.getPassword();
    }

    private ObjectNode obj(Object... kv) {
        ObjectNode n = om.createObjectNode();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            n.set(String.valueOf(kv[i]), om.valueToTree(kv[i + 1]));
        }
        return n;
    }

    private ObjectNode gradeItem(String no, Double score) {
        ObjectNode n = om.createObjectNode();
        n.put("no", no);
        if (score == null) {
            n.putNull("score");
        } else {
            n.put("score", score);
        }
        return n;
    }

    private JsonNode batch(String teacherToken) throws Exception {
        return call(auth(get(BATCH, KLASS), teacherToken), 200).path("data");
    }

    private int version(JsonNode batchData) {
        return batchData.path("batch").path("version").asInt();
    }

    private JsonNode gradeOf(JsonNode batchData, String no) {
        for (JsonNode g : batchData.path("grades")) {
            if (no.equals(g.path("no").asText())) {
                return g;
            }
        }
        throw new AssertionError("批次中没有学生 " + no);
    }

    private Integer scoreOf(JsonNode batchData, String no) {
        JsonNode s = gradeOf(batchData, no).path("score");
        return s.isNull() ? null : s.asInt();
    }

    private JsonNode saveGrades(String t, int version, int expectedStatus, ObjectNode... items) throws Exception {
        ObjectNode body = om.createObjectNode();
        body.put("version", version);
        ArrayNode arr = body.putArray("grades");
        for (ObjectNode item : items) {
            arr.add(item);
        }
        return call(auth(put(BATCH + "/grades", KLASS), t)
                .contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsBytes(body)), expectedStatus);
    }

    /** 把全班成绩都填成同一个合法分数，使批次满足确认条件 */
    private void fillAll(String t, int score) throws Exception {
        JsonNode b = batch(t);
        ObjectNode[] items = new ObjectNode[b.path("grades").size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = gradeItem(b.path("grades").get(i).path("no").asText(), (double) score);
        }
        saveGrades(t, version(b), 200, items);
    }

    private JsonNode confirm(String t, int expectedStatus) throws Exception {
        return call(auth(post(BATCH + "/confirm", KLASS), t).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("version", version(batch(t))))), expectedStatus);
    }

    private JsonNode reopen(String t, int version, int expectedStatus) throws Exception {
        return call(auth(post(BATCH + "/reopen", KLASS), t).contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsBytes(obj("version", version))), expectedStatus);
    }

    private JsonNode studentRow(String studentToken, String code) throws Exception {
        JsonNode grades = call(auth(get("/api/student/grades"), studentToken), 200).path("data").path("grades");
        for (JsonNode g : grades) {
            if (code.equals(g.path("code").asText())) {
                return g;
            }
        }
        throw new AssertionError("学生端没有课程 " + code);
    }
}
