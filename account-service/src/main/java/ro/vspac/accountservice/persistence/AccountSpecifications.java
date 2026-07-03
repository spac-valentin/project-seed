package ro.vspac.accountservice.persistence;

import org.springframework.data.jpa.domain.Specification;

final class AccountSpecifications {

  private AccountSpecifications() {}

  static Specification<AccountJpaEntity> matching(
      String customerId, String status, String currency) {
    Specification<AccountJpaEntity> spec = Specification.unrestricted();
    if (customerId != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("customerId"), customerId));
    }
    if (status != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
    }
    if (currency != null) {
      spec = spec.and((root, query, cb) -> cb.equal(root.get("currency"), currency));
    }
    return spec;
  }
}
