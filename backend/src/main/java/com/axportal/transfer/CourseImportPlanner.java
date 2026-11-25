package com.axportal.transfer;

import com.axportal.course.CourseAdminService;
import com.axportal.course.CourseAssigneeRepository;
import com.axportal.course.CourseRepository;
import com.axportal.course.domain.Course;
import com.axportal.course.domain.CourseAssignee;
import com.axportal.course.domain.CourseLength;
import com.axportal.course.dto.CourseWriteRequest;
import com.axportal.lookup.AreaRepository;
import com.axportal.lookup.BusinessRepository;
import com.axportal.lookup.OrgUnitRepository;
import com.axportal.lookup.domain.Area;
import com.axportal.lookup.domain.Business;
import com.axportal.lookup.domain.OrgUnit;
import com.axportal.user.UserRepository;
import com.axportal.user.domain.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 과정 CSV(IMP01)를 현재 DB와 견줘 행마다 추가·변경·그대로·오류로 가르고, 파일에 없는 기존
 * 과정을 누락으로 모은다. DB는 바꾸지 않는다.
 *
 * 열은 프론트 목업이 쓰는 것을 따른다. 명세 17절이 CSV 스키마를 확정하지 않아서다.
 *   필수: external_key, business(사업 이름), name, start_date, end_date, capacity,
 *         org_unit(조직 단위 이름)
 *   무시: length_type 열이 있어도 읽지 않는다. 장기·단기는 서버가 기간으로 정한다.
 *   선택: assignee_<영역 code> 열마다 이메일. 공동 담당은 세미콜론으로 나눈다.
 * 담당자 배정은 헤더에 열이 있는 영역만 파일 값으로 바꾼다. 열이 없는 영역은 기존 배정을 유지하고,
 * 열은 있는데 칸이 비어 있으면 그 영역을 비운다.
 *
 * 담당자 이메일을 찾지 못하거나 그 사업 사용자가 아니면 오류가 아니라 경고다. 그 사람만 빼고
 * 진행한다.
 */
@Component
@RequiredArgsConstructor
public class CourseImportPlanner {

    static final int MAX_ROWS = 10_000;
    private static final List<String> REQUIRED = List.of(
            "external_key", "business", "name", "start_date", "end_date",
            "capacity", "org_unit");
    private static final String ASSIGNEE_PREFIX = "assignee_";

    private final BusinessRepository businessRepository;
    private final OrgUnitRepository orgUnitRepository;
    private final AreaRepository areaRepository;
    private final CourseRepository courseRepository;
    private final CourseAssigneeRepository courseAssigneeRepository;
    private final UserRepository userRepository;
    private final CourseAdminService courseAdminService;

    /** 한 사업에 대해 읽어 둔 값. */
    private record Context(Business business, Map<String, Long> keyOwners,
                           Map<String, OrgUnit> orgs, Map<String, Area> areas,
                           Map<String, Course> courses, Set<Long> reachable) {
    }

