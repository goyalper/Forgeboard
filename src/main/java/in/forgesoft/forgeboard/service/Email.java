package in.forgesoft.forgeboard.service;

import in.forgesoft.forgeboard.domain.TaskChange;

import java.util.List;

/**
 * What one email says. The template in templates/email/message.html decides how it looks, and leaves out
 * whatever is null.
 *
 * @param label       short category above the heading, such as "New comment"
 * @param link        path inside ForgeBoard that the button opens
 * @param optional    true if the reader can turn this kind of email off
 */
public record Email(String subject, String label, String heading, String intro, TaskCard task, List<TaskChange> changes,
                    Quote quote, String button, String link, boolean optional) {

    public record TaskCard(String title, String board, String group, String priority, String assignee, String due) {}

    public record Quote(String author, String text) {}

    /** A message with no task attached. */
    static Email plain(String subject, String label, String heading, String intro, String button, String link) {
        return new Email(subject, label, heading, intro, null, List.of(), null, button, link, false);
    }
}
