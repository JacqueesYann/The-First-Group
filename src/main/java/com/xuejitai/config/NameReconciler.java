package com.xuejitai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 启动时校正成绩表里的学生姓名。
 * <p>
 * t_grade.student_name 是冗余字段。修复前学生改名不会同步到成绩表，已经产生的不一致在这里一次性校正。
 * 只更新姓名不一致的行，重复执行无副作用。
 */
@Component
@Profile("!prod")
@Order(Ordered.LOWEST_PRECEDENCE)
public class NameReconciler implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(NameReconciler.class);

    private final JdbcTemplate jdbcTemplate;

    public NameReconciler(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        int fixed = jdbcTemplate.update(
                "UPDATE t_grade g SET student_name = (SELECT s.name FROM t_student s WHERE s.student_no = g.student_no) "
                        + "WHERE EXISTS (SELECT 1 FROM t_student s WHERE s.student_no = g.student_no AND s.name <> g.student_name)");
        if (fixed > 0) {
            log.info("校正成绩表中不一致的学生姓名 {} 条", fixed);
        }
    }
}