    public CourseImportPlan plan(Long actorId, CsvTable.Table table) {
        for (String column : REQUIRED) {
            if (table.indexOf(column) < 0) {
                throw new CsvFormatException("필수 열이 없습니다: " + column);
            }
        }
        if (table.records().isEmpty() || table.records().size() > MAX_ROWS) {
            throw new CsvFormatException("CSV는 1~" + MAX_ROWS + "개 데이터 행을 포함해야 합니다.");
        }

        List<String> assigneeColumns = table.columns().stream()
                .filter(column -> column.startsWith(ASSIGNEE_PREFIX)).toList();
        Set<String> businessNames = new LinkedHashSet<>();
        Set<String> emails = new LinkedHashSet<>();
        for (List<String> record : table.records()) {
            businessNames.add(table.get(record, "business"));
            for (String column : assigneeColumns) {
                emails.addAll(splitEmails(table.get(record, column)));
            }
        }

        Map<String, Business> accessible = new HashMap<>();
        for (Business business : businessRepository.findAccessibleByUserId(actorId)) {
            accessible.putIfAbsent(business.getName(), business);
        }

        List<User> found = emails.isEmpty() ? List.of() : userRepository.findByLowerEmailIn(emails);
        Map<String, User> usersByEmail = new HashMap<>();
        for (User user : found) {
            usersByEmail.put(user.getEmail().toLowerCase(Locale.ROOT), user);
        }

        // 외부 키는 시스템 전체에서 고유하다. 파일의 키를 세고, 이미 쓰는 사업을 한 번에 찾아 둔다
        Map<String, Integer> keyCounts = new HashMap<>();
        for (List<String> record : table.records()) {
            String key = table.get(record, "external_key");
            if (!key.isEmpty()) {
                keyCounts.merge(key, 1, Integer::sum);
            }
        }
        Map<String, Long> keyOwners = new HashMap<>();
        for (Course course : courseRepository.findByExternalKeyIn(keyCounts.keySet())) {
            keyOwners.put(course.getExternalKey(), course.getBusinessId());
        }

        Map<String, Context> contexts = new LinkedHashMap<>();
        for (String name : businessNames) {
            Business business = accessible.get(name);
            if (business != null) {
                contexts.put(name, load(business, found, keyOwners));
            }
        }

        Map<String, Integer> frequencies = new HashMap<>();
        for (List<String> record : table.records()) {
            frequencies.merge(frequencyKey(table.get(record, "business"),
                    table.get(record, "external_key")), 1, Integer::sum);
        }

        Map<String, Integer> versions = new TreeMap<>();
        Map<Long, Map<Long, List<Long>>> assigneeCache = new HashMap<>();
        List<CourseImportPlan.PlannedRow> rows = new ArrayList<>();
        int rowNumber = 2;
        for (List<String> record : table.records()) {
            rows.add(planRow(table, record, rowNumber++, assigneeColumns, contexts,
                    usersByEmail, keyCounts, versions, assigneeCache));
        }

        List<CourseImportPlan.PlannedRow> missing = new ArrayList<>();
        for (Map.Entry<String, Context> entry : contexts.entrySet()) {
            entry.getValue().courses().values().stream()
                    .filter(course -> !course.isArchived())
                    .filter(course -> !frequencies.containsKey(
                            frequencyKey(entry.getKey(), course.getExternalKey())))
                    .sorted((a, b) -> a.getExternalKey().compareTo(b.getExternalKey()))
                    .forEach(course -> missing.add(new CourseImportPlan.PlannedRow(
                            null, ImportRowStatus.MISSING, course.getExternalKey(),
                            List.of(), List.of(), List.of(), null, course.getId(), false)));
        }

        return new CourseImportPlan(rows, missing,
                count(rows, ImportRowStatus.ADD), count(rows, ImportRowStatus.CHANGE),
                count(rows, ImportRowStatus.UNCHANGED), count(rows, ImportRowStatus.ERROR),
                (int) rows.stream().filter(row -> !row.warnings().isEmpty()).count(),
                revision(rows, missing, versions));
    }

    private Context load(Business business, List<User> found, Map<String, Long> keyOwners) {
        Long businessId = business.getId();
        Map<String, OrgUnit> orgs = new HashMap<>();
        // 폐쇄 조직은 CourseAdminService가 과정 등록을 막으므로 고를 수 없다
        for (OrgUnit orgUnit : orgUnitRepository
                .findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(businessId, true)) {
            if (!orgUnit.isPublic()) {
                orgs.putIfAbsent(orgUnit.getName(), orgUnit);
            }
        }
        Map<String, Area> areas = new HashMap<>();
        for (Area area : areaRepository
                .findByBusinessIdAndActiveOrderByDisplayOrderAscIdAsc(businessId, true)) {
            areas.putIfAbsent(area.getCode(), area);
        }
        Map<String, Course> courses = new HashMap<>();
        for (Course course : courseRepository.findByBusinessId(businessId)) {
            courses.put(course.getExternalKey(), course);
        }
        Set<Long> reachable = found.isEmpty()
                ? Set.of() : courseAdminService.reachBusiness(found, businessId);
        return new Context(business, keyOwners, orgs, areas, courses, reachable);
    }

