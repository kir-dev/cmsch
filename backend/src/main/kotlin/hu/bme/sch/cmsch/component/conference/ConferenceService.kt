package hu.bme.sch.cmsch.component.conference

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@ConditionalOnBean(ConferenceComponent::class)
class ConferenceService(
    private val conferenceComponent: ConferenceComponent,
    private val conferenceCompanyRepository: ConferenceCompanyRepository,
    private val conferenceOrganizerRepository: ConferenceOrganizerRepository,
    private val conferencePresentationRepository: ConferencePresentationRepository,
    private val conferencePresenterRepository: ConferencePresenterRepository,
    private val conferenceRepository: ConferenceRepository,
) {

    data class ConfEntities(
        val previousConferences: List<ConferenceEntity>,
        val sponsors: List<ConferenceCompanyEntity>,
        val organisers: List<ConferenceOrganizerEntity>,
        val featuredPresentations: List<ConferencePresentationEntity>,
        val presentations: List<ConferencePresentationEntity>,
    )

    @Transactional(readOnly = true)
    fun fetchConferenceData(): ConfEntities {
        val previousConferences = conferenceRepository.findAll()
        val sponsors = conferenceCompanyRepository.findAllByVisibleTrue()
        val organisers = conferenceOrganizerRepository.findAllByVisibleTrue()

        // Loaded once and joined in memory; blank selectors never match anything
        val presentersBySelector = conferencePresenterRepository.findAllByVisibleTrue()
            .filter { it.selector.isNotBlank() }
            .associateBy { it.selector }
        val companiesBySelector = conferenceCompanyRepository.findAll()
            .filter { it.selector.isNotBlank() }
            .associateBy { it.selector }

        val featuredPresentations = conferenceComponent.featuredPresentationSelectors.split(",")
            .map{ it.trim() }.filter { it.isNotBlank() }
            .mapNotNull { presentationSelector ->
                conferencePresentationRepository
                .findTop1BySelector(presentationSelector)
                .firstOrNull()
                ?.let { fetchPresentation(it, presentersBySelector, companiesBySelector) }
            }

        val presentations = conferencePresentationRepository.findAllByVisibleTrue()
        presentations.forEach { fetchPresentation(it, presentersBySelector, companiesBySelector) }

        return ConfEntities(
            previousConferences = previousConferences,
            sponsors = sponsors,
            organisers = organisers,
            featuredPresentations = featuredPresentations,
            presentations = presentations,
        )
    }

    private fun fetchPresentation(
        presentation: ConferencePresentationEntity,
        presentersBySelector: Map<String, ConferencePresenterEntity>,
        companiesBySelector: Map<String, ConferenceCompanyEntity>,
    ): ConferencePresentationEntity {
        presentation.presenter = presentersBySelector[presentation.presenterSelector]
        presentation.presenter?.let { it.company = companiesBySelector[it.companySelector] }
        return presentation
    }

}
