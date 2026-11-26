package com.axportal.transfer;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 설정 가져오기(IMP06)의 종류별 처리. 파일 묶음 검사는 SettingsImportPlanner가 하고,
 * 종류마다 달라지는 계획과 적용만 이 인터페이스로 나눈다.
 */
public interface SettingsKindHandler {

    ImportKind kind();

    /** records를 현재 DB와 견준다. 업무 데이터는 바꾸지 않는다. */
    SettingsImportPlan plan(Long actorId, List<Map<String, Object>> records);

    /** 호출하는 쪽의 트랜잭션 안에서 ADD·CHANGE 행을 적용한다. keepKeys의 CHANGE 행은 건너뛴다. */
    Applied apply(Long actorId, SettingsImportPlan plan, Set<String> keepKeys);

    record Applied(int added, int changed) {
    }
}
