package hu.bme.sch.cmsch.component.leaderboard

import hu.bme.sch.cmsch.controller.admin.EntityPageServices
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/user-toplist")
@ConditionalOnBean(LeaderBoardComponent::class)
class LeaderBoardUserController(
    leaderBoardService: LeaderBoardService,
    component: LeaderBoardComponent,
    services: EntityPageServices,
) : LeaderBoardAdminController<LeaderBoardAsUserEntryDto>(
    "user-toplist",
    LeaderBoardAsUserEntryDto::class, ::LeaderBoardAsUserEntryDto,
    "Felhasználói toplista",
    "Felhasználó helyezése a pontversenyben. " +
            "A pontok 10 percenként számítódnak újra. " +
            "Manuális újrageneráláshoz van egy gomb a lap alján.",

    services,
    component,

    board = leaderBoardService::getBoardAnywaysForUsers,
    recalculate = leaderBoardService::forceRecalculateForUsers,
    csvFileName = "group-toplist-export.csv",
)
