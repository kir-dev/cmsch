package hu.bme.sch.cmsch.component.bmejegy

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Service
@ConditionalOnBean(BmejegyComponent::class)
@ConditionalOnBooleanProperty(name = [LEGACY_BMEJEGY_CONFIG_PROPERTY])
class LegacyBmejegyTimer(
    private val legacyBmejegyService: LegacyBmejegyService,
    private val bmejegyComponent: BmejegyComponent
) {

    private val log = LoggerFactory.getLogger(javaClass)
    private var executor = Executors.newSingleThreadExecutor()
    private val running = AtomicBoolean(false)

    private var ticks = 65535

    fun synchronize() {
        if (!running.compareAndSet(false, true)) {
            log.info("[BMEJEGY] Synchronization already running, skipping")
            return
        }
        executor.submit {
            log.info("[BMEJEGY] Synchronizing started")
            try {
                val responseData = legacyBmejegyService.fetchData()
                legacyBmejegyService.updateTickets(responseData)
                legacyBmejegyService.updateUserStatuses()
            } catch (e: Throwable) {
                log.error("[BMEJEGY] Exception during fetch", e)
            } finally {
                running.set(false)
            }
            log.info("[BMEJEGY] Synchronizing finished")
        }
    }

    fun clean() {
        log.info("Cleaning executor pool")
        try {
            executor.shutdownNow()
        } catch (e: Throwable) {
            log.error("Exception during executor cleanup")
        }
        executor = Executors.newSingleThreadExecutor()
        running.set(false)
    }

    @Scheduled(fixedRate = 1000 * 60, initialDelay = 1000 * 10)
    fun tick() {
        ++ticks
        if (ticks > (bmejegyComponent.syncInterval)) {
            ticks = 0
            if (!bmejegyComponent.syncEnabled) {
                log.info("[BMEJEGY] Synchronizing currently disabled")
                return
            }
            log.info("[BMEJEGY] Pushing event to executor pool")
            synchronize()
        }
    }

}
