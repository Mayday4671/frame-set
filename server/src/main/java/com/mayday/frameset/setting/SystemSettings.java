package com.mayday.frameset.setting;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.mayday.frameset.entity.SystemSettingEntity;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * 全局系统配置管理服务。
 * <p>集中维护系统配置项的元数据（分组、类型、默认值、取值范围、可见性）与数据库持久值，
 * 提供线程安全的内存快照缓存，在后台更新后即时生效，供安全校验、限流及前台公开开关读取。</p>
 */
@Service
public class SystemSettings {

    /** 后台管理员登录滑块验证开关 */
    public static final String KEY_LOGIN_CAPTCHA_ADMIN = "security.login_captcha_admin";
    /** 前台用户登录与注册滑块验证开关 */
    public static final String KEY_LOGIN_CAPTCHA_USER = "security.login_captcha_user";
    /** 全局接口防刷与登录限流开关 */
    public static final String KEY_RATE_LIMIT_ENABLED = "security.rate_limit_enabled";
    /** 前台匿名问题反馈开关 */
    public static final String KEY_FEEDBACK_ENABLED = "security.feedback_enabled";

    private static final List<GroupMeta> GROUPS = List.of(
            new GroupMeta("security", "安全与访问控制", "控制登录滑块人机验证、接口限流及公开提交开关，保存后立即全局生效。")
    );

    private static final List<SettingDefinition> DEFINITIONS = List.of(
            SettingDefinition.bool(
                    KEY_LOGIN_CAPTCHA_ADMIN, "security",
                    "后台登录滑块验证",
                    "开启后，管理后台登录页需完成拼图滑块校验后方可提交账号密码（开发阶段可关闭，上线前建议开启）。",
                    false, true),
            SettingDefinition.bool(
                    KEY_LOGIN_CAPTCHA_USER, "security",
                    "前台用户登录/注册滑块验证",
                    "开启后，前台用户通过邮箱密码登录或注册时需先完成滑块人机校验（开发阶段可关闭，上线前建议开启）。",
                    false, true),
            SettingDefinition.bool(
                    KEY_RATE_LIMIT_ENABLED, "security",
                    "接口限流与防爆破保护",
                    "对登录、注册、匿名反馈及 AI 代理接口启用按 IP 的速率限制，防范密码爆破与恶意刷库。",
                    true, false),
            SettingDefinition.bool(
                    KEY_FEEDBACK_ENABLED, "security",
                    "允许前台匿名提交问题反馈",
                    "关闭后将暂时禁止匿名访客提交作品问题反馈，用于应急防刷或维护期间止损。",
                    true, true)
    );

    private static final Map<String, SettingDefinition> DEFINITION_BY_KEY = DEFINITIONS.stream()
            .collect(Collectors.toMap(SettingDefinition::key, Function.identity(), (a, b) -> a, LinkedHashMap::new));

    /** 内存快照过期时间（30 秒），保障多实例部署下的最终一致性 */
    static final long CACHE_TTL_MS = 30_000L;

    private final SystemSettingMapper mapper;
    private volatile CachedSnapshot cache;

    public SystemSettings(SystemSettingMapper mapper) {
        this.mapper = mapper;
    }

    /** 是否启用后台管理员登录滑块验证 */
    public boolean adminLoginCaptchaEnabled() {
        return getBoolean(KEY_LOGIN_CAPTCHA_ADMIN);
    }

    /** 是否启用前台用户登录/注册滑块验证 */
    public boolean userLoginCaptchaEnabled() {
        return getBoolean(KEY_LOGIN_CAPTCHA_USER);
    }

    /** 是否启用全局接口限流保护 */
    public boolean rateLimitEnabled() {
        return getBoolean(KEY_RATE_LIMIT_ENABLED);
    }

    /** 是否允许前台提交问题反馈 */
    public boolean feedbackEnabled() {
        return getBoolean(KEY_FEEDBACK_ENABLED);
    }

    /**
     * 读取布尔类型配置项当前值（未入库时回退到元数据默认值）。
     */
    public boolean getBoolean(String key) {
        return Boolean.parseBoolean(getString(key));
    }

