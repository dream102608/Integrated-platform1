package edu.platform.core.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiResult<Void>> business(ResponseStatusException error) {
        return failure(error.getStatusCode().value(), error.getReason());
    }

    // 并发提交时唯一约束是最终裁决，重复数据并不意味着数据库宕机。
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ApiResult<Void>> duplicate() {
        return failure(409, "记录已存在，请检查重复数据");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiResult<Void>> tooLarge() {
        return failure(413, "上传文件不能超过 10 MB");
    }

    @ExceptionHandler({DataAccessException.class, CannotCreateTransactionException.class})
    ResponseEntity<ApiResult<Void>> database(Exception error) {
        log.error("Database operation failed: {}", error.getClass().getSimpleName());
        return failure(503, "数据库暂不可用，请联系管理员");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResult<Void>> invalidInput() {
        return failure(400, "请求参数格式错误");
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    ResponseEntity<ApiResult<Void>> missing(NoHandlerFoundException error) {
        // 关闭业务模块后没有控制器注册，仍通过统一响应告知调用方，不能返回框架错误页。
        String path = error.getRequestURL();
        if (path.startsWith("/api/practice/") || path.startsWith("/api/course/")) {
            return failure(404, "业务模块未启用或接口不存在");
        }
        return failure(404, "接口不存在");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiResult<Void>> unexpected(Exception error) {
        if (error instanceof ErrorResponse response) {
            int code = response.getStatusCode().value();
            return failure(code, switch (code) {
                case 404 -> "接口不存在";
                case 405 -> "请求方法不支持";
                case 415 -> "请使用 application/json 提交";
                default -> "请求参数缺失或不符合要求";
            });
        }
        log.error("Request failed: {}", error.getClass().getSimpleName());
        return failure(500, "服务内部错误");
    }

    private ResponseEntity<ApiResult<Void>> failure(int code, String message) {
        return ResponseEntity.status(code).body(new ApiResult<>(code, message, null));
    }
}
