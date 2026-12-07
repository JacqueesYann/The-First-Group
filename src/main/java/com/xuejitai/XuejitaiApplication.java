package com.xuejitai;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 学绩台后端启动类。
 *
 * 分层：Controller（收发）→ Service（判定）→ Mapper（存取）→ Entity（表结构）。
 * 依赖方向单向，Controller 不直接调 Mapper。
 */
@SpringBootApplication
@MapperScan("com.xuejitai.mapper")
public class XuejitaiApplication {

    public static void main(String[] args) {
        SpringApplication.run(XuejitaiApplication.class, args);
    }
}
