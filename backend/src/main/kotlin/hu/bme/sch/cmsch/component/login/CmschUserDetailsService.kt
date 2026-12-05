package hu.bme.sch.cmsch.component.login

import hu.bme.sch.cmsch.model.UserEntity
import hu.bme.sch.cmsch.repository.UserRepository
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.core.userdetails.UsernameNotFoundException
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

class CmschUserDetails(
    val userEntity: UserEntity,
    private val loginComponent: LoginComponent
) : UserDetails, CmschUser by userEntity {

    // The delegated UserEntity setter of permissionsAsList throws, so copy the fields it is computed from instead
    override fun refresh(cmschUser: CmschUser) {
        val fresh = cmschUser as? UserEntity
        if (fresh == null) {
            userEntity.role = cmschUser.role
            return
        }
        userEntity.role = fresh.role
        userEntity.permissions = fresh.permissions
        userEntity.permissionGroups = fresh.permissionGroups
        userEntity.groupName = fresh.groupName
        userEntity.group = fresh.group
    }

    override fun getAuthorities(): Collection<GrantedAuthority> {
        return listOf(SimpleGrantedAuthority("ROLE_${userEntity.role.name}"))
    }

    override fun getPassword(): String? = userEntity.password

    override fun getUsername(): String = userEntity.email ?: userEntity.internalId

    override fun isAccountNonExpired(): Boolean = true

    override fun isAccountNonLocked(): Boolean = true

    override fun isCredentialsNonExpired(): Boolean = true

    override fun isEnabled(): Boolean {
        return if (loginComponent.emailConfirmationEnabled && userEntity.provider == "password"
            && (loginComponent.passwordEnabled
                || (loginComponent.organizerLoginEnabled && loginComponent.organizerPasswordEnabled))) {
            userEntity.emailConfirmed
        } else {
            true
        }
    }
}

@Service
class CmschUserDetailsService(
    private val userRepository: UserRepository,
    private val loginComponent: LoginComponent
) : UserDetailsService {

    @Transactional(readOnly = true, isolation = Isolation.READ_COMMITTED)
    override fun loadUserByUsername(username: String): UserDetails {
        val user = userRepository.findByEmailIgnoreCase(username)
            .or { userRepository.findByInternalId(username) }
            .orElseThrow { UsernameNotFoundException("User not found with email: $username") }
        return CmschUserDetails(user, loginComponent)
    }
}
