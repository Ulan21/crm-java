package kz.signtech.crm.lead;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import kz.signtech.crm.common.SalesChannel;
import kz.signtech.crm.manager.Manager;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class LeadTest {

    private final Manager manager = Mockito.mock(Manager.class);

    @Test
    void cannotTakeTwice() {
        Lead lead = new Lead(SalesChannel.SITE, "Сауле", "77012223344", null);
        lead.take(manager, Instant.now());

        assertThatThrownBy(() -> lead.take(manager, Instant.now())).extracting("code").isEqualTo("lead_taken");
    }

    @Test
    void releaseReturnsToQueue() {
        Lead lead = new Lead(SalesChannel.SITE, "Сауле", "77012223344", null);
        lead.take(manager, Instant.now());
        lead.release();

        assertThat(lead.getStatus()).isEqualTo(LeadStatus.NEW);
        assertThat(lead.getManager()).isNull();
    }

    @Test
    void closedLeadCannotBeRejected() {
        Lead lead = new Lead(SalesChannel.SITE, "Сауле", "77012223344", null);
        lead.reject();

        assertThatThrownBy(lead::reject).extracting("code").isEqualTo("lead_closed");
    }

    @Test
    void cannotConvertWithoutTaking() {
        Lead lead = new Lead(SalesChannel.SITE, "Сауле", "77012223344", null);

        assertThatThrownBy(() -> lead.convert(null)).extracting("code").isEqualTo("lead_not_in_work");
    }
}