    /**
     * 读取整数类型配置项当前值（解析失败或未入库时回退默认值）。
     */
    public int getInt(String key) {
        SettingDefinition def = DEFINITION_BY_KEY.get(key);
        if (def == null) throw new IllegalArgumentException("Unknown setting key: " + key);
        try {
            return Integer.parseInt(getString(key));
        } catch (NumberFormatException ignored) {
            return Integer.parseInt(def.defaultValue());
        }
    }

    /**
     * 读取字符串类型配置项当前值（优先取数据库持久化值，否则返回默认值）。
     */
    public String getString(String key) {
        SettingDefinition def = DEFINITION_BY_KEY.get(key);
        if (def == null) throw new IllegalArgumentException("Unknown setting key: " + key);
        var stored = snapshot().get(key);
        return stored == null || stored.getSettingValue() == null ? def.defaultValue() : stored.getSettingValue();
    }

    /**
     * 返回允许匿名公开读取的前台配置开关快照。
     */
    public PublicSettings publicSettings() {
        return new PublicSettings(
                adminLoginCaptchaEnabled(),
                userLoginCaptchaEnabled(),
                feedbackEnabled()
        );
    }

    /**
     * 按配置分组汇总返回全部系统配置定义及当前值，供后台全局配置页面动态渲染。
     */
    @Transactional(readOnly = true)
    public List<SettingGroupView> listGroups() {
        return buildGroupViews(snapshot());
    }

