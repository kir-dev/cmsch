package hu.bme.sch.cmsch.config

import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.bind.ConstructorBinding

@ConfigurationProperties("hu.bme.sch.cmsch.component.load")
data class ComponentLoadConfig @ConstructorBinding constructor(

   var accessKeys: Boolean,
   var admission: Boolean,
   var bmejegy: Boolean,
   var bounty: Boolean,
   var challenge: Boolean,
   var communities: Boolean,
   var conference: Boolean,
   var countdown: Boolean,
   var debt: Boolean,
   var email: Boolean,
   var errorlog: Boolean,
   var event: Boolean,
   var form: Boolean,
   var gallery: Boolean,
   var groupselection: Boolean,
   var home: Boolean,
   var impressum: Boolean,
   var kirpay: Boolean,
   var leaderboard: Boolean,
   var location: Boolean,
   var login: Boolean,
   var messaging: Boolean,
   var news: Boolean,
   var profile: Boolean,
   var proto: Boolean,
   var pushnotification: Boolean,
   var qrFight: Boolean,
   var race: Boolean,
   var riddle: Boolean,
   var script: Boolean,
   var serviceAccount: Boolean,
   var sheets: Boolean,
   var staticPage: Boolean,
   var support: Boolean,
   var task: Boolean,
   var team: Boolean,
   var token: Boolean,

) {

    private val log = LoggerFactory.getLogger(javaClass)

    @PostConstruct
    fun onInit() {
        log.info("ComponentLoadConfig settings: {}", this.toString())
    }

}
