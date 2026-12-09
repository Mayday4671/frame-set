package com.mayday.frameset.admin;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * X 帖子自动拟题工具回归测试：验证异常场景词清洗后为空串时不抛下标越界异常。
 */
class XPostTitleTest {

    @Test
    void doesNotCrashWhenCleanedSettingBecomesEmpty() {
        String title = XPostTitle.suggest("", "人像摄影，靠在的蓬松，暖光", "author");
        assertThat(title).isEqualTo("暖调人像摄影");
    }
}
