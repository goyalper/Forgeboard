package in.forgesoft.forgeboard.domain;
import com.fasterxml.jackson.annotation.JsonIgnore; import jakarta.persistence.*; import java.time.Instant; import java.time.LocalDate; import java.util.HashSet; import java.util.Set;
@Entity @Table(name="tasks")
public class Task {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @Column(nullable=false) private Long boardId; private Long columnId;
 @Column(nullable=false,length=240) private String title; @Column(length=8000) private String description;
 private String priority="MEDIUM"; private String assignee="Unassigned"; private LocalDate dueDate;
 private String labels=""; private Integer position=0; private Long createdBy;
 @Column(length=16) private String recurrenceType="NONE"; private Integer recurrenceInterval=1; private LocalDate recurrenceEndDate; private boolean reminderEnabled=true; private Long recurrenceSeriesId; private boolean nextOccurrenceCreated=false; private Instant createdAt=Instant.now();
 /** Default subtasks this task has already been given, so returning to a group does not repeat them. See SubtaskService. */
 @ElementCollection @CollectionTable(name="task_given_subtasks",joinColumns=@JoinColumn(name="task_id")) @Column(name="given_key",nullable=false,length=300)
 private Set<String> givenSubtasks=new HashSet<>();
 /** Subtask counts for the board cards; filled in only when a board's tasks are listed. */
 @Transient private long subtaskCount; @Transient private long subtasksDone;
 @Version private Long version; private Instant updatedAt=Instant.now();
 public Long getId(){return id;} public Long getBoardId(){return boardId;} public void setBoardId(Long v){boardId=v;}
 public Long getColumnId(){return columnId;} public void setColumnId(Long v){columnId=v;} public String getTitle(){return title;} public void setTitle(String v){title=v;}
 public String getDescription(){return description;} public void setDescription(String v){description=v;} public String getPriority(){return priority;} public void setPriority(String v){priority=v;}
 public String getAssignee(){return assignee;} public void setAssignee(String v){assignee=v;} public LocalDate getDueDate(){return dueDate;} public void setDueDate(LocalDate v){dueDate=v;}
 public String getLabels(){return labels;} public void setLabels(String v){labels=v;} public String getRecurrenceType(){return recurrenceType==null?"NONE":recurrenceType;} public void setRecurrenceType(String v){recurrenceType=v;} public Integer getRecurrenceInterval(){return recurrenceInterval;} public void setRecurrenceInterval(Integer v){recurrenceInterval=v;} public LocalDate getRecurrenceEndDate(){return recurrenceEndDate;} public void setRecurrenceEndDate(LocalDate v){recurrenceEndDate=v;} public boolean isReminderEnabled(){return reminderEnabled;} public void setReminderEnabled(boolean v){reminderEnabled=v;} public Long getRecurrenceSeriesId(){return recurrenceSeriesId;} public void setRecurrenceSeriesId(Long v){recurrenceSeriesId=v;} public boolean isNextOccurrenceCreated(){return nextOccurrenceCreated;} public void setNextOccurrenceCreated(boolean v){nextOccurrenceCreated=v;} public Integer getPosition(){return position;} public void setPosition(Integer v){position=v;} public Long getCreatedBy(){return createdBy;} public void setCreatedBy(Long v){createdBy=v;}
 @JsonIgnore public Set<String> getGivenSubtasks(){return givenSubtasks;}
 public long getSubtaskCount(){return subtaskCount;} public long getSubtasksDone(){return subtasksDone;} public void setSubtaskCounts(long total,long done){subtaskCount=total;subtasksDone=done;}
 public Instant getCreatedAt(){return createdAt;} public Long getVersion(){return version;} public Instant getUpdatedAt(){return updatedAt;} public void touch(){updatedAt=Instant.now();}
}
