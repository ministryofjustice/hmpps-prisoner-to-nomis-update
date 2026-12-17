package uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.event.ContextRefreshedEvent
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.activities.ActivitiesReconService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.activities.SchedulesService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.adjudications.AdjudicationsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.agency.AgencyRegistersReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.alerts.AlertsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.appointments.AppointmentsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ADJUDICATION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ALERT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ALLOCATION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.APPOINTMENT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.APPOINTMENT_RECON_EXT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ATTENDANCE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.BED_ASSIGNMENT_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.BED_ASSIGNMENT_FULL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CASE_NOTES_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CASE_NOTES_FULL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CONTACT_PERSON_PROFILE_DETAILS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.COURT_CASE_PRISONER_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CSIP_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.DELETE_UNKNOWN_ACTIVITY_MAPPINGS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.INCENTIVES_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.INCIDENTS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.LOCATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.NON_ASSOCIATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ORGANISATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PERSON_CONTACT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_BALANCE_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_CONTACT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_RESTRICTION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PURGE_ACTIVITY_DLQ
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.SENTENCING_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.SUSPENDED_ALLOCATION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.VISIT_BALANCE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.bedassignment.BedAssignmentReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.casenotes.CaseNotesReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.coreperson.CorePersonReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.courtsentencing.CourtSentencingReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.csip.CSIPReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.csra.CsraReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.finance.prisonerbalances.PrisonerBalanceReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.finance.transactions.PrisonerTransactionReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ACTIVE_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ALL_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.incentives.IncentivesReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.incidents.IncidentsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusHistoryReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.locations.LocationsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.court.CourtSchedulerReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.taps.TapActivePrisonersReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.taps.TapAllPrisonersReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.transfer.TransferScheduleReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nonassociations.NonAssociationsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.officialvisits.OfficialVisitsActiveScheduledReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.officialvisits.OfficialVisitsAllMissingFromNOMISReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.officialvisits.OfficialVisitsAllReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.officialvisits.VisitSlotsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.organisations.OrganisationsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personalrelationships.ContactPersonReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personalrelationships.PrisonerRestrictionsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personalrelationships.profiledetails.ContactPersonProfileDetailsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.property.PropertyReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.sentencing.SentencingReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff.StaffReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.visitbalances.VisitBalanceReconciliationService
import uk.gov.justice.hmpps.sqs.HmppsQueueService

@ExtendWith(OutputCaptureExtension::class)
class BatchManagerTest {

