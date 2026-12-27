package com.coursemind.study;

import com.coursemind.common.BusinessException;
import com.coursemind.common.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 考试信息与每日任务的核心逻辑。
 * <p>日期、时长等可直接校验的规则由代码完成，不依赖模型。</p>
 */
@Service
public class StudyService {

    private static final DateTimeFormatter TIME_IN = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter TIME_OUT = DateTimeFormatter.ofPattern("HH:mm");

    private final StudyRepository repository;

    public StudyService(StudyRepository repository) {
        this.repository = repository;
    }

    public Optional<ExamInfo> exam() {
        return repository.exam();
    }

    public ExamInfo saveExam(String title, String examDate, String startTime,
                             Integer durationMinutes, String location, String seatNo, String notes) {
        String normalizedTitle = requireTitle(title, "考试名称不能为空", 80);
        String normalizedDate = normalizeDate(examDate, "考试日期格式应为 yyyy-MM-dd");
        if (startTime == null || startTime.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "考试开始时间不能为空");
        }
        String normalizedTime;
        try {
            normalizedTime = LocalTime.parse(startTime.trim(), TIME_IN).format(TIME_OUT);
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "考试开始时间格式应为 HH:mm");
        }
        int duration = durationMinutes == null ? 120 : durationMinutes;
        if (duration < 1 || duration > 600) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "考试时长应在 1–600 分钟之间");
        }
        ExamInfo exam = new ExamInfo(
                StudyRepository.CURRENT_EXAM_ID,
                normalizedTitle,
                normalizedDate,
                normalizedTime,
                duration,
                trimToNull(location),
                trimToNull(seatNo),
                limit(trimToNull(notes), 500),
                Instant.now());
        repository.saveExam(exam);
        return exam;
    }

    public void deleteExam() {
        repository.deleteExam();
    }

    public Map<String, Object> tasks(String date) {
        String normalizedDate = date == null || date.isBlank()
                ? LocalDate.now().toString()
                : normalizeDate(date, "任务日期格式应为 yyyy-MM-dd");
        List<StudyTask> tasks = repository.tasks(normalizedDate);
        List<Map<String, Object>> items = new ArrayList<>();
        int done = 0;
        int totalMinutes = 0;
        int doneMinutes = 0;
        for (StudyTask task : tasks) {
            items.add(taskMap(task));
            totalMinutes += task.estMinutes();
            if ("DONE".equals(task.status())) {
                done++;
                doneMinutes += task.estMinutes();
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("date", normalizedDate);
        result.put("items", items);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", tasks.size());
        stats.put("done", done);
        stats.put("todo", tasks.size() - done);
        stats.put("progress", tasks.isEmpty() ? 0 : Math.round(done * 100.0 / tasks.size()));
        stats.put("totalMinutes", totalMinutes);
        stats.put("doneMinutes", doneMinutes);
        result.put("stats", stats);
        return result;
    }

    public Map<String, Object> addTask(String title, String planDate, Integer estMinutes) {
        String normalizedTitle = requireTitle(title, "任务内容不能为空", 120);
        String date = planDate == null || planDate.isBlank()
                ? LocalDate.now().toString()
                : normalizeDate(planDate, "任务日期格式应为 yyyy-MM-dd");
        int minutes = estMinutes == null ? 30 : estMinutes;
        if (minutes < 5 || minutes > 600) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "预计时长应在 5–600 分钟之间");
        }
        StudyTask task = new StudyTask(
                "task_" + UUID.randomUUID().toString().replace("-", ""),
                date, normalizedTitle, minutes, "TODO",
                repository.nextSortOrder(date), Instant.now());
        repository.insertTask(task);
        return taskMap(task);
    }

    public Map<String, Object> updateTask(String id, String title, Integer estMinutes, String status) {
        StudyTask current = repository.task(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST, "任务不存在"));
        String newTitle = title == null ? current.title() : requireTitle(title, "任务内容不能为空", 120);
        int newMinutes = estMinutes == null ? current.estMinutes() : estMinutes;
        if (newMinutes < 5 || newMinutes > 600) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "预计时长应在 5–600 分钟之间");
        }
        String newStatus = status == null ? current.status() : status;
        if (!"TODO".equals(newStatus) && !"DONE".equals(newStatus)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "任务状态只能是 TODO 或 DONE");
        }
        StudyTask updated = new StudyTask(current.id(), current.planDate(), newTitle,
                newMinutes, newStatus, current.sortOrder(), current.createdAt());
        repository.updateTask(updated);
        return taskMap(updated);
    }

    public void deleteTask(String id) {
        repository.deleteTask(id);
    }

    private Map<String, Object> taskMap(StudyTask task) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", task.id());
        map.put("planDate", task.planDate());
        map.put("title", task.title());
        map.put("estMinutes", task.estMinutes());
        map.put("status", task.status());
        map.put("sortOrder", task.sortOrder());
        return map;
    }

    private String requireTitle(String value, String message, int max) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "内容不能超过 " + max + " 个字");
        }
        return trimmed;
    }

    private String normalizeDate(String value, String message) {
        try {
            return LocalDate.parse(value == null ? "" : value.trim()).toString();
        } catch (DateTimeParseException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, message);
        }
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String limit(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
