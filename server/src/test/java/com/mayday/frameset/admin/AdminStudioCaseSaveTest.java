package com.mayday.frameset.admin;

import java.util.List;
import java.util.Map;

import com.mayday.frameset.studio.StudioDriveSync;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AdminStudioCaseSaveTest {
    private static final String ID = "460fa54a-7fce-4f2b-96a7-087e8df29cfe";
    private final AdminCaseMapper mapper = mock(AdminCaseMapper.class);
    private final AdminImports imports = mock(AdminImports.class);
    private final StudioDriveSync drive = mock(StudioDriveSync.class);
    private final AdminCases cases = new AdminCases(mock(PromptCaseMapper.class), mock(PromptMediaMapper.class),
            mock(AdminFeedbackMapper.class), mapper, imports, mock(AdminDictionaries.class), drive);
    private final ImportManifest.Item item = new ImportManifest.Item(ID, "成图", "https://example.com/studio", null,
            new ImportManifest.Rights(null, null), "portrait", null, null, List.of(),
            new ImportManifest.Prompt("prompt", "en", null),
            List.of(new ImportManifest.Image("role-image.png", null, 1080, 2400, "成图", null)), false);

    private ImportFiles.Batch input(String source, String status) {
        when(mapper.lockManualCase("manual-" + ID, source, "manual:" + ID, false))
                .thenReturn(new AdminCases.SavedCase(7L, status));
        var manifest = new ImportManifest(1, new ImportManifest.Source(source, "来源"), List.of(item));
        return new ImportFiles.Batch(manifest, Map.of(), "fingerprint");
    }

    @Test
    void publishUsesReviewFlowAfterSavingMediaEvenWithoutDrive() {
        var batch = input("ai-studio", "DRAFT");
        var ids = List.of(7L);
        when(mapper.lockForReview(ids)).thenReturn(List.of(new AdminCases.ReviewTarget(
                "DRAFT", null, null, item.sourceUrl(), true, false, "prompt")));
        when(drive.enqueue(7L, "成图")).thenReturn("not_connected");
        var created = cases.create(batch, true, true, "admin");
        assertThat(created.status()).isEqualTo("PUBLISHED");
        assertThat(created.driveSync()).isEqualTo("not_connected");
        var order = inOrder(imports, mapper, drive);
        order.verify(imports).saveImages(7L, batch, item.images());
        order.verify(mapper).updateReviewStatus(ids, "PUBLISHED");
        order.verify(mapper).insertReviewRecords(ids, "publish", null, "admin");
        order.verify(drive).enqueue(7L, "成图");
    }

    @Test
    void explicitDraftStillSyncsAndOrdinaryCreationStaysDraft() {
        assertThat(cases.create(input("ai-studio", "DRAFT"), true, false, "admin").status()).isEqualTo("DRAFT");
        assertThat(cases.create(input("manual", "DRAFT"), false, false, "admin").status()).isEqualTo("DRAFT");
        verify(drive).enqueue(7L, "成图");
        verify(mapper, never()).lockForReview(anyList());
    }

    @Test
    void retryDoesNotRepublishWithdrawnCase() {
        var batch = input("ai-studio", "UNPUBLISHED");
        doThrow(new DuplicateKeyException("duplicate")).when(mapper).insertNewCase(
                any(), any(), anyLong(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyBoolean());
        assertThat(cases.create(batch, true, true, "admin").status()).isEqualTo("UNPUBLISHED");
        verify(mapper, never()).lockForReview(anyList());
        verifyNoInteractions(imports);
    }
}
