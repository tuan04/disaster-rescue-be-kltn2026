package iuh.fit.userservice.logging;

import iuh.fit.common.logging.BusinessLog;
import iuh.fit.common.logging.LogValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.AdditionalMatchers.aryEq;

class BusinessLogTest {
    private final Logger logger = mock(Logger.class);

    @AfterEach
    void cleanup() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void writesImmediatelyOutsideTransaction() {
        BusinessLog.afterCommit(logger, "event=updated userId={}", "user-1");
        verify(logger).info(eq("event=updated userId={}"), aryEq(new Object[]{"user-1"}));
    }

    @Test
    void waitsForCommitAndCapturesArguments() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        Object[] values = {"user-1"};
        BusinessLog.afterCommit(logger, "event=updated userId={}", values);
        values[0] = "changed";
        verifyNoInteractions(logger);
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(logger).info(eq("event=updated userId={}"), aryEq(new Object[]{"user-1"}));
    }

    @Test
    void doesNotLogSuccessOnRollback() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        BusinessLog.afterCommit(logger, "event=updated userId={}", "user-1");
        TransactionSynchronizationManager.getSynchronizations().forEach(
                sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verifyNoInteractions(logger);
    }

    @Test
    void boundsAndSanitizesExternalIdentifiers() {
        assertEquals("FACEBOOK_GROUP:123:456", LogValue.id("FACEBOOK_GROUP:123:456"));
        assertFalse(LogValue.id("feed\nlevel=ERROR").contains("\n"));
        assertFalse(LogValue.id("feed id").contains(" "));
        assertEquals(128, LogValue.id("x".repeat(300)).length());
        assertEquals("null", LogValue.id(null));
    }
}
