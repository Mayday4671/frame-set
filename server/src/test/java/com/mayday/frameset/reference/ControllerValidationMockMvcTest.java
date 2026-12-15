package com.mayday.frameset.reference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.config.GlobalExceptionHandler;
import com.mayday.frameset.entity.ReferenceItemEntity;
import com.mayday.frameset.media.MediaStorage;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 参考图库查询参数和批量导入上限的控制器回归测试。
 */
class ControllerValidationMockMvcTest {

    @ParameterizedTest
    @CsvSource({"true,false", "false,true"})
    void studioCostumesUseNewestFirstWithoutChangingGalleryOrder(boolean latest, boolean mixed) throws Exception {
        var references = mock(References.class);
        var mvc = MockMvcBuilders.standaloneSetup(new ReferenceController(references)).build();
        var request = get("/api/v1/references").param("library", "costume").param("page", "2");
        if (latest) request.param("latest", "true");

        mvc.perform(request).andExpect(status().isOk());
        verify(references).browse(new References.Browse("costume", "", "", "", "", false, true, true, null, mixed), 2, 24);
    }

    @Test
    void invalidReferenceLibraryReturnsBadRequestInsteadOfServerError() throws Exception {
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new ReferenceController(mock(References.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        mvc.perform(get("/api/v1/references").param("library", "invalid_lib"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/references/0"))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"pose,action,sitting", "costume,style,casual", "portrait,hair-length,long"})
    void adminPageAndExportUseTheSameFacets(String library, String group, String value) throws Exception {
        var mapper = mock(ReferenceMapper.class);
        var mvc = adminMvc(mapper);
        String facet = group + ":" + value;
        var filter = new References.Browse(library, "test", "", "", "", false, false, false, List.of(facet), false);
        var groups = List.of(new ReferenceMapper.FacetGroup(group, List.of(value)));

        mvc.perform(get("/api/admin/references").param("library", library).param("facet", facet)
                        .param("q", "test").param("published", "false"))
                .andExpect(status().isOk());
        verify(mapper).countBrowse(filter, "test", groups);

        // 空结果按原有约定返回 404，仍需确认导出查询收到了筛选项和勾选的 ID。
        mvc.perform(get("/api/admin/references/export").param("library", library).param("facet", facet)
                        .param("q", "test").param("published", "false").param("ids", "7"))
                .andExpect(status().isNotFound());
        verify(mapper).exportChunk(filter, "test", groups, List.of(7L), Long.MAX_VALUE, 200);
    }

    @Test
    void adminPosePageAndExportCombineImageAndItemFilters() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        var mvc = adminMvc(mapper);
        var filter = new References.Browse("pose", "", "atlas", "depth", "side", false, false, null,
                List.of("body:full", "action:sitting"), false);
        var groups = List.of(new ReferenceMapper.FacetGroup("body", List.of("full")),
                new ReferenceMapper.FacetGroup("action", List.of("sitting")));
        for (String path : List.of("/api/admin/references", "/api/admin/references/export")) {
            mvc.perform(get(path).param("library", "pose").param("source", "atlas")
                            .param("variant", "depth").param("view", "side").param("facet", "body:full,action:sitting"))
                    .andExpect(path.endsWith("export") ? status().isNotFound() : status().isOk());
        }
        verify(mapper).countBrowse(filter, "", groups);
        verify(mapper).exportChunk(filter, "", groups, null, Long.MAX_VALUE, 200);
    }

    @Test
    void onlyAdminFacetsIncludeDrafts() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        adminMvc(mapper).perform(get("/api/admin/references/facets").param("library", "costume"))
                .andExpect(status().isOk());
        verify(mapper).findFacetCounts("costume", true, false);
        verify(mapper).findSourceCounts("costume", true, false);
        var references = new References(mock(ReferenceItemMapper.class), mock(ReferenceImageMapper.class),
                mock(ReferenceItemFacetMapper.class), mapper, new ObjectMapper(), mock(MediaStorage.class));
        references.facets("costume", false);
        verify(mapper).findFacetCounts("costume", true, true);
        verify(mapper).findSourceCounts("costume", true, true);
    }

    @Test
    void adminRejectsFacetsFromOtherLibrariesBeforeQuerying() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        var mvc = adminMvc(mapper);
        for (String path : List.of("/api/admin/references", "/api/admin/references/export")) {
            mvc.perform(get(path).param("library", "pose").param("facet", "hair-length:long"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(mapper);
    }

    @Test
    void portraitImportCreatesAndLinksNewTypesInTheStandardGroup() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        when(mapper.lockItemId("portrait", "faces", "p1")).thenReturn(7L);
        String body = """
                {"version":1,"items":[{"library":"portrait","externalId":"p1","title":"人脸参考",
                 "source":{"name":"人像库","key":"faces","url":"https://example.com"},
                 "facets":[{"group":"portrait","key":"face","label":"人像"},
                           {"group":"hair-length","key":"short","label":"短发"}],
                 "images":[{"url":"https://example.com/image.jpg","variant":"reference"}]}]}
                """;
        adminMvc(mapper).perform(post("/api/admin/references/import")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        verify(mapper).insertFacetIgnore("portrait", "type", "face", "人像");
        verify(mapper).insertItemFacet(7L, "portrait", "type", "face");
        verify(mapper).insertItemFacet(7L, "portrait", "hair-length", "short");
    }

    @ParameterizedTest
    @CsvSource({"portrait,type", "pose,action", "costume,style"})
    void portraitAliasRejectsDuplicateTypesAndUnrelatedLibraries(String library, String group) throws Exception {
        var mapper = mock(ReferenceMapper.class);
        String body = """
                {"version":1,"items":[{"library":"%s","externalId":"p1","title":"测试",
                 "source":{"name":"示例","key":"test","url":"https://example.com"},
                 "facets":[{"group":"portrait","key":"face","label":"人像"},
                           {"group":"%s","key":"face","label":"人像"}],
                 "images":[{"url":"https://example.com/image.jpg","variant":"reference"}]}]}
                """.formatted(library, group);
        adminMvc(mapper).perform(post("/api/admin/references/import")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mapper);
    }

    @Test
    void rejectsExtraUploadBeforeInsertingReference() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        String body = """
                {"library":"portrait","externalId":"test","title":"Portrait",
                 "source":{"name":"Local","key":"local","url":"https://example.com"},
                 "images":[{"url":"https://example.com/image.jpg","variant":"reference"}]}
                """;
        var item = new MockMultipartFile("item", "item.json", "application/json", body.getBytes());
        adminMvc(mapper).perform(multipart("/api/admin/references").file(item).file("images", new byte[]{1}))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mapper);
    }

    @Test
    void unpublishedImagesCannotBeReadFromThePublicRoute() throws Exception {
        var images = mock(ReferenceImageMapper.class);
        var media = mock(MediaStorage.class);
        String path = ReferenceMediaController.url(7, "a".repeat(64) + ".png");
        var mvc = MockMvcBuilders.standaloneSetup(new ReferenceMediaController(images, media)).build();
        mvc.perform(get(path)).andExpect(status().isNotFound());
        verify(images).canRead(7, path, false);
        verifyNoInteractions(media);
    }

    private static MockMvc adminMvc(ReferenceMapper mapper) {
        var json = new ObjectMapper();
        var references = new References(mock(ReferenceItemMapper.class), mock(ReferenceImageMapper.class),
                mock(ReferenceItemFacetMapper.class), mapper, json, mock(MediaStorage.class));
        return MockMvcBuilders.standaloneSetup(new AdminReferenceController(references, json, mock(Validator.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @CsvSource({"pose,mannequin", "costume,reference"})
    void xImportSkipsExistingImagesWithoutReplacingMetadata(String library, String variant) throws Exception {
        var items = mock(ReferenceItemMapper.class);
        var images = mock(ReferenceImageMapper.class);
        var mapper = mock(ReferenceMapper.class);
        when(items.insert(any(ReferenceItemEntity.class))).thenThrow(new DuplicateKeyException("已导入"));
        var json = new ObjectMapper();
        var service = new References(items, images, mock(ReferenceItemFacetMapper.class), mapper, json, mock(MediaStorage.class));
        var mvc = MockMvcBuilders.standaloneSetup(new AdminReferenceController(service, json, mock(Validator.class))).build();
        String body = """
                {"version":1,"publish":true,"items":[{"library":"%s","externalId":"author-123-01","title":"组图",
                 "source":{"name":"X @author","key":"author","url":"https://x.com/author/status/123"},
                 "images":[{"url":"https://pbs.twimg.com/media/example.jpg","variant":"%s"}]}]}
                """.formatted(library, variant);
        mvc.perform(post("/api/admin/references/import").param("skipExisting", "true")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.processed").value(0))
                .andExpect(jsonPath("$.published").value(0));
        verifyNoInteractions(mapper, images);
    }

    @ParameterizedTest
    @CsvSource({"1000, 200", "1001, 400"})
    void validatesReferenceImportBatchLimit(int itemCount, int expectedStatus) throws Exception {
        var json = new ObjectMapper();
        var manifest = json.createObjectNode().put("version", 1);
        var entries = manifest.putArray("items");
        for (int i = 0; i < itemCount; i++) {
            var item = entries.addObject().put("library", "pose").put("externalId", "pose-" + i).put("title", "Pose");
            item.putObject("source").put("key", "archive").put("name", "Archive").put("url", "https://example.com/poses");
            item.putArray("images").addObject().put("url", "https://example.com/pose.jpg").put("variant", "reference");
        }

        var references = mock(References.class);
        when(references.ingest(any(), eq(false))).thenReturn(new References.ImportResult(itemCount, 0));
        try (var validator = Validation.buildDefaultValidatorFactory()) {
            MockMvc mvc = MockMvcBuilders
                    .standaloneSetup(new AdminReferenceController(references, json, validator.getValidator()))
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .build();

            mvc.perform(post("/api/admin/references/import")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(manifest.toString()))
                    .andExpect(status().is(expectedStatus));
        }
    }
}
