package com.mayday.frameset.reference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mayday.frameset.config.GlobalExceptionHandler;
import jakarta.validation.Validator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 控制器参数校验 MockMvc 回归测试：确保非法查询参数返回 400 Bad Request 而非 500。
 */
class ControllerValidationMockMvcTest {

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
    void adminRejectsFacetsFromOtherLibrariesBeforeQuerying() throws Exception {
        var mapper = mock(ReferenceMapper.class);
        var mvc = adminMvc(mapper);
        for (String path : List.of("/api/admin/references", "/api/admin/references/export")) {
            mvc.perform(get(path).param("library", "pose").param("facet", "hair-length:long"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(mapper);
    }

    private static MockMvc adminMvc(ReferenceMapper mapper) {
        var json = new ObjectMapper();
        var references = new References(mock(ReferenceItemMapper.class), mock(ReferenceImageMapper.class),
                mock(ReferenceItemFacetMapper.class), mapper, json);
        return MockMvcBuilders.standaloneSetup(new AdminReferenceController(references, json, mock(Validator.class)))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }
}
