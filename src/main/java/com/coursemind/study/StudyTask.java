package com.coursemind.study;

import java.time.Instant;

/**
 * 每日学习任务。
 */
public record StudyTask(
        String id,
        String planDate,
        String title,
        int estMinutes,
        String status,
        int sortOrder,
        Instant createdAt) {
}
