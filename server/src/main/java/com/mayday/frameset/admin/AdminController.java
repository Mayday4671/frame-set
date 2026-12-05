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

@RestController
@RequestMapping("/api/admin")
class AdminController {

    private final AdminMapper admins;
    private final AdminTokens tokens;

    AdminController(AdminMapper admins, AdminTokens tokens) {
        this.admins = admins;
        this.tokens = tokens;
    }

    @GetMapping("/auth/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    @GetMapping("/auth/me")
    Identity me(Principal principal) {
        return new Identity(principal.getName());
    }

    @PostMapping("/auth/refresh")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void refresh(HttpServletRequest request, HttpServletResponse response) {
        if (!tokens.refresh(request, response)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        tokens.logout(request, response);
    }

    @GetMapping("/overview")
    AdminMapper.Counts overview() {
        return admins.countCases();
    }

    @GetMapping("/overview/trend")
    List<AdminMapper.ImportDay> trend() {
        return admins.importTrend();
    }

    record Token(String headerName, String token) {
    }

    record Identity(String username) {
    }
}
