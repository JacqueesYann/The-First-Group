package com.xuejitai.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;

/**
 * 种子数据只在「空库」时导入一次。
 * <p>
 * 过去由 spring.sql.init 每次启动执行 data-h2.sql，其中的 MERGE ... KEY(id) 会把教师改过的成绩、
 * 已确认的批次、学生改过的口令全部写回初始值。现在改为：t_user 里没有任何账号才导入，
 * 之后重启不再碰业务数据。想回到初始种子：删除 data/ 目录再启动。
 * <p>
 * MySQL profile 由 db/mysql 脚本手工初始化，这里不参与。
 */
@Component
@Profile("!mysql & !prod")
public class SeedInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SeedInitializer.class);

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;

    public SeedInitializer(DataSource dataSource, JdbcTemplate jdbcTemplate) {
        this.dataSource = dataSource;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        Integer users = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM t_user", Integer.class);
        if (users != null && users > 0) {
            log.info("检测到已有数据（{} 个账号），跳过种子导入", users);
            return;
        }
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator();
        // Windows 默认按 GBK 读脚本会把中文种子写成乱码，必须显式 UTF-8
        populator.addScript(new ClassPathResource("data-h2.sql"));
        populator.setSqlScriptEncoding(StandardCharsets.UTF_8.name());
        populator.execute(dataSource);
        log.info("空库，已导入种子数据 data-h2.sql");
    }
}
