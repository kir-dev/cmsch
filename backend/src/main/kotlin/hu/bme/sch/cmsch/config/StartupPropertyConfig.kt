package hu.bme.sch.cmsch.config

import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.bind.ConstructorBinding

@ConfigurationProperties(prefix = "hu.bme.sch.cmsch.startup")
data class StartupPropertyConfig @ConstructorBinding constructor(
    val distributedMode: Boolean,

    val sysadmins: String,
    val zoneId: String,

    // JWT
    val secretKey: String,
    val sessionValiditySeconds: Long,

    // Tokens
    val mailgunToken: String,

    // Profile Qr
    val profileQrPrefix: String,
    val profileSalt: String,

    // Strategies
    val taskOwnershipMode: OwnershipType,
    val riddleOwnershipMode: OwnershipType,
    val tokenOwnershipMode: OwnershipType,
    val challengeOwnershipMode: OwnershipType,
    val raceOwnershipMode: OwnershipType,

    // Increased session
    val increasedSessionTime: Int,

    // Microservice
    val masterRole: Boolean,
    val riddleMicroserviceEnabled: Boolean,
    val managementToken: String,
    val nodeName: String,

    // Storage
    val storageImplementation: StorageImplementation,
    val storageCacheMaxAge: Long,

    val filesystemStoragePath: String,

    // S3
    val s3AccessKey: String = "",
    val s3SecretKey: String = "",
    val s3Region: String = "",
    val s3Bucket: String = "",
    val s3Endpoint: String = "",
    val s3PublicEndpoint: String = "",
) {

    private val log = LoggerFactory.getLogger(javaClass)

    @PostConstruct
    fun onInit() {
        log.info("StartupPropertyConfig settings: {}", this.toString())
    }

    private fun mask(secret: String) = if (secret.isEmpty()) "" else "***"

    // Keep secrets out of the logs, the generated data class toString() would print them
    override fun toString(): String =
        "StartupPropertyConfig(distributedMode=$distributedMode, sysadmins=$sysadmins, zoneId=$zoneId, " +
                "secretKey=${mask(secretKey)}, sessionValiditySeconds=$sessionValiditySeconds, " +
                "mailgunToken=${mask(mailgunToken)}, profileQrPrefix=$profileQrPrefix, profileSalt=${mask(profileSalt)}, " +
                "taskOwnershipMode=$taskOwnershipMode, riddleOwnershipMode=$riddleOwnershipMode, " +
                "tokenOwnershipMode=$tokenOwnershipMode, challengeOwnershipMode=$challengeOwnershipMode, " +
                "raceOwnershipMode=$raceOwnershipMode, increasedSessionTime=$increasedSessionTime, " +
                "masterRole=$masterRole, riddleMicroserviceEnabled=$riddleMicroserviceEnabled, " +
                "managementToken=${mask(managementToken)}, nodeName=$nodeName, " +
                "storageImplementation=$storageImplementation, storageCacheMaxAge=$storageCacheMaxAge, " +
                "filesystemStoragePath=$filesystemStoragePath, s3AccessKey=${mask(s3AccessKey)}, " +
                "s3SecretKey=${mask(s3SecretKey)}, s3Region=$s3Region, s3Bucket=$s3Bucket, s3Endpoint=$s3Endpoint, " +
                "s3PublicEndpoint=$s3PublicEndpoint)"

}
