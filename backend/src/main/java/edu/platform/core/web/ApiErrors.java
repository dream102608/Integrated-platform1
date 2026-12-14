package edu.platform.core.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
class ApiErrors {
    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ApiResult<Void>> business(ResponseStatusException error) {
        return failure(error.getStatusCode().value(), error.getReason());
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
