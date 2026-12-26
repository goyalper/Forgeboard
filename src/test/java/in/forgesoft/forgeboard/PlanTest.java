package in.forgesoft.forgeboard;

import com.fasterxml.jackson.databind.JsonNode;
import in.forgesoft.forgeboard.domain.PaymentOrder;
import in.forgesoft.forgeboard.domain.PlanTerms;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.repo.*;
import in.forgesoft.forgeboard.service.PlanService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanTest extends ApiTestBase {
    @Autowired WorkspaceRepository workspaces;
    @Autowired PlanRepository planList;
    @Autowired PaymentOrderRepository orders;
    @Autowired PlanService plans;
    @Autowired TransactionTemplate transaction;

    private Workspace company(MockHttpSession admin) throws Exception {
        return workspaces.findById(ok(admin, "GET", "/api/me", null).get("workspace").get("id").asLong()).orElseThrow();
    }

    /** What checkout and a confirmed payment do, without the call to Razorpay. */
    private PaymentOrder buy(MockHttpSession admin, JsonNode plan) throws Exception {
        PaymentOrder order = new PaymentOrder();
        order.setProviderOrderId(UUID.randomUUID().toString());
        order.setWorkspaceId(company(admin).getId());
        order.setPlanKey(plan.get("planKey").asText());
        order.setTerms(PlanTerms.of(planList.findByPlanKey(order.getPlanKey()).orElseThrow()));
        orders.save(order);
        transaction.executeWithoutResult(t -> plans.paid(order));
        return order;
    }

    private void validUntil(MockHttpSession admin, LocalDateTime end) throws Exception {
        Workspace company = company(admin);
        company.setPaidThrough(end);
        workspaces.save(company);
    }

    private int newBoard(MockHttpSession admin) throws Exception {
        return call(admin, "POST", "/api/boards", Map.of("name", "Another")).getStatus();
    }

    @Test
    void aPurchasedPlanKeepsItsTermsUntilItEndsAndThenANewOneIsNeeded() throws Exception {
        var owner = applicationOwner();
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("", 3, true, true));
        var admin = signIn(register(), PASSWORD);
        buy(admin, plan);
        var smaller = plan("1", 1, false, false);
        smaller.put("name", "Tiny");
        smaller.put("onSale", false);
        ok(owner, "PUT", "/api/platform/plans/" + plan.get("id"), smaller);

        assertEquals(201, newBoard(admin));
        assertEquals(201, addPerson(admin, email(), "MEMBER"));
        JsonNode billing = ok(admin, "GET", "/api/billing", null);
        assertEquals("Starter", billing.get("limits").get("name").asText());
        assertEquals(LocalDate.now().plusMonths(1).toString(), billing.get("validUntil").asText().substring(0, 10));

        LocalDateTime ended = LocalDateTime.now().minusDays(1);
        validUntil(admin, ended);
        var refused = call(admin, "POST", "/api/boards", Map.of("name", "Too late"));
        assertEquals(402, refused.getStatus());
        assertEquals("Your plan ended on " + ended.format(DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH))
                + ". Choose a plan to continue editing.", refused.getErrorMessage());
        assertEquals(2, ok(admin, "GET", "/api/boards", null).size(), "existing work stays readable");

        buy(admin, plan);
        billing = ok(admin, "GET", "/api/billing", null);
        assertTrue(billing.get("hasAccess").asBoolean());
        assertEquals("Tiny", billing.get("limits").get("name").asText());
        assertEquals(402, newBoard(admin));
    }

    @Test
    void aPlanBoughtEarlyStartsWhenTheCurrentOneEnds() throws Exception {
        var owner = applicationOwner();
        JsonNode first = ok(owner, "POST", "/api/platform/plans", plan("", 1, true, true));
        var bigger = plan("", 5, true, true);
        bigger.put("name", "Bigger");
        JsonNode second = ok(owner, "POST", "/api/platform/plans", bigger);
        var admin = signIn(register(), PASSWORD);
        buy(admin, first);
        buy(admin, second);

        JsonNode billing = ok(admin, "GET", "/api/billing", null);
        assertEquals("Starter Bigger", billing.get("limits").get("name").asText() + " " + billing.get("upcomingPlan").asText());
        assertEquals(LocalDate.now().plusMonths(1).plusMonths(1).toString(), billing.get("upcomingUntil").asText().substring(0, 10));
        assertEquals(402, newBoard(admin));
        assertEquals(409, call(admin, "POST", "/api/billing/checkout", Map.of("plan", second.get("planKey").asText())).getStatus());

        Workspace company = company(admin);
        company.setPaidThrough(LocalDateTime.now().minusMinutes(1));
        workspaces.save(company);
        billing = ok(admin, "GET", "/api/billing", null);
        assertEquals("Bigger", billing.get("limits").get("name").asText());
        assertTrue(billing.get("hasAccess").asBoolean() && billing.get("upcomingPlan").isNull());
        assertEquals(201, newBoard(admin));
    }

    @Test
    void theApplicationOwnerGivesACompanyAPlanPaidOutsideTheApp() throws Exception {
        var owner = applicationOwner();
        var hidden = plan("", 1, true, true);
        hidden.put("onSale", false);
        JsonNode deal = ok(owner, "POST", "/api/platform/plans", hidden), other = ok(owner, "POST", "/api/platform/plans", plan("", 5, true, true));
        var admin = signIn(register(), PASSWORD);
        String path = "/api/platform/workspaces/" + company(admin).getId() + "/plan", key = deal.get("planKey").asText();
        String lastDay = LocalDate.now().plusMonths(3).toString();
        PaymentOrder paid = buy(admin, other), queued = buy(admin, other);

        assertEquals(403, call(admin, "PUT", path, Map.of("plan", key, "validUntil", lastDay)).getStatus());
        ok(owner, "PUT", path, Map.of("plan", key, "validUntil", lastDay, "amount", "1500"));
        JsonNode billing = ok(admin, "GET", "/api/billing", null);
        assertEquals(lastDay + "T23:59:59", billing.get("validUntil").asText());
        assertEquals(1, billing.get("limits").get("maxBoards").asInt());
        assertEquals(LocalDate.parse(lastDay).plusMonths(1).toString(), billing.get("upcomingUntil").asText().substring(0, 10));
        JsonNode record = ok(admin, "GET", "/api/billing/payments", null).get(0);
        assertEquals("MANUAL 150000", record.get("status").asText() + " " + record.get("amountPaise").asLong());
        assertEquals(record.get("id"), ok(owner, "GET", "/api/platform/payments", null).get(0).get("id"));
        assertEquals(409, call(owner, "POST", "/api/platform/payments/" + record.get("id") + "/refund", Map.of()).getStatus());

        transaction.executeWithoutResult(t -> { plans.refunded(paid); plans.refunded(queued); });
        assertTrue(company(admin).hasAccess(), "refunding the replaced plan leaves the assigned one alone");

        for (var bad : List.of(Map.of("plan", "TRIAL", "validUntil", lastDay), Map.of("plan", key), Map.of("plan", key, "validUntil", LocalDate.now().minusDays(1).toString()),
                Map.of("plan", key, "validUntil", lastDay, "amount", "-5"))) {
            assertEquals(400, call(owner, "PUT", path, bad).getStatus(), bad.toString());
        }
        assertEquals(404, call(owner, "PUT", "/api/platform/workspaces/99999999/plan", Map.of("plan", key, "validUntil", lastDay)).getStatus());
    }

    @Test
    void aRefundOnlyTakesBackThePlanItPaidFor() throws Exception {
        var owner = applicationOwner();
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("", "", true, true));
        var admin = signIn(register(), PASSWORD);
        PaymentOrder current = buy(admin, plan), early = buy(admin, plan);
        transaction.executeWithoutResult(t -> plans.refunded(early));
        assertTrue(company(admin).hasAccess());
        assertNull(company(admin).upcomingPlan());
        PaymentOrder again = buy(admin, plan);
        transaction.executeWithoutResult(t -> plans.refunded(current));
        assertTrue(company(admin).hasAccess(), "the plan bought early takes over");
        transaction.executeWithoutResult(t -> plans.refunded(again));
        assertFalse(company(admin).hasAccess());
    }

    @Test
    void companiesThatPaidBeforePlansCouldChangeKeepTheirTerms() throws Exception {
        var owner = applicationOwner();
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("", 4, true, true));
        var admin = companyOn(plan);
        Workspace company = company(admin);
        company.setSubscriptionStatus("ACTIVE");
        company.setPaidThrough(LocalDateTime.now().plusDays(9));
        workspaces.save(company);
        plans.afterSingletonsInstantiated();
        ok(owner, "PUT", "/api/platform/plans/" + plan.get("id"), plan("", 1, true, true));
        plans.afterSingletonsInstantiated();
        assertEquals(4, ok(admin, "GET", "/api/billing", null).get("limits").get("maxBoards").asInt());
    }

    private MockHttpSession applicationOwner() throws Exception {
        String email = register();
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.setPlatformRole("PLATFORM_OWNER");
        users.save(user);
        return signIn(email, PASSWORD);
    }

    private static Map<String, Object> plan(Object people, Object boards, boolean managers, boolean employees) {
        Map<String, Object> plan = new HashMap<>(Map.of("name", "Starter", "description", "Small teams", "price", "149.50",
                "managersSetUpBoards", managers, "employeesSetUpBoards", employees, "onSale", true));
        plan.put("maxPeople", people);
        plan.put("maxBoards", boards);
        return plan;
    }

    /** A new company trying this plan, so it follows edits. */
    private MockHttpSession companyOn(JsonNode plan) throws Exception {
        String email = register();
        Long owner = users.findByEmailIgnoreCase(email).orElseThrow().getId();
        var company = workspaces.findAll().stream().filter(w -> w.getOwnerId().equals(owner)).findFirst().orElseThrow();
        company.setPlanKey(plan.get("planKey").asText());
        workspaces.save(company);
        return signIn(email, PASSWORD);
    }

    private int addPerson(MockHttpSession admin, String email, String role) throws Exception {
        return call(admin, "POST", "/api/members", Map.of("name", "New Person", "email", email, "password", PASSWORD, "role", role)).getStatus();
    }

    private static String email() {
        return "plan-" + UUID.randomUUID() + "@example.com";
    }

    @Test
    void onlyTheApplicationOwnerManagesPlans() throws Exception {
        var owner = applicationOwner();
        var companyAdmin = signIn(register(), PASSWORD);
        long id = ok(owner, "POST", "/api/platform/plans", plan("5", "", true, false)).get("id").asLong();
        assertEquals(403, call(companyAdmin, "GET", "/api/platform/plans", null).getStatus());
        assertEquals(403, call(companyAdmin, "POST", "/api/platform/plans", plan("", "", true, true)).getStatus());
        assertEquals(403, call(companyAdmin, "PUT", "/api/platform/plans/" + id, plan("", "", true, true)).getStatus());
    }

    @Test
    void limitsStopNewPeopleAndBoardsAndFollowEditsAtOnce() throws Exception {
        var owner = applicationOwner();
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("2", 2, true, true));
        var admin = companyOn(plan);
        assertEquals(201, addPerson(admin, email(), "MEMBER"));
        String third = email();
        assertEquals(402, addPerson(admin, third, "MEMBER"));
        assertFalse(users.existsByEmailIgnoreCase(third));
        ok(admin, "POST", "/api/boards", Map.of("name", "Second"));
        assertEquals(402, call(admin, "POST", "/api/boards", Map.of("name", "Third")).getStatus());

        JsonNode billing = ok(admin, "GET", "/api/billing", null);
        assertEquals("Starter 2 2", billing.get("limits").get("name").asText() + " " + billing.get("people").asInt() + " " + billing.get("boards").asInt());

        ok(owner, "PUT", "/api/platform/plans/" + plan.get("id"), plan("", 1, true, true));
        assertEquals(201, addPerson(admin, third, "MEMBER"));
        assertEquals(2, ok(admin, "GET", "/api/boards", null).size(), "a lower limit keeps existing boards");
    }

    @Test
    void thePlanDecidesWhichRolesSetUpBoards() throws Exception {
        var owner = applicationOwner();
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("", "", true, false));
        var admin = companyOn(plan);
        String managerEmail = email(), employeeEmail = email();
        addPerson(admin, managerEmail, "MANAGER");
        addPerson(admin, employeeEmail, "MEMBER");
        var manager = signIn(managerEmail, PASSWORD);
        var employee = signIn(employeeEmail, PASSWORD);
        long board = firstBoard(admin), group = column(admin, board, 0), last = column(admin, board, 3);

        assertFalse(ok(employee, "GET", "/api/me", null).get("canSetUpBoards").asBoolean());
        assertEquals(403, call(employee, "POST", "/api/boards", Map.of("name", "Mine")).getStatus());
        assertEquals(403, call(employee, "PATCH", "/api/boards/" + board, Map.of("name", "Mine")).getStatus());
        assertEquals(403, call(employee, "DELETE", "/api/boards/" + board, null).getStatus());
        assertEquals(403, call(employee, "POST", "/api/boards/" + board + "/columns", Map.of("name", "Mine")).getStatus());
        assertEquals(403, call(employee, "PATCH", "/api/columns/" + group, Map.of("name", "Mine")).getStatus());
        assertEquals(403, call(employee, "PUT", "/api/boards/" + board + "/columns/order", Map.of("columnIds", List.of())).getStatus());
        assertEquals(403, call(employee, "DELETE", "/api/columns/" + group, null).getStatus());
        long task = createTask(employee, board, Map.of("title", "Still my work", "columnId", group));
        ok(employee, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", last, "position", 0));

        assertTrue(ok(manager, "GET", "/api/me", null).get("canSetUpBoards").asBoolean());
        ok(manager, "PATCH", "/api/columns/" + group, Map.of("name", "Next up"));
        ok(owner, "PUT", "/api/platform/plans/" + plan.get("id"), plan("", "", false, false));
        assertEquals(403, call(manager, "PATCH", "/api/columns/" + group, Map.of("name", "Later")).getStatus());
        ok(admin, "PATCH", "/api/columns/" + group, Map.of("name", "Later"));
    }

    @Test
    void hiddenPlansCannotBeChosenAndBadValuesAreRefused() throws Exception {
        var owner = applicationOwner();
        var admin = signIn(register(), PASSWORD);
        JsonNode plan = ok(owner, "POST", "/api/platform/plans", plan("", "", true, true));
        assertEquals(14950, plan.get("pricePaise").asLong());
        assertTrue(ok(admin, "GET", "/api/billing", null).get("plans").findValuesAsText("planKey").contains(plan.get("planKey").asText()));

        var hidden = plan("", "", true, true);
        hidden.put("onSale", false);
        ok(owner, "PUT", "/api/platform/plans/" + plan.get("id"), hidden);
        assertFalse(ok(admin, "GET", "/api/billing", null).get("plans").findValuesAsText("planKey").contains(plan.get("planKey").asText()));
        assertEquals(400, call(admin, "POST", "/api/billing/checkout", Map.of("plan", plan.get("planKey").asText())).getStatus());
        assertEquals(400, call(admin, "POST", "/api/billing/checkout", Map.of("plan", "TRIAL")).getStatus());

        for (var bad : Map.of("name", "x", "price", "0", "maxPeople", "-1", "maxBoards", "2.5").entrySet()) {
            var body = plan("", "", true, true);
            body.put(bad.getKey(), bad.getValue());
            assertEquals(400, call(owner, "POST", "/api/platform/plans", body).getStatus(), bad.getKey());
        }
    }

    @Test
    void theOriginalPlansStartWithoutLimitsAndTheTrialStaysFree() throws Exception {
        var owner = applicationOwner();
        JsonNode trial = null;
        for (JsonNode row : ok(owner, "GET", "/api/platform/plans", null)) {
            JsonNode plan = row.get("plan");
            if (List.of("TRIAL", "PRO", "BUSINESS").contains(plan.get("planKey").asText())) {
                assertTrue(plan.get("maxPeople").isNull() && plan.get("maxBoards").isNull() && plan.get("employeesSetUpBoards").asBoolean());
            }
            if ("TRIAL".equals(plan.get("planKey").asText())) trial = plan;
        }
        var edit = plan("", "", true, true);
        edit.put("name", "Free trial");
        JsonNode saved = ok(owner, "PUT", "/api/platform/plans/" + trial.get("id"), edit);
        assertEquals(0, saved.get("pricePaise").asLong());
        assertFalse(saved.get("onSale").asBoolean());
    }
}
