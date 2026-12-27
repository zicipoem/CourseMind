package com.coursemind.study;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考试信息与每日任务接口。
 */
@RestController
@RequestMapping("/api")
public class StudyController {

    private final StudyService studyService;

    public StudyController(StudyService studyService) {
        this.studyService = studyService;
    }

    public record ExamRequest(String title, String examDate, String startTime,
                              Integer durationMinutes, String location, String seatNo, String notes) {
    }

    public record TaskCreateRequest(String title, String planDate, Integer estMinutes) {
    }

    public record TaskUpdateRequest(String title, Integer estMinutes, String status) {
    }

    @GetMapping("/exam")
    public ResponseEntity<ExamInfo> exam() {
        return studyService.exam()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.<ExamInfo>noContent().build());
    }

    @PutMapping("/exam")
    public ExamInfo saveExam(@RequestBody ExamRequest request) {
        return studyService.saveExam(request.title(), request.examDate(), request.startTime(),
                request.durationMinutes(), request.location(), request.seatNo(), request.notes());
    }

    @DeleteMapping("/exam")
    public ResponseEntity<Void> deleteExam() {
        studyService.deleteExam();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tasks")
    public Map<String, Object> tasks(@RequestParam(required = false) String date) {
        return studyService.tasks(date);
    }

    @PostMapping("/tasks")
    public Map<String, Object> addTask(@RequestBody TaskCreateRequest request) {
        return studyService.addTask(request.title(), request.planDate(), request.estMinutes());
    }

    @PatchMapping("/tasks/{id}")
    public Map<String, Object> updateTask(@PathVariable String id, @RequestBody TaskUpdateRequest request) {
        return studyService.updateTask(id, request.title(), request.estMinutes(), request.status());
    }

    @DeleteMapping("/tasks/{id}")
    public ResponseEntity<Void> deleteTask(@PathVariable String id) {
        studyService.deleteTask(id);
        return ResponseEntity.noContent().build();
    }
}
