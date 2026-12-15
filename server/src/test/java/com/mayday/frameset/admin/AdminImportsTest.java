package com.mayday.frameset.admin;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.entity.ImportBatchEntity;
import com.mayday.frameset.entity.ModelDictEntity;
import com.mayday.frameset.entity.PromptCaseTagEntity;
import com.mayday.frameset.media.MediaStorage;
import com.mayday.frameset.studio.StudioDriveSync;
import jakarta.validation.Validation;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AdminImportsTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1000, 1001})
    void checksCaseBatchLimit(int count) throws Exception {
        var json = new ObjectMapper();
        var manifest = json.createObjectNode().put("version", 1);
        manifest.putObject("source").put("key", "source").put("name", "来源");
        var cases = manifest.putArray("cases");
        for (int i = 0; i < count; i++) {
            var item = cases.addObject().put("externalId", "case-" + i).put("title", "案例")
                    .put("sourceUrl", "https://example.com/" + i).put("category", "portrait");
            item.putObject("rights");
            item.putArray("tags");
            item.putObject("prompt").put("original", "提示词").put("language", "zh");
            item.putArray("images").addObject().put("url", "https://example.com/image.jpg")
                    .put("width", 32).put("height", 24).put("alt", "配图");
        }
        var file = new MockMultipartFile("manifest", json.writeValueAsBytes(manifest));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var files = new ImportFiles(json, factory.getValidator());
            if (count == 1000) {
                assertThat(files.read(file, List.of(), false).manifest().cases()).hasSize(count);
            } else {
                assertThatThrownBy(() -> files.read(file, List.of(), false))
                        .isInstanceOf(ResponseStatusException.class).hasMessageContaining("每批应包含 1–1000 条案例");
            }
        }
    }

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
    @ValueSource(booleans = {true, false})
    void appliesPublicationChoiceOnlyToNewCases(boolean publish) {
        // 单元测试不启动应用，手动初始化更新条件需要的实体字段映射。
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        TableInfoHelper.initTableInfo(assistant, ImportBatchEntity.class);
        TableInfoHelper.initTableInfo(assistant, PromptCaseTagEntity.class);
        var batches = mock(ImportBatchMapper.class);
        var cases = mock(AdminCaseMapper.class);
        var imports = new AdminImports(batches, mock(PromptMediaMapper.class),
                mock(PromptCaseTagMapper.class), mock(ModelDictMapper.class), mock(AdminDictionaryMapper.class),
                cases, mock(MediaStorage.class), mock(AdminDictionaries.class));
        var items = List.of("new", "existing").stream().map(id -> new ImportManifest.Item(id, "案例",
                "https://example.com/" + id, null, new ImportManifest.Rights(null, null), "portrait", null, null,
                List.of(), new ImportManifest.Prompt("提示词", "zh", null),
                List.of(new ImportManifest.Image(null, "https://example.com/image.png", 32, 24, "配图", null)), false)).toList();
        var manifest = new ImportManifest(1, new ImportManifest.Source("source", "来源"), items);
        when(batches.lockByFingerprint("batch")).thenReturn(
                new AdminImports.Batch(7L, "来源", 2, 0, false, "admin", LocalDateTime.now()));
        when(cases.lockImportedCase("source", "new")).thenReturn(new AdminImports.ImportedCase(11L, 7L));
        when(cases.lockImportedCase("source", "existing")).thenReturn(new AdminImports.ImportedCase(9L, 6L));

        var result = imports.save(new ImportFiles.Batch(manifest, Map.of(), "batch"), publish, "admin");

        assertThat(result.batch().importedCases()).isEqualTo(1);
        if (publish) {
            verify(cases).updateReviewStatus(List.of(11L), "PUBLISHED");
            verify(cases).insertReviewRecords(List.of(11L), "publish", null, "admin");
        } else {
            verify(cases, never()).updateReviewStatus(any(), any());
            verify(cases, never()).insertReviewRecords(any(), any(), any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void replayReportsZeroNewCasesAndPreservesOriginalCount(int previousCount) {
        var batches = mock(ImportBatchMapper.class);
        var cases = mock(AdminCaseMapper.class);
        var dictionaries = mock(AdminDictionaries.class);
        var imports = new AdminImports(batches, mock(PromptMediaMapper.class),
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

        var result = imports.save(input, true, "retry");

        var json = new ObjectMapper().findAndRegisterModules().valueToTree(result);
        assertThat(json.required("id").asLong()).isEqualTo(7L);
        assertThat(json.required("importedCases").asInt()).isZero();
        assertThat(json.required("previousImportedCases").asInt()).isEqualTo(previousCount);
        verify(batches).insertIgnore("fingerprint", "source", "Source", 1, "retry");
        verify(batches).lockByFingerprint("fingerprint");
        verifyNoMoreInteractions(batches);
        verifyNoInteractions(cases, dictionaries);
    }

    @Test
    void previewChecksDuplicatesWithSingleBatchQuery() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        TableInfoHelper.initTableInfo(assistant, ImportBatchEntity.class);
        var batches = mock(ImportBatchMapper.class);
        var cases = mock(AdminCaseMapper.class);
        var dictionaries = mock(AdminDictionaries.class);
        var imports = new AdminImports(batches, mock(PromptMediaMapper.class), mock(PromptCaseTagMapper.class),
                mock(ModelDictMapper.class), mock(AdminDictionaryMapper.class), cases, mock(MediaStorage.class), dictionaries);
        var items = List.of("a", "b", "c").stream().map(id -> new ImportManifest.Item(id, "案例 " + id,
                "https://example.com/" + id, null, new ImportManifest.Rights(null, null), "portrait", null, null,
                List.of(), new ImportManifest.Prompt("提示词", "zh", null),
                List.of(new ImportManifest.Image(null, "https://example.com/image.png", 32, 24, "配图", null)), false)).toList();
        var manifest = new ImportManifest(1, new ImportManifest.Source("source", "来源"), items);
        when(dictionaries.previewSourceName(manifest.source(), false)).thenReturn("来源");
        when(cases.findExistingExternalIds("source", List.of("a", "b", "c"))).thenReturn(List.of("b"));

        var preview = imports.preview(new ImportFiles.Batch(manifest, Map.of(), "fp"));

        assertThat(preview.cases()).extracting(AdminImports.PreviewItem::externalId, AdminImports.PreviewItem::duplicate)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("a", false),
                        org.assertj.core.groups.Tuple.tuple("b", true),
                        org.assertj.core.groups.Tuple.tuple("c", false));
        verify(cases, times(1)).findExistingExternalIds("source", List.of("a", "b", "c"));
    }

    @Test
    void saveDeduplicatesDictionaryRegistrationAndBatchesTags() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        TableInfoHelper.initTableInfo(assistant, ImportBatchEntity.class);
        TableInfoHelper.initTableInfo(assistant, ModelDictEntity.class);
        var batches = mock(ImportBatchMapper.class);
        var models = mock(ModelDictMapper.class);
        var dictMapper = mock(AdminDictionaryMapper.class);
        var cases = mock(AdminCaseMapper.class);
        var imports = new AdminImports(batches, mock(PromptMediaMapper.class), mock(PromptCaseTagMapper.class),
                models, dictMapper, cases, mock(MediaStorage.class), mock(AdminDictionaries.class));
        var sharedModel = new ImportManifest.Entry("gpt-image", "GPT Image");
        var sharedTags = List.of(new ImportManifest.Entry("portrait", "人像"), new ImportManifest.Entry("anime", "动漫"));
        var items = List.of("case-1", "case-2").stream().map(id -> new ImportManifest.Item(id, "案例",
                "https://example.com/" + id, null, new ImportManifest.Rights(null, null), "portrait", null, sharedModel,
                sharedTags, new ImportManifest.Prompt("提示词", "zh", null),
                List.of(new ImportManifest.Image(null, "https://example.com/image.png", 32, 24, "配图", null)), false)).toList();
        var manifest = new ImportManifest(1, new ImportManifest.Source("source", "来源"), items);
        var modelRow = new ModelDictEntity();
        modelRow.setId(42L);
        when(models.selectOne(any())).thenReturn(modelRow);
        when(batches.lockByFingerprint("batch")).thenReturn(
                new AdminImports.Batch(7L, "来源", 2, 0, false, "admin", LocalDateTime.now()));
        when(cases.lockImportedCase("source", "case-1")).thenReturn(new AdminImports.ImportedCase(101L, 7L));
        when(cases.lockImportedCase("source", "case-2")).thenReturn(new AdminImports.ImportedCase(102L, 7L));

        imports.save(new ImportFiles.Batch(manifest, Map.of(), "batch"), false, "admin");

        verify(dictMapper, times(1)).insertModelIgnore("gpt-image", "GPT Image");
        verify(models, times(1)).selectOne(any());
        verify(dictMapper, times(1)).insertTagIgnore("anime", "动漫");
        verify(dictMapper, times(1)).insertTagIgnore("portrait", "人像");
        verify(cases).insertCaseTagsIgnore(101L, List.of("anime", "portrait"));
        verify(cases).insertCaseTagsIgnore(102L, List.of("anime", "portrait"));
    }
}
