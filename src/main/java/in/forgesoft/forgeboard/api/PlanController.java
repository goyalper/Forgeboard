package in.forgesoft.forgeboard.api;

import in.forgesoft.forgeboard.domain.Plan;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.repo.PlanRepository;
import in.forgesoft.forgeboard.repo.WorkspaceRepository;
import in.forgesoft.forgeboard.service.CompanyCodes;
import in.forgesoft.forgeboard.service.PlanService;
import in.forgesoft.forgeboard.service.WorkspaceService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.stream.Collectors;

/** Plan management for the application owner. Plans are taken off sale rather than deleted, because companies and payments refer to them. */
@RestController
@RequestMapping("/api/platform")
public class PlanController {
    private final PlanRepository plans;
    private final WorkspaceRepository workspaces;
    private final WorkspaceService current;
    private final PlanService service;

    public PlanController(PlanRepository plans, WorkspaceRepository workspaces, WorkspaceService current, PlanService service) {
        this.plans = plans;
        this.workspaces = workspaces;
        this.current = current;
        this.service = service;
    }

    @GetMapping("/plans")
    public List<Map<String, Object>> all() {
        current.requirePlatformOwner();
        Map<String, Long> companies = workspaces.findAll().stream().collect(Collectors.groupingBy(Workspace::getPlanKey, Collectors.counting()));
        return plans.findAllByOrderByPricePaiseAscIdAsc().stream()
                .map(p -> Map.<String, Object>of("plan", p, "companies", companies.getOrDefault(p.getPlanKey(), 0L))).toList();
    }

    @PostMapping("/plans")
    @ResponseStatus(HttpStatus.CREATED)
    public Plan create(@RequestBody Map<String, Object> body) {
        current.requirePlatformOwner();
        Plan plan = new Plan();
        apply(plan, body);
        String base = CompanyCodes.normalize(plan.getName()).replace('-', '_').toUpperCase(Locale.ROOT);
        if (base.isEmpty()) base = "PLAN";
        String key = base;
        for (int i = 2; plans.existsByPlanKey(key); i++) key = base + "_" + i;
        plan.setPlanKey(key);
        return plans.save(plan);
    }

    @PutMapping("/plans/{id}")
    public Plan update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        current.requirePlatformOwner();
        Plan plan = plans.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Plan not found."));
        apply(plan, body);
        return plans.save(plan);
    }

    /** Hidden plans can be given too, which allows a private deal for one company. */
    @PutMapping("/workspaces/{id}/plan")
    public Map<String, Object> assign(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        current.requirePlatformOwner();
        Plan plan = plans.findByPlanKey(text(body, "plan")).filter(p -> !Plan.TRIAL.equals(p.getPlanKey())).orElseThrow(() -> bad("Choose a plan."));
        LocalDate lastDay;
        try {
            lastDay = LocalDate.parse(text(body, "validUntil"));
        } catch (DateTimeParseException invalid) {
            throw bad("Choose the last day of the plan.");
        }
        LocalDate today = LocalDate.now();
        if (lastDay.isBefore(today) || lastDay.isAfter(today.plusYears(10))) throw bad("The last day must be from today to 10 years from now.");
        String amount = text(body, "amount");
        long received = amount.isEmpty() || amount.matches("0+(\\.0+)?") ? 0 : paise(amount, "Enter the amount received, from ₹1 to ₹10,00,000, or leave it empty.");
        Workspace company = service.assign(id, plan, lastDay, received);
        return Map.of("plan", plan.getName(), "validUntil", company.validUntil());
    }

    private static void apply(Plan plan, Map<String, Object> body) {
        String name = text(body, "name"), description = text(body, "description");
        if (name.length() < 2 || name.length() > 60) throw bad("Enter a plan name of 2 to 60 characters.");
        if (description.length() > 300) throw bad("Keep the description under 300 characters.");
        plan.setName(name);
        plan.setDescription(description);
        plan.setMaxPeople(limit(body, "maxPeople"));
        plan.setMaxBoards(limit(body, "maxBoards"));
        plan.setManagersSetUpBoards(Boolean.TRUE.equals(body.get("managersSetUpBoards")));
        plan.setEmployeesSetUpBoards(Boolean.TRUE.equals(body.get("employeesSetUpBoards")));
        if (Plan.TRIAL.equals(plan.getPlanKey())) return; // free, and given to every new company
        plan.setPricePaise(paise(text(body, "price"), "Enter a monthly price from ₹1 to ₹10,00,000."));
        plan.setOnSale(Boolean.TRUE.equals(body.get("onSale")));
    }

    private static long paise(String rupees, String problem) {
        try {
            long paise = new BigDecimal(rupees).movePointRight(2).longValueExact();
            if (paise >= 100 && paise <= 100_000_000L) return paise;
        } catch (ArithmeticException | NumberFormatException invalid) {
            // Reported below, like a price outside the range.
        }
        throw bad(problem);
    }

    /** A whole number, or null for no limit. */
    private static Integer limit(Map<String, Object> body, String field) {
        String value = text(body, field);
        if (value.isEmpty()) return null;
        if (!value.matches("[1-9][0-9]{0,5}")) throw bad("Limits must be whole numbers from 1 to 999999, or empty for no limit.");
        return Integer.valueOf(value);
    }

    private static String text(Map<String, Object> body, String field) {
        return body.get(field) == null ? "" : body.get(field).toString().trim();
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
