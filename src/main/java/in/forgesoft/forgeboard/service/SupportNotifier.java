package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.SupportTicket;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class SupportNotifier {
    private final ObjectProvider<JavaMailSender> mailSender;
    private final String mailHost;
    private final String supportEmail;

    public SupportNotifier(ObjectProvider<JavaMailSender> mailSender,
                           @Value("${spring.mail.host:}") String mailHost,
                           @Value("${app.support-email:support@forgesoft.in}") String supportEmail) {
        this.mailSender = mailSender;
        this.mailHost = mailHost;
        this.supportEmail = supportEmail;
    }

    public void notifyNewTicket(SupportTicket ticket, String requesterEmail) {
        if (mailHost == null || mailHost.isBlank()) return;
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) return;
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(supportEmail);
            message.setSubject("[ForgeBoard] Support request #" + ticket.getId() + ": " + ticket.getSubject());
            message.setText("A new support request was submitted.\n\nWorkspace ID: " + ticket.getWorkspaceId()
                    + "\nRequester: " + requesterEmail + "\nCategory: " + ticket.getCategory()
                    + "\n\n" + ticket.getMessage() + "\n\nView the request in the ForgeBoard platform console.");
            sender.send(message);
        } catch (Exception ignored) {
            // Ticket persistence must succeed even if SMTP is temporarily unavailable.
        }
    }
}
