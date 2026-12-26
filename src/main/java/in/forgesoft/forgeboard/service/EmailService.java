package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.TaskChange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Locale;

/** Renders and sends one email. Does nothing until MAIL_HOST is set. */
@Service
public class EmailService {
    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final ITemplateEngine templates;
    private final String mailHost;
    private final String from;
    private final String baseUrl;

    public EmailService(ObjectProvider<JavaMailSender> mailSender, ITemplateEngine templates,
                        @Value("${spring.mail.host:}") String mailHost,
                        @Value("${app.mail-from:}") String from,
                        @Value("${app.base-url}") String baseUrl) {
        this.mailSender = mailSender;
        this.templates = templates;
        this.mailHost = mailHost;
        this.from = from;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public boolean configured() {
        return !mailHost.isBlank();
    }

    /** Never throws: an unreachable mail server must not undo or block what the user did. */
    public void send(String to, Email email) {
        JavaMailSender sender = configured() ? mailSender.getIfAvailable() : null;
        if (sender == null) return;
        try {
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            if (!from.isBlank()) helper.setFrom(from, "ForgeBoard");
            helper.setSubject(email.subject().replaceAll("[\\r\\n]+", " "));
            helper.setText(text(email), html(email));
            sender.send(message);
        } catch (Exception e) {
            log.warn("Could not send the \"{}\" email: {}", email.label(), e.toString());
        }
    }

    String html(Email email) {
        Context context = new Context(Locale.ENGLISH);
        context.setVariable("email", email);
        context.setVariable("url", baseUrl + email.link());
        context.setVariable("settingsUrl", baseUrl + "/?view=profile");
        return templates.process("email/message", context);
    }

    /** For mail apps that do not show HTML. */
    String text(Email email) {
        StringBuilder out = new StringBuilder(email.heading()).append("\n\n").append(email.intro()).append("\n");
        if (email.task() != null) {
            out.append("\nTask: ").append(email.task().title()).append("\nBoard: ").append(email.task().board()).append("\n");
            if (email.task().due() != null) out.append("Due: ").append(email.task().due()).append("\n");
        }
        for (TaskChange change : email.changes()) {
            out.append("- ").append(change.getField()).append(": ").append(change.getOldValue() == null ? "none" : change.getOldValue())
                    .append(" -> ").append(change.getNewValue() == null ? "none" : change.getNewValue()).append("\n");
        }
        if (email.quote() != null) out.append("\n").append(email.quote().author()).append(" wrote:\n").append(email.quote().text()).append("\n");
        out.append("\n").append(email.button()).append(": ").append(baseUrl).append(email.link()).append("\n");
        if (email.optional()) out.append("\nChoose which emails you get: ").append(baseUrl).append("/?view=profile\n");
        return out.toString();
    }
}
