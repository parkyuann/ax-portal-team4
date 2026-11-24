package com.axportal.transfer;

import jakarta.persistence.*;
import java.time.Duration;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 가져오기 작업. 미리보기(IMP01)와 적용(IMP03)이 다른 요청이라 결과를 보관한다.
 *
 * source_text는 원본 CSV다. 적용 직전에 현재 DB 기준으로 계획을 다시 세워 미리보기와
 * 같은지 본다(명세 IMP03 "적용 전 상태 재검증").
 *
 * 만료(EXPIRED)는 저장하지 않는다. PREVIEW인 채로 expires_at이 지났으면 조회할 때
 * 만료로 본다. 만료 처리하다 예외로 롤백되면 저장이 사라지는 일을 피한다.
 */
@Entity
@Table(name = "import_jobs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImportJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ImportKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ImportStatus status;

    @Column(name = "file_name", nullable = false)
    private String fileName;

    @Column(name = "source_text", nullable = false, columnDefinition = "text")
    private String sourceText;

    @Column(name = "created_by", nullable = false)
    private Long createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "preview_revision", nullable = false, length = 64)
    private String previewRevision;

    @Column(name = "added_count", nullable = false)
    private int addedCount;

    @Column(name = "changed_count", nullable = false)
    private int changedCount;

    @Column(name = "unchanged_count", nullable = false)
    private int unchangedCount;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "warning_count", nullable = false)
    private int warningCount;

    @Column(name = "missing_courses_count", nullable = false)
    private int missingCoursesCount;

    @Column(name = "applied_at")
    private OffsetDateTime appliedAt;

    public static ImportJob preview(ImportKind kind, String fileName, String sourceText,
                                    Long createdBy, OffsetDateTime now, Duration ttl,
                                    String previewRevision, int added, int changed,
                                    int unchanged, int error, int warning, int missing) {
        ImportJob job = new ImportJob();
        job.kind = kind;
        job.status = ImportStatus.PREVIEW;
        job.fileName = fileName;
        job.sourceText = sourceText;
        job.createdBy = createdBy;
        job.createdAt = now;
        job.expiresAt = now.plus(ttl);
        job.previewRevision = previewRevision;
        job.addedCount = added;
        job.changedCount = changed;
        job.unchangedCount = unchanged;
        job.errorCount = error;
        job.warningCount = warning;
        job.missingCoursesCount = missing;
        return job;
    }

    /** 저장된 상태에 만료를 반영한 값. 응답과 상태 검사는 이 값을 쓴다. */
    public ImportStatus effectiveStatus(OffsetDateTime now) {
        if (status == ImportStatus.PREVIEW && !now.isBefore(expiresAt)) {
            return ImportStatus.EXPIRED;
        }
        return status;
    }

    public void cancel() {
        this.status = ImportStatus.CANCELLED;
    }

    public void markApplied(OffsetDateTime now) {
        this.status = ImportStatus.APPLIED;
        this.appliedAt = now;
    }
}
