package hu.bme.sch.cmsch.config

import hu.bme.sch.cmsch.component.countdown.CountdownFilterConfigurer
import hu.bme.sch.cmsch.component.login.CmschUserDetailsService
import hu.bme.sch.cmsch.component.login.LoginComponent
import hu.bme.sch.cmsch.component.login.LoginRejectedException
import hu.bme.sch.cmsch.component.login.LoginService
import hu.bme.sch.cmsch.component.login.SessionFilterConfigurer
import hu.bme.sch.cmsch.component.login.authsch.AuthschProfile
import hu.bme.sch.cmsch.component.login.authsch.CmschAuthschUser
import hu.bme.sch.cmsch.component.login.google.CmschGoogleUser
import hu.bme.sch.cmsch.component.login.google.GoogleUserInfoResponse
import hu.bme.sch.cmsch.component.login.keycloak.KeycloakUserInfoResponse
import hu.bme.sch.cmsch.component.serviceaccount.ServiceAccountFilterConfigurer
import hu.bme.sch.cmsch.jwt.JwtConfigurer
import hu.bme.sch.cmsch.model.RoleType
import hu.bme.sch.cmsch.service.AuditLogService
import hu.bme.sch.cmsch.service.JwtTokenProvider
import hu.bme.sch.cmsch.service.StorageService
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.security.authentication.AccountStatusUserDetailsChecker
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.dao.DaoAuthenticationProvider
import org.springframework.security.config.Customizer
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.DelegatingPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.bodyToMono
import tools.jackson.databind.ObjectMapper
import java.nio.charset.StandardCharsets
import java.net.URLEncoder
import java.util.*

fun passwordAuthenticationProvider(
    userDetailsService: UserDetailsService,
    passwordEncoder: PasswordEncoder
): DaoAuthenticationProvider {
    val authProvider = DaoAuthenticationProvider(userDetailsService)
    authProvider.setPasswordEncoder(passwordEncoder)
    // Check account status only after the password matched
    authProvider.setPreAuthenticationChecks { }
    authProvider.setPostAuthenticationChecks(AccountStatusUserDetailsChecker())
    return authProvider
}

