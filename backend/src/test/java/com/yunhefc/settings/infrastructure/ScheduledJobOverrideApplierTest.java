package com.yunhefc.settings.infrastructure;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yunhefc.contracts.team.TeamReadPort;
import com.yunhefc.settings.application.ScheduledJobCatalog;
import com.yunhefc.settings.application.ScheduledJobOverrideStore;
import com.yunhefc.settings.application.ScheduledJobScheduler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.quartz.QuartzProperties;

import java.util.Map;

class ScheduledJobOverrideApplierTest {

    private final TeamReadPort teamReadPort = mock(TeamReadPort.class);
    private final ScheduledJobCatalog catalog = new ScheduledJobCatalog();
    private final ScheduledJobOverrideStore overrides = mock(ScheduledJobOverrideStore.class);
    private final ScheduledJobScheduler gateway = mock(ScheduledJobScheduler.class);
    private final QuartzProperties quartzProperties = new QuartzProperties();

    @Test
    void appliesPersistedOverridesWhenQuartzAutoStartupEnabled() {
        quartzProperties.setAutoStartup(true);
        when(teamReadPort.currentTeamId()).thenReturn(1L);
        when(overrides.loadAll(1L)).thenReturn(Map.of(
                "matchAutoCreateJob",
                new ScheduledJobOverrideStore.JobOverride("0 15 9 ? * MON", false)));

        new ScheduledJobOverrideApplier(teamReadPort, catalog, overrides, gateway, quartzProperties)
                .run(null);

        verify(gateway).update("matchAutoCreateJob", "0 15 9 ? * MON", false);
    }

    @Test
    void skipsWhenQuartzAutoStartupDisabled() {
        quartzProperties.setAutoStartup(false);

        new ScheduledJobOverrideApplier(teamReadPort, catalog, overrides, gateway, quartzProperties)
                .run(null);

        verifyNoInteractions(teamReadPort, overrides, gateway);
    }
}
