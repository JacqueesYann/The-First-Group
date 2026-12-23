package com.xuejitai.controller;

import com.xuejitai.common.*;
import com.xuejitai.config.AuthContext;
import com.xuejitai.service.BatchService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static com.xuejitai.common.ApiResponse.map;

@RestController
@RequestMapping("/api/desk")
public class DeskController {
    private final JdbcTemplate db;
    private final BatchService batches;
    public DeskController(JdbcTemplate db, BatchService batches) {
        this.db = db;
        this.batches = batches;
    }

    @GetMapping
    public ApiResponse desk(@RequestParam(defaultValue="") String term) {
        String user = AuthContext.username();
        boolean student = "student".equals(AuthContext.role());
        if (!student) Guards.teacher();
        List<Map<String,Object>> items = new ArrayList<>(), distributions = new ArrayList<>();
        Set<String> read = new HashSet<>(db.queryForList(
            "select event_key from t_seen where account=?", String.class, user));
        String sql = "select b.id,b.version,b.semester_id,b.class_name,c.code,c.name,b.status,"
            + " count(g.id) n,count(g.score) entered,"
            + " sum(case when g.score<60 then 1 else 0 end) s0,"
            + " sum(case when g.score between 60 and 69 then 1 else 0 end) s1,"
            + " sum(case when g.score between 70 and 79 then 1 else 0 end) s2,"
            + " sum(case when g.score between 80 and 89 then 1 else 0 end) s3,"
            + " sum(case when g.score>=90 then 1 else 0 end) s4"
            + " from t_batch b join t_course c on c.id=b.course_id left join t_grade g on g.batch_id=b.id where "
            + (student ? "g.student_no=? and b.status='confirmed'" : "c.teacher_no=? and b.semester_id=?")
            + " group by b.id,b.version,b.semester_id,b.class_name,c.code,c.name,b.status order by b.id desc";
        for (Map<String,Object> row : db.queryForList(sql, student ? new Object[]{user} : new Object[]{user,term})) {
            int n = number(row,"n"), entered = number(row,"entered");
            String code = row.get("code").toString(), klass = row.get("class_name").toString();
            String title = code + " × " + klass;
            if (!student && "confirmed".equals(row.get("status"))) {
                double[] values = new double[5];
                if (entered > 0) {
                    for (int i=0;i<5;i++) values[i]=Math.round(number(row,"s"+i)*1000.0/entered)/10.0;
                    distributions.add(map("name",title,"values",values));
                }
                continue;
            }
            String key = "batch-"+row.get("id")+"-"+row.get("version");
            String focus = n==0 ? "members" : "grades";
            String action = n==0 ? "加成员" : entered<n ? "去录入" : "去核对";
            items.add(map("id",key,"read",read.contains(key),"title",title,"courseName",row.get("name"),
                "course",code,"klass",klass,"focus",focus,"action",action,"accent","accent-primary",
                "text",student ? "成绩已公布" : n==0 ? "请添加课程成员" : n>entered ? "还有 "+(n-entered)+" 人未录入" : "录入完成，待核对公布",
                "page",student ? "my-grades" : "workspace","params",student ? map("semester",row.get("semester_id"),"course",code)
                    : map("course",code,"klass",klass,"focus",focus)));
        }
        return ApiResponse.ok(map("items",items,"distributions",distributions));
    }

    private int number(Map<String,Object> row,String key) {
        return ((Number)row.get(key)).intValue();
    }

    @PostMapping("/compare")
    @Transactional(readOnly=true)
    public ApiResponse compare(@RequestParam String code, @RequestParam long batch,
                               @RequestBody List<Map<String,Object>> original) {
        Guards.teacher();
        Map<String,Object> detail = batches.detail(code,"id-"+batch);
        Map<Object,Map<?,?>> latest = new HashMap<>();
        for (Object item : (List<?>)detail.get("grades")) {
            Map<?,?> row = (Map<?,?>)item;
            latest.put(row.get("no"),row);
        }
        List<Object> changed = new ArrayList<>();
        for (Map<String,Object> row : original) {
            Map<?,?> current=latest.get(row.get("no"));
            if (current==null || !Objects.equals(current.get("score"),row.get("score"))
                    || !Objects.equals(Objects.toString(current.get("remark"),""),Objects.toString(row.get("remark"),""))
                    || !Objects.equals(current.get("name"),row.get("name"))) changed.add(row.get("no"));
        }
        detail.put("changed",changed);
        return ApiResponse.ok(detail);
    }

    /**
     * 服务端权威合并决策：以 base/local/server 三方比较产出 retained 与 decisions，
     * 前端只做交互预览；最终保存仍走版本号条件更新与审计。
     */
    @PostMapping("/merge")
    @Transactional(readOnly = true)
    public ApiResponse merge(@RequestParam String code, @RequestParam long batch,
                             @RequestBody Map<String, Object> body) {
        Guards.teacher();
        Map<String, Object> detail = batches.detail(code, "id-" + batch);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> original = body.get("original") instanceof List
                ? (List<Map<String, Object>>) body.get("original") : new ArrayList<Map<String, Object>>();
        @SuppressWarnings("unchecked")
        Map<String, String> localScores = body.get("scores") instanceof Map
                ? (Map<String, String>) body.get("scores") : new HashMap<String, String>();
        @SuppressWarnings("unchecked")
        Map<String, String> localRemarks = body.get("remarks") instanceof Map
                ? (Map<String, String>) body.get("remarks") : new HashMap<String, String>();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> latest = (List<Map<String, Object>>) detail.get("grades");
        Map<String, Object> view = (Map<String, Object>) detail.get("batch");
        boolean locked = "confirmed".equals(String.valueOf(view.get("status")));

        com.xuejitai.algo.ThreeWayMerge.Result merged =
                com.xuejitai.algo.ThreeWayMerge.reconcile(original, localScores, localRemarks, latest, locked);
        return ApiResponse.ok(map(
                "view", view, "grades", latest,
                "retained", merged.retained, "retainedRemarks", merged.retainedRemarks,
                "decisions", merged.decisions, "autoMerged", merged.autoMerged,
                "conflicts", merged.conflicts, "authoritative", true));
    }

    @PostMapping("/read")
    @Transactional
    public ApiResponse read(@RequestBody List<String> keys) {
        if (keys.size()>500) throw ApiException.badRequest("请分批标记");
        for (String key: keys) {
            if (key==null || !key.matches("batch-[0-9]+-[0-9]+")) throw ApiException.badRequest("通知编号无效");
            db.update("insert into t_seen(account,event_key) values(?,?) on duplicate key update event_key=values(event_key)",
                AuthContext.username(),key);
        }
        return ApiResponse.ok(map("count",keys.size()));
    }
}
