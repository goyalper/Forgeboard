package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.WorkspaceService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/company")
public class CompanyController {
    private final WorkspaceService current;
    private final CompanyCodes codes;

    public CompanyController(WorkspaceService current, CompanyCodes codes) {
        this.current = current;
        this.codes = codes;
    }

    @PatchMapping
    public Map<String, String> changeCode(@RequestBody Map<String, String> body) {
        current.requireWritable();
        current.requireAdmin();
        return Map.of("code", codes.change(current.currentWorkspace(), body.getOrDefault("code", "")));
    }
}
