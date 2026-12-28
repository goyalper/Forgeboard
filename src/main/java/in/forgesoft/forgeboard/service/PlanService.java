package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.PaymentOrder;
import in.forgesoft.forgeboard.domain.Plan;
import in.forgesoft.forgeboard.domain.PlanTerms;
import in.forgesoft.forgeboard.domain.Workspace;
import in.forgesoft.forgeboard.domain.WorkspaceMember;
import in.forgesoft.forgeboard.repo.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;

/** Applies the limits of the signed-in company's plan. */
@Service
public class PlanService implements SmartInitializingSingleton {
    private final PlanRepository plans;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final BoardRepository boards;
    private final WorkspaceService current;
    private final PaymentOrderRepository orders;

    public PlanService(PlanRepository plans, WorkspaceRepository workspaces, WorkspaceMemberRepository members,
                       BoardRepository boards, WorkspaceService current, PaymentOrderRepository orders) {
        this.plans = plans;
        this.workspaces = workspaces;
        this.members = members;
        this.boards = boards;
        this.current = current;
        this.orders = orders;
    }

    /** Creates the original plans without limits, so nothing changes for a company until the application owner sets one. */
    @Override
    public void afterSingletonsInstantiated() {
        addIfMissing(Plan.TRIAL, "Free trial", "Try everything before choosing a plan.", 0);
        addIfMissing("PRO", "Professional", "For small teams running everyday work.", 29900);
        addIfMissing("BUSINESS", "Business", "For growing teams that need more control, with the priority support queue.", 79900);
        // Companies that paid before plans could change keep what they have now until their plan ends.
        workspaces.findAll().stream().filter(w -> !w.onTrial() && w.getTerms() == null).forEach(w -> {
            w.setTerms(PlanTerms.of(live(w)));
            workspaces.save(w);
        });
    }

    private void addIfMissing(String key, String name, String description, long pricePaise) {
        if (plans.existsByPlanKey(key)) return;
        Plan plan = new Plan();
        plan.setPlanKey(key);
        plan.setName(name);
        plan.setDescription(description);
        plan.setPricePaise(pricePaise);
        plan.setOnSale(pricePaise > 0);
        plans.save(plan);
    }

    /** A purchased plan as it was bought; a trial follows the plan as it is now. */
    public PlanTerms of(Workspace workspace) {
        return workspace.onTrial() || workspace.getTerms() == null ? PlanTerms.of(live(workspace)) : workspace.getTerms();
    }

    /** Gives the company what a captured payment paid for. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Workspace paid(PaymentOrder order) {
        Workspace company = workspaces.lockById(order.getWorkspaceId()).orElseThrow();
        PlanTerms terms = order.getTerms() != null ? order.getTerms() : PlanTerms.of(plans.findByPlanKey(order.getPlanKey()).orElseThrow());
        company.buy(order.getPlanKey(), terms, order.getId());
        return workspaces.save(company);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void refunded(PaymentOrder order) {
        Workspace company = workspaces.lockById(order.getWorkspaceId()).orElseThrow();
        company.refund(order.getId());
        workspaces.save(company);
    }

    /** Gives a company a plan that was paid for outside the app, or for free, and keeps a record of it with the payments. */
    @Transactional
    public Workspace assign(Long companyId, Plan plan, LocalDate lastDay, long receivedPaise) {
        Workspace company = workspaces.lockById(companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Company not found."));
        PaymentOrder order = new PaymentOrder();
        order.setWorkspaceId(companyId);
        order.setPlanKey(plan.getPlanKey());
        order.setTerms(PlanTerms.of(plan));
        order.setAmountPaise(receivedPaise);
        order.setStatus("MANUAL");
        order.setPaidAt(Instant.now());
        orders.save(order);
        company.assign(plan.getPlanKey(), order.getTerms(), lastDay.atTime(23, 59, 59), order.getId());
        return workspaces.save(company);
    }

    private Plan live(Workspace workspace) {
        return plans.findByPlanKey(workspace.getPlanKey()).orElseGet(() -> plans.findByPlanKey(Plan.TRIAL).orElseThrow());
    }

    public boolean canSetUpBoards() {
        PlanTerms plan = of(current.currentWorkspace());
        return switch (current.currentMembership().getRole()) {
            case "OWNER", "ADMIN" -> true;
            case "MANAGER" -> plan.managersSetUpBoards();
            default -> false;
        };
    }

    /** Employees need both: a plan that allows it, and the right from their manager. */
    public boolean canManageGroups() {
        WorkspaceMember me = current.currentMembership();
        return "MEMBER".equals(me.getRole()) ? me.managesGroups() && employeesMayManageGroups() : canSetUpBoards();
    }

    public boolean employeesMayManageGroups() {
        return of(current.currentWorkspace()).employeesSetUpBoards();
    }

    public void requireGroupSetup() {
        if (canManageGroups()) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "MEMBER".equals(current.currentMembership().getRole())
                ? "Your manager decides who can change groups." : "On your company's plan, your role can't change groups. Ask your tech admin.");
    }

    public void requireBoardSetup() {
        if (!canSetUpBoards()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "On your company's plan, your role can't change boards. Ask your tech admin.");
        }
    }

    /** The caller's transaction holds the lock until the new person is saved, so two requests can't share the last place. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireRoomForPerson() {
        Workspace company = lock();
        PlanTerms plan = of(company);
        requireRoom(plan, plan.maxPeople(), members.countByWorkspaceId(company.getId()), "person", "people");
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireRoomForBoard() {
        Workspace company = lock();
        PlanTerms plan = of(company);
        requireRoom(plan, plan.maxBoards(), boards.countByWorkspaceIdAndArchivedFalse(company.getId()), "board", "boards");
    }

    private Workspace lock() {
        return workspaces.lockById(current.currentWorkspace().getId()).orElseThrow();
    }

    private static void requireRoom(PlanTerms plan, Integer limit, long used, String one, String many) {
        if (limit != null && used >= limit) {
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, "The " + plan.name() + " plan allows " + limit + " "
                    + (limit == 1 ? one : many) + ". Your tech admin can see other plans under Plans and billing.");
        }
    }
}
