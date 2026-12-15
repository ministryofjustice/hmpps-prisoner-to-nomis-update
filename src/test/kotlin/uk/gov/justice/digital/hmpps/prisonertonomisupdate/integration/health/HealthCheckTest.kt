package uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.health

import org.junit.jupiter.api.Test
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.adjudications.AdjudicationsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.agency.AgencyRegistersDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.alerts.AlertsDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.bedassignment.BedAssignmentDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.casenotes.CaseNotesDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonCprApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.courtsentencing.CourtSentencingApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.csip.CSIPDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.csra.CsraDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.finance.FinanceDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.incidents.IncidentsDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.court.CourtSchedulerDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.taps.TapDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.transfer.TransferSchedulerDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.officialvisits.OfficialVisitsDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.organisations.OrganisationsDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personalrelationships.ContactPersonDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.property.PropertyDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff.StaffDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.visitbalances.VisitBalanceDpsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.ActivitiesApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.AppointmentsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.HmppsAuthApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.IncentivesApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.LocationsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NonAssociationsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.SentencingAdjustmentsApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.VisitsApiExtension

class HealthCheckTest : IntegrationTestBase() {

  @Test
  fun `Health page reports ok`() {
    stubPingWithResponse(200)

    webTestClient.get()
      .uri("/health")
      .exchange()
      .expectStatus().isOk
      .expectBody()
      .jsonPath("status").isEqualTo("UP")
      .jsonPath("components.visitsApi.status").isEqualTo("UP")
      .jsonPath("components.activitiesApi.status").isEqualTo("UP")
      .jsonPath("components.incentivesApi.status").isEqualTo("UP")
      .jsonPath("components.nomisApi.status").isEqualTo("UP")
      .jsonPath("components.hmppsAuthApi.status").isEqualTo("UP")
      .jsonPath("components.visitsApi.status").isEqualTo("UP")
      .jsonPath("components.mappingApi.status").isEqualTo("UP")
      .jsonPath("components.sentenceAdjustmentsApi.status").isEqualTo("UP")
      .jsonPath("components.adjudicationsApi.status").isEqualTo("UP")
      .jsonPath("components.nonAssociationsApi.status").isEqualTo("UP")
      .jsonPath("components.courtSentencingApi.status").isEqualTo("UP")
      .jsonPath("components.alertsApi.status").isEqualTo("UP")
      .jsonPath("components.caseNotesApi.status").isEqualTo("UP")
      .jsonPath("components.csipApi.status").isEqualTo("UP")
      .jsonPath("components.financeApi.status").isEqualTo("UP")
      .jsonPath("components.incidentsApi.status").isEqualTo("UP")
      .jsonPath("components.personalRelationshipsApi.status").isEqualTo("UP")
      .jsonPath("components.propertyApi.status").isEqualTo("UP")
      .jsonPath("components.csraApi.status").isEqualTo("UP")
      .jsonPath("components.bedAssignmentApi.status").isEqualTo("UP")
      .jsonPath("components.organisationsApi.status").isEqualTo("UP")
      .jsonPath("components.visitBalanceApi.status").isEqualTo("UP")
      .jsonPath("components.corePersonApi.status").isEqualTo("UP")
      .jsonPath("components.officialVisitsApi.status").isEqualTo("UP")
      .jsonPath("components.tapsApi.status").isEqualTo("UP")
      .jsonPath("components.staff.status").isEqualTo("UP")
      .jsonPath("components.courtSchedulerApi.status").isEqualTo("UP")
      .jsonPath("components.agencyApi.status").isEqualTo("UP")
      .jsonPath("components.transferSchedulerApi.status").isEqualTo("UP")
      .jsonPath("components.personLocationApi.status").isEqualTo("UP")
      .jsonPath("components.calculateReleaseDatesApi.status").isEqualTo("UP")
      .jsonPath("components.legalStatusApi.status").isEqualTo("UP")
      .jsonPath("components.releaseSchedulesApi.status").isEqualTo("UP")
  }

