package com.mayday.frameset.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/dictionaries")
class AdminDictionaryController {
    private final AdminDictionaries dictionaries;

    AdminDictionaryController(AdminDictionaries dictionaries) {
        this.dictionaries = dictionaries;
    }

    @GetMapping
    AdminDictionaries.Index list() {
        return dictionaries.list();
    }

    @PostMapping("/{section}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void create(@PathVariable String section, @RequestBody @Valid AdminDictionaries.Create input) {
        dictionaries.create(section, input);
    }

    @PutMapping("/{section}/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable String section, @PathVariable @Size(max = 80) String key,
              @RequestBody @Valid AdminDictionaries.Edit input) {
        dictionaries.edit(section, key, input);
    }

    @PutMapping("/{section}/{key}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setEnabled(@PathVariable String section, @PathVariable @Size(max = 80) String key,
                    @RequestBody @Valid AdminDictionaries.Status input) {
        dictionaries.setEnabled(section, key, input);
    }
}
