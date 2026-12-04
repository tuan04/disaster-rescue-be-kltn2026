package iuh.fit.dispatchservice.services;

import iuh.fit.common.exception.BusinessException;
import iuh.fit.dispatchservice.enums.RequestStatus;
import iuh.fit.dispatchservice.repositories.RescueRequestRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DashboardCompletedCountTest {
    private final RescueRequestRepository repository = mock(RescueRequestRepository.class);
    private final DashboardStatisticsService service = new DashboardStatisticsService(repository);

    @Test
    void countsByCompletionTimeWithExclusiveNextDayAcrossYearBoundary() {
        LocalDate date = LocalDate.of(2026, 12, 31);
        when(repository.countByStatusAndCompleteAtGreaterThanEqualAndCompleteAtLessThan(
                RequestStatus.COMPLETED, date.atStartOfDay(), LocalDate.of(2027, 1, 1).atStartOfDay()))
                .thenReturn(3L);

        assertEquals(3L, service.countCompletedRequestsOn(date).count());
        verify(repository).countByStatusAndCompleteAtGreaterThanEqualAndCompleteAtLessThan(
                RequestStatus.COMPLETED, date.atStartOfDay(), LocalDate.of(2027, 1, 1).atStartOfDay());
    }

    @Test
    void returnsZeroWhenNoRequestsCompleted() {
        assertEquals(0L, service.countCompletedRequestsOn(LocalDate.of(2026, 12, 4)).count());
    }

    @Test
    void rejectsMissingOrUnsupportedDatesBeforeQuerying() {
        assertThrows(BusinessException.class, () -> service.countCompletedRequestsOn(null));
        assertThrows(BusinessException.class, () -> service.countCompletedRequestsOn(LocalDate.MAX));
        assertThrows(BusinessException.class, () -> service.countCompletedRequestsOn(LocalDate.of(0, 1, 1)));
        verifyNoInteractions(repository);
    }
}