    /**
     * 批量校验并保存后台提交的配置变更。
     * <p>使用原子 Upsert 避免并发首插冲突；仅在事务正式提交后通过 {@code afterCommit} 失效共享缓存，
     * 返回视图从当前事务读取但不污染共享缓存，彻底杜绝回滚脏读与旧值回灌。</p>
     */
    @Transactional
    public List<SettingGroupView> update(Map<String, String> values, String username) {
        if (values == null || values.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供至少一项需要更新的配置");
        }
        if (values.size() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "单次最多更新 100 项配置");
        }
        LocalDateTime now = LocalDateTime.now();
        for (var entry : values.entrySet()) {
            SettingDefinition def = DEFINITION_BY_KEY.get(entry.getKey());
            if (def == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未知配置项：" + entry.getKey());
            }
            String normalized = validateValue(def, entry.getValue());
            var entity = new SystemSettingEntity();
            entity.setSettingKey(def.key());
            entity.setSettingGroup(def.group());
            entity.setValueType(def.valueType().name());
            entity.setSettingValue(normalized);
            entity.setUpdatedBy(username);
            entity.setUpdatedAt(now);
            mapper.upsertSetting(entity);
        }
        invalidateAfterCommit();
        return buildGroupViews(loadRowsFromDb());
    }

    /** 将配置行快照组装为按分组归类的展示视图 */
    private List<SettingGroupView> buildGroupViews(Map<String, SystemSettingEntity> stored) {
        var byGroup = new LinkedHashMap<String, List<SettingItemView>>();
        for (var group : GROUPS) {
            byGroup.put(group.key(), new ArrayList<>());
        }
        for (var def : DEFINITIONS) {
            var entity = stored.get(def.key());
            String value = entity == null || entity.getSettingValue() == null ? def.defaultValue() : entity.getSettingValue();
            byGroup.computeIfAbsent(def.group(), ignored -> new ArrayList<>())
                    .add(new SettingItemView(
                            def.key(),
                            def.group(),
                            def.label(),
                            def.description(),
                            def.valueType().name(),
                            value,
                            def.defaultValue(),
                            def.publicReadable(),
                            def.min(),
                            def.max(),
                            def.options(),
                            entity == null ? null : entity.getUpdatedBy(),
                            entity == null ? null : entity.getUpdatedAt()));
        }
        return GROUPS.stream()
                .map(group -> new SettingGroupView(group.key(), group.label(), group.description(),
                        List.copyOf(byGroup.getOrDefault(group.key(), List.of()))))
                .toList();
    }

    /** 在当前事务提交后再清空共享缓存；无活跃事务同步器（如单测）时立即清空 */
    private void invalidateAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cache = null;
                }
            });
        } else {
            cache = null;
        }
    }

    /** 直接从数据库读取最新配置行（不写入共享缓存） */
    private Map<String, SystemSettingEntity> loadRowsFromDb() {
        var loaded = new LinkedHashMap<String, SystemSettingEntity>();
        for (var row : mapper.selectList(null)) {
            loaded.put(row.getSettingKey(), row);
        }
        return Map.copyOf(loaded);
    }

    /**
     * 按配置定义的类型和边界约束校验并规范化配置值。
     */
    static String validateValue(SettingDefinition def, String raw) {
        if (raw == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "配置项不能为空：" + def.label());
        }
        String trimmed = raw.strip();
        return switch (def.valueType()) {
            case BOOLEAN -> {
                if (!"true".equalsIgnoreCase(trimmed) && !"false".equalsIgnoreCase(trimmed)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.label() + " 必须为布尔值");
                }
                yield Boolean.toString(Boolean.parseBoolean(trimmed));
            }
            case INTEGER -> {
                final int parsed;
                try {
                    parsed = Integer.parseInt(trimmed);
                } catch (NumberFormatException ex) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.label() + " 必须为整数");
                }
                if ((def.min() != null && parsed < def.min()) || (def.max() != null && parsed > def.max())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.label() + " 超出允许范围");
                }
                yield Integer.toString(parsed);
            }
            case SELECT -> {
                boolean allowed = def.options().stream().anyMatch(option -> option.value().equals(trimmed));
                if (!allowed) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.label() + " 的选项无效");
                }
                yield trimmed;
            }
            case STRING -> {
                if (trimmed.length() > 2000 || trimmed.chars().anyMatch(Character::isISOControl)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, def.label() + " 包含非法字符或超出长度限制");
                }
                yield trimmed;
            }
        };
    }

    /**
     * 懒加载并缓存数据库配置快照（带 30 秒 TTL 并在写事务提交后主动失效）。
     */
    private Map<String, SystemSettingEntity> snapshot() {
        long now = System.currentTimeMillis();
        var current = cache;
        if (current != null && now - current.loadedAtMillis() < CACHE_TTL_MS) {
            return current.rows();
        }
        synchronized (this) {
            current = cache;
            now = System.currentTimeMillis();
            if (current == null || now - current.loadedAtMillis() >= CACHE_TTL_MS) {
                current = new CachedSnapshot(loadRowsFromDb(), now);
                cache = current;
            }
            return current.rows();
        }
    }

    private record CachedSnapshot(Map<String, SystemSettingEntity> rows, long loadedAtMillis) {}

    /** 配置值类型枚举 */
    public enum ValueType {
        BOOLEAN, INTEGER, STRING, SELECT
    }

    /** 下拉枚举配置项选项 */
    public record SettingOption(String value, String label) {}

    /** 配置分组元信息 */
    public record GroupMeta(String key, String label, String description) {}

    /** 单条配置项元数据定义 */
    public record SettingDefinition(
            String key,
            String group,
            String label,
            String description,
            ValueType valueType,
            String defaultValue,
            boolean publicReadable,
            Integer min,
            Integer max,
            List<SettingOption> options) {

        static SettingDefinition bool(String key, String group, String label, String description,
                                      boolean defaultValue, boolean publicReadable) {
            return new SettingDefinition(key, group, label, description, ValueType.BOOLEAN,
                    Boolean.toString(defaultValue), publicReadable, null, null, List.of());
        }
    }

    /** 后台配置页单条配置视图（含元数据、当前值及审计字段） */
    public record SettingItemView(
            String key,
            String group,
            String label,
            String description,
            String valueType,
            String value,
            String defaultValue,
            boolean publicReadable,
            Integer min,
            Integer max,
            List<SettingOption> options,
            String updatedBy,
            LocalDateTime updatedAt) {}

    /** 后台配置页分组视图 */
    public record SettingGroupView(String key, String label, String description, List<SettingItemView> items) {}

    /** 前台公开可见的配置开关集合 */
    public record PublicSettings(boolean loginCaptchaAdmin, boolean loginCaptchaUser, boolean feedbackEnabled) {}
}
