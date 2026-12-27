package com.coursemind.study;

import java.time.Instant;

/**
 * 当前考试的完整信息。单用户场景下只保留一条 id=current 的记录。
 */
public record ExamInfo(
        String id,
        String title,
        String examDate,
        String startTime,
        int durationMinutes,
        String location,
        String seatNo,
        String notes,
        Instant updatedAt) {
}
