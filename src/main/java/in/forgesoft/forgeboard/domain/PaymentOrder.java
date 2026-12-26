package in.forgesoft.forgeboard.domain;
import jakarta.persistence.*; import java.time.Instant;
@Entity @Table(name="payment_orders")
public class PaymentOrder {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id; @Column(unique=true) private String providerOrderId;
 private Long workspaceId; private String planKey; private long amountPaise; private String status="CREATED"; private String providerPaymentId; private String providerRefundId; private Instant createdAt=Instant.now(); private Instant paidAt;
 /** What the plan allowed when this order was made; null on orders from before plans could change. */
 @Embedded private PlanTerms terms;
 public PlanTerms getTerms(){return terms;} public void setTerms(PlanTerms v){terms=v;}
 public Long getId(){return id;} public String getProviderOrderId(){return providerOrderId;} public void setProviderOrderId(String v){providerOrderId=v;} public Long getWorkspaceId(){return workspaceId;} public void setWorkspaceId(Long v){workspaceId=v;}
 public String getPlanKey(){return planKey;} public void setPlanKey(String v){planKey=v;} public long getAmountPaise(){return amountPaise;} public void setAmountPaise(long v){amountPaise=v;} public String getStatus(){return status;} public void setStatus(String v){status=v;} public String getProviderPaymentId(){return providerPaymentId;} public void setProviderPaymentId(String v){providerPaymentId=v;} public String getProviderRefundId(){return providerRefundId;} public void setProviderRefundId(String v){providerRefundId=v;} public Instant getCreatedAt(){return createdAt;} public Instant getPaidAt(){return paidAt;} public void setPaidAt(Instant v){paidAt=v;}
}
