package com.mayday.frameset.admin;

import java.security.Principal;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * 后台鉴权辅助接口与工作台总览统计接口。
 */
@RestController
@RequestMapping("/api/admin")
class AdminController {

    private final AdminMapper admins;
    private final AdminTokens tokens;

    AdminController(AdminMapper admins, AdminTokens tokens) {
        this.admins = admins;
        this.tokens = tokens;
    }

    /**
     * 下发后台 CSRF 令牌及请求头名称。
     */
    @GetMapping("/auth/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    /**
     * 返回当前已认证管理员用户名。
     */
    @GetMapping("/auth/me")
    Identity me(Principal principal) {
        return new Identity(principal.getName());
    }

    /**
     * 使用 Refresh Token Cookie 无感换发新的 Access/Refresh Cookie。
     */
    @PostMapping("/auth/refresh")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void refresh(HttpServletRequest request, HttpServletResponse response) {
        if (!tokens.refresh(request, response)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    /**
     * 吊销当前后台授权记录并清除认证 Cookie。
     */
    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        tokens.logout(request, response);
    }

    /**
     * 获取工作台核心计数指标（案例总数、纯提示词数、各状态数及待处理反馈数）。
     */
    @GetMapping("/overview")
    AdminMapper.Counts overview() {
        return admins.countCases();
    }

    /**
     * 获取近 30 天每日素材导入趋势数据。
     */
    @GetMapping("/overview/trend")
    List<AdminMapper.ImportDay> trend() {
        return admins.importTrend();
    }

    /** 后台写请求所需的 CSRF 请求头与令牌。 */
    record Token(String headerName, String token) {
    }

    /** 当前管理员的登录标识。 */
    record Identity(String username) {
    }
}