  @Test
  fun `Health page reports down`() {
    stubPingWithResponse(404)

    webTestClient.get()
      .uri("/health")
      .exchange()
      .expectStatus().is5xxServerError
      .expectBody()
      .jsonPath("status").isEqualTo("DOWN")
  }

  @Test
  fun `Health ping page is accessible`() {
    webTestClient.get()
      .uri("/health/ping")
      .exchange()
      .expectStatus().isOk
      .expectBody()
      .jsonPath("status").isEqualTo("UP")
  }

  @Test
  fun `readiness reports ok`() {
    webTestClient.get()
      .uri("/health/readiness")
      .exchange()
      .expectStatus().isOk
      .expectBody()
      .jsonPath("status").isEqualTo("UP")
  }

  @Test
  fun `liveness reports ok`() {
    webTestClient.get()
      .uri("/health/liveness")
      .exchange()
      .expectStatus().isOk
      .expectBody()
      .jsonPath("status").isEqualTo("UP")
  }

  private fun stubPingWithResponse(status: Int) {
    HmppsAuthApiExtension.hmppsAuth.stubHealthPing(status)
    NomisApiExtension.nomisApi.stubHealthPing(status)
    ActivitiesApiExtension.activitiesApi.stubHealthPing(status)
    AlertsDpsApiExtension.alertsDpsApi.stubHealthPing(status)
    AdjudicationsApiExtension.adjudicationsApiServer.stubHealthPing(status)
    AppointmentsApiExtension.appointmentsApi.stubHealthPing(status)
    CalculateReleaseDatesDpsApiExtension.calculateReleaseDatesDpsApi.stubHealthPing(status)
    CaseNotesDpsApiExtension.caseNotesDpsApi.stubHealthPing(status)
    ContactPersonDpsApiExtension.dpsContactPersonServer.stubHealthPing(status)
    CorePersonCprApiExtension.corePersonCprApi.stubHealthPing(status)
    CourtSchedulerDpsApiExtension.courtSchedulerDpsApiServer.stubHealthPing(status)
    CourtSentencingApiExtension.courtSentencingApi.stubHealthPing(status)
    CSIPDpsApiExtension.csipDpsApi.stubHealthPing(status)
    CsraDpsApiExtension.csraApi.stubHealthPing(status)
    BedAssignmentDpsApiExtension.bedAssignmentApi.stubHealthPing(status)
    FinanceDpsApiExtension.dpsFinanceServer.stubHealthPing(status)
    IncentivesApiExtension.incentivesApi.stubHealthPing(status)
    IncidentsDpsApiExtension.incidentsDpsApi.stubHealthPing(status)
    LegalStatusDpsApiExtension.legalStatusDpsApi.stubHealthPing(status)
    LocationsApiExtension.locationsApi.stubHealthPing(status)
    MappingExtension.mappingServer.stubHealthPing(status)
    NonAssociationsApiExtension.nonAssociationsApiServer.stubHealthPing(status)
    OfficialVisitsDpsApiExtension.dpsOfficialVisitsServer.stubHealthPing(status)
    OrganisationsDpsApiExtension.dpsOrganisationsServer.stubHealthPing(status)
    PersonLocationDpsApiExtension.dpsPersonLocationServer.stubHealthPing(status)
    PropertyDpsApiExtension.propertyDpsApi.stubHealthPing(status)
    ReleaseScheduleDpsApiExtension.releaseScheduleDpsApiServer.stubHealthPing(status)
    SentencingAdjustmentsApiExtension.sentencingAdjustmentsApi.stubHealthPing(status)
    StaffDpsApiExtension.dpsStaffServer.stubHealthPing(status)
    TapDpsApiExtension.tapDpsApiServer.stubHealthPing(status)
    TransferSchedulerDpsApiExtension.transferSchedulerDpsApiServer.stubHealthPing(status)
    VisitsApiExtension.visitsApi.stubHealthPing(status)
    VisitBalanceDpsApiExtension.visitBalanceDpsApi.stubHealthPing(status)
    AgencyRegistersDpsApiExtension.agencyRegistersApi.stubHealthPing(status)
  }
}
