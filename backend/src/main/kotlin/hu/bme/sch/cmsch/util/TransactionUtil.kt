package hu.bme.sch.cmsch.util

import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.DefaultTransactionDefinition

/**
 * Runs [action] in a transaction: commits when it returns, rolls back when it throws.
 *
 * Warning: do not leave the lambda with a non-local `return` (use `return@transaction` instead). A plain `return`
 * skips the commit, so the transaction is rolled back; when it joined an outer transaction
 * ([TransactionDefinition.PROPAGATION_REQUIRED]), that outer transaction is marked rollback-only as well.
 */
inline fun <T> PlatformTransactionManager.transaction(
    readOnly: Boolean = true,
    isolation: Int = TransactionDefinition.ISOLATION_READ_COMMITTED,
    propagation: Int = TransactionDefinition.PROPAGATION_REQUIRED,
    action: (TransactionStatus) -> T
): T {
    val transactionStatus = this.getTransaction(DefaultTransactionDefinition().apply {
        this.isReadOnly = readOnly
        this.isolationLevel = isolation
        this.propagationBehavior = propagation
    })
    // The finally block rolls back whenever the transaction did not complete: [action] threw, or a non-local `return`
    // skipped the commit (the transaction must never stay bound to the thread, later work there would join it).
    // A failed commit completes the transaction, so it is not rolled back again: that would throw
    // IllegalTransactionStateException and hide the commit's own error.
    try {
        val result = action(transactionStatus)
        this.commit(transactionStatus)
        return result
    } finally {
        if (!transactionStatus.isCompleted)
            this.rollback(transactionStatus)
    }
}
