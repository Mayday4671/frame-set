package com.mayday.frameset.admin;

import java.security.Principal;
import java.util.List;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
class AdminController {

    private final AdminMapper admins;

    AdminController(AdminMapper admins) {
        this.admins = admins;
    }

    @GetMapping("/auth/csrf")
    Token csrf(CsrfToken csrf) {
        return new Token(csrf.getHeaderName(), csrf.getToken());
    }

    @GetMapping("/auth/me")
    Identity me(Principal principal) {
        return new Identity(principal.getName());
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
