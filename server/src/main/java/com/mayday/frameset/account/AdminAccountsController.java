package com.mayday.frameset.account;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import com.mayday.frameset.admin.AdminPage;

/**
 * 管理后台普通用户管理接口，支持按状态/登录方式/关键词分页查看及启停账号。
 */
@RestController
@RequestMapping("/api/admin/users")
class AdminAccountsController {
    private final AccountMapper mapper;

    AdminAccountsController(AccountMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 分页查询前台注册用户列表及其登录方式和收藏数。
     */
    @GetMapping
    @Transactional(readOnly = true)
    AdminPage<AccountMapper.UserRow> list(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int pageSize,
                                         @RequestParam(required = false) Boolean enabled,
                                         @RequestParam(required = false) @Pattern(regexp = "PASSWORD|GOOGLE") String login,
                                         @RequestParam(defaultValue = "") @Size(max = 200) String q) {
        if (page < 1 || pageSize < 1 || pageSize > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String search = q.strip();
        long total = mapper.countUsers(enabled, login, search);
        int current = AdminPage.clamp(page, pageSize, total);
        if (total == 0) return new AdminPage<>(List.of(), current, pageSize, 0);
        return new AdminPage<>(mapper.listUsers(enabled, login, search, pageSize, AdminPage.offset(current, pageSize)),
                current, pageSize, total);
    }

    /**
     * 启用或停用指定普通用户；停用会同步递增 {@code session_version} 使现有会话立即失效，但保留其收藏数据。
     */
    @PutMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setEnabled(@PathVariable long id, @Valid @RequestBody Status status) {
        if (mapper.findById(id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        mapper.setEnabled(id, status.enabled());
    }

    /** 管理员设置的账号启用状态。 */
    record Status(@NotNull Boolean enabled) {}
}
