package studio.frameset.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import studio.frameset.admin.AdminPage;

@RestController
@RequestMapping("/api/admin/users")
class AdminAccountsController {
    private final AccountMapper mapper;

    AdminAccountsController(AccountMapper mapper) {
        this.mapper = mapper;
    }

    @GetMapping
    @Transactional(readOnly = true)
    AdminPage<AccountMapper.UserRow> list(@RequestParam(defaultValue = "1") int page,
                                         @RequestParam(defaultValue = "10") int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        long total = mapper.countUsers();
        int current = AdminPage.clamp(page, pageSize, total);
        return new AdminPage<>(mapper.listUsers(pageSize, AdminPage.offset(current, pageSize)), current, pageSize, total);
    }

    @PutMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setEnabled(@PathVariable long id, @Valid @RequestBody Status status) {
        if (mapper.findById(id) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        mapper.setEnabled(id, status.enabled());
    }

    record Status(@NotNull Boolean enabled) {}
}
