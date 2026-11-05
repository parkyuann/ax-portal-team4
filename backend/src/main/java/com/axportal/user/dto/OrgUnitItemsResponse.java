package com.axportal.user.dto;

import java.util.List;

/** AUTH09. 재신청 때 고를 수 있는 조직. 식별자와 이름만 내보낸다. */
public record OrgUnitItemsResponse(List<Item> items) {

    public record Item(String id, String name) {
    }
}