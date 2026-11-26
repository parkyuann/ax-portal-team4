package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.document.DocumentRepository;
import com.axportal.document.domain.Document;
import com.axportal.document.domain.SourceType;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class TransferDocumentReference {

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    private final DocumentRepository documents;

    Map<Long, String> exportHashes(Long businessId) {
        return files(businessId).stream()
                .collect(Collectors.toMap(Document::getId, Document::getFileHash));
    }

    Map<String, List<Document>> byHash(Long businessId) {
        return files(businessId).stream().collect(Collectors.groupingBy(Document::getFileHash));
    }

    Document resolve(Map<String, List<Document>> byHash, Object raw, String field, List<ImportDtos.Issue> issues) {
        if (!(raw instanceof String hash) || !SHA256.matcher(hash).matches()) {
            issues.add(new ImportDtos.Issue(field, "INVALID_DOCUMENT_REFERENCE", "이전하려면 원본 PDF의 SHA-256이 필요합니다."));
            return null;
        }

        List<Document> matches = byHash.getOrDefault(hash, List.of());
        if (matches.size() == 1) {
            return matches.getFirst();
        }
        issues.add(matches.isEmpty()
                ? new ImportDtos.Issue(field, "DOCUMENT_NOT_FOUND", "같은 사업에 동일한 PDF를 먼저 등록해 주세요.")
                : new ImportDtos.Issue(field, "AMBIGUOUS_DOCUMENT", "같은 사업에 동일한 PDF가 여러 건 있습니다."));
        return null;
    }

    static String fingerprint(Document document) {
        return document == null ? "" : "|" + document.getId() + ":" + document.getVersion();
    }

    void lockReference(Map<String, Object> values) {
        if (values.get("resolvedDocumentId") instanceof Long id) {
            documents.lockTransferReference(id, (String) values.get("resolvedDocumentHash"),
                            (Integer) values.get("resolvedDocumentVersion"))
                    .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_STALE));
        }
    }

    static void addResolvedValues(Map<String, Object> values, Document document) {
        if (document != null) {
            values.put("resolvedDocumentId", document.getId());
            values.put("resolvedDocumentHash", document.getFileHash());
            values.put("resolvedDocumentVersion", document.getVersion());
        }
    }

    private List<Document> files(Long businessId) {
        return documents.findByBusinessIdAndSourceType(businessId, SourceType.FILE).stream()
                .filter(d -> d.getStoragePath() != null && d.getFileHash() != null
                        && SHA256.matcher(d.getFileHash()).matches())
                .toList();
    }
}
