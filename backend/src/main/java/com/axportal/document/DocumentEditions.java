package com.axportal.document;

import com.axportal.common.audit.AuditLog;
import com.axportal.common.audit.AuditLogRepository;
import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.document.domain.Document;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F35. 기존 등록 문서를 묶어 시행일 기준 현재 판과 이력을 확인한다. */
@Service
@RequiredArgsConstructor
public class DocumentEditions {
    private static final String TODAY_KST = "CAST(now() AT TIME ZONE 'Asia/Seoul' AS date)";

    /** d는 documents 별칭이다. 현재 판이 색인되지 않아도 이전 판으로 검색하지 않는다. */
    public static final String CURRENT = """
            NOT EXISTS (
                SELECT 1 FROM document_family_members own
                WHERE own.document_id = d.id AND d.id IS DISTINCT FROM (
                    SELECT m.document_id FROM document_family_members m
                    WHERE m.family_id = own.family_id
                      AND m.effective_date <= CAST(now() AT TIME ZONE 'Asia/Seoul' AS date)
                    ORDER BY m.effective_date DESC LIMIT 1
                )
            )
            """;

    private final JdbcClient jdbc;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;
    private final AuditLogRepository auditLogRepository;

    public enum State { CURRENT, PREVIOUS, FUTURE }

