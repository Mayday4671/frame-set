package com.mayday.frameset.security;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 服务端拼图滑块验证码单元测试：验证生成、容差对齐、防重放与异常耗时拦截。
 */
class SliderCaptchaServiceTest {

    private final SliderCaptchaService service = new SliderCaptchaService();

    @Test
    void verifyAndConsumeSingleUseTicket() {
        var challenge = service.createChallenge();
        assertThat(challenge.token()).isNotBlank();
        assertThat(challenge.backgroundImage()).startsWith("data:image/png;base64,");
        assertThat(challenge.pieceImage()).startsWith("data:image/png;base64,");

        Integer target = service.targetOffsetForTest(challenge.token());
        assertThat(target).isNotNull();

        String ticket = service.verify(challenge.token(), target + 3, 450);
        assertThat(ticket).isNotBlank();

        // 同一 challenge 不可二次校验
        assertThatThrownBy(() -> service.verify(challenge.token(), target, 450))
                .isInstanceOf(ResponseStatusException.class);

        // ticket 仅允许消费一次
        assertThat(service.consumeTicket(ticket)).isTrue();
        assertThat(service.consumeTicket(ticket)).isFalse();
    }

    @Test
    void rejectsWrongOffsetAndInvalidatesChallenge() {
        var challenge = service.createChallenge();
        int target = service.targetOffsetForTest(challenge.token());
        int wrong = target > 150 ? 20 : 240;

        assertThatThrownBy(() -> service.verify(challenge.token(), wrong, 500))
                .isInstanceOf(ResponseStatusException.class);

        // 失败一次后原挑战立即失效，无法继续枚举
        assertThat(service.targetOffsetForTest(challenge.token())).isNull();
    }

    @Test
    void rejectsInhumanDragDuration() {
        var challenge = service.createChallenge();
        int target = service.targetOffsetForTest(challenge.token());

        assertThatThrownBy(() -> service.verify(challenge.token(), target, 40))
                .isInstanceOf(ResponseStatusException.class);
    }
}
