package com.mayday.frameset.config;

import java.util.Set;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全局异常兜底处理器单元测试：验证 ConstraintViolationException 映射为 400 Bad Request。
 */
class GlobalExceptionHandlerTest {

    @Test
    void mapsConstraintViolationToBadRequestProblemDetail() {
        var handler = new GlobalExceptionHandler();
        var problem = handler.handleConstraintViolation(new ConstraintViolationException("invalid", Set.of()));
        assertThat(problem.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
        assertThat(problem.getDetail()).isEqualTo("请求参数校验失败");
    }
}
