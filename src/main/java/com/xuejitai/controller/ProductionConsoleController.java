package com.xuejitai.controller;

import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 生产环境屏蔽随 JAR 打包的联调页面。 */
@Profile("prod")
@RestController
public class ProductionConsoleController {

    @GetMapping("/console.html")
    public ResponseEntity<Void> console() {
        return ResponseEntity.notFound().build();
    }
}