    private CourseImportPlan.PlannedRow planRow(CsvTable.Table table, List<String> record,
                                                int rowNumber, List<String> assigneeColumns,
                                                Map<String, Context> contexts,
                                                Map<String, User> usersByEmail,
                                                Map<String, Integer> keyCounts,
                                                Map<String, Integer> versions,
                                                Map<Long, Map<Long, List<Long>>> assigneeCache) {
        String externalKey = table.get(record, "external_key");
        String businessName = table.get(record, "business");
        String name = table.get(record, "name");
        String orgName = table.get(record, "org_unit");

        List<ImportDtos.Issue> errors = new ArrayList<>();
        List<ImportDtos.Issue> warnings = new ArrayList<>();
        Context context = contexts.get(businessName);

        if (externalKey.isEmpty() || externalKey.length() > 100) {
            errors.add(issue("external_key", "INVALID", "외부 키를 확인해 주세요."));
        } else if (keyCounts.getOrDefault(externalKey, 0) > 1) {
            errors.add(issue("external_key", "DUPLICATE", "파일 내 외부 키가 중복됩니다."));
        }
        if (name.isEmpty() || name.length() > 200) {
            errors.add(issue("name", "INVALID", "과정명을 확인해 주세요."));
        }

        OrgUnit org = null;
        if (context == null) {
            errors.add(issue("business", "NOT_FOUND", "관리할 수 있는 사업을 찾지 못했습니다."));
        } else {
            org = context.orgs().get(orgName);
            if (org == null) {
                errors.add(issue("org_unit", "NOT_FOUND", "사업의 활성 조직을 찾지 못했습니다."));
            }
        }

        LocalDate start = parseDate(table.get(record, "start_date"));
        LocalDate end = parseDate(table.get(record, "end_date"));
        if (start == null || end == null || start.isAfter(end)) {
            errors.add(issue("start_date", "INVALID", "시작일·종료일을 확인해 주세요."));
        }
        Integer capacity = parseCapacity(table.get(record, "capacity"));
        if (capacity == null) {
            errors.add(issue("capacity", "INVALID", "정원은 0 이상의 정수여야 합니다."));
        }
        // 장기·단기는 파일 값이 아니라 기간으로 정한다. 비교와 쓰기 요청에 같은 값을 쓴다.
        CourseLength length = start != null && end != null && !start.isAfter(end)
                ? Course.lengthOf(start, end) : null;

        Map<Long, List<Long>> assignees = new TreeMap<>();
        Set<Long> replacedAreas = new LinkedHashSet<>();
        if (context != null) {
            for (String column : assigneeColumns) {
                Area area = context.areas().get(column.substring(ASSIGNEE_PREFIX.length()));
                if (area != null) {
                    replacedAreas.add(area.getId());
                }
                Set<String> emails = splitEmails(table.get(record, column));
                if (emails.isEmpty()) {
                    continue;
                }
                if (area == null) {
                    errors.add(issue(column, "NOT_FOUND", "사업의 활성 영역을 찾지 못했습니다."));
                    continue;
                }
                List<Long> userIds = new ArrayList<>();
                for (String email : emails) {
                    User user = usersByEmail.get(email);
                    if (user != null && user.isActive()
                            && context.reachable().contains(user.getId())) {
                        userIds.add(user.getId());
                    } else {
                        warnings.add(issue(column, "ASSIGNEE_NOT_FOUND",
                                "유효한 담당자 계정을 찾지 못해 배정에서 제외했습니다."));
                    }
                }
                if (!userIds.isEmpty()) {
                    assignees.put(area.getId(), userIds);
                }
            }
        }

        Course existing = context == null || externalKey.isEmpty()
                ? null : context.courses().get(externalKey);
        if (existing != null && existing.isArchived()) {
            errors.add(issue("external_key", "ARCHIVED_COURSE",
                    "보관된 과정과 외부 키가 같아 가져올 수 없습니다."));
        }
        if (existing == null && context != null && context.keyOwners().containsKey(externalKey)) {
            errors.add(issue("external_key", "KEY_IN_USE", "이미 사용 중인 외부 키입니다."));
        }

        String key = externalKey.isEmpty() ? null : externalKey;
        if (!errors.isEmpty()) {
            return new CourseImportPlan.PlannedRow(rowNumber, ImportRowStatus.ERROR, key,
                    List.of(), errors, warnings, null, null, false);
        }

        Map<Long, List<Long>> current = existing == null ? null
                : assigneeCache.computeIfAbsent(existing.getId(), this::currentAssignees);
        List<ImportDtos.Assignee> before = current == null ? null : normalize(current);
        Map<Long, List<Long>> merged = assignees;
        if (current != null) {
            // 헤더에 열이 있는 영역만 파일 값으로 바꾸고, 열이 없는 영역은 기존 배정을 유지한다
            merged = new TreeMap<>(current);
            for (Long areaId : replacedAreas) {
                List<Long> userIds = assignees.get(areaId);
                if (userIds == null) {
                    merged.remove(areaId);
                } else {
                    merged.put(areaId, userIds);
                }
            }
        }
        List<ImportDtos.Assignee> after = normalize(merged);

        List<ImportDtos.Change> changes = new ArrayList<>();
        diff(changes, "externalKey", value(existing, Course::getExternalKey), externalKey);
        diff(changes, "businessId", value(existing, c -> String.valueOf(c.getBusinessId())),
                String.valueOf(context.business().getId()));
        diff(changes, "name", value(existing, Course::getName), name);
        diff(changes, "startDate", value(existing, c -> c.getStartDate().toString()), start.toString());
        diff(changes, "endDate", value(existing, c -> c.getEndDate().toString()), end.toString());
        diff(changes, "capacity", value(existing, Course::getCapacity), capacity);
        diff(changes, "lengthType", value(existing, c -> c.getLengthType().name()), length.name());
        diff(changes, "orgUnitId", value(existing, c -> String.valueOf(c.getOrgUnitId())),
                String.valueOf(org.getId()));
        diff(changes, "assignees", before, after);

        ImportRowStatus status = existing == null ? ImportRowStatus.ADD
                : changes.isEmpty() ? ImportRowStatus.UNCHANGED : ImportRowStatus.CHANGE;
        if (existing != null) {
            versions.put(context.business().getId() + ":" + externalKey, existing.getVersion());
        }

        CourseWriteRequest write = status == ImportRowStatus.UNCHANGED ? null
                : new CourseWriteRequest(String.valueOf(context.business().getId()), externalKey,
                        name, start, end, capacity, length, String.valueOf(org.getId()),
                        after.stream()
                                .map(group -> new CourseWriteRequest.AssigneeGroup(
                                        group.areaId(), group.userIds()))
                                .toList());
        return new CourseImportPlan.PlannedRow(rowNumber, status, key, changes, errors, warnings,
                write, existing == null ? null : existing.getId(),
                existing != null && !Objects.equals(before, after));
    }

