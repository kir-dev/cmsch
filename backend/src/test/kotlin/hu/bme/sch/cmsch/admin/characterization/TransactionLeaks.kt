package hu.bme.sch.cmsch.admin.characterization

import org.springframework.orm.jpa.EntityManagerHolder
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * MockMvc runs requests on the test thread. A request that exits a `transaction { }` block without committing
 * (e.g. a non-local `return` from the inline lambda) leaves the transaction bound to the thread; every later
 * request then joins it and nothing it writes is committed.
 */
object TransactionLeaks {

    /** Discards a transaction left bound to the current thread. Returns true if there was one. */
    fun cleanUp(): Boolean {
        val resources = TransactionSynchronizationManager.getResourceMap()
        val leaked = TransactionSynchronizationManager.isActualTransactionActive() || resources.isNotEmpty()
        if (!leaked) return false
        resources.keys.toList().forEach { key ->
            val holder = TransactionSynchronizationManager.unbindResource(key)
            if (holder is EntityManagerHolder) {
                val em = holder.entityManager
                if (em.transaction.isActive) em.transaction.rollback()
                em.close()
            }
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization()
        TransactionSynchronizationManager.clear()
        return true
    }
}
