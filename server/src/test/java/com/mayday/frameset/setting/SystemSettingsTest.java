package com.mayday.frameset.setting;

import java.util.List;
import java.util.Map;

import com.mayday.frameset.entity.SystemSettingEntity;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 全局系统配置服务单元测试：验证默认值、类型边界校验、原子 Upsert 及写后缓存失效。
 */
class SystemSettingsTest {

    @Test
    void returnsDevFriendlyDefaultsWhenTableIsEmpty() {
        var mapper = mock(SystemSettingMapper.class);
        when(mapper.selectList(null)).thenReturn(List.of());
        var settings = new SystemSettings(mapper);

        assertThat(settings.adminLoginCaptchaEnabled()).isFalse();
        assertThat(settings.userLoginCaptchaEnabled()).isFalse();
        assertThat(settings.rateLimitEnabled()).isTrue();
        assertThat(settings.feedbackEnabled()).isTrue();
        assertThat(settings.promptOptimizeEnabled()).isFalse();
        assertThat(settings.publicSettings().promptOptimizeEnabled()).isFalse();
    }

    @Test
    void masksSecretsInAdminViewAndRequiresApiKeyToEnablePromptOptimize() {
        var mapper = mock(SystemSettingMapper.class);
        var enabled = new SystemSettingEntity();
        enabled.setSettingKey(SystemSettings.KEY_PROMPT_OPTIMIZE_ENABLED);
        enabled.setSettingGroup("ai");
        enabled.setValueType("BOOLEAN");
        enabled.setSettingValue("true");

        var apiKey = new SystemSettingEntity();
        apiKey.setSettingKey(SystemSettings.KEY_PROMPT_OPTIMIZE_API_KEY);
        apiKey.setSettingGroup("ai");
        apiKey.setValueType("SECRET");
        apiKey.setSettingValue("sk-proj-1234567890abcdef");

        when(mapper.selectList(null)).thenReturn(List.of(enabled, apiKey));
        var settings = new SystemSettings(mapper);

        assertThat(settings.promptOptimizeEnabled()).isTrue();
        assertThat(settings.publicSettings().promptOptimizeEnabled()).isTrue();
        assertThat(settings.promptOptimizeConfig().apiKey()).isEqualTo("sk-proj-1234567890abcdef");

        var aiGroup = settings.listGroups().stream().filter(g -> g.key().equals("ai")).findFirst().orElseThrow();
        var keyItem = aiGroup.items().stream()
                .filter(i -> i.key().equals(SystemSettings.KEY_PROMPT_OPTIMIZE_API_KEY))
                .findFirst().orElseThrow();
        assertThat(keyItem.value()).isEqualTo("sk-p••••••••cdef");
        assertThat(keyItem.value()).doesNotContain("1234567890");
    }

    @Test
    void rejectsNonHttpsPromptOptimizeEndpoint() {
        var mapper = mock(SystemSettingMapper.class);
        var settings = new SystemSettings(mapper);

        assertThatThrownBy(() -> settings.update(Map.of(
                SystemSettings.KEY_PROMPT_OPTIMIZE_ENDPOINT, "http://127.0.0.1:8080/v1"), "admin"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void acceptsOpenRouterEndpointAndStripsInvisibleWhitespace() {
        var mapper = mock(SystemSettingMapper.class);
        when(mapper.selectList(null)).thenReturn(List.of());
        when(mapper.upsertSetting(any(SystemSettingEntity.class))).thenReturn(1);
        var settings = new SystemSettings(mapper);

        var groups = settings.update(Map.of(
                SystemSettings.KEY_PROMPT_OPTIMIZE_PROVIDER, "openrouter",
                SystemSettings.KEY_PROMPT_OPTIMIZE_ENDPOINT, "\u200B\u200E\u00A0 https://openrouter.ai/api/v1 \uFEFF\u2060",
                SystemSettings.KEY_PROMPT_OPTIMIZE_MODEL, "meta/muse-ember-1.1:free",
                SystemSettings.KEY_PROMPT_OPTIMIZE_API_KEY, "sk-or-v1-1234567890abcdef"
        ), "admin");

        assertThat(groups).isNotEmpty();
    }

    @Test
    void validatesTypeAndRejectsUnknownOrInvalidValues() {
        var mapper = mock(SystemSettingMapper.class);
        var settings = new SystemSettings(mapper);

        assertThatThrownBy(() -> settings.update(Map.of("unknown.key", "true"), "admin"))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> settings.update(Map.of(SystemSettings.KEY_LOGIN_CAPTCHA_ADMIN, "not-a-bool"), "admin"))
                .isInstanceOf(ResponseStatusException.class);

        var intDef = new SystemSettings.SettingDefinition(
                "test.limit", "security", "测试阈值", "", SystemSettings.ValueType.INTEGER, "10", false, 1, 100, List.of());
        assertThat(SystemSettings.validateValue(intDef, "42")).isEqualTo("42");
        assertThatThrownBy(() -> SystemSettings.validateValue(intDef, "101"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void updateUsesAtomicUpsertAndInvalidatesCachedSettings() {
        var mapper = mock(SystemSettingMapper.class);
        var saved = new SystemSettingEntity();
        saved.setSettingKey(SystemSettings.KEY_LOGIN_CAPTCHA_ADMIN);
        saved.setSettingGroup("security");
        saved.setValueType("BOOLEAN");
        saved.setSettingValue("true");

        when(mapper.selectList(null))
                .thenReturn(List.of())
                .thenReturn(List.of(saved))
                .thenReturn(List.of(saved));
        when(mapper.upsertSetting(any(SystemSettingEntity.class))).thenReturn(1);

        var settings = new SystemSettings(mapper);
        assertThat(settings.adminLoginCaptchaEnabled()).isFalse();

        var groups = settings.update(Map.of(SystemSettings.KEY_LOGIN_CAPTCHA_ADMIN, "true"), "admin");
        verify(mapper).upsertSetting(any(SystemSettingEntity.class));
        assertThat(groups).isNotEmpty();
        assertThat(settings.adminLoginCaptchaEnabled()).isTrue();
    }
}
