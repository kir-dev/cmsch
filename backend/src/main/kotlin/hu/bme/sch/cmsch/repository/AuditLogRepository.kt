package hu.bme.sch.cmsch.repository

import hu.bme.sch.cmsch.model.AuditLogByDayEntry
import hu.bme.sch.cmsch.model.AuditLogEntity
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface AuditLogRepository : JpaRepository<AuditLogEntity, Int> {

    /** Entry counts in 15-minute buckets, so they can be grouped into local days in any time zone. */
    @Query("select new hu.bme.sch.cmsch.model.AuditLogByDayEntry(floor(e.timestamp / 900) * 900, count(*)) " +
            "from AuditLogEntity e " +
            "group by floor(e.timestamp / 900) * 900 " +
            "order by floor(e.timestamp / 900) * 900")
    fun findAllQuarterHoursWithLogs(): List<AuditLogByDayEntry>

    @Query("select e from AuditLogEntity e where e.timestamp >= :from and e.timestamp < :to order by e.timestamp")
    fun findAllLogsBetween(from: Long, to: Long): List<AuditLogEntity>

    @Query("select e from AuditLogEntity e order by e.timestamp")
    fun findAllOrderByTimestamp(): List<AuditLogEntity>
}
