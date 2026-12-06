package com.mayday.frameset.reference;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@Validated
@RestController
@RequestMapping("/api/admin/references/dictionary/{library}/{group}")
class AdminReferenceDictionaryController {
    private static final String CONDITION = " WHERE library = :library AND group_key = :facetGroup AND value_key = :facetKey";
    private final NamedParameterJdbcTemplate db;

    AdminReferenceDictionaryController(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    @GetMapping
    List<Option> list(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group) {
        checkGroup(library, group);
        return db.query("""
                SELECT f.value_key AS `key`, f.label AS name, f.sort_order, f.enabled, f.content_sensitive,
                       CASE WHEN f.group_key = 'source'
                            THEN (SELECT COUNT(*) FROM reference_item r WHERE r.library = f.library AND r.source_key = f.value_key)
                            ELSE (SELECT COUNT(*) FROM reference_item_facet t WHERE t.facet_id = f.id)
                       END AS case_count
                FROM reference_facet f WHERE f.library = :library AND f.group_key = :facetGroup
                ORDER BY f.sort_order, f.label, f.value_key
                """, Map.of("library", library, "facetGroup", group), new DataClassRowMapper<>(Option.class));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    void create(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
                @RequestBody @Valid Create input) {
        checkGroup(library, group);
        try {
            db.update("""
                    INSERT INTO reference_facet (library, group_key, value_key, label, sort_order, content_sensitive)
                    VALUES (:library, :facetGroup, :facetKey, :name, :sortOrder, :sensitive)
                    """, fields(library, group, input.key(), input.name(), input.sortOrder(), input.contentSensitive()));
        } catch (DuplicateKeyException error) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该编码已存在");
        }
    }

    @PutMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
              @PathVariable @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key, @RequestBody @Valid Edit input) {
        checkGroup(library, group);
        var params = fields(library, group, key, input.name(), input.sortOrder(), input.contentSensitive());
        ensureExists(db.update("UPDATE reference_facet SET label = :name, sort_order = :sortOrder, content_sensitive = :sensitive" + CONDITION,
                params), params);
    }

    @PutMapping("/{key}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeStatus(@PathVariable @Pattern(regexp = ReferenceManifest.LIBRARY) String library, @PathVariable String group,
                      @PathVariable @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key, @RequestBody @Valid Status input) {
        checkGroup(library, group);
        var params = Map.of("library", library, "facetGroup", group, "facetKey", key, "enabled", input.enabled());
        ensureExists(db.update("UPDATE reference_facet SET enabled = :enabled" + CONDITION, params), params);
    }

    private static Map<String, ?> fields(String library, String group, String key, String name, int sortOrder, boolean sensitive) {
        return Map.of("library", library, "facetGroup", group, "facetKey", key, "name", name.strip(),
                "sortOrder", sortOrder, "sensitive", sensitive);
    }

    private void ensureExists(int matched, Map<String, ?> params) {
        if (matched == 0 && db.queryForList("SELECT id FROM reference_facet" + CONDITION, params, Long.class).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "参考字典项不存在");
        }
    }

    private static void checkGroup(String library, String group) {
        if (!ReferenceManifest.GROUPS.get(library).contains(group) && !(library.equals("costume") && group.equals("source"))) {
            throw References.invalid("该图库没有对应字典组");
        }
    }

    record Option(String key, String name, int sortOrder, long caseCount, boolean enabled, boolean contentSensitive) {}
    record Create(@NotBlank @Size(max = 80) @Pattern(regexp = ReferenceManifest.KEY) String key,
                  @NotBlank @Size(max = 100) String name, @Min(0) @Max(9999) int sortOrder, boolean contentSensitive) {}
    record Edit(@NotBlank @Size(max = 100) String name, @Min(0) @Max(9999) int sortOrder, boolean contentSensitive) {}
    record Status(@NotNull Boolean enabled) {}
}
