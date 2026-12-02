package iuh.fit.common.logging;

import org.slf4j.Logger;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Logs committed changes only; callers must pass IDs and non-sensitive values. */
public final class BusinessLog {
    private BusinessLog() {
    }

    public static void afterCommit(Logger logger, String message, Object... arguments) {
        Object[] values = arguments.clone();
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    logger.info(message, values);
                }
            });
        } else {
            logger.info(message, values);
        }
    }
}
