package in.forgesoft.forgeboard;

import in.forgesoft.forgeboard.service.TaskReminderScheduler;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mail.javamail.JavaMailSender;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** Runs real activity with a stand-in mail server. Each rendered email is also saved in target/emails to look at. */
@TestPropertySource(properties = {"spring.mail.host=mail.test", "app.mail-from=board@example.com", "app.base-url=https://board.example.com/"})
class ActivityEmailTest extends ApiTestBase {
    private record Mail(String to, String subject, String text, String html) {}

    @MockitoBean JavaMailSender sender;
    @Autowired TaskReminderScheduler reminders;
    @Value("${app.time-zone}") String timeZone;
    private final List<Mail> sent = new CopyOnWriteArrayList<>();

    private MockHttpSession owner, member;
    private String ownerEmail, memberEmail, memberName;
    private long board;

    @BeforeEach
    void team() throws Exception {
        when(sender.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
        doAnswer(call -> {
            MimeMessage message = call.getArgument(0);
            message.saveChanges();
            List<String> parts = new ArrayList<>();
            collect(message.getContent(), parts);
            Mail mail = new Mail(((InternetAddress) message.getAllRecipients()[0]).getAddress(), message.getSubject(), parts.get(0), parts.get(1));
            Path folder = Files.createDirectories(Path.of("target/emails"));
            Files.writeString(folder.resolve(mail.subject().replaceAll("[^A-Za-z]+", "-") + ".html"), mail.html());
            sent.add(mail);
            return null;
        }).when(sender).send(any(MimeMessage.class));

        ownerEmail = register();
        owner = signIn(ownerEmail, PASSWORD);
        memberEmail = "member-" + UUID.randomUUID() + "@example.com";
        memberName = "Ravi " + UUID.randomUUID().toString().substring(0, 6);
        ok(owner, "POST", "/api/members", Map.of("name", memberName, "email", memberEmail, "password", PASSWORD));
        member = signIn(memberEmail, PASSWORD);
        board = firstBoard(owner);
        assertTrue(await(ownerEmail, "Welcome to ForgeBoard").html().contains("Test workspace"));
        await(memberEmail, "You were added to Test workspace");
        sent.clear();
    }

    private static void collect(Object content, List<String> out) throws Exception {
        if (content instanceof MimeMultipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) collect(multipart.getBodyPart(i).getContent(), out);
        } else out.add(String.valueOf(content));
    }

    private Mail await(String to, String subject) throws Exception {
        for (int i = 0; i < 100; i++) {
            for (Mail mail : sent) if (mail.to().equals(to) && mail.subject().equals(subject)) return mail;
            Thread.sleep(50);
        }
        return fail("No email \"" + subject + "\"; sent: " + sent.stream().map(Mail::subject).toList());
    }

    private long assignedTask(String title) throws Exception {
        long task = createTask(owner, board, Map.of("title", title, "assignee", memberName, "priority", "HIGH"));
        await(memberEmail, "Assigned to you: " + title);
        return task;
    }

    @Test
    void assigneeHearsAboutAssignmentChangesAndCompletion() throws Exception {
        long task = assignedTask("Launch <page>");
        Mail assigned = await(memberEmail, "Assigned to you: Launch <page>");
        assertTrue(assigned.html().contains("https://board.example.com/?task=" + task));
        assertTrue(assigned.html().contains("Launch &lt;page&gt;"));
        assertFalse(assigned.html().contains("<page>"));
        assertTrue(assigned.text().contains("Launch <page>"));

        ok(owner, "PATCH", "/api/tasks/" + task, Map.of("priority", "URGENT"));
        assertTrue(await(memberEmail, "Task updated: Launch <page>").html().contains("<b>Urgent</b>"));
        ok(owner, "POST", "/api/tasks/" + task + "/move", Map.of("columnId", column(owner, board, 3)));
        await(memberEmail, "Task completed: Launch <page>");
        assertTrue(sent.stream().noneMatch(m -> m.to().equals(ownerEmail)), "nobody is emailed about their own actions");
        assertTrue(ok(member, "GET", "/api/notifications", null).get("unread").asInt() >= 3);
    }

    @Test
    void commentsReachTheOtherPersonEveryTime() throws Exception {
        long task = assignedTask("Write docs");
        ok(member, "POST", "/api/tasks/" + task + "/comments", Map.of("message", "First draft is ready.\nPlease review."));
        assertTrue(await(ownerEmail, "New comment: Write docs").html().contains("First draft is ready."));
        sent.clear();
        ok(member, "POST", "/api/tasks/" + task + "/comments", Map.of("message", "Second note"));
        assertTrue(await(ownerEmail, "New comment: Write docs").html().contains("Second note"));
        assertEquals(1, ok(owner, "GET", "/api/notifications", null).get("items").size());
    }

    @Test
    void turnedOffEmailsStillShowInTheApp() throws Exception {
        ok(member, "PATCH", "/api/me", Map.of("emails", Map.of("UPDATES", false)));
        long task = assignedTask("Quiet task");
        ok(owner, "PATCH", "/api/tasks/" + task, Map.of("priority", "LOW"));
        ok(owner, "POST", "/api/tasks/" + task + "/comments", Map.of("message", "Done after the update"));
        await(memberEmail, "New comment: Quiet task"); // sent after the update would have been
        assertTrue(sent.stream().noneMatch(m -> m.subject().startsWith("Task updated")));
        assertEquals(3, ok(member, "GET", "/api/notifications", null).get("items").size());
    }

    @Test
    void remindersAreSentOnce() throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", "Pay invoice", "assignee", memberName));
        body.put("dueDate", LocalDate.now(ZoneId.of(timeZone)).plusDays(1).toString());
        createTask(owner, board, body);
        reminders.sendTomorrowDueReminders();
        await(memberEmail, "Reminder: Pay invoice");
        reminders.sendTomorrowDueReminders();
        assertEquals(1, sent.stream().filter(m -> m.subject().equals("Reminder: Pay invoice")).count());
    }

    @Test
    void accountChangesAreAlwaysEmailed() throws Exception {
        ok(member, "POST", "/api/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "Another-pass-1"));
        await(memberEmail, "Your password was changed");
    }

    @Test
    void aFailingMailServerDoesNotBlockWork() throws Exception {
        doAnswer(call -> { throw new org.springframework.mail.MailSendException("down"); }).when(sender).send(any(MimeMessage.class));
        createTask(owner, board, Map.of("title", "Still saved", "assignee", memberName));
        assertEquals(1, ok(owner, "GET", "/api/search?q=still", null).size());
    }
}
