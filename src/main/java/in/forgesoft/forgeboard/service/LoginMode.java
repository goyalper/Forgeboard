package in.forgesoft.forgeboard.service;

import java.util.Arrays;
import java.util.List;

/** The four ways to sign in, each with its own screen. They choose a screen; the account's stored role decides what it may do. */
public enum LoginMode {
    OWNER("Application owner", "Runs ForgeBoard for every company", List.of(),
            "Every company, in one place.", "Companies, accounts, payments and support requests across the whole application."),
    ADMIN("Company tech admin", "Sets up people, roles and the plan", List.of("OWNER", "ADMIN"),
            "Set your company up once.", "Add people, give each one a role, and share your company's own sign-in link."),
    MANAGER("Company manager", "Follows the team's work", List.of("MANAGER"),
            "See who needs a hand.", "Open and late work for each person on your team, before it becomes a problem."),
    EMPLOYEE("Employee / executive", "Works on assigned tasks", List.of("MEMBER"),
            "Your work, in order.", "Everything assigned to you, with what is due next at the top.");

    private final String label;
    private final String hint;
    private final List<String> roles;
    private final String title;
    private final String text;

    LoginMode(String label, String hint, List<String> roles, String title, String text) {
        this.label = label;
        this.hint = hint;
        this.roles = roles;
        this.title = title;
        this.text = text;
    }

    /** The mode with this name, or null if there is none. */
    public static LoginMode of(String value) {
        return Arrays.stream(values()).filter(m -> m.name().equalsIgnoreCase(value)).findFirst().orElse(null);
    }

    public static LoginMode forRole(String role) {
        return Arrays.stream(values()).filter(m -> m.roles.contains(role)).findFirst().orElse(EMPLOYEE);
    }

    public String getKey() { return name().toLowerCase(); }
    public String getLabel() { return label; }
    public String getHint() { return hint; }
    public String getTitle() { return title; }
    public String getText() { return text; }
    public boolean isForCompany() { return this != OWNER; }
    boolean accepts(String role) { return roles.contains(role); }
}
