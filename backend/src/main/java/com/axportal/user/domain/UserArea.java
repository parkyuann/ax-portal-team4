package com.axportal.user.domain;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 사용자의 담당 영역. 복합 기본키 (user_id, area_id). */
@Entity
@Table(name = "user_areas")
@IdClass(UserArea.Pk.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserArea {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "area_id")
    private Long areaId;

    public static UserArea of(Long userId, Long areaId) {
        UserArea userArea = new UserArea();
        userArea.userId = userId;
        userArea.areaId = areaId;
        return userArea;
    }

    @EqualsAndHashCode
    @NoArgsConstructor
    public static class Pk implements Serializable {
        private Long userId;
        private Long areaId;
    }
}