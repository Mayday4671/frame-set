package com.mayday.frameset.admin;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.media.MediaStorage;
import com.mayday.frameset.studio.StudioDriveSync;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AdminImportsTest {
    @Test
    void reimportAppendsOnlyMissingPostPhotosOnce() {
        var mapper = mock(AdminCaseMapper.class);
        var imports = mock(AdminImports.class);
        var cases = new AdminCases(mock(PromptCaseMapper.class), mock(PromptMediaMapper.class),
                mock(AdminFeedbackMapper.class), mapper, imports, mock(AdminDictionaries.class), mock(StudioDriveSync.class));
        var images = new ArrayList<ImportManifest.Image>();
        var stored = new ArrayList<AdminCases.StoredImage>();
        for (int i = 1; i <= 10; i++) {
            String url = "https://pbs.twimg.com/media/" + i + ".jpg";
            images.add(new ImportManifest.Image(null, url, 900, 1200, "配图", null));
            stored.add(new AdminCases.StoredImage(i, null, null, url, 900, 1200, "配图", null, null, null, false));
        }
        var item = new ImportManifest.Item("123456789", "组图", "https://x.com/author/status/123456789", null,
                new ImportManifest.Rights(null, null), "portrait", null, null, List.of(),
                new ImportManifest.Prompt("组图", "zh", null), images, false);
        var manifest = new ImportManifest(1, new ImportManifest.Source("x", "X"), List.of(item));
        var input = new ImportFiles.Batch(manifest, Map.of(), "fingerprint");
        doThrow(new DuplicateKeyException("重复帖子")).when(mapper).insertNewCase(
                any(), any(), anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        when(mapper.lockManualCase("x-post-123456789", "x", "x-post:123456789", false))
                .thenReturn(new AdminCases.SavedCase(7L, "PUBLISHED"));
        when(mapper.findStoredImages(7L)).thenReturn(stored.subList(0, 8)).thenReturn(stored);

        cases.createAndPublishXPost(input, "admin");
        cases.createAndPublishXPost(input, "admin");
        verify(imports).appendImages(7L, input, images.subList(8, 10), 8);
        verifyNoMoreInteractions(imports);
    }

    @Test
    void keepsAllValidPostPhotosInOrder() {
        var post = new ObjectMapper().createObjectNode().put("id", "123456789").put("text", "组图");
        post.putObject("author").put("screen_name", "author");
        var photos = post.putObject("media").putArray("photos");
        for (int i = 1; i <= 12; i++) {
            photos.addObject().put("url", "https://pbs.twimg.com/media/photo" + i + ".jpg");
        }
        photos.addObject().put("url", "https://pbs.twimg.com/media/photo1.jpg");
        photos.addObject().put("url", "https://example.com/media/other.jpg");

        var images = XPostPreview.parse(post, "123456789").images();
        assertThat(images).hasSize(12);
        for (int i = 0; i < images.size(); i++) {
            assertThat(images.get(i)).isEqualTo("https://pbs.twimg.com/media/photo" + (i + 1) + ".jpg");
        }
    }

    @Test
    void acceptsLargeImageSetsOnImportAndEdit() {
        var images = new ArrayList<ImportManifest.Image>();
        var edits = new ArrayList<AdminCases.ImageEdit>();
        for (int i = 1; i <= 37; i++) {
            String url = "https://example.com/" + i + ".jpg";
            images.add(new ImportManifest.Image(null, url, 900, 1200, "配图", null));
            edits.add(new AdminCases.ImageEdit(i, "配图", null, url, 900, 1200));
        }
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validateValue(ImportManifest.Item.class, "images", images)).isEmpty();
            assertThat(validator.validateValue(AdminCases.Edit.class, "images", edits)).isEmpty();
        }
    }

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
