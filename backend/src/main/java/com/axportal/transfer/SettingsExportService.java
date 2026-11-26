package com.axportal.transfer;

import com.axportal.common.error.ApiException;
import com.axportal.common.error.ErrorCode;
import com.axportal.common.security.AdminGuard;
import com.axportal.common.security.BusinessAccessGuard;
import com.axportal.holiday.Holiday;
import com.axportal.holiday.HolidayRepository;
import com.axportal.knowledge.IntentExampleRepository;
import com.axportal.knowledge.IntentRepository;
import com.axportal.knowledge.QaItemRepository;
import com.axportal.knowledge.domain.Intent;
import com.axportal.knowledge.domain.IntentExample;
import com.axportal.knowledge.domain.IntentTargetType;
import com.axportal.knowledge.domain.QaItem;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.template.TaskTemplateRepository;
import com.axportal.template.domain.TaskTemplate;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 설정 내보내기(명세 IMP05, F26). 관리자 전용이고 읽기만 한다.
 *
 * 다른 환경으로 옮길 수 있게 id 대신 코드와 키로 서로를 가리킨다. 모든 레코드에 사업 코드가
 * 들어가고(사업 자신은 code), id, version, 생성·수정 시각은 뺀다.
 *
 * PDF 파일은 별도로 이전한다. Q&A와 DOC 의도는 문서 ID 대신 PDF 해시를 담고,
 * Q&A 쪽은 함께 담는다. 템플릿의 문서 연결은 기존 계약에 따라 제외한다.
 *
 * settings는 직접 등록한 휴무일과 이전 가능한 설정값을 담는다. API 공휴일은 갱신 작업이 다시 받는다.
 * businessId를 주지 않으면 모든 사업을 담는다. settings는 사업과 무관해 항상 공통값을 사용한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettingsExportService {

    private static final int FORMAT_VERSION = 1;
    private static final List<String> KINDS =
            List.of("templates", "lists", "settings", "intents", "qa");

    private final BusinessRepository businessRepository;
    private final AreaRepository areaRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final TaskTemplateRepository templateRepository;
    private final HolidayRepository holidayRepository;
    private final QaItemRepository qaItemRepository;
    private final TransferDocumentReference documentReferences;
    private final IntentRepository intentRepository;
    private final IntentExampleRepository exampleRepository;
    private final PortableSettings portableSettings;
    private final AdminGuard adminGuard;
    private final BusinessAccessGuard businessAccessGuard;
    private final Clock clock;

    public ExportBundle export(Long actorId, String kind, String businessId) {
        adminGuard.require(actorId);
        // 쿼리 파라미터가 틀리면 400이다(명세 1.3)
        if (kind == null || !KINDS.contains(kind)) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
        Long business = queryId(businessId);
        if (business != null) {
            businessAccessGuard.require(actorId, business);
        }

        List<Business> businesses = businessesOf(business);
        List<Map<String, Object>> records = switch (kind) {
            case "templates" -> templates(businesses);
            case "lists" -> lists(businesses);
            case "settings" -> settings();
            case "intents" -> intents(businesses);
            default -> qa(businesses);
        };
        return new ExportBundle(FORMAT_VERSION, kind, OffsetDateTime.now(clock).toString(), records);
    }

    private List<Business> businessesOf(Long business) {
        if (business == null) {
            return businessRepository.findAll(Sort.by("displayOrder", "id"));
        }
        return businessRepository.findById(business).map(List::of).orElse(List.of());
    }

    private List<Map<String, Object>> templates(List<Business> businesses) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Business b : businesses) {
            Map<Long, String> areaCodes = areaCodes(b.getId());
            for (TaskTemplate t : templateRepository.findByBusinessIdOrderByStageAscIdAsc(b.getId())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("businessCode", b.getCode());
                r.put("key", t.getTemplateKey());
                r.put("name", t.getName());
                r.put("stage", t.getStage());
                r.put("areaCode", areaCodes.get(t.getAreaId()));
                r.put("tags", new ArrayList<>(t.getTags()));
                r.put("base", t.getBaseType().name());
                r.put("offset", t.getOffsetDays());
                r.put("offsetLong", t.getOffsetDaysLong());
                r.put("offsetShort", t.getOffsetDaysShort());
                r.put("performer", t.getPerformer());
                r.put("system", t.getSystemName());
                r.put("needsReview", t.isNeedsReview());
                r.put("active", t.isActive());
                out.add(r);
            }
        }
        return out;
    }

    /** 사업, 영역, 조직 단위 순이다. 가져올 때 사업이 먼저 있어야 영역이 연결된다. */
    private List<Map<String, Object>> lists(List<Business> businesses) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Business b : businesses) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("list", "businesses");
            r.put("code", b.getCode());
            r.put("name", b.getName());
            r.put("displayOrder", b.getDisplayOrder());
            r.put("active", b.isActive());
            out.add(r);
        }
        for (Business b : businesses) {
            for (Area a : areaRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(b.getId())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("list", "areas");
                r.put("businessCode", b.getCode());
                r.put("code", a.getCode());
                r.put("name", a.getName());
                r.put("displayOrder", a.getDisplayOrder());
                r.put("active", a.isActive());
                r.put("allowCrossAreaRead", a.isAllowCrossAreaRead());
                out.add(r);
            }
        }
        for (Business b : businesses) {
            for (OrgUnit o : orgUnitRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(b.getId())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("list", "org-units");
                r.put("businessCode", b.getCode());
                r.put("code", o.getCode());
                r.put("name", o.getName());
                r.put("displayOrder", o.getDisplayOrder());
                r.put("active", o.isActive());
                r.put("isPublic", o.isPublic());
                out.add(r);
            }
        }
        return out;
    }

    private List<Map<String, Object>> settings() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Holiday h : holidayRepository.findBySourceOrderByDateAscIdAsc(Holiday.Source.MANUAL)) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("date", h.getDate().toString());
            r.put("name", h.getName());
            r.put("source", h.getSource().name());
            out.add(r);
        }
        out.addAll(portableSettings.exportRecords());
        return out;
    }

    private List<Map<String, Object>> qa(List<Business> businesses) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Business b : businesses) {
            Map<Long, String> hashes = documentReferences.exportHashes(b.getId());
            for (QaItem q : qaItemRepository.findByBusinessIdOrderByIdAsc(b.getId())) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("businessCode", b.getCode());
                r.put("key", q.getQaKey());
                r.put("question", q.getQuestion());
                r.put("answer", q.getAnswer());
                r.put("active", q.isActive());
                r.put("documentSha256", q.getDocumentId() == null ? null
                        : hashes.getOrDefault(q.getDocumentId(), ""));
                r.put("page", q.getPageNo());
                out.add(r);
            }
        }
        return out;
    }

    private List<Map<String, Object>> intents(List<Business> businesses) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Business b : businesses) {
            Map<Long, String> qaKeys = qaItemRepository.findByBusinessIdOrderByIdAsc(b.getId()).stream()
                    .collect(Collectors.toMap(QaItem::getId, QaItem::getQaKey));
            List<Intent> exported = intentRepository.findByBusinessIdOrderByIdAsc(b.getId());
            Map<Long, String> hashes = documentReferences.exportHashes(b.getId());

            Map<Long, List<IntentExample>> examples = exported.isEmpty()
                    ? Map.of()
                    : exampleRepository
                            .findByIntentIdInOrderByIdAsc(exported.stream().map(Intent::getId).toList())
                            .stream()
                            .collect(Collectors.groupingBy(IntentExample::getIntentId));

            for (Intent i : exported) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("businessCode", b.getCode());
                r.put("code", i.getIntentKey());
                r.put("name", i.getName());
                r.put("targetType", i.getTargetType().name());
                if (i.getTargetType() == IntentTargetType.QA) {
                    r.put("targetQaKey", qaKeys.get(i.getTargetQaId()));
                } else if (i.getTargetType() == IntentTargetType.SCREEN) {
                    r.put("targetScreenPath", i.getTargetScreenPath());
                } else {
                    r.put("targetDocumentSha256", hashes.getOrDefault(i.getTargetDocumentId(), ""));
                }
                r.put("active", i.isActive());
                r.put("examples", examples.getOrDefault(i.getId(), List.of()).stream()
                        .map(e -> {
                            Map<String, Object> m = new LinkedHashMap<>();
                            m.put("question", e.getQuestion());
                            m.put("active", e.isActive());
                            return m;
                        })
                        .toList());
                out.add(r);
            }
        }
        return out;
    }

    private Map<Long, String> areaCodes(Long businessId) {
        Map<Long, String> codes = new LinkedHashMap<>();
        for (Area a : areaRepository.findByBusinessIdOrderByDisplayOrderAscIdAsc(businessId)) {
            codes.put(a.getId(), a.getCode());
        }
        return codes;
    }

    private Long queryId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new ApiException(ErrorCode.INVALID_QUERY);
        }
    }
}
