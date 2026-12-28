package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.service.LogExportService;
import in.forgesoft.forgeboard.service.TaskHistoryService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
public class TaskHistoryController {
    private final TaskHistoryService history;
    private final LogExportService export;

    public TaskHistoryController(TaskHistoryService history, LogExportService export) {
        this.history = history;
        this.export = export;
    }

    @GetMapping("/api/tasks/{id}/history")
    public TaskHistoryService.Lifecycle taskHistory(@PathVariable Long id) {
        return history.lifecycle(id);
    }

    @GetMapping("/api/tasks/{id}/history/export")
    public ResponseEntity<byte[]> exportTask(@PathVariable Long id) {
        return csv("task-" + id + "-log", export.byTask(null, id));
    }

    /** @param by "task" or "column" */
    @GetMapping("/api/history/export")
    public ResponseEntity<byte[]> export(@RequestParam String by, @RequestParam(required = false) Long boardId) {
        return switch (by) {
            case "task" -> csv("task-wise-logs", export.byTask(boardId, null));
            case "column" -> csv("column-wise-logs", export.byColumn(boardId));
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose task or column logs.");
        };
    }

    private static ResponseEntity<byte[]> csv(String name, String content) {
        String filename = "forgeboard-" + name + "-" + LocalDate.now() + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                // The leading byte-order mark makes Excel read the file as UTF-8.
                .body(("\uFEFF" + content).getBytes(StandardCharsets.UTF_8));
    }
}
