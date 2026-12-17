package uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch

import io.opentelemetry.instrumentation.annotations.SpanAttribute
import io.opentelemetry.instrumentation.annotations.WithSpan
import kotlinx.coroutines.runBlocking
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.event.ContextRefreshedEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.activities.ActivitiesReconService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.activities.SchedulesService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.adjudications.AdjudicationsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.agency.AgencyRegistersReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.alerts.AlertsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.appointments.AppointmentsReconciliationService
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ADJUDICATION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.AGENCY_RECON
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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CORE_PERSON_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CORE_PERSON_FULL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.COURT_CASE_ACTIVE_PRISONER_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.COURT_CASE_PRISONER_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.COURT_SCHEDULER_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.COURT_SCHEDULER_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CRDS_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CRDS_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CSIP_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CSRA_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.CSRA_FULL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.DELETE_UNKNOWN_ACTIVITY_MAPPINGS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.INCENTIVES_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.INCIDENTS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.LEGAL_STATUS_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.LEGAL_STATUS_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.LEGAL_STATUS_HISTORY_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.LOCATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.NON_ASSOCIATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.OFFICIAL_VISIT_ACTIVE_SCH_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.OFFICIAL_VISIT_ALL_MISSING_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.OFFICIAL_VISIT_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.ORGANISATIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PERSON_CONTACT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PERSON_LOCATION_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PERSON_LOCATION_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_BALANCE_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_BALANCE_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_CONTACT_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_RESTRICTION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISONER_TRANSACTIONS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PRISON_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PROPERTY_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.PURGE_ACTIVITY_DLQ
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.RELEASE_SCHEDULE_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.RELEASE_SCHEDULE_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.SENTENCING_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.STAFF_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.SUSPENDED_ALLOCATION_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.TAP_ACTIVE_PRISONERS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.TAP_ALL_PRISONERS_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.TRANSFER_SCHEDULER_ACTIVE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.TRANSFER_SCHEDULER_ALL_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.VISIT_BALANCE_RECON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.batch.BatchType.VISIT_SLOTS_RECON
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
import java.time.LocalDate

enum class BatchType {
  ADJUDICATION_RECON,
  AGENCY_RECON,
  PRISON_RECON,
  ALERT_RECON,
  ALLOCATION_RECON,
  APPOINTMENT_RECON,
  APPOINTMENT_RECON_EXT,
  ATTENDANCE_RECON,
  BED_ASSIGNMENT_ACTIVE_RECON,
  BED_ASSIGNMENT_FULL_RECON,
  CASE_NOTES_ACTIVE_RECON,
  CASE_NOTES_FULL_RECON,
  CRDS_ACTIVE_RECON,
  CRDS_ALL_RECON,
  CSRA_ACTIVE_RECON,
  CSRA_FULL_RECON,
  CONTACT_PERSON_PROFILE_DETAILS_RECON,
  CORE_PERSON_ACTIVE_RECON,
  CORE_PERSON_FULL_RECON,
  COURT_CASE_PRISONER_RECON,
  COURT_CASE_ACTIVE_PRISONER_RECON,
  COURT_SCHEDULER_ACTIVE_RECON,
  COURT_SCHEDULER_ALL_RECON,
  CSIP_RECON,
  DELETE_UNKNOWN_ACTIVITY_MAPPINGS,
  INCENTIVES_RECON,
  INCIDENTS_RECON,
  LEGAL_STATUS_ACTIVE_RECON,
  LEGAL_STATUS_ALL_RECON,
  LEGAL_STATUS_HISTORY_RECON,
  LOCATIONS_RECON,
  NON_ASSOCIATIONS_RECON,
  OFFICIAL_VISIT_ALL_RECON,
  OFFICIAL_VISIT_ALL_MISSING_RECON,
  OFFICIAL_VISIT_ACTIVE_SCH_RECON,
  VISIT_SLOTS_RECON,
  ORGANISATIONS_RECON,
  PERSON_CONTACT_RECON,
  PERSON_LOCATION_ACTIVE_RECON,
  PERSON_LOCATION_ALL_RECON,
  PRISONER_BALANCE_ACTIVE_RECON,
  PRISONER_BALANCE_ALL_RECON,
  PRISONER_CONTACT_RECON,
  PRISONER_RESTRICTION_RECON,
  PRISONER_TRANSACTIONS_RECON,
  PROPERTY_RECON,
  PURGE_ACTIVITY_DLQ,
  RELEASE_SCHEDULE_ACTIVE_RECON,
  RELEASE_SCHEDULE_ALL_RECON,
  SENTENCING_RECON,
  STAFF_RECON,
  SUSPENDED_ALLOCATION_RECON,
  TAP_ALL_PRISONERS_RECON,
  TAP_ACTIVE_PRISONERS_RECON,
  TRANSFER_SCHEDULER_ACTIVE_RECON,
  TRANSFER_SCHEDULER_ALL_RECON,
  VISIT_BALANCE_RECON,
}