  private val activitiesReconService = mock<ActivitiesReconService>()
  private val adjudicationsReconService = mock<AdjudicationsReconciliationService>()
  private val agencyRegistersReconciliationService = mock<AgencyRegistersReconciliationService>()
  private val alertsReconService = mock<AlertsReconciliationService>()
  private val appointmentsReconService = mock<AppointmentsReconciliationService>()
  private val bedAssignmentReconciliationService = mock<BedAssignmentReconciliationService>()
  private val caseNotesReconciliationService = mock<CaseNotesReconciliationService>()
  private val contactPersonProfileDetailsReconService = mock<ContactPersonProfileDetailsReconciliationService>()
  private val contactPersonReconService = mock<ContactPersonReconciliationService>()
  private val corePersonReconciliationService = mock<CorePersonReconciliationService>()
  private val courtSchedulerReconciliationService = mock<CourtSchedulerReconciliationService>()
  private val courtSentencingReconciliationService = mock<CourtSentencingReconciliationService>()
  private val csipReconciliationService = mock<CSIPReconciliationService>()
  private val calculateReleaseDatesReconciliationService = mock<CalculateReleaseDatesReconciliationService>()
  private val csraReconciliationService = mock<CsraReconciliationService>()
  private val hmppsQueueService = mock<HmppsQueueService>()
  private val incentivesReconciliationService = mock<IncentivesReconciliationService>()
  private val incidentsReconciliationService = mock<IncidentsReconciliationService>()
  private val legalStatusHistoryReconciliationService = mock<LegalStatusHistoryReconciliationService>()
  private val legalStatusReconciliationService = mock<LegalStatusReconciliationService>()
  private val locationsReconciliationService = mock<LocationsReconciliationService>()
  private val nonAssociationsReconciliationService = mock<NonAssociationsReconciliationService>()
  private val officialVisitsAllReconciliationService = mock<OfficialVisitsAllReconciliationService>()
  private val officialVisitsAllMissingFromNOMISReconciliationService = mock<OfficialVisitsAllMissingFromNOMISReconciliationService>()
  private val officialVisitsActiveScheduledReconciliationService = mock<OfficialVisitsActiveScheduledReconciliationService>()
  private val organisationsReconciliationService = mock<OrganisationsReconciliationService>()
  private val personLocationReconciliationService = mock<PersonLocationReconciliationService>()
  private val prisonerTransactionsReconciliationService = mock<PrisonerTransactionReconciliationService>()
  private val prisonerBalanceReconciliationService = mock<PrisonerBalanceReconciliationService>()
  private val prisonerRestrictionsReconciliationService = mock<PrisonerRestrictionsReconciliationService>()
  private val propertyReconciliationService = mock<PropertyReconciliationService>()
  private val releaseScheduleReconciliationService = mock<ReleaseScheduleReconciliationService>()
  private val schedulesService = mock<SchedulesService>()
  private val sentencingReconciliationService = mock<SentencingReconciliationService>()
  private val staffReconciliationService = mock<StaffReconciliationService>()
  private val tapActivePrisonersReconciliationService = mock<TapActivePrisonersReconciliationService>()
  private val tapAllPrisonersReconciliationService = mock<TapAllPrisonersReconciliationService>()
  private val transferSchedulerReconciliationService = mock<TransferScheduleReconciliationService>()
  private val visitBalanceReconciliationService = mock<VisitBalanceReconciliationService>()
  private val visitSlotsReconciliationService = mock<VisitSlotsReconciliationService>()
  private val activityDlqName = "activity-dlq-name"
  private val event = mock<ContextRefreshedEvent>()
  private val context = mock<ConfigurableApplicationContext>()

  @BeforeEach
  fun setUp() {
    whenever(event.applicationContext).thenReturn(context)
  }