@EnableWebSecurity
@Configuration
@ConditionalOnBean(LoginComponent::class)
class SecurityConfig(
    private val clientRegistrationRepository: ClientRegistrationRepository,
    private val objectMapper: ObjectMapper,
    private val jwtTokenProvider: JwtTokenProvider,
    private val countdownConfigurer: Optional<CountdownFilterConfigurer>,
    private val serviceAccountFilterConfigurer: Optional<ServiceAccountFilterConfigurer>,
    private val authschLoginService: LoginService,
    private val loginComponent: LoginComponent,
    private val startupPropertyConfig: StartupPropertyConfig,
    private val auditLogService: AuditLogService,
    private val userDetailsService: CmschUserDetailsService
) {
    private val log = LoggerFactory.getLogger(javaClass)


    @Bean
    fun passwordEncoder(): PasswordEncoder {
        val defaultEncoder = BCryptPasswordEncoder()
        val defaultEncoderName = "bcrypt"
        // This trickery is for backward compatibility if we decide to use a new password encoder algorithm in the future
        return DelegatingPasswordEncoder(defaultEncoderName, mapOf(defaultEncoderName to defaultEncoder))
    }

    @Bean
    fun authenticationProvider(passwordEncoder: PasswordEncoder): DaoAuthenticationProvider =
        passwordAuthenticationProvider(userDetailsService, passwordEncoder)

    @Bean
    fun authenticationManager(config: AuthenticationConfiguration): AuthenticationManager {
        return config.authenticationManager
    }

    var googleUserServiceClient = WebClient.builder()
        .baseUrl("https://www.googleapis.com/oauth2/v3")
        .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
        .defaultHeader(HttpHeaders.USER_AGENT, "AuthSchKotlinAPI")
        .build()

    private val oidcUserService = OidcUserService()

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http.authorizeHttpRequests {
            it.requestMatchers(
                "/",
                "/error",
                "/403",
                "/404",
                "/control/loggedin",
                "/control/login",
                "/control/post-login",
                "/style4.css",
                "/flatpickr_custom.css",
                "/tabulator_custom.css",
                "/control/test-user",
                "/images/**",
                "/js/**",
                "/vendor/**",
                "/docs-icons/**",
                "/files/**",
                "/admin/logout",
                "/countdown",
                "/control/logout",
                "/control/test",
                "/control/open-site",
                "/api/**",
                "/remote-api/**",
                "/share/**",
                "/swagger-ui.html",
                "/swagger-ui/**",
                "/v3/api-docs/**",
                "/${StorageService.OBJECT_SERVE_PATH}/**",
                "/manifest/manifest.json",
                "/control/refresh",
                "/oauth2/authorization",
                "/c/**",
                "/tracker.css",
                "/scanner.css",
                // Content-hashed URLs of the files above, see StaticResourceCacheConfig
                "/style4-*.css",
                "/flatpickr_custom-*.css",
                "/tabulator_custom-*.css",
                "/tracker-*.css",
                "/scanner-*.css",
                "/redirect/beacon",
                "/actuator/prometheus",
                "/actuator/health/liveness",
                "/actuator/health/readiness",
            ).permitAll()

            it.requestMatchers(
                "/control/open-site",
            ).hasAnyRole(
                RoleType.BASIC.name,
                RoleType.STAFF.name,
                RoleType.ATTENDEE.name,
                RoleType.PRIVILEGED.name,
                RoleType.ADMIN.name,
                RoleType.SUPERUSER.name
            )

            it.requestMatchers(
                "/admin/**",
                "/${StorageService.OBJECT_SERVE_PATH}/**",
            ).hasAnyRole(
                RoleType.STAFF.name,
                RoleType.ADMIN.name,
                RoleType.SUPERUSER.name
            )
        }
        http.formLogin { it.disable() }
        http.exceptionHandling { it.accessDeniedPage("/403") }
        http.with(JwtConfigurer(jwtTokenProvider), Customizer.withDefaults())
        http.with(SessionFilterConfigurer(startupPropertyConfig), Customizer.withDefaults())
        http.oauth2Login { oauth2 ->
            oauth2.loginPage("/oauth2/authorization")
                .authorizationEndpoint {
                    it.authorizationRequestResolver(
                        CustomAuthorizationRequestResolver(
                            clientRegistrationRepository, "/oauth2/authorization", loginComponent
                        )
                    )
                }.userInfoEndpoint { userInfo ->
                    userInfo
                        .oidcUserService { request ->
                            val user: OidcUser = when (request.clientRegistration.registrationId) {
                                AUTHSCH -> resolveAuthschUser(request)
                                GOOGLE -> resolveGoogleUser(request)
                                KEYCLOAK -> resolveKeycloakUser(request)
                                else -> throw IllegalStateException(
                                    "No OIDC user handler is registered for '${request.clientRegistration.registrationId}'"
                                )
                            }
                            user
                        }
                }.defaultSuccessUrl("/control/post-login")
                .failureHandler { request, response, exception ->
                    val message = if (exception is LoginRejectedException)
                        exception.userMessage
                    else
                        "Sikertelen bejelentkezés."
                    log.info("OAuth2 login failed: ${exception.message}")
                    val encoded = URLEncoder.encode(message, StandardCharsets.UTF_8)
                    response.sendRedirect("/oauth2/authorization?error=$encoded")
                }
        }
        serviceAccountFilterConfigurer.ifPresent { http.with(it, Customizer.withDefaults()) }
        countdownConfigurer.ifPresent { http.with(it, Customizer.withDefaults()) }
        http.csrf {
            it.ignoringRequestMatchers(
                "/api/**",
                "/remote-api/**",
                "/admin/api/**",
                "/admin/sell/**",
                "/admin/admission/**",
                "/admin/bounty-registration/**",
                "/${StorageService.OBJECT_SERVE_PATH}/**",
            )
        }.cors(Customizer.withDefaults())
        return http.build()
    }

    private fun resolveAuthschUser(request: OidcUserRequest): CmschAuthschUser {
        val oidcUser = oidcUserService.loadUser(request)
        val profile = AuthschProfile.from(oidcUser)
        val userEntity = authschLoginService.fetchUserEntity(profile)

        auditLogService.login(userEntity, "authsch user login g:${userEntity.group} r:${userEntity.role}")

        return CmschAuthschUser(
            oidcUser = oidcUser,
            id = userEntity.id,
            internalId = userEntity.internalId,
            role = userEntity.role,
            permissionsAsList = userEntity.permissionsAsList,
            userName = userEntity.fullName,
            groupId = userEntity.groupId,
            groupName = userEntity.groupName
        )
    }

    private fun resolveKeycloakUser(request: OidcUserRequest): DefaultOidcUser {
        val decodedPayload = String(Base64.getDecoder().decode(request.accessToken.tokenValue.split(".")[1]))
        val profile: KeycloakUserInfoResponse = objectMapper.readerFor(KeycloakUserInfoResponse::class.java)
            .readValue(decodedPayload)
        val userEntity = authschLoginService.fetchKeycloakUserEntity(profile)

        auditLogService.login(userEntity, "keycloak user login g:${userEntity.group} r:${userEntity.role}")

        return CmschGoogleUser(
            id = userEntity.id,
            internalId = userEntity.internalId,
            role = userEntity.role,
            permissionsAsList = userEntity.permissionsAsList,
            userName = userEntity.fullName,
            authorities = mutableListOf(SimpleGrantedAuthority("ROLE_${userEntity.role.name}")),
            idToken = request.idToken,
            groupId = userEntity.groupId,
            groupName = userEntity.groupName
        )
    }

    private fun resolveGoogleUser(request: OidcUserRequest): DefaultOidcUser {
        val googleProfileJson: String? = googleUserServiceClient.get()
            .uri { uriBuilder ->
                uriBuilder.path("/userinfo")
                    .build()
            }
            .header("Authorization", "Bearer " + request.accessToken.tokenValue)
            .retrieve()
            .bodyToMono<String>()
            .block()

        val profile = objectMapper.readerFor(GoogleUserInfoResponse::class.java)
            .readValue<GoogleUserInfoResponse>(googleProfileJson)!!
        log.info("google profile response = $profile")
        val userEntity = authschLoginService.fetchGoogleUserEntity(profile)

        auditLogService.login(userEntity, "google user login g:${userEntity.group} r:${userEntity.role}")

        return CmschGoogleUser(
            id = userEntity.id,
            internalId = userEntity.internalId,
            role = userEntity.role,
            permissionsAsList = userEntity.permissionsAsList,
            userName = userEntity.fullName,
            authorities = mutableListOf(SimpleGrantedAuthority("ROLE_${userEntity.role.name}")),
            idToken = request.idToken,
            groupId = userEntity.groupId,
            groupName = userEntity.groupName
        )
    }

}
