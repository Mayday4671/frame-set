package com.mayday.frameset.config;

import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局控制器异常兜底处理器。
 * <p>确保参数约束校验失败（{@link ConstraintViolationException}）统一以 RFC 7807
 * {@code 400 Bad Request} 返回，而非被默认容器异常处理为 HTTP 500。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 将方法级 Bean Validation 违例映射为标准的 400 ProblemDetail 响应。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException exception) {
        String detail = exception.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .filter(message -> message != null && !message.isBlank())
                .distinct()
                .collect(Collectors.joining("；"));
        var problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                detail.isBlank() ? "请求参数校验失败" : detail);
        problem.setTitle("Bad Request");
        return problem;
    }
}
