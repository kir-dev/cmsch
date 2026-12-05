package hu.bme.sch.cmsch.controller

import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.service.TimeService
import org.springframework.boot.info.BuildProperties
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseBody
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.format.DateTimeFormatter

val UNKNOWN_USER = UserEntity(0, fullName = "Feature Not Available")

@RestController
@RequestMapping("/api")
class MainApiController(
    private val buildProperties: BuildProperties?,
    private val clock: TimeService
) {

    private val formatter = DateTimeFormatter.ofPattern("yyyy.MM.dd. HH:mm:ss").withZone(clock.timeZone)

    @ResponseBody
    @GetMapping("/version")
    fun version(): String = buildProperties?.version ?: "n/a"

    @ResponseBody
    @GetMapping("/time")
    fun time(): String = formatter.format(Instant.ofEpochSecond(clock.getTimeInSeconds()))

}
