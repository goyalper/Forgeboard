package in.forgesoft.forgeboard.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** Contact and tax details of a company. Every one is optional. */
@Embeddable
public record CompanyDetails(@Column(name = "company_address", length = 500) String address,
                             @Column(name = "company_phone", length = 40) String phone,
                             @Column(name = "company_email", length = 180) String email,
                             @Column(name = "company_website", length = 200) String website,
                             @Column(name = "company_gstin", length = 15) String gstin) {
    public static final CompanyDetails NONE = new CompanyDetails("", "", "", "", "");
}