    private Map<Long, List<Long>> currentAssignees(Long courseId) {
        Map<Long, List<Long>> byArea = new TreeMap<>();
        for (CourseAssignee row : courseAssigneeRepository.findByCourseId(courseId)) {
            byArea.computeIfAbsent(row.getAreaId(), area -> new ArrayList<>()).add(row.getUserId());
        }
        return byArea;
    }

    /** 영역 id 순으로 정렬하고 담당자가 없는 영역은 뺀다. 같은 내용이면 같은 값이 된다. */
    private static List<ImportDtos.Assignee> normalize(Map<Long, List<Long>> byArea) {
        List<ImportDtos.Assignee> groups = new ArrayList<>();
        new TreeMap<>(byArea).forEach((areaId, userIds) -> {
            if (!userIds.isEmpty()) {
                groups.add(new ImportDtos.Assignee(String.valueOf(areaId),
                        userIds.stream().distinct().sorted().map(String::valueOf).toList()));
            }
        });
        return groups;
    }

    private static Object value(Course course, Function<Course, Object> getter) {
        return course == null ? null : getter.apply(course);
    }

    private static void diff(List<ImportDtos.Change> changes, String field, Object before,
                             Object after) {
        if (!Objects.equals(before, after)) {
            changes.add(new ImportDtos.Change(field, before, after));
        }
    }

    private static ImportDtos.Issue issue(String field, String code, String message) {
        return new ImportDtos.Issue(field, code, message);
    }

    private static Set<String> splitEmails(String cell) {
        Set<String> emails = new LinkedHashSet<>();
        for (String part : cell.split(";")) {
            String email = part.trim().toLowerCase(Locale.ROOT);
            if (!email.isEmpty()) {
                emails.add(email);
            }
        }
        return emails;
    }

    private static String frequencyKey(String businessName, String externalKey) {
        return businessName + "\n" + externalKey;
    }

    private static LocalDate parseDate(String raw) {
        if (!raw.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return null;
        }
        try {
            return LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static Integer parseCapacity(String raw) {
        if (!raw.matches("\\d{1,10}")) {
            return null;
        }
        long value = Long.parseLong(raw);
        return value > Integer.MAX_VALUE ? null : (int) value;
    }

    private static int count(List<CourseImportPlan.PlannedRow> rows, ImportRowStatus status) {
        return (int) rows.stream().filter(row -> row.status() == status).count();
    }

    private static String revision(List<CourseImportPlan.PlannedRow> rows,
                                   List<CourseImportPlan.PlannedRow> missing,
                                   Map<String, Integer> versions) {
        StringBuilder sb = new StringBuilder();
        for (CourseImportPlan.PlannedRow row : rows) {
            sb.append(row.rowNumber()).append('|').append(row.status()).append('|')
                    .append(row.key()).append('|').append(row.changes()).append('|');
            row.errors().forEach(i -> sb.append(i.field()).append(':').append(i.code()).append(','));
            sb.append('|');
            row.warnings().forEach(i -> sb.append(i.field()).append(':').append(i.code()).append(','));
            sb.append('\n');
        }
        sb.append("--versions\n");
        versions.forEach((key, version) -> sb.append(key).append('=').append(version).append('\n'));
        sb.append("--missing\n");
        missing.forEach(row -> sb.append(row.existingCourseId()).append(':')
                .append(row.key()).append('\n'));
        return sha256(sb.toString());
    }

    static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
