package com.coursemind.admin;

import com.coursemind.document.ReindexService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理接口：重建向量索引。
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final ReindexService reindexService;

    public AdminController(ReindexService reindexService) {
        this.reindexService = reindexService;
    }

    @PostMapping("/reindex")
    public ResponseEntity<Map<String, Object>> reindex() {
        reindexService.start();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("started", true));
    }
}
