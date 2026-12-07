package com.xuejitai.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一响应壳：{ code, message, data }。
 * HTTP 状态码表达语义，code 表达细分原因（见 docs/api-contract.md 1.2）。
 */
public class ApiResponse {

    private String code;
    private String message;
    private Object data;

    public ApiResponse() {
    }

    public ApiResponse(String code, String message, Object data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static ApiResponse ok(Object data) {
        return new ApiResponse("OK", "success", data);
    }

    public static ApiResponse ok(String message, Object data) {
        return new ApiResponse("OK", message, data);
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Object getData() {
        return data;
    }

    public void setData(Object data) {
        this.data = data;
    }

    /** 构造有序 Map 的小工具，避免到处 new LinkedHashMap */
    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
