package in.forgesoft.forgeboard.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import java.io.Serializable;

/** The sign-in screen somebody is using: a mode (null for none) and a company code (empty for none). */
public record LoginTarget(LoginMode mode, String company) implements Serializable {
    private static final String KEY = LoginTarget.class.getName();
    private static final LoginTarget NONE = new LoginTarget(null, "");

    public static LoginTarget from(HttpServletRequest request) {
        return new LoginTarget(LoginMode.of(request.getParameter("as")), CompanyCodes.normalize(request.getParameter("company")));
    }

    /** Google returns to a fixed address, so the screen it was started from is kept in the session. */
    public static LoginTarget remembered(HttpSession session) {
        return session != null && session.getAttribute(KEY) instanceof LoginTarget target ? target : NONE;
    }

    public void remember(HttpSession session) {
        session.setAttribute(KEY, this);
    }

    public static void forget(HttpSession session) {
        if (session != null) session.removeAttribute(KEY);
    }

    /** The same screen again, with a flag saying why. Both values are already limited to URL-safe characters. */
    public String url(String reason) {
        StringBuilder url = new StringBuilder("/login?").append(reason);
        if (mode != null) url.append("&as=").append(mode.getKey());
        if (!company.isEmpty()) url.append("&company=").append(company);
        else if (mode == LoginMode.ADMIN) url.append("&nocode");
        return url.toString();
    }
}
