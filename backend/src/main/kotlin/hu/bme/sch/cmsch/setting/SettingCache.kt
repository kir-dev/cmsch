package hu.bme.sch.cmsch.setting

import org.springframework.stereotype.Service
import java.util.*
import java.util.concurrent.ConcurrentHashMap

@Service
class SettingCache {
    private val backingStorage: MutableMap<String, MutableMap<String, Optional<String>>> = ConcurrentHashMap()

    /// Bumped on every removal, so a batch load that started before a write can't put stale values back
    private val generations: ConcurrentHashMap<String, Long> = ConcurrentHashMap()

    fun generation(component: String): Long = generations[component] ?: 0L

    /// Optional.EMPTY means that there is no value
    fun getValue(setting: SettingRef<*>): Optional<String>? =
        backingStorage[setting.component]?.get(setting.property)


    fun setValue(setting: SettingRef<*>, value: Optional<String>) {
        checkIfComponentStorageIsCreated(setting.component)
        backingStorage[setting.component]?.put(setting.property, value)
    }

    /// Only stores the values if nothing was removed from the component since [generation] was read
    fun setValuesForComponent(component: String, properties: List<Pair<String, Optional<String>>>, generation: Long) {
        generations.compute(component) { _, current ->
            if ((current ?: 0L) == generation) {
                checkIfComponentStorageIsCreated(component)
                backingStorage[component]?.putAll(properties)
            }
            current
        }
    }

    fun removeValue(setting: SettingRef<*>) {
        generations.compute(setting.component) { _, current ->
            backingStorage[setting.component]?.remove(setting.property)
            (current ?: 0L) + 1
        }
    }

    fun checkIfComponentStorageIsCreated(component: String) {
        if (!backingStorage.containsKey(component)) {
            backingStorage[component] = ConcurrentHashMap()
        }
    }
}
