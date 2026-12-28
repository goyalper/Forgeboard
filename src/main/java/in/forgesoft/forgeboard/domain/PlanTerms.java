package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*;
/** A copy of what a plan allowed when it was bought, so later edits to the plan don't change what a company paid for. */
@Embeddable
public record PlanTerms(@Column(name="plan_name",length=60) String name, @Column(name="max_people") Integer maxPeople, @Column(name="max_boards") Integer maxBoards,
                        @Column(name="managers_set_up_boards") Boolean managersSetUpBoards, @Column(name="employees_set_up_boards") Boolean employeesSetUpBoards) {
 public static PlanTerms of(Plan p){return new PlanTerms(p.getName(),p.getMaxPeople(),p.getMaxBoards(),p.isManagersSetUpBoards(),p.isEmployeesSetUpBoards());}
}