@ConditionalOnProperty(name = ["batch.enabled"], havingValue = "true")
@Service
class BatchManager(
  @Value($$"${batch.type}") private val batchType: BatchType,
  @Value($$"${hmpps.sqs.queues.activity.dlq.name}") private val activitiesDlqName: String,
  private val activitiesReconService: ActivitiesReconService,
  private val adjudicationsReconService: AdjudicationsReconciliationService,
  private val agencyRegistersReconciliationService: AgencyRegistersReconciliationService,
  private val alertsReconciliationService: AlertsReconciliationService,
  private val appointmentsReconciliationService: AppointmentsReconciliationService,
  private val bedAssignmentReconciliationService: BedAssignmentReconciliationService,
  private val calculateReleaseDatesReconciliationService: CalculateReleaseDatesReconciliationService,
  private val caseNotesReconciliationService: CaseNotesReconciliationService,
  private val csraReconciliationService: CsraReconciliationService,
  private val contactPersonProfileDetailsReconService: ContactPersonProfileDetailsReconciliationService,
  private val contactPersonReconciliationService: ContactPersonReconciliationService,
  private val corePersonReconciliationService: CorePersonReconciliationService,
  private val courtSchedulerReconciliationService: CourtSchedulerReconciliationService,
  private val courtSentencingReconciliationService: CourtSentencingReconciliationService,
  private val csipReconciliationService: CSIPReconciliationService,
  private val hmppsQueueService: HmppsQueueService,
  private val incentivesReconciliationService: IncentivesReconciliationService,
  private val incidentsReconciliationService: IncidentsReconciliationService,
  private val legalStatusHistoryReconciliationService: LegalStatusHistoryReconciliationService,
  private val legalStatusReconciliationService: LegalStatusReconciliationService,
  private val locationsReconciliationService: LocationsReconciliationService,
  private val nonAssociationsReconciliationService: NonAssociationsReconciliationService,
  private val officialVisitsAllReconciliationService: OfficialVisitsAllReconciliationService,
  private val officialVisitsAllMissingFromNOMISReconciliationService: OfficialVisitsAllMissingFromNOMISReconciliationService,
  private val officialVisitsActiveScheduledReconciliationService: OfficialVisitsActiveScheduledReconciliationService,
  private val organisationReconciliationService: OrganisationsReconciliationService,
  private val personLocationReconciliationService: PersonLocationReconciliationService,
  private val prisonerBalanceReconciliationService: PrisonerBalanceReconciliationService,
  private val prisonerRestrictionsReconciliationService: PrisonerRestrictionsReconciliationService,
  private val prisonerTransactionsReconciliationService: PrisonerTransactionReconciliationService,
  private val propertyReconciliationService: PropertyReconciliationService,
  private val releaseScheduleReconciliationService: ReleaseScheduleReconciliationService,
  private val schedulesService: SchedulesService,
  private val staffReconciliationService: StaffReconciliationService,
  private val sentencingReconciliationService: SentencingReconciliationService,
  private val tapActivePrisonersReconciliationService: TapActivePrisonersReconciliationService,
  private val tapAllPrisonersReconciliationService: TapAllPrisonersReconciliationService,
  private val transferSchedulerReconciliationService: TransferScheduleReconciliationService,
  private val visitBalancesReconciliationService: VisitBalanceReconciliationService,
  private val visitSlotsReconciliationService: VisitSlotsReconciliationService,
) {

  @EventListener
  fun onApplicationEvent(event: ContextRefreshedEvent) = runBatchJob(batchType).also { event.closeApplication() }

  @WithSpan
  fun runBatchJob(@SpanAttribute batchType: BatchType) = runBlocking {
    when (batchType) {
      ADJUDICATION_RECON -> adjudicationsReconService.generateAdjudicationsReconciliationReport()
      AGENCY_RECON -> agencyRegistersReconciliationService.generateAgencyReconciliationReportBatch()
      PRISON_RECON -> agencyRegistersReconciliationService.generatePrisonReconciliationReportBatch()
      ALERT_RECON -> alertsReconciliationService.generateAlertsReconciliationReport()
      ALLOCATION_RECON -> activitiesReconService.allocationReconciliationReport()
      APPOINTMENT_RECON -> appointmentsReconciliationService.generateReconciliationReportBatch()
      APPOINTMENT_RECON_EXT -> appointmentsReconciliationService.generateReconciliationReportBatch(full = true)
      ATTENDANCE_RECON -> activitiesReconService.attendanceReconciliationReport(LocalDate.now().minusDays(1))
      BED_ASSIGNMENT_ACTIVE_RECON -> bedAssignmentReconciliationService.generateReconciliationReport(ACTIVE_PRISONERS)
      BED_ASSIGNMENT_FULL_RECON -> bedAssignmentReconciliationService.generateReconciliationReport(ALL_PRISONERS)
      CASE_NOTES_ACTIVE_RECON -> caseNotesReconciliationService.generateReconciliationReport(activeOnly = true)
      CASE_NOTES_FULL_RECON -> caseNotesReconciliationService.generateReconciliationReport(activeOnly = false)
      CRDS_ACTIVE_RECON -> calculateReleaseDatesReconciliationService.generateReport(ACTIVE_PRISONERS)
      CRDS_ALL_RECON -> calculateReleaseDatesReconciliationService.generateReport(ALL_PRISONERS)
      CSRA_ACTIVE_RECON -> csraReconciliationService.generateReconciliationReportBatch(activeOnly = true)
      CSRA_FULL_RECON -> csraReconciliationService.generateReconciliationReportBatch(activeOnly = false)
      CONTACT_PERSON_PROFILE_DETAILS_RECON -> contactPersonProfileDetailsReconService.reconciliationReport()
      CORE_PERSON_ACTIVE_RECON -> corePersonReconciliationService.generateReconciliationReport(activeOnly = true)
      CORE_PERSON_FULL_RECON -> corePersonReconciliationService.generateReconciliationReport(activeOnly = false)
      COURT_CASE_PRISONER_RECON -> courtSentencingReconciliationService.generateCourtCasePrisonerReconciliationReportBatch()
      COURT_CASE_ACTIVE_PRISONER_RECON -> courtSentencingReconciliationService.generateCourtCaseActivePrisonerReconciliationReportBatch()
      COURT_SCHEDULER_ACTIVE_RECON -> courtSchedulerReconciliationService.generateReport(ACTIVE_PRISONERS)
      COURT_SCHEDULER_ALL_RECON -> courtSchedulerReconciliationService.generateReport(ALL_PRISONERS)
      CSIP_RECON -> csipReconciliationService.generateCSIPReconciliationReport()
      DELETE_UNKNOWN_ACTIVITY_MAPPINGS -> schedulesService.deleteUnknownMappings()
      INCENTIVES_RECON -> incentivesReconciliationService.generateIncentiveReconciliationReport()
      INCIDENTS_RECON -> incidentsReconciliationService.incidentsReconciliation()
      LEGAL_STATUS_ACTIVE_RECON -> legalStatusReconciliationService.generateReport(ACTIVE_PRISONERS)
      LEGAL_STATUS_ALL_RECON -> legalStatusReconciliationService.generateReport(ALL_PRISONERS)
      LEGAL_STATUS_HISTORY_RECON -> legalStatusHistoryReconciliationService.generateReport()
      LOCATIONS_RECON -> locationsReconciliationService.generateReconciliationReport()
      NON_ASSOCIATIONS_RECON -> nonAssociationsReconciliationService.generateReconciliationReport()
      OFFICIAL_VISIT_ALL_RECON -> officialVisitsAllReconciliationService.generateAllVisitsReconciliationReportBatch()
      OFFICIAL_VISIT_ALL_MISSING_RECON -> officialVisitsAllMissingFromNOMISReconciliationService.generateAllVisitsReconciliationReportBatch()
      OFFICIAL_VISIT_ACTIVE_SCH_RECON -> officialVisitsActiveScheduledReconciliationService.generateReport()
      ORGANISATIONS_RECON -> organisationReconciliationService.generateOrganisationsReconciliationReport()
      PERSON_CONTACT_RECON -> contactPersonReconciliationService.generatePersonContactReconciliationReportBatch()
      PERSON_LOCATION_ACTIVE_RECON -> personLocationReconciliationService.generateReport(ACTIVE_PRISONERS)
      PERSON_LOCATION_ALL_RECON -> personLocationReconciliationService.generateReport(ALL_PRISONERS)
      PRISONER_BALANCE_ACTIVE_RECON -> prisonerBalanceReconciliationService.generateReconciliationReportBatch(activeOnly = true)
      PRISONER_BALANCE_ALL_RECON -> prisonerBalanceReconciliationService.generateReconciliationReportBatch(activeOnly = false)
      PRISONER_CONTACT_RECON -> contactPersonReconciliationService.generatePrisonerContactReconciliationReportBatch()
      PRISONER_RESTRICTION_RECON -> prisonerRestrictionsReconciliationService.generatePrisonerRestrictionsReconciliationReportBatch()
      PRISONER_TRANSACTIONS_RECON -> prisonerTransactionsReconciliationService.generateReconciliationReportBatch()
      PROPERTY_RECON -> propertyReconciliationService.generatePropertyReconciliationReportBatch()
      PURGE_ACTIVITY_DLQ -> purgeQueue(activitiesDlqName)
      RELEASE_SCHEDULE_ACTIVE_RECON -> releaseScheduleReconciliationService.generateReport(ACTIVE_PRISONERS)
      RELEASE_SCHEDULE_ALL_RECON -> releaseScheduleReconciliationService.generateReport(ALL_PRISONERS)
      SENTENCING_RECON -> sentencingReconciliationService.generateSentencingReconciliationReport()
      STAFF_RECON -> staffReconciliationService.generateReconciliationReportBatch()
      SUSPENDED_ALLOCATION_RECON -> activitiesReconService.suspendedAllocationReconciliationReport()
      TAP_ACTIVE_PRISONERS_RECON -> tapActivePrisonersReconciliationService.generateReport()
      TAP_ALL_PRISONERS_RECON -> tapAllPrisonersReconciliationService.generateReport()
      TRANSFER_SCHEDULER_ACTIVE_RECON -> transferSchedulerReconciliationService.generateReport(ACTIVE_PRISONERS)
      TRANSFER_SCHEDULER_ALL_RECON -> transferSchedulerReconciliationService.generateReport(ALL_PRISONERS)
      VISIT_BALANCE_RECON -> visitBalancesReconciliationService.generateReconciliationReport()
      VISIT_SLOTS_RECON -> visitSlotsReconciliationService.generateVisitSlotsReconciliationReportBatch()
    }
  }

  private fun ContextRefreshedEvent.closeApplication() = (this.applicationContext as ConfigurableApplicationContext).close()

  private suspend fun purgeQueue(queueName: String) = hmppsQueueService.findQueueToPurge(queueName)
    ?.let { request -> hmppsQueueService.purgeQueue(request) }
    ?: throw IllegalArgumentException("$queueName not found")
}