    public record Save(@NotBlank String businessId,
                       @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,100}") String key,
                       @NotBlank @Size(max = 200) String name,
                       @NotNull @Size(min = 1, max = 100) List<@NotBlank String> documentIds,
                       @NotNull @Min(0) Integer version) {
    }

    public record Family(String id, String key, String name, int version, List<Edition> editions) {
    }

    public record Edition(String documentId, String title, LocalDate effectiveDate, State state) {
    }

    private record FamilyRow(long id, String key, String name, int version) {
    }

    private record DocumentRow(long id, LocalDate effectiveDate, Long familyId) {
    }

    @Transactional(readOnly = true)
    public List<Family> list(Long actorId, String business) {
        adminGuard.require(actorId);
        Long businessId = parseId(business);
        businessAccessGuard.require(actorId, businessId);
        return jdbc.sql("""
                SELECT id, family_key, name, version
                FROM document_families WHERE business_id = :business ORDER BY family_key
                """).param("business", businessId)
                .query((rs, row) -> new FamilyRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)))
                .list().stream().map(this::withEditions).toList();
    }

    @Transactional
    public Family save(Long actorId, Save request) {
        adminGuard.require(actorId);
        Long businessId = parseId(request.businessId());
        businessAccessGuard.require(actorId, businessId);
        jdbc.sql("SELECT id FROM businesses WHERE id = :id FOR UPDATE")
                .param("id", businessId).query(Long.class).single();

        FamilyRow family = jdbc.sql("""
                SELECT id, family_key, name, version FROM document_families
                WHERE business_id = :business AND family_key = :key
                """).param("business", businessId).param("key", request.key())
                .query((rs, row) -> new FamilyRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getInt(4)))
                .optional().orElse(null);
        int version = family == null ? 0 : family.version();
        if (request.version() != version) {
            throw new ApiException(ErrorCode.VERSION_CONFLICT);
        }

        List<Long> ids = request.documentIds().stream().map(this::parseId).toList();
        if (new HashSet<>(ids).size() != ids.size()) {
            throw invalid("documentIds", "DUPLICATE", "같은 문서를 여러 번 선택했습니다.");
        }
        Long existingFamilyId = family == null ? null : family.id();
        List<DocumentRow> documents = validateDocuments(businessId, existingFamilyId, ids);
        if (existingFamilyId != null) {
            List<Long> existing = jdbc.sql("""
                    SELECT document_id FROM document_family_members WHERE family_id = :id
                    """).param("id", existingFamilyId).query(Long.class).list();
            if (!new HashSet<>(ids).containsAll(existing)) {
                throw invalid("documentIds", "HISTORY_REMOVAL", "연결한 이전 판은 보관합니다.");
            }
        }

        String name = request.name().strip();
        long familyId;
        if (existingFamilyId == null) {
            familyId = jdbc.sql("""
                    INSERT INTO document_families (business_id, family_key, name)
                    VALUES (:business, :key, :name) RETURNING id
                    """).param("business", businessId).param("key", request.key()).param("name", name)
                    .query(Long.class).single();
        } else {
            familyId = existingFamilyId;
            jdbc.sql("UPDATE document_families SET name = :name, version = version + 1 WHERE id = :id")
                    .param("name", name).param("id", familyId).update();
        }
        for (DocumentRow document : documents) {
            if (document.familyId() == null) {
                jdbc.sql("""
                        INSERT INTO document_family_members (document_id, family_id, effective_date)
                        VALUES (:document, :family, :date)
                        """).param("document", document.id()).param("family", familyId)
                        .param("date", document.effectiveDate()).update();
            }
        }
        auditLogRepository.save(AuditLog.of(businessId, "DOCUMENT_EDITIONS_UPDATE", "DOCUMENT_FAMILY",
                String.valueOf(familyId), actorId, Map.of("editionCount", String.valueOf(ids.size()))));
        return withEditions(new FamilyRow(familyId, request.key(), name, version + 1));
    }

    private List<DocumentRow> validateDocuments(Long business, Long family, List<Long> ids) {
        List<DocumentRow> documents = jdbc.sql("""
                SELECT d.id, d.effective_date, m.family_id
                FROM documents d LEFT JOIN document_family_members m ON m.document_id = d.id
                WHERE d.business_id = :business AND d.id IN (:ids)
                  AND d.source_type = 'FILE'
                  AND (d.file_removed_at IS NULL OR m.family_id = :family)
                ORDER BY d.id FOR UPDATE OF d
                """).param("business", business).param("ids", ids).param("family", family)
                .query((rs, row) -> new DocumentRow(rs.getLong(1), rs.getObject(2, LocalDate.class),
                        rs.getObject(3, Long.class))).list();
        if (documents.size() != ids.size()) {
            throw invalid("documentIds", "INVALID", "이 사업에 등록된 PDF를 선택해 주세요.");
        }
        Set<LocalDate> dates = new HashSet<>();
        for (DocumentRow document : documents) {
            if (document.familyId() != null && !document.familyId().equals(family)) {
                throw invalid("documentIds", "OTHER_FAMILY", "다른 판 묶음에 연결된 문서가 있습니다.");
            }
            if (!dates.add(document.effectiveDate())) {
                throw invalid("documentIds", "DUPLICATE_EDITION_DATE", "같은 시행일의 문서를 함께 연결할 수 없습니다.");
            }
        }
        return documents;
    }

    public Map<Long, State> states(Collection<Long> documentIds) {
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("""
                SELECT d.id, %s
                FROM documents d JOIN document_family_members m ON m.document_id = d.id
                WHERE d.id IN (:ids)
                """.formatted(stateExpression())).param("ids", documentIds)
                .query((rs, row) -> Map.entry(rs.getLong(1), State.valueOf(rs.getString(2))))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public boolean current(Document document) {
        State state = states(List.of(document.getId())).get(document.getId());
        return state == null || state == State.CURRENT;
    }

    public boolean linked(Long documentId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM document_family_members WHERE document_id = :id)")
                .param("id", documentId).query(Boolean.class).single();
    }

    public void validateDate(Long documentId, LocalDate date) {
        boolean duplicate = jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM document_family_members own
                    JOIN document_family_members other ON other.family_id = own.family_id
                    WHERE own.document_id = :id AND other.document_id <> :id AND other.effective_date = :date
                )
                """).param("id", documentId).param("date", date).query(Boolean.class).single();
        if (duplicate) {
            throw invalid("effectiveDate", "DUPLICATE_EDITION_DATE", "이 판 묶음에 이미 같은 시행일이 있습니다.");
        }
    }

    private Family withEditions(FamilyRow family) {
        List<Edition> editions = jdbc.sql("""
                SELECT d.id, d.title, d.effective_date, %s
                FROM documents d JOIN document_family_members m ON m.document_id = d.id
                WHERE m.family_id = :id ORDER BY m.effective_date DESC
                """.formatted(stateExpression())).param("id", family.id())
                .query((rs, row) -> new Edition(rs.getString(1), rs.getString(2),
                        rs.getObject(3, LocalDate.class), State.valueOf(rs.getString(4)))).list();
        return new Family(String.valueOf(family.id()), family.key(), family.name(), family.version(), editions);
    }

    private static String stateExpression() {
        return "CASE WHEN d.effective_date > " + TODAY_KST
                + " THEN 'FUTURE' WHEN " + CURRENT + " THEN 'CURRENT' ELSE 'PREVIOUS' END";
    }

    private Long parseId(String value) {
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }

    private ApiException invalid(String field, String code, String message) {
        return new ApiException(ErrorCode.VALIDATION_ERROR,
                List.of(new ApiException.FieldError(field, code, message)));
    }
}
