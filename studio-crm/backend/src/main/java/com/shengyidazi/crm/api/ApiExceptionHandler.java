package com.shengyidazi.crm.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<?> api(ApiException e, HttpServletRequest r) {
        var builder=ResponseEntity.status(e.status);
        if(e.details.containsKey("retryAfterSeconds"))builder.header("Retry-After",e.details.get("retryAfterSeconds").toString());
        return builder.body(Map.of("code", e.code, "message", e.getMessage(),
                "details", e.details, "requestId", String.valueOf(r.getAttribute("requestId"))));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.HttpMediaTypeNotSupportedException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<?> bad(Exception e, HttpServletRequest r) { return api(ApiException.invalid("请求字段、类型或格式不正确"), r); }
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    ResponseEntity<?> upload(Exception e,HttpServletRequest r) {
        return api(new ApiException(413,"PAYLOAD_TOO_LARGE","单文件最多4 MiB，上传请求最多5 MiB；录音最多2 MiB"),r);
    }
    @ExceptionHandler(org.springframework.web.multipart.MultipartException.class)
    ResponseEntity<?> multipart(Exception e,HttpServletRequest r) {return api(ApiException.invalid("文件上传格式不正确，请重新选择"),r);}
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> database(DataAccessException e, HttpServletRequest r) {
        return api(new ApiException(503, "DATABASE_UNAVAILABLE", "数据库暂不可用，未确认保存，请稍后重试"), r);
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception e, HttpServletRequest r) {
        return api(new ApiException(500, "INTERNAL_ERROR", "服务处理失败，请凭请求标识排查"), r);
    }
}
