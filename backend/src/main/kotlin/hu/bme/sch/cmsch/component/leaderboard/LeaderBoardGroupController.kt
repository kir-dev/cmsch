package hu.bme.sch.cmsch.component.leaderboard

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/group-toplist")
@ConditionalOnBean(LeaderBoardComponent::class)
class LeaderBoardGroupController(
    leaderBoardService: LeaderBoardService,
    component: LeaderBoardComponent,
    services: EntityPageServices,
) : LeaderBoardAdminController<LeaderBoardAsGroupEntryDto>(
    "group-toplist",
    LeaderBoardAsGroupEntryDto::class, ::LeaderBoardAsGroupEntryDto,
    "Csoport toplista",
    "Csoportok helyezése a pontversenyben. " +
            "A pontok 10 percenként számítódnak újra. " +
            "Manuális újrageneráláshoz van egy gomb a lap alján.",

    services,
    component,

    board = leaderBoardService::getBoardAnywaysForGroups,
    recalculate = leaderBoardService::forceRecalculateForGroups,
    csvFileName = "group-toplist-export.csv",

    adminMenuPriority = 2,
)
