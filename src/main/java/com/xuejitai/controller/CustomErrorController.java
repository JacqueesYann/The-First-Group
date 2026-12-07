package com.xuejitai.controller;

import com.xuejitai.common.ApiResponse;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;

/**
 * 替换 Spring 默认的 Whitelabel 错误页。
 * - /api/** 一律返回 JSON，和正常接口同一个响应壳；
 * - 其他路径返回一个极简提示页，指向调试首页，避免用户盯着 Whitelabel 发懵。
 */
@RestController
public class CustomErrorController implements ErrorController {

    @RequestMapping("/error")
    public ResponseEntity<?> handle(HttpServletRequest request) {
        Object statusAttr = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        Object uriAttr = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        int status = statusAttr instanceof Integer ? (Integer) statusAttr : 404;
        String uri = uriAttr == null ? "" : String.valueOf(uriAttr);

        if (uri.startsWith("/api")) {
            String code = status == 404 ? "NOT_FOUND" : (status == 401 ? "UNAUTHORIZED" : "ERROR");
            String message = status == 404
                    ? "接口不存在：" + uri
                    : "请求失败（HTTP " + status + "）";
            return ResponseEntity.status(status)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ApiResponse(code, message, null));
        }

        String html = "<!doctype html><meta charset=\"utf-8\"><title>学绩台后端</title>"
                + "<div style=\"font:15px/1.8 -apple-system,Segoe UI,Microsoft YaHei,sans-serif;"
                + "max-width:620px;margin:80px auto;padding:32px;border-radius:14px;"
                + "box-shadow:0 6px 24px rgba(31,42,84,.08);color:#1e2433\">"
                + "<h1 style=\"font-size:20px;margin:0 0 10px\">这个地址没有页面（HTTP " + status + "）</h1>"
                + "<p style=\"color:#4a5163;margin:0 0 14px\">后端只提供 <code>/api/*</code> 接口，没有业务前端页面。</p>"
                + "<p style=\"margin:0\"><a href=\"/\" style=\"color:#3d68e0\">→ 打开接口调试台</a></p>"
                + "</div>";
        return ResponseEntity.status(status).contentType(MediaType.TEXT_HTML).body(html);
    }
}
