package in.forgesoft.forgeboard.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** One field that changed in an {@link ActivityLog} entry, with display-ready values. */
@Embeddable
public class TaskChange {
    private static final int MAX_LENGTH = 500;

    @Column(name = "field_name", nullable = false, length = 40) private String field;
    @Column(name = "old_value", length = MAX_LENGTH) private String oldValue;
    @Column(name = "new_value", length = MAX_LENGTH) private String newValue;

    protected TaskChange() {}

    public TaskChange(String field, String oldValue, String newValue) {
        this.field = field;
        this.oldValue = shorten(oldValue);
        this.newValue = shorten(newValue);
    }

    public String getField() { return field; }
    public String getOldValue() { return oldValue; }
    public String getNewValue() { return newValue; }

    private static String shorten(String value) {
        return value == null || value.length() <= MAX_LENGTH ? value : value.substring(0, MAX_LENGTH - 1) + "…";
    }
}
