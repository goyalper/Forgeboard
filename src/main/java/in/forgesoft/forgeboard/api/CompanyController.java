package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.domain.CompanyDetails;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.WorkspaceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The company's own profile, for its tech admins. The logo is handled by PictureController. */
@RestController
@RequestMapping("/api/company")
public class CompanyController {
    private final WorkspaceService current;
    private final CompanyCodes codes;
    private final WorkspaceRepository workspaces;

    public CompanyController(WorkspaceService current, CompanyCodes codes, WorkspaceRepository workspaces) {
        this.current = current;
        this.codes = codes;
        this.workspaces = workspaces;
    }

    @GetMapping
    public Map<String, String> profile() {
        current.requireAdmin();
        return view(current.currentWorkspace());
    }

    @PatchMapping
    public Map<String, String> changeCode(@RequestBody Map<String, String> body) {
        current.requireWritable();
        current.requireAdmin();
        return Map.of("code", codes.change(current.currentWorkspace(), body.getOrDefault("code", "")));
    }

    /** Replaces the name and all details; a missing or blank detail is cleared. */
    @PutMapping
    public Map<String, String> save(@RequestBody Map<String, String> body) {
        current.requireWritable();
        current.requireAdmin();
        String name = text(body, "name", 100);
        if (name.length() < 2) throw bad("Enter your company's name.");
        String email = text(body, "email", 180);
        if (!email.isEmpty() && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw bad("Enter a valid email address.");
        String website = text(body, "website", 190);
        if (!website.isEmpty()) {
            if (!website.contains("://")) website = "https://" + website;
            if (!website.matches("(?i)https?://[^\\s/.]+\\.[^\\s]+")) throw bad("Enter a valid website, such as www.example.com.");
        }
        String gstin = text(body, "gstin", 40).replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        if (!gstin.isEmpty() && !gstin.matches("\\d{2}[A-Z]{5}\\d{4}[A-Z][1-9A-Z]Z[0-9A-Z]")) {
            throw bad("A GST number has 15 characters, such as 27ABCDE1234F1Z5.");
        }
        Workspace company = current.currentWorkspace();
        company.setName(name);
        company.setDetails(new CompanyDetails(text(body, "address", 500), text(body, "phone", 40), email, website, gstin));
        return view(workspaces.save(company));
    }

    private static Map<String, String> view(Workspace company) {
        CompanyDetails details = company.getDetails();
        Map<String, String> view = new LinkedHashMap<>();
        view.put("name", company.getName());
        view.put("code", company.getCompanyCode());
        view.put("logo", company.getLogoUrl());
        view.put("address", blank(details.address()));
        view.put("phone", blank(details.phone()));
        view.put("email", blank(details.email()));
        view.put("website", blank(details.website()));
        view.put("gstin", blank(details.gstin()));
        return view;
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }

    private static String text(Map<String, String> body, String key, int max) {
        String value = blank(body.get(key)).trim();
        if (value.length() > max) throw bad("Keep this to " + max + " characters or fewer.");
        return value;
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
