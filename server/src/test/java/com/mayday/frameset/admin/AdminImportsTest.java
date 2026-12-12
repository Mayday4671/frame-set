package com.mayday.frameset.admin;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.media.MediaStorage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AdminImportsTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void replayReportsZeroNewCasesAndPreservesOriginalCount(int previousCount) {
        var batches = mock(ImportBatchMapper.class);
        var cases = mock(AdminCaseMapper.class);
        var dictionaries = mock(AdminDictionaries.class);
        var imports = new AdminImports(batches, mock(PromptCaseMapper.class), mock(PromptMediaMapper.class),
                mock(PromptCaseTagMapper.class), mock(ModelDictMapper.class), mock(AdminDictionaryMapper.class),
                cases, mock(MediaStorage.class), dictionaries);
        var item = new ImportManifest.Item("id", "title", "https://example.com/item", null,
                new ImportManifest.Rights(null, null), "portrait", null, null, List.of(),
                new ImportManifest.Prompt("prompt", "en", null),
                List.of(new ImportManifest.Image(null, "https://example.com/image.png", 32, 24, "alt", null)), false);
        var manifest = new ImportManifest(1, new ImportManifest.Source("source", "Source"), List.of(item));
        var input = new ImportFiles.Batch(manifest, Map.of(), "fingerprint");
        var original = new AdminImports.Batch(7L, "Source", 1, previousCount, true, "admin", LocalDateTime.now());
        when(batches.lockByFingerprint("fingerprint")).thenReturn(original);

        var result = imports.save(input, "retry");

        var json = new ObjectMapper().findAndRegisterModules().valueToTree(result);
        assertThat(json.required("id").asLong()).isEqualTo(7L);
        assertThat(json.required("importedCases").asInt()).isZero();
        assertThat(json.required("previousImportedCases").asInt()).isEqualTo(previousCount);
        verify(batches).insertIgnore("fingerprint", "source", "Source", 1, "retry");
        verify(batches).lockByFingerprint("fingerprint");
        verifyNoMoreInteractions(batches);
        verifyNoInteractions(cases, dictionaries);
    }
}
