package kz.signtech.crm.lead;

import kz.signtech.crm.common.DomainEvent;

public final class LeadEvents {

    public static final String AGGREGATE = "LEAD";

    private LeadEvents() {
    }

    public record LeadCreated(Long leadId, String name, String phone, String productName, Long branchId, String source)
            implements DomainEvent {

        @Override
        public String aggregateType() {
            return AGGREGATE;
        }

        @Override
        public Long aggregateId() {
            return leadId;
        }
    }
}
