package com.mayday.frameset.catalog;

import java.util.List;

import com.mayday.frameset.catalog.CatalogModels.TagFacet;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CatalogFacetsTest {
    private final CatalogMapper mapper = mock(CatalogMapper.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new CatalogController(new CatalogService(mapper), null)).build();

    @Test
    void compactFacetsIncludeSelectedRareTagsWithoutLoadingTheFullDictionary() throws Exception {
        var hot = new TagFacet("forest", "森林", 100);
        var rare = new TagFacet("birch", "白桦", 2);
        when(mapper.findTags(10, 9, List.of())).thenReturn(List.of(hot));
        when(mapper.findTags(1, null, List.of("birch"))).thenReturn(List.of(rare));
        mvc.perform(get("/api/v1/facets").param("compact", "true").param("tag", "forest", "birch", "birch"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tags.length()").value(2))
                .andExpect(jsonPath("$.tags[1].slug").value("birch"));
        verify(mapper, never()).findTags(1, null, List.of());
    }

    @Test
    void defaultFacetsRemainCompleteAndExpandedTagsUseTheThreshold() throws Exception {
        mvc.perform(get("/api/v1/facets")).andExpect(status().isOk());
        verify(mapper).findTags(1, null, List.of());
        mvc.perform(get("/api/v1/tags").param("minCases", "10")).andExpect(status().isOk());
        verify(mapper).findTags(10, null, List.of());
        mvc.perform(get("/api/v1/tags").param("minCases", "0")).andExpect(status().isBadRequest());
    }
}
