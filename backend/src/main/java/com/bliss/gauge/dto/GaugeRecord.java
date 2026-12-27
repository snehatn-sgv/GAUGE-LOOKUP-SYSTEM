package com.bliss.gauge.dto;

import java.util.List;

public record GaugeRecord(
        String type,
        String id,
        String worksheet,
        List<GaugeColumn> columns,
        String certificateUrl,
        String certificateMessage
) {
}
