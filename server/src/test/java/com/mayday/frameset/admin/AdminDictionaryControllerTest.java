package com.mayday.frameset.admin;

import java.util.List;

import com.mayday.frameset.config.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDictionaryControllerTest {
    private final AdminDictionaryMapper mapper = mock(AdminDictionaryMapper.class);
    private final AdminDictionaries dictionaries = new AdminDictionaries(mock(CategoryMapper.class),
            mock(SourceDictMapper.class), mock(ModelDictMapper.class), mock(TagMapper.class), mapper);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AdminDictionaryController(dictionaries))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void pageOnlyLoadsTheRequestedDictionaryAndClampsPastTheEnd() throws Exception {
        when(mapper.summary("tags")).thenReturn(new AdminDictionaryMapper.Summary(21, 95));
        when(mapper.options("tags", 10, 20L)).thenReturn(List.of(
                new AdminDictionaries.Option("city", "城市", 95, 7, false)));
        mvc.perform(get("/api/admin/dictionaries/tags").param("page", "9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.section").value("tags"))
                .andExpect(jsonPath("$.page").value(3))
                .andExpect(jsonPath("$.pageSize").value(10))
                .andExpect(jsonPath("$.total").value(21))
                .andExpect(jsonPath("$.maxSortOrder").value(95))
                .andExpect(jsonPath("$.items[0].caseCount").value(7))
                .andExpect(jsonPath("$.items[0].enabled").value(false));
        verify(mapper).summary("tags");
        verify(mapper).options("tags", 10, 20L);
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void rejectsInvalidPagesAndUnknownSectionsBeforeQuerying() throws Exception {
        mvc.perform(get("/api/admin/dictionaries/tags").param("pageSize", "49"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/dictionaries/sources").param("page", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/dictionaries/unknown")).andExpect(status().isNotFound());
        verifyNoInteractions(mapper);
    }

    @Test
    void legacyListStillReturnsAllFourGroups() throws Exception {
        mvc.perform(get("/api/admin/dictionaries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories").isArray())
                .andExpect(jsonPath("$.sources").isArray())
                .andExpect(jsonPath("$.models").isArray())
                .andExpect(jsonPath("$.tags").isArray());
    }
}
