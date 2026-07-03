package ro.vspac.accountservice.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "account")
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class AccountJpaEntity {

  @Id private UUID id;

  @Column(name = "customer_id", nullable = false)
  private String customerId;

  @Column(nullable = false)
  private String currency;

  @Column(name = "display_name", nullable = false)
  private String displayName;

  @Column(nullable = false)
  private String status;

  @Column(name = "balance_minor", nullable = false)
  private long balanceMinor;

  @Column(name = "overdraft_limit_minor", nullable = false)
  private long overdraftLimitMinor;

  @Column(name = "next_event_seq", nullable = false)
  private long nextEventSeq;

  @Column(name = "opened_at", nullable = false)
  private Instant openedAt;

  @Column(name = "closed_at")
  private Instant closedAt;

  @Column(nullable = false)
  private long version;

  public UUID getId() {
    return id;
  }

  public void setId(UUID id) {
    this.id = id;
  }

  public String getCustomerId() {
    return customerId;
  }

  public void setCustomerId(String customerId) {
    this.customerId = customerId;
  }

  public String getCurrency() {
    return currency;
  }

  public void setCurrency(String currency) {
    this.currency = currency;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = displayName;
  }

  public String getStatus() {
    return status;
  }

  public void setStatus(String status) {
    this.status = status;
  }

  public long getBalanceMinor() {
    return balanceMinor;
  }

  public void setBalanceMinor(long balanceMinor) {
    this.balanceMinor = balanceMinor;
  }

  public long getOverdraftLimitMinor() {
    return overdraftLimitMinor;
  }

  public void setOverdraftLimitMinor(long overdraftLimitMinor) {
    this.overdraftLimitMinor = overdraftLimitMinor;
  }

  public long getNextEventSeq() {
    return nextEventSeq;
  }

  public void setNextEventSeq(long nextEventSeq) {
    this.nextEventSeq = nextEventSeq;
  }

  public Instant getOpenedAt() {
    return openedAt;
  }

  public void setOpenedAt(Instant openedAt) {
    this.openedAt = openedAt;
  }

  public Instant getClosedAt() {
    return closedAt;
  }

  public void setClosedAt(Instant closedAt) {
    this.closedAt = closedAt;
  }

  public long getVersion() {
    return version;
  }

  public void setVersion(long version) {
    this.version = version;
  }
}
