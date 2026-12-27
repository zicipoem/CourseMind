package com.coursemind.study;

import com.coursemind.db.Db;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 考试信息与每日任务的 SQLite 读写。
 */
@Repository
public class StudyRepository {

    public static final String CURRENT_EXAM_ID = "current";

    private final Db db;

    public StudyRepository(Db db) {
        this.db = db;
    }

    public Optional<ExamInfo> exam() {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT * FROM exam_info WHERE id=?")) {
                ps.setString(1, CURRENT_EXAM_ID);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapExam(rs)) : Optional.<ExamInfo>empty();
                }
            }
        });
    }

    public void saveExam(ExamInfo exam) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT OR REPLACE INTO exam_info
                    (id,title,exam_date,start_time,duration_minutes,location,seat_no,notes,updated_at)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, exam.id());
                ps.setString(2, exam.title());
                ps.setString(3, exam.examDate());
                ps.setString(4, exam.startTime());
                ps.setInt(5, exam.durationMinutes());
                ps.setString(6, exam.location());
                ps.setString(7, exam.seatNo());
                ps.setString(8, exam.notes());
                ps.setString(9, exam.updatedAt().toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void deleteExam() {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM exam_info WHERE id=?")) {
                ps.setString(1, CURRENT_EXAM_ID);
                ps.executeUpdate();
            }
            return null;
        });
    }

    public List<StudyTask> tasks(String date) {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT * FROM study_task WHERE plan_date=? ORDER BY sort_order, created_at")) {
                ps.setString(1, date);
                try (ResultSet rs = ps.executeQuery()) {
                    List<StudyTask> list = new ArrayList<>();
                    while (rs.next()) {
                        list.add(mapTask(rs));
                    }
                    return list;
                }
            }
        });
    }

    public Optional<StudyTask> task(String id) {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT * FROM study_task WHERE id=?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(mapTask(rs)) : Optional.<StudyTask>empty();
                }
            }
        });
    }

    public int nextSortOrder(String date) {
        return db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT COALESCE(MAX(sort_order), 0) + 1 FROM study_task WHERE plan_date=?")) {
                ps.setString(1, date);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 1;
                }
            }
        });
    }

    public void insertTask(StudyTask task) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("""
                    INSERT INTO study_task
                    (id,plan_date,title,est_minutes,status,sort_order,created_at)
                    VALUES (?,?,?,?,?,?,?)
                    """)) {
                ps.setString(1, task.id());
                ps.setString(2, task.planDate());
                ps.setString(3, task.title());
                ps.setInt(4, task.estMinutes());
                ps.setString(5, task.status());
                ps.setInt(6, task.sortOrder());
                ps.setString(7, task.createdAt().toString());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void updateTask(StudyTask task) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("""
                    UPDATE study_task SET title=?, est_minutes=?, status=? WHERE id=?
                    """)) {
                ps.setString(1, task.title());
                ps.setInt(2, task.estMinutes());
                ps.setString(3, task.status());
                ps.setString(4, task.id());
                ps.executeUpdate();
            }
            return null;
        });
    }

    public void deleteTask(String id) {
        db.query(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM study_task WHERE id=?")) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
            return null;
        });
    }

    private ExamInfo mapExam(ResultSet rs) throws SQLException {
        return new ExamInfo(
                rs.getString("id"),
                rs.getString("title"),
                rs.getString("exam_date"),
                rs.getString("start_time"),
                rs.getInt("duration_minutes"),
                rs.getString("location"),
                rs.getString("seat_no"),
                rs.getString("notes"),
                Instant.parse(rs.getString("updated_at")));
    }

    private StudyTask mapTask(ResultSet rs) throws SQLException {
        return new StudyTask(
                rs.getString("id"),
                rs.getString("plan_date"),
                rs.getString("title"),
                rs.getInt("est_minutes"),
                rs.getString("status"),
                rs.getInt("sort_order"),
                Instant.parse(rs.getString("created_at")));
    }
}
