package hu.bme.sch.cmsch.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.transaction.IllegalTransactionStateException
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.TransactionSystemException
import org.springframework.transaction.support.SimpleTransactionStatus

class TransactionUtilTest {

    /** Completes the status on commit and rollback, like AbstractPlatformTransactionManager, and refuses to finish twice. */
    class FakeTransactionManager(private val commitError: RuntimeException? = null) : PlatformTransactionManager {
        var commits = 0
        var rollbacks = 0

        override fun getTransaction(definition: TransactionDefinition?): TransactionStatus = SimpleTransactionStatus()

        override fun commit(status: TransactionStatus) {
            finish(status)
            commits++
            if (commitError != null) throw commitError
        }

        override fun rollback(status: TransactionStatus) {
            finish(status)
            rollbacks++
        }

        private fun finish(status: TransactionStatus) {
            if (status.isCompleted) throw IllegalTransactionStateException("Transaction is already completed")
            (status as SimpleTransactionStatus).setCompleted()
        }
    }

    @Test
    fun commitsTheResult() {
        val manager = FakeTransactionManager()
        assertEquals(42, manager.transaction { 42 })
        assertEquals(1 to 0, manager.commits to manager.rollbacks)
    }

    @Test
    fun rollsBackWhenTheActionThrows() {
        val manager = FakeTransactionManager()
        val error = IllegalStateException("action failed")
        assertSame(error, assertThrows<IllegalStateException> { manager.transaction { throw error } })
        assertEquals(0 to 1, manager.commits to manager.rollbacks)
    }

    @Test
    fun aFailedCommitKeepsItsOwnError() {
        val error = TransactionSystemException("commit failed")
        val manager = FakeTransactionManager(commitError = error)
        assertSame(error, assertThrows<TransactionSystemException> { manager.transaction { 42 } })
        assertEquals(1 to 0, manager.commits to manager.rollbacks)
    }

    @Test
    fun aNonLocalReturnRollsBack() {
        val manager = FakeTransactionManager()
        fun leaveEarly(): Int {
            manager.transaction<Unit> { return 1 }
            return 2
        }
        assertEquals(1, leaveEarly())
        assertEquals(0 to 1, manager.commits to manager.rollbacks)
    }
}
