package com.mayday.frameset.reference;

import com.mayday.frameset.config.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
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
}
