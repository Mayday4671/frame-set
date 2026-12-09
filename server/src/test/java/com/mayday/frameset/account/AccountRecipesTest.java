package com.mayday.frameset.account;

import java.util.List;

import com.mayday.frameset.entity.SiteUserCharacterRecipeEntity;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 角色组合与参考收藏批量合并服务单元测试：验证用户行锁、100 组上限、批量去重与外链 HTTPS 校验。
 */
class AccountRecipesTest {

    @Test
    void enforcesUserRowLockAndMaxRecipeCap() {
        var mapper = mock(AccountMapper.class);
        var recipeMapper = mock(SiteUserCharacterRecipeMapper.class);
        when(mapper.lockUserForUpdate(7L)).thenReturn(7L);
        when(recipeMapper.selectCount(any())).thenReturn(100L);

        var service = new AccountRecipes(mapper, recipeMapper);
        var input = new AccountController.RecipeInput(
                "测试组合", 10L, "https://example.com/a.png", null, null, null, null, "realistic", null);

        assertThatThrownBy(() -> service.create(7L, input))
                .isInstanceOf(ResponseStatusException.class);
        verify(mapper).lockUserForUpdate(7L);
        verify(recipeMapper, never()).insert(any(SiteUserCharacterRecipeEntity.class));
    }

    @Test
    void batchMergesReferenceFavoritesWithDeduplicationAndUrlSanitization() {
        var mapper = mock(AccountMapper.class);
        var recipeMapper = mock(SiteUserCharacterRecipeMapper.class);
        var service = new AccountRecipes(mapper, recipeMapper);

        service.mergeReferenceFavorites(9L, List.of(
                new AccountController.ReferenceFavoriteEntry(101L, "https://cdn.example.com/p.png"),
                new AccountController.ReferenceFavoriteEntry(101L, "https://cdn.example.com/duplicate.png"),
                new AccountController.ReferenceFavoriteEntry(102L, "http://127.0.0.1:8080/internal.png"),
                new AccountController.ReferenceFavoriteEntry(103L, "/api/v1/media/demo/1")
        ));

        verify(mapper).saveReferenceFavoritesBatch(eq(9L), eq(List.of(
                new AccountMapper.ReferenceFavoriteInput(101L, "https://cdn.example.com/p.png"),
                new AccountMapper.ReferenceFavoriteInput(102L, null),
                new AccountMapper.ReferenceFavoriteInput(103L, "/api/v1/media/demo/1")
        )));
    }

    @Test
    void batchLoadsLibrariesOnceDuringRecipeMerge() {
        var mapper = mock(AccountMapper.class);
        var recipeMapper = mock(SiteUserCharacterRecipeMapper.class);
        when(mapper.lockUserForUpdate(5L)).thenReturn(5L);
        when(mapper.listRecipes(5L)).thenReturn(List.of());
        when(mapper.findPublishedReferenceLibraries(anyList())).thenReturn(List.of(
                new AccountMapper.PublishedReferenceLibrary(1L, "portrait"),
                new AccountMapper.PublishedReferenceLibrary(2L, "costume")
        ));

        var service = new AccountRecipes(mapper, recipeMapper);
        var input = new AccountController.RecipeInput(
                "组合A", 1L, "https://cdn.example.com/1.png", 2L, null, null, null, "anime", "prompt");
        service.merge(5L, List.of(input, input));

        verify(mapper).lockUserForUpdate(5L);
        verify(mapper).findPublishedReferenceLibraries(anyList());
        verify(recipeMapper).insert(any(SiteUserCharacterRecipeEntity.class));
    }

    @Test
    void sanitizesImageUrlsStrictly() {
        assertThat(AccountRecipes.sanitizeImageUrl("https://ai-pose-gallery.anhao.app/img/a.webp"))
                .isEqualTo("https://ai-pose-gallery.anhao.app/img/a.webp");
        assertThat(AccountRecipes.sanitizeImageUrl("/api/v1/media/x/1")).isEqualTo("/api/v1/media/x/1");
        assertThat(AccountRecipes.sanitizeImageUrl("http://example.com/a.png")).isNull();
        assertThat(AccountRecipes.sanitizeImageUrl("https://127.0.0.1/a.png")).isNull();
        assertThat(AccountRecipes.sanitizeImageUrl("//evil.com/a.png")).isNull();
        assertThat(AccountRecipes.sanitizeImageUrl("javascript:alert(1)")).isNull();
    }
}
