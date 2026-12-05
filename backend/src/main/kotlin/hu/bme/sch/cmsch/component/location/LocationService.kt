package hu.bme.sch.cmsch.component.location

import hu.bme.sch.cmsch.config.StartupPropertyConfig
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.repository.EntityPageDataSource
import hu.bme.sch.cmsch.repository.UserRepository
import hu.bme.sch.cmsch.service.StaffPermissions
import hu.bme.sch.cmsch.service.TimeService
import hu.bme.sch.cmsch.util.transaction
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.jvm.optionals.getOrNull

@Service
@ConditionalOnBean(LocationComponent::class)
class LocationService(
    private val clock: TimeService,
    private val userRepository: UserRepository,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val waypointRepository: WaypointRepository,
    private val locationComponent: LocationComponent,
    private val transactionManager: PlatformTransactionManager
) : EntityPageDataSource<LocationEntity, Int> {

    private val tokenToLocationMapping = ConcurrentHashMap<String, LocationEntity>()

    fun pushLocation(locationDto: LocationDto): LocationResponse {
        if (!tokenToLocationMapping.containsKey(locationDto.token)) {
            val user = transactionManager.transaction(readOnly = true) {
                userRepository.findByCmschId(startupPropertyConfig.profileQrPrefix + locationDto.token)
            }
            if (user.isPresent) {
                val userEntity = user.get()
                if (userEntity.role.value >= RoleType.STAFF.value) {
                    tokenToLocationMapping[locationDto.token] =
                        LocationEntity(
                            id = userEntity.id,
                            userId = userEntity.id,
                            userName = userEntity.fullName,
                            alias = userEntity.alias,
                            groupName = userEntity.groupName,
                            markerColor = resolveColor(userEntity.groupName),
                            broadcast = locationDto.broadcastEnabled
                                    && userEntity.hasPermission(StaffPermissions.PERMISSION_BROADCAST_LOCATION.permissionString)
                        )
                } else {
                    return LocationResponse("jogosulatlan", "n/a")
                }
            } else {
                return LocationResponse("nem jogosult", "n/a")
            }
        }

        val currentUser = transactionManager.transaction(readOnly = true) {
            userRepository.findByCmschId(startupPropertyConfig.profileQrPrefix + locationDto.token)
        }.getOrNull()
        if (currentUser == null || currentUser.role.value < RoleType.STAFF.value) {
            tokenToLocationMapping.remove(locationDto.token)
            return LocationResponse("jogosulatlan", "n/a")
        }

        val entity = tokenToLocationMapping[locationDto.token]?.let {
            it.longitude = locationDto.longitude
            it.latitude = locationDto.latitude
            it.altitude = locationDto.altitude
            it.accuracy = locationDto.accuracy
            it.speed = locationDto.speed
            it.altitudeAccuracy = locationDto.altitudeAccuracy
            it.heading = locationDto.heading
            it.timestamp = clock.getTimeInSeconds()
            it.broadcast = locationDto.broadcastEnabled
                    && currentUser.hasPermission(StaffPermissions.PERMISSION_BROADCAST_LOCATION.permissionString)
            return@let it
        }

        return if (entity != null) {
            LocationResponse(if (entity.broadcast) "OK" else "BROADCAST", entity.groupName)
        } else {
            LocationResponse("nem található", "n/a")
        }
    }

    private fun resolveColor(groupName: String): String {
        return when (groupName) {
            locationComponent.blackGroupName  -> { "#000000" }
            locationComponent.blueGroupName   -> { "#5fa8d3" }
            locationComponent.cyanGroupName   -> { "#70d6ff" }
            locationComponent.pinkGroupName   -> { "#ff70a6" }
            locationComponent.orangeGroupName -> { "#f8961e" }
            locationComponent.greenGroupName  -> { "#a7c957" }
            locationComponent.redGroupName    -> { "#ef233c" }
            locationComponent.whiteGroupName  -> { "#ffffff" }
            locationComponent.yellowGroupName -> { "#fee440" }
            locationComponent.purpleGroupName -> { "#9d4edd" }
            locationComponent.grayGroupName   -> { "#c0c0c0" }
            else -> { locationComponent.defaultGroupColor }
        }
    }

    private fun dropExpired() {
        val oldestAllowed = clock.getTimeInSeconds() - locationComponent.retentionDuration
        tokenToLocationMapping.entries.removeIf { it.value.timestamp < oldestAllowed }
    }

    fun findAllLocation(): MutableList<LocationEntity> {
        dropExpired()
        return tokenToLocationMapping.values.toList()
                .sortedBy { it.groupName }.toMutableList()
    }

    fun clean() {
        return tokenToLocationMapping.clear()
    }

    fun refresh() {
        return tokenToLocationMapping.keys()
                .asSequence()
                .forEach { token ->
                    tokenToLocationMapping[token]?.let {
                        val user = userRepository.findByCmschId(startupPropertyConfig.profileQrPrefix + token)
                        if (user.isPresent) {
                            val u = user.get()
                            it.id = u.id
                            it.userId = u.id
                            it.userName = u.fullName
                            it.alias = u.alias
                            it.groupName = u.groupName
                            it.markerColor = resolveColor(u.groupName)
                        }
                    }
                }
    }

    fun findLocationsOfGroup(groupId: Int): List<LocationEntity> {
        val locations = tokenToLocationMapping.values.toList()
        if (locations.isEmpty()) return emptyList()

        val userIds = locations.map { it.userId }
        val userIdsInGroup = transactionManager.transaction(readOnly = true) {
            userRepository.findAllById(userIds)
                .filter { it.group?.id == groupId }
                .map { it.id }
                .toSet()
        }

        return locations.filter { it.userId in userIdsInGroup }
    }

    fun findLocationsOfGroupName(group: String): List<MapMarker> {
        val locations = mutableListOf<MapMarker>()
        val visibilityDuration = locationComponent.visibleDuration
        val currentTime = clock.getTimeInSeconds()

        locations.addAll(tokenToLocationMapping.values
            .filter { it.groupName == group || it.broadcast }
            .filter { it.timestamp + visibilityDuration > currentTime }
            .map { MapMarker(
                displayName = mapDisplayName(it),
                longitude = it.longitude,
                latitude = it.latitude,
                altitude = it.altitude,
                accuracy = it.accuracy,
                altitudeAccuracy = it.altitudeAccuracy,
                heading = it.heading,
                speed = it.speed,
                timestamp = it.timestamp,
                markerShape = it.markerShape,
                markerColor = it.markerColor,
                description = it.description,
            ) }
        )
        locations.addAll(waypointRepository.findAll().map { it.toMapMarker() })
        return locations
    }

    private fun mapDisplayName(location: LocationEntity): String {
        return if (locationComponent.showGroupName && location.groupName.isNotBlank()) {
            if (locationComponent.showUserName) {
                if (locationComponent.showAlias && location.alias.isNotBlank()) {
                    "${location.userName} (${location.alias}) [${location.groupName}]"
                } else {
                    "${location.userName} [${location.groupName}]"
                }
            } else if (locationComponent.showAlias) {
                "${location.alias} [${location.groupName}]"
            } else {
                location.groupName
            }
        } else {
            if (locationComponent.showUserName) {
                if (locationComponent.showAlias && location.alias.isNotBlank()) {
                    "${location.userName} (${location.alias})"
                } else {
                    location.userName
                }
            } else if (locationComponent.showAlias) {
                location.alias
            } else {
                ""
            }
        }
    }

    fun getRecentLocations(): List<LocationEntity> {
        val range = clock.getTimeInSeconds() - locationComponent.visibleDuration
        return tokenToLocationMapping.values.filter { it.timestamp > range }
    }

    fun getRecentlyTrackedGroups(): List<TrackGroupVirtualEntity> {
        val userIds = getRecentLocations().map { it.userId }
        if (userIds.isEmpty()) return emptyList()
        return transactionManager.transaction(readOnly = true) {
            userRepository.findAllById(userIds)
                .mapNotNull { it.group }
                .distinctBy { it.id }
                .map { TrackGroupVirtualEntity(it.id, it.name) }
        }
    }

    override fun findAll() = findAllLocation()

    override fun count() = findAllLocation().size.toLong()

    override fun deleteAll() = clean()

    override fun <S : LocationEntity> saveAll(entities: Iterable<S>): Iterable<S> {
        return entities.map { save(it) }
    }

    override fun <S : LocationEntity> save(entity: S): S {
        val keyToUpdate = tokenToLocationMapping.entries.find { it.value.id == entity.id }?.key
        if (keyToUpdate != null)
            tokenToLocationMapping[keyToUpdate] = entity
        return entity
    }

    override fun delete(entity: LocationEntity) {
        val keyToRemove = tokenToLocationMapping.entries.find { it.value.id == entity.id }?.key
        if (keyToRemove != null)
            tokenToLocationMapping.remove(keyToRemove)
    }

    override fun findById(id: Int): Optional<LocationEntity> {
        return Optional.ofNullable(tokenToLocationMapping.entries
            .filter { it.value.id == id }
            .map { it.value }
            .firstOrNull())
    }

}
