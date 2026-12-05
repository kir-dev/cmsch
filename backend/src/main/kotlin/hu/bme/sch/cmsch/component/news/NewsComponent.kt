package hu.bme.sch.cmsch.component.news

import hu.bme.sch.cmsch.component.ComponentBase
import hu.bme.sch.cmsch.service.ControlPermissions
import hu.bme.sch.cmsch.setting.*
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.core.env.Environment
import org.springframework.stereotype.Service

@Service
@ConditionalOnBooleanProperty(value = ["hu.bme.sch.cmsch.component.load.news"])
class NewsComponent(
    componentSettingService: ComponentSettingService,
    env: Environment
) : ComponentBase(
    componentSettingService,
    "news",
    "/news",
    "Hírek",
    ControlPermissions.PERMISSION_CONTROL_NEWS,
    listOf(NewsEntity::class),
    env
) {

    val newsGroup by SettingGroup(fieldName = "Hírek")

    final var title by StringSettingRef("Hírek",
        fieldName = "Lap címe", description = "Ez jelenik meg a böngésző címsorában")

    final override var menuDisplayName by StringSettingRef("Hírek", serverSideOnly = true,
        fieldName = "Menü neve", description = "Ez lesz a neve a menünek")

    final override var minRole by MinRoleSettingRef(MinRoleSettingRef.ALL_ROLES,
        fieldName = "Jogosultságok", description = "Mely szerepkörökkel nyitható meg az oldal")

    var showDetails by BooleanSettingRef(fieldName = "Részletes nézet",
        description = "Bekapcsolt állapotban a hírek részletes tartalma is megtekinthető külön oldalon")

}