  @Test
  fun `should call the active bed assignment reconciliation service`() = runTest {
    batchManager(BED_ASSIGNMENT_ACTIVE_RECON).onApplicationEvent(event)

    verify(bedAssignmentReconciliationService).generateReconciliationReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the full bed assignment reconciliation service`() = runTest {
    batchManager(BED_ASSIGNMENT_FULL_RECON).onApplicationEvent(event)

    verify(bedAssignmentReconciliationService).generateReconciliationReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the adjudications reconciliation service`() = runTest {
    val batchManager = batchManager(ADJUDICATION_RECON)

    batchManager.onApplicationEvent(event)

    verify(adjudicationsReconService).generateAdjudicationsReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the alerts reconciliation service`() = runTest {
    val batchManager = batchManager(ALERT_RECON)

    batchManager.onApplicationEvent(event)

    verify(alertsReconService).generateAlertsReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the allocation reconciliation service`() = runTest {
    val batchManager = batchManager(ALLOCATION_RECON)

    batchManager.onApplicationEvent(event)

    verify(activitiesReconService).allocationReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the appointments reconciliation service`() = runTest {
    val batchManager = batchManager(APPOINTMENT_RECON)

    batchManager.onApplicationEvent(event)

    verify(appointmentsReconService).generateReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the appointments reconciliation extended service`() = runTest {
    val batchManager = batchManager(APPOINTMENT_RECON_EXT)

    batchManager.onApplicationEvent(event)

    verify(appointmentsReconService).generateReconciliationReportBatch(full = true)
    verify(context).close()
  }

  @Test
  fun `should call the attendance reconciliation service`() = runTest {
    val batchManager = batchManager(ATTENDANCE_RECON)

    batchManager.onApplicationEvent(event)

    verify(activitiesReconService).attendanceReconciliationReport(any())
    verify(context).close()
  }

  @Test
  fun `should call the active only case notes reconciliation service`() = runTest {
    val batchManager = batchManager(CASE_NOTES_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(caseNotesReconciliationService).generateReconciliationReport(true)
    verify(context).close()
  }

  @Test
  fun `should call the full case notes reconciliation service`() = runTest {
    val batchManager = batchManager(CASE_NOTES_FULL_RECON)

    batchManager.onApplicationEvent(event)

    verify(caseNotesReconciliationService).generateReconciliationReport(false)
    verify(context).close()
  }

  @Test
  fun `should call the contact person profile details reconciliation service`() = runTest {
    val batchManager = batchManager(CONTACT_PERSON_PROFILE_DETAILS_RECON)

    batchManager.onApplicationEvent(event)

    verify(contactPersonProfileDetailsReconService).reconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the prisoner court cases reconciliation service`() = runTest {
    val batchManager = batchManager(COURT_CASE_PRISONER_RECON)

    batchManager.onApplicationEvent(event)

    verify(courtSentencingReconciliationService).generateCourtCasePrisonerReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the csip reconciliation service`() = runTest {
    val batchManager = batchManager(CSIP_RECON)

    batchManager.onApplicationEvent(event)

    verify(csipReconciliationService).generateCSIPReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the delete unknown activity mappings service`() = runTest {
    val batchManager = batchManager(DELETE_UNKNOWN_ACTIVITY_MAPPINGS)

    batchManager.onApplicationEvent(event)

    verify(schedulesService).deleteUnknownMappings()
    verify(context).close()
  }

  @Test
  fun `should call the incentives reconciliation service`() = runTest {
    val batchManager = batchManager(INCENTIVES_RECON)

    batchManager.onApplicationEvent(event)

    verify(incentivesReconciliationService).generateIncentiveReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the incidents reconciliation service`() = runTest {
    val batchManager = batchManager(INCIDENTS_RECON)

    batchManager.onApplicationEvent(event)

    verify(incidentsReconciliationService).incidentsReconciliation()
    verify(context).close()
  }

  @Test
  fun `should call the locations reconciliation service`() = runTest {
    val batchManager = batchManager(LOCATIONS_RECON)

    batchManager.onApplicationEvent(event)

    verify(locationsReconciliationService).generateReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the non associations reconciliation service`() = runTest {
    val batchManager = batchManager(NON_ASSOCIATIONS_RECON)

    batchManager.onApplicationEvent(event)

    verify(nonAssociationsReconciliationService).generateReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the organisations reconciliation service`() = runTest {
    val batchManager = batchManager(ORGANISATIONS_RECON)

    batchManager.onApplicationEvent(event)

    verify(organisationsReconciliationService).generateOrganisationsReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the sentencing reconciliation service`() = runTest {
    val batchManager = batchManager(SENTENCING_RECON)

    batchManager.onApplicationEvent(event)

    verify(sentencingReconciliationService).generateSentencingReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the person contact reconciliation service`() = runTest {
    val batchManager = batchManager(PERSON_CONTACT_RECON)

    batchManager.onApplicationEvent(event)

    verify(contactPersonReconService).generatePersonContactReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the prisoner contact reconciliation service`() = runTest {
    val batchManager = batchManager(PRISONER_CONTACT_RECON)

    batchManager.onApplicationEvent(event)

    verify(contactPersonReconService).generatePrisonerContactReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the prisoner restrictions reconciliation service`() = runTest {
    val batchManager = batchManager(PRISONER_RESTRICTION_RECON)

    batchManager.onApplicationEvent(event)

    verify(prisonerRestrictionsReconciliationService).generatePrisonerRestrictionsReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the purge dlq service`() = runTest {
    val batchManager = batchManager(PURGE_ACTIVITY_DLQ)
    whenever(hmppsQueueService.findQueueToPurge(anyString())).thenReturn(mock())
    whenever(hmppsQueueService.purgeQueue(any())).thenReturn(mock())

    batchManager.onApplicationEvent(event)

    verify(hmppsQueueService).findQueueToPurge(activityDlqName)
    verify(hmppsQueueService).purgeQueue(any())
    verify(context).close()
  }

  @Test
  fun `should call the suspended allocation reconciliation service`() = runTest {
    val batchManager = batchManager(SUSPENDED_ALLOCATION_RECON)

    batchManager.onApplicationEvent(event)

    verify(activitiesReconService).suspendedAllocationReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the visit balance reconciliation service`() = runTest {
    val batchManager = batchManager(VISIT_BALANCE_RECON)

    batchManager.onApplicationEvent(event)

    verify(visitBalanceReconciliationService).generateReconciliationReport()
    verify(context).close()
  }

  @Test
  fun `should call the prisoner balance active reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PRISONER_BALANCE_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(prisonerBalanceReconciliationService).generateReconciliationReportBatch(true)
    verify(context).close()
  }

  @Test
  fun `should call the prisoner balance all reconciliation service`() = runTest {
    val batchManager = batchManager(PRISONER_BALANCE_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(prisonerBalanceReconciliationService).generateReconciliationReportBatch(false)
    verify(context).close()
  }

  @Test
  fun `should call the prisoner transactions reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PRISONER_TRANSACTIONS_RECON)

    batchManager.onApplicationEvent(event)

    verify(prisonerTransactionsReconciliationService).generateReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the core person reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.CORE_PERSON_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(corePersonReconciliationService).generateReconciliationReport(true)
    verify(context).close()
  }

  @Test
  fun `should call the core person full reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.CORE_PERSON_FULL_RECON)

    batchManager.onApplicationEvent(event)

    verify(corePersonReconciliationService).generateReconciliationReport(false)
    verify(context).close()
  }

  @Test
  fun `should call the CSRA reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.CSRA_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(csraReconciliationService).generateReconciliationReportBatch(true)
    verify(context).close()
  }

  @Test
  fun `should call the property reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PROPERTY_RECON)

    batchManager.onApplicationEvent(event)

    verify(propertyReconciliationService).generatePropertyReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the official visits full reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.OFFICIAL_VISIT_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(officialVisitsAllReconciliationService).generateAllVisitsReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the official visits full nomis missing reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.OFFICIAL_VISIT_ALL_MISSING_RECON)

    batchManager.onApplicationEvent(event)

    verify(officialVisitsAllMissingFromNOMISReconciliationService).generateAllVisitsReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the official visits active scheduled reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.OFFICIAL_VISIT_ACTIVE_SCH_RECON)

    batchManager.onApplicationEvent(event)

    verify(officialVisitsActiveScheduledReconciliationService).generateReport()
    verify(context).close()
  }

  @Test
  fun `should call the visit slots reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.VISIT_SLOTS_RECON)

    batchManager.onApplicationEvent(event)

    verify(visitSlotsReconciliationService).generateVisitSlotsReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the staff reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.STAFF_RECON)

    batchManager.onApplicationEvent(event)

    verify(staffReconciliationService).generateReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the TAP active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.TAP_ACTIVE_PRISONERS_RECON)

    batchManager.onApplicationEvent(event)

    verify(tapActivePrisonersReconciliationService).generateReport()
    verify(context).close()
  }

  @Test
  fun `should call the TAP all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.TAP_ALL_PRISONERS_RECON)

    batchManager.onApplicationEvent(event)

    verify(tapAllPrisonersReconciliationService).generateReport()
    verify(context).close()
  }

  @Test
  fun `should call the court scheduler all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.COURT_SCHEDULER_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(courtSchedulerReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the court scheduler active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.COURT_SCHEDULER_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(courtSchedulerReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the agency registers reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.AGENCY_RECON)

    batchManager.onApplicationEvent(event)

    verify(agencyRegistersReconciliationService).generateAgencyReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the prison registers reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PRISON_RECON)

    batchManager.onApplicationEvent(event)

    verify(agencyRegistersReconciliationService).generatePrisonReconciliationReportBatch()
    verify(context).close()
  }

  @Test
  fun `should call the legal status all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.LEGAL_STATUS_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(legalStatusReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the legal status active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.LEGAL_STATUS_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(legalStatusReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the legal status history reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.LEGAL_STATUS_HISTORY_RECON)

    batchManager.onApplicationEvent(event)

    verify(legalStatusHistoryReconciliationService).generateReport()
    verify(context).close()
  }

  @Test
  fun `should call the transfer scheduler all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.TRANSFER_SCHEDULER_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(transferSchedulerReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the transfer scheduler active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.TRANSFER_SCHEDULER_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(transferSchedulerReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the person location all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PERSON_LOCATION_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(personLocationReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the person location active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.PERSON_LOCATION_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(personLocationReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the release schedule all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.RELEASE_SCHEDULE_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(releaseScheduleReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the release schedule active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.RELEASE_SCHEDULE_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(releaseScheduleReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the calculate release dates all prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.CRDS_ALL_RECON)

    batchManager.onApplicationEvent(event)

    verify(calculateReleaseDatesReconciliationService).generateReport(ALL_PRISONERS)
    verify(context).close()
  }

  @Test
  fun `should call the calculate release dates active prisoner reconciliation service`() = runTest {
    val batchManager = batchManager(BatchType.CRDS_ACTIVE_RECON)

    batchManager.onApplicationEvent(event)

    verify(calculateReleaseDatesReconciliationService).generateReport(ACTIVE_PRISONERS)
    verify(context).close()
  }

  private fun batchManager(batchType: BatchType) = BatchManager(
    batchType = batchType,
    activitiesDlqName = activityDlqName,
    activitiesReconService = activitiesReconService,
    adjudicationsReconService = adjudicationsReconService,
    agencyRegistersReconciliationService = agencyRegistersReconciliationService,
    alertsReconciliationService = alertsReconService,
    appointmentsReconciliationService = appointmentsReconService,
    calculateReleaseDatesReconciliationService = calculateReleaseDatesReconciliationService,
    caseNotesReconciliationService = caseNotesReconciliationService,
    contactPersonProfileDetailsReconService = contactPersonProfileDetailsReconService,
    contactPersonReconciliationService = contactPersonReconService,
    corePersonReconciliationService = corePersonReconciliationService,
    courtSchedulerReconciliationService = courtSchedulerReconciliationService,
    courtSentencingReconciliationService = courtSentencingReconciliationService,
    csipReconciliationService = csipReconciliationService,
    csraReconciliationService = csraReconciliationService,
    bedAssignmentReconciliationService = bedAssignmentReconciliationService,
    hmppsQueueService = hmppsQueueService,
    incentivesReconciliationService = incentivesReconciliationService,
    incidentsReconciliationService = incidentsReconciliationService,
    legalStatusHistoryReconciliationService = legalStatusHistoryReconciliationService,
    legalStatusReconciliationService = legalStatusReconciliationService,
    locationsReconciliationService = locationsReconciliationService,
    nonAssociationsReconciliationService = nonAssociationsReconciliationService,
    officialVisitsAllReconciliationService = officialVisitsAllReconciliationService,
    officialVisitsAllMissingFromNOMISReconciliationService = officialVisitsAllMissingFromNOMISReconciliationService,
    officialVisitsActiveScheduledReconciliationService = officialVisitsActiveScheduledReconciliationService,
    organisationReconciliationService = organisationsReconciliationService,
    personLocationReconciliationService = personLocationReconciliationService,
    prisonerTransactionsReconciliationService = prisonerTransactionsReconciliationService,
    prisonerBalanceReconciliationService = prisonerBalanceReconciliationService,
    prisonerRestrictionsReconciliationService = prisonerRestrictionsReconciliationService,
    propertyReconciliationService = propertyReconciliationService,
    releaseScheduleReconciliationService = releaseScheduleReconciliationService,
    schedulesService = schedulesService,
    staffReconciliationService = staffReconciliationService,
    sentencingReconciliationService = sentencingReconciliationService,
    tapActivePrisonersReconciliationService = tapActivePrisonersReconciliationService,
    tapAllPrisonersReconciliationService = tapAllPrisonersReconciliationService,
    transferSchedulerReconciliationService = transferSchedulerReconciliationService,
    visitBalancesReconciliationService = visitBalanceReconciliationService,
    visitSlotsReconciliationService = visitSlotsReconciliationService,
  )
}
