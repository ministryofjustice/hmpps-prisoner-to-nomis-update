package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ACTIVE_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ALL_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.NomisMovementId
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationBookings.Type.BOOKING_ACTIVE_FLAG
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationBookings.Type.BOOKING_BEGIN_TIME
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationBookings.Type.BOOKING_END_TIME
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationBookings.Type.BOOKING_NUMBER
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationBookings.Type.BOOKING_STATUS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationIds.Type.BOOKING
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationIds.Type.MISSING_MAPPING_BOOKING
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationIds.Type.MISSING_MAPPING_MOVEMENT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationIds.Type.MOVEMENT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_COMMENT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_DIRECTION
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_FROM_LOCATION
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_REASON
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_TIME
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_TO_LOCATION
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationMovements.Type.MOVEMENT_TYPE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationStatus.Type.STATUS_ACTIVE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationStatus.Type.STATUS_IN_OUT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.MismatchedPrisonerLocationStatus.Type.STATUS_PRISON_CODE
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationDpsApiExtension.Companion.dpsPersonLocationServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationDpsApiMockServer.Companion.noBookingsStatus
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationDpsApiMockServer.Companion.reconciliationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationNomisApiMockServer.Companion.activeBooking
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.personlocation.PersonLocationNomisApiMockServer.Companion.offenderPersonLocationsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.PersonLocationBookingMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.PersonLocationMovementMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingIdsWithLast
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingPersonLocations
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.CodeDescription
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.MovementLocation
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationBooking
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationBooking.BookingStatus.CLOSED
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.DirectionCode
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.DirectionCode.IN
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.DirectionCode.OUT
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.MovementType
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.MovementType.REL
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.MovementType.TAP
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PersonLocationMovement.MovementType.TRN
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personlocation.model.Court
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personlocation.model.Prison
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personlocation.model.ReconciliationPrisonerStatus
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.personlocation.model.ReconciliationSeries
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.*

class PersonLocationReconciliationIntTest(
  @Autowired private val reconciliationService: PersonLocationReconciliationService,
  @Autowired private val nomisApi: PersonLocationNomisApiMockServer,
  @Autowired private val mappingApi: PersonLocationMappingApiMockServer,
) : IntegrationTestBase() {

  private val dpsApi = dpsPersonLocationServer
  private val prisonerApi = NomisApiExtension.nomisApi

  @DisplayName("Generate reconciliation report - all prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchAllPrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )

      stubEmptyResponses()
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-requested"),
        check { assertThat(it).containsEntry("TYPE", "ALL_PRISONERS") },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-report"),
        check {
          assertThat(it).containsEntry("TYPE", "ALL_PRISONERS")
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
          assertThat(it).containsEntry("pages-count", "1")
        },
        isNull(),
      )
    }

    @Test
    fun `will report failure to reconcile prisoner`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(offenderNo = "A0001TZ", status = INTERNAL_SERVER_ERROR)

      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-mismatch-error"),
        check {
          assertThat(it).containsEntry("offenderNo", "A0001TZ")
          assertThat(it).containsEntry("reason", "500 Internal Server Error from GET http://localhost:8082/movements/A0001TZ/person-locations")
        },
        isNull(),
      )
    }
  }

  @DisplayName("Generate reconciliation report - active prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchActivePrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      prisonerApi.stubGetAllLatestBookings(
        bookingId = 0,
        response = BookingIdsWithLast(
          lastBookingId = 12345,
          prisonerIds = listOf(PrisonerIds(12345L, generateOffenderNo(sequence = 1))),
        ),
      )

      stubEmptyResponses()
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-requested"),
        check { assertThat(it).containsEntry("TYPE", "ACTIVE_PRISONERS") },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-report"),
        check {
          assertThat(it).containsEntry("TYPE", "ACTIVE_PRISONERS")
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
          assertThat(it).containsEntry("pages-count", "1")
        },
        isNull(),
      )
    }

    @Test
    fun `will report failure to reconcile prisoner`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(offenderNo = "A0001TZ", status = INTERNAL_SERVER_ERROR)

      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-mismatch-error"),
        check {
          assertThat(it).containsEntry("offenderNo", "A0001TZ")
          assertThat(it).containsEntry("reason", "500 Internal Server Error from GET http://localhost:8082/movements/A0001TZ/person-locations")
        },
        isNull(),
      )
    }
  }

  @Nested
  inner class AdditionalEntities {

    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )

      stubEmptyResponses()
    }

    @Nested
    inner class AdditionalEntitiesInNomis {

      @BeforeEach
      fun `stub additional entities in NOMIS and run report`() = runTest {
        nomisApi.stubGetOffenderPersonLocations(
          offenderNo = "A0001TZ",
          response = offenderPersonLocationsResponse(),
        )
        dpsApi.stubReconciliation(
          personIdentifier = "A0001TZ",
          response = reconciliationResponse(series = emptyList()),
        )

        reconciliationService.generateReport(ALL_PRISONERS)
        awaitReportFinished()
      }

      @Test
      fun `should report extra NOMIS booking`() {
        verify(telemetryClient).trackEvent(
          eq("person-location-reconciliation-mismatch"),
          eq(
            mapOf(
              "offenderNo" to "A0001TZ",
              "type" to "BOOKING",
              "nomisCount" to "1",
              "dpsCount" to "0",
              "unexpected-nomis-ids" to "[12345]",
              "unexpected-dps-ids" to "[]",
            ),
          ),
          isNull(),
        )

        verifyReconciliationEndpointIds(
          type = BOOKING,
          nomisCount = 1,
          unexpectedNomisIds = "[12345]",
        )
      }

      @Test
      fun `should report extra NOMIS movements`() {
        verify(telemetryClient).trackEvent(
          eq("person-location-reconciliation-mismatch"),
          eq(
            mapOf(
              "offenderNo" to "A0001TZ",
              "type" to "MOVEMENT",
              "nomisCount" to "2",
              "dpsCount" to "0",
              "unexpected-nomis-ids" to "[12345_1, 12345_2]",
              "unexpected-dps-ids" to "[]",
            ),
          ),
          isNull(),
        )

        verifyReconciliationEndpointIds(
          type = MOVEMENT,
          nomisCount = 2,
          unexpectedNomisIds = "[12345_1, 12345_2]",
        )
      }
    }

    @Nested
    inner class AdditionalEntitiesInDps {
      private val dpsResponse = reconciliationResponse(status = noBookingsStatus)
      private val seriesId = dpsResponse.series[0].series.dpsId
      private val movementInId = dpsResponse.series[0].movements[0].dpsId
      private val movementOutId = dpsResponse.series[0].movements[1].dpsId

      @BeforeEach
      fun `stub additional entities in DPS and run report`() = runTest {
        dpsApi.stubReconciliation(
          personIdentifier = "A0001TZ",
          response = dpsResponse,
        )

        reconciliationService.generateReport(ALL_PRISONERS)
        awaitReportFinished()
      }

      @Test
      fun `should report extra DPS series`() {
        verify(telemetryClient).trackEvent(
          eq("person-location-reconciliation-mismatch"),
          eq(
            mapOf(
              "offenderNo" to "A0001TZ",
              "type" to "BOOKING",
              "nomisCount" to "0",
              "dpsCount" to "1",
              "unexpected-nomis-ids" to "[]",
              "unexpected-dps-ids" to "[$seriesId]",
            ),
          ),
          isNull(),
        )

        verifyReconciliationEndpointIds(
          type = BOOKING,
          dpsCount = 1,
          unexpectedDpsIds = "[$seriesId]",
        )
      }

      @Test
      fun `should report extra DPS movements`() {
        verify(telemetryClient).trackEvent(
          eq("person-location-reconciliation-mismatch"),
          eq(
            mapOf(
              "offenderNo" to "A0001TZ",
              "type" to "MOVEMENT",
              "nomisCount" to "0",
              "dpsCount" to "2",
              "unexpected-nomis-ids" to "[]",
              "unexpected-dps-ids" to "[$movementInId, $movementOutId]",
            ),
          ),
          isNull(),
        )

        verifyReconciliationEndpointIds(
          type = MOVEMENT,
          dpsCount = 2,
          unexpectedDpsIds = "[$movementInId, $movementOutId]",
        )
      }
    }
  }

  @Nested
  inner class MissingMappings {
    private val dpsResponse = reconciliationResponse()
    private val seriesId = dpsResponse.series[0].series.dpsId
    private val movementInId = dpsResponse.series[0].movements[0].dpsId
    private val movementOutId = dpsResponse.series[0].movements[1].dpsId

    @BeforeEach
    fun `stub entities in NOMIS and DPS but no mappings`() = runTest {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )

      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse,
      )
      mappingApi.stubGetPersonLocationMappings(response = emptyList())

      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()
    }

    @Test
    fun `should report missing booking mappings`() = runTest {
      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        eq(
          mapOf(
            "offenderNo" to "A0001TZ",
            "type" to "MISSING_MAPPING_BOOKING",
            "nomisCount" to "1",
            "dpsCount" to "1",
            "unexpected-nomis-ids" to "[12345]",
            "unexpected-dps-ids" to "[$seriesId]",
          ),
        ),
        isNull(),
      )

      verifyReconciliationEndpointIds(
        type = MISSING_MAPPING_BOOKING,
        nomisCount = 1,
        dpsCount = 1,
        unexpectedNomisIds = "[12345]",
        unexpectedDpsIds = "[$seriesId]",
      )
    }

    @Test
    fun `should report missing  movement mappings`() = runTest {
      verify(telemetryClient).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        eq(
          mapOf(
            "offenderNo" to "A0001TZ",
            "type" to "MISSING_MAPPING_MOVEMENT",
            "nomisCount" to "2",
            "dpsCount" to "2",
            "unexpected-nomis-ids" to "[12345_1, 12345_2]",
            "unexpected-dps-ids" to "[$movementInId, $movementOutId]",
          ),
        ),
        isNull(),
      )

      verifyReconciliationEndpointIds(
        type = MISSING_MAPPING_MOVEMENT,
        nomisCount = 2,
        dpsCount = 2,
        unexpectedNomisIds = "[12345_1, 12345_2]",
        unexpectedDpsIds = "[$movementInId, $movementOutId]",
      )
    }
  }

  @Nested
  inner class MovementProperties {
    private val dpsResponse = reconciliationResponse()
    private val seriesId = dpsResponse.series[0].series.dpsId!!
    private val movementInId = dpsResponse.series[0].movements[0].dpsId!!
    private val movementOutId = dpsResponse.series[0].movements[1].dpsId!!
    private val validTransferIn = offenderPersonLocationsResponse().bookings[0].movements[0]
    private val validCourtOut = offenderPersonLocationsResponse().bookings[0].movements[1]

    fun verifyTelemetry(
      nomisMovementId: String,
      dpsMovementId: UUID,
      type: MismatchedPrisonerLocationMovements.Type,
    ) = verify(telemetryClient).trackEvent(
      eq("person-location-reconciliation-mismatch"),
      eq(
        mapOf(
          "offenderNo" to "A0001TZ",
          "nomisMovementId" to nomisMovementId,
          "dpsMovementId" to "$dpsMovementId",
          "type" to type.name,
        ),
      ),
      isNull(),
    )

    @BeforeEach
    fun `stub matching entities in NOMIS and DPS`() = runTest {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )

      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse,
      )
      mappingApi.stubGetPersonLocationMappings(
        response = listOf(
          PersonLocationBookingMappingDto(
            bookingId = 12345L,
            dpsCustodialSeriesId = seriesId,
            movements = listOf(
              PersonLocationMovementMappingDto(
                nomisMovementSeq = 1,
                dpsExternalMovementId = movementInId,
              ),
              PersonLocationMovementMappingDto(
                nomisMovementSeq = 2,
                dpsExternalMovementId = movementOutId,
              ),
            ),
          ),
        ),
      )
    }

    @Test
    fun `should report nothing if no differences`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `movement type different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementType = REL),
            validCourtOut.copy(movementType = TAP),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_TYPE)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_TYPE)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TYPE,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "REL",
        dpsValue = "ADMISSION",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TYPE,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "TAP",
        dpsValue = "COURT_APPEARANCE",
      )
    }

    @Test
    fun `direction code different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(directionCode = OUT),
            validCourtOut.copy(directionCode = IN),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_DIRECTION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_DIRECTION)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_DIRECTION,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "OUT",
        dpsValue = "ARRIVAL",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_DIRECTION,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "IN",
        dpsValue = "DEPARTURE",
      )
    }

    @Test
    fun `movement time different`() = runTest {
      val now = LocalDateTime.now()
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementTime = now),
            validCourtOut.copy(movementTime = now),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_TIME)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_TIME)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TIME,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "$now",
        dpsValue = "2024-01-01T10:00",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TIME,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "$now",
        dpsValue = "2024-01-11T10:00",
      )
    }

    @Test
    fun `movement time with seconds zeroed in NOMIS should not be reported`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementTime = LocalDateTime.parse("2024-01-01T10:00:00")),
            validCourtOut.copy(movementTime = LocalDateTime.parse("2024-01-11T10:00:00")),
          ),
        ),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse.copy(
          series = listOf(
            dpsResponse.series[0].copy(
              movements = listOf(
                dpsResponse.series[0].movements[0].copy(occurredAt = LocalDateTime.parse("2024-01-01T10:00:42")),
                dpsResponse.series[0].movements[1].copy(occurredAt = LocalDateTime.parse("2024-01-11T10:00:17")),
              ),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `movement reason different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementReason = CodeDescription("WRONG", "Wrong")),
            validCourtOut.copy(movementReason = CodeDescription("WRONG", "Wrong")),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_REASON)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_REASON)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_REASON,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "WRONG",
        dpsValue = "INT",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_REASON,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "WRONG",
        dpsValue = "CRT",
      )
    }

    @Test
    fun `from location different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(from = MovementLocation(type = MovementLocation.Type.COURT, code = "WRONG", description = "Wrong")),
            validCourtOut.copy(from = MovementLocation(type = MovementLocation.Type.PRISON, code = "WRONG", description = "Wrong")),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_FROM_LOCATION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_FROM_LOCATION)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_FROM_LOCATION,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "Wrong",
        dpsValue = "Sheffield Crown Court",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_FROM_LOCATION,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "Wrong",
        dpsValue = "Brixton",
      )
    }

    @Test
    fun `to location different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(to = MovementLocation(type = MovementLocation.Type.PRISON, code = "WRONG", description = "Wrong")),
            validCourtOut.copy(to = MovementLocation(type = MovementLocation.Type.COURT, code = "WRONG", description = "Wrong")),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_TO_LOCATION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_TO_LOCATION)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TO_LOCATION,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "Wrong",
        dpsValue = "Brixton",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_TO_LOCATION,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "Wrong",
        dpsValue = "Leeds Crown Court",
      )
    }

    @ParameterizedTest
    @ValueSource(strings = ["UNKNWN", "UNKNCT"])
    fun `unknown NOMIS locations should match DPS UNKNOWN description`(unknownCode: String) = runTest {
      val unknownNomisLocation = MovementLocation(type = MovementLocation.Type.PRISON, code = unknownCode, description = "UNKNOWN LOCATION")
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(validTransferIn.copy(from = unknownNomisLocation, to = unknownNomisLocation), validCourtOut),
        ),
      )
      val dpsTransferIn = dpsResponse.series[0].movements[0].copy(
        from = Court(description = "UNKNOWN", locationType = "Court", code = unknownCode),
        to = Prison(description = "UNKNOWN", locationType = "Prison", code = unknownCode),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse.copy(series = listOf(dpsResponse.series[0].copy(movements = listOf(dpsTransferIn, dpsResponse.series[0].movements[1])))),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `inbound null NOMIS from location should match DPS Outside`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(movements = listOf(validTransferIn.copy(from = null), validCourtOut)),
      )
      stubDpsFromDescription(movementIndex = 0, description = "Outside")
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `inbound null NOMIS from location should not match other DPS descriptions`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(movements = listOf(validTransferIn.copy(from = null), validCourtOut)),
      )
      stubDpsFromDescription(movementIndex = 0, description = "Elsewhere")
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_FROM_LOCATION)
    }

    @Test
    fun `outbound null NOMIS from location should not match DPS Outside`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(movements = listOf(validTransferIn, validCourtOut.copy(from = null))),
      )
      stubDpsFromDescription(movementIndex = 1, description = "Outside")
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_2", movementOutId, MOVEMENT_FROM_LOCATION)
    }

    @Test
    fun `should not reconcile NOMIS TAP address of type OTHER`() = runTest {
      val otherAddress = MovementLocation(type = MovementLocation.Type.OTHER, description = "Changed address")
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementType = TAP, from = otherAddress),
            validCourtOut.copy(movementType = TAP, to = otherAddress),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        check { assertThat(it["type"]).isIn(MOVEMENT_FROM_LOCATION.name, MOVEMENT_TO_LOCATION.name) },
        isNull(),
      )
    }

    @Test
    fun `should still reconcile other TAP locations`() = runTest {
      val otherAddress = MovementLocation(type = MovementLocation.Type.OTHER, description = "Changed address")
      val prison = MovementLocation(type = MovementLocation.Type.PRISON, code = "WRONG", description = "Wrong")
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(movementType = TAP, to = otherAddress),
            validCourtOut.copy(movementType = TAP, from = otherAddress, to = prison),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_TO_LOCATION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_FROM_LOCATION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_TO_LOCATION)
    }

    @Test
    fun `should still reconcile OTHER address on non-TAP movements`() = runTest {
      val otherAddress = MovementLocation(type = MovementLocation.Type.OTHER, description = "Changed address")
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(validTransferIn.copy(from = otherAddress), validCourtOut.copy(to = otherAddress)),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_FROM_LOCATION)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_TO_LOCATION)
    }

    private fun stubDpsFromDescription(movementIndex: Int, description: String) {
      val movements = dpsResponse.series[0].movements.toMutableList()
      movements[movementIndex] = movements[movementIndex].copy(from = Court(description = description, locationType = "Court", code = "OUTSIDE"))
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse.copy(series = listOf(dpsResponse.series[0].copy(movements = movements))),
      )
    }

    @Test
    fun `comment different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          movements = listOf(
            validTransferIn.copy(commentText = "WRONG"),
            validCourtOut.copy(commentText = "WRONG"),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry("12345_1", movementInId, MOVEMENT_COMMENT)
      verifyTelemetry("12345_2", movementOutId, MOVEMENT_COMMENT)

      verifyReconciliationEndpointMovement(
        type = MOVEMENT_COMMENT,
        nomisMoveSeq = 1,
        dpsId = movementInId,
        nomisValue = "WRONG",
        dpsValue = "movement ADM notes",
      )
      verifyReconciliationEndpointMovement(
        type = MOVEMENT_COMMENT,
        nomisMoveSeq = 2,
        dpsId = movementOutId,
        nomisValue = "WRONG",
        dpsValue = "movement CRT notes",
      )
    }

    private fun verifyReconciliationEndpointMovement(
      offenderNo: String = "A0001TZ",
      type: MismatchedPrisonerLocationMovements.Type,
      nomisBookingId: Long = 12345,
      nomisMoveSeq: Int,
      dpsId: UUID,
      nomisValue: String,
      dpsValue: String,
    ) {
      verifyReconciliationEndpoint(
        MismatchedPrisonerLocationMovements(
          offenderNo = offenderNo,
          type = type,
          nomisMovementId = NomisMovementId(nomisBookingId, nomisMoveSeq),
          dpsMovementId = dpsId,
          nomisValue = nomisValue,
          dpsValue = dpsValue,
        ),
      )
    }
  }

  @Nested
  inner class BookingProperties {
    private val dpsResponse = reconciliationResponse()
    private val seriesId = dpsResponse.series[0].series.dpsId!!
    private val movementInId = dpsResponse.series[0].movements[0].dpsId!!
    private val movementOutId = dpsResponse.series[0].movements[1].dpsId!!

    private val validBooking = offenderPersonLocationsResponse().bookings[0].booking
    private val validTransferIn = offenderPersonLocationsResponse().bookings[0].movements[0]
    private val validCourtOut = offenderPersonLocationsResponse().bookings[0].movements[1]

    fun verifyTelemetry(
      type: MismatchedPrisonerLocationBookings.Type,
    ) = verify(telemetryClient).trackEvent(
      eq("person-location-reconciliation-mismatch"),
      eq(
        mapOf(
          "offenderNo" to "A0001TZ",
          "nomisBookingId" to "12345",
          "dpsSeriesId" to "$seriesId",
          "type" to type.name,
        ),
      ),
      isNull(),
    )

    @BeforeEach
    fun `stub matching entities in NOMIS and DPS`() = runTest {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )

      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse,
      )
      mappingApi.stubGetPersonLocationMappings(
        response = listOf(
          PersonLocationBookingMappingDto(
            bookingId = 12345L,
            dpsCustodialSeriesId = seriesId,
            movements = listOf(
              PersonLocationMovementMappingDto(
                nomisMovementSeq = 1,
                dpsExternalMovementId = movementInId,
              ),
              PersonLocationMovementMappingDto(
                nomisMovementSeq = 2,
                dpsExternalMovementId = movementOutId,
              ),
            ),
          ),
        ),
      )
    }

    @Test
    fun `should report nothing if no differences`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient, never()).trackEvent(
        eq("person-location-reconciliation-mismatch"),
        any(),
        isNull(),
      )
    }

    @Test
    fun `booking status different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          bookings = listOf(
            BookingPersonLocations(
              booking = validBooking.copy(bookingStatus = CLOSED),
              movements = listOf(validTransferIn, validCourtOut),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry(BOOKING_STATUS)

      verifyReconciliationEndpointBooking(
        type = BOOKING_STATUS,
        nomisValue = "CLOSED",
        dpsValue = "OPEN",
      )
    }

    @Test
    fun `active flag different`() = runTest {
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse.copy(status = dpsResponse.status.copy(expectedLegacyActive = "INACTIVE")),
      )
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          bookings = listOf(
            BookingPersonLocations(
              booking = validBooking.copy(activeBooking = false),
              movements = listOf(validTransferIn, validCourtOut),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry(BOOKING_ACTIVE_FLAG)

      verifyReconciliationEndpointBooking(
        type = BOOKING_ACTIVE_FLAG,
        nomisValue = "false",
        dpsValue = "true",
      )
    }

    @Test
    fun `booking number different`() = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          bookings = listOf(
            BookingPersonLocations(
              booking = validBooking.copy(bookingNumber = "WRONG"),
              movements = listOf(validTransferIn, validCourtOut),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry(BOOKING_NUMBER)

      verifyReconciliationEndpointBooking(
        type = BOOKING_NUMBER,
        nomisValue = "WRONG",
        dpsValue = "B12345",
      )
    }

    @Test
    fun `booking begin time different`() = runTest {
      val now = LocalDateTime.now()
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          bookings = listOf(
            BookingPersonLocations(
              booking = validBooking.copy(bookingBeginTime = now),
              movements = listOf(validTransferIn, validCourtOut),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry(BOOKING_BEGIN_TIME)

      verifyReconciliationEndpointBooking(
        type = BOOKING_BEGIN_TIME,
        nomisValue = "$now",
        dpsValue = "2024-01-01T10:00",
      )
    }

    @Test
    fun `booking end time different`() = runTest {
      val now = LocalDateTime.now()
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(
          bookings = listOf(
            BookingPersonLocations(
              booking = validBooking.copy(bookingEndTime = now),
              movements = listOf(validTransferIn, validCourtOut),
            ),
          ),
        ),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verifyTelemetry(BOOKING_END_TIME)

      verifyReconciliationEndpointBooking(
        type = BOOKING_END_TIME,
        nomisValue = "$now",
        dpsValue = "null",
      )
    }

    private fun verifyReconciliationEndpointBooking(
      offenderNo: String = "A0001TZ",
      type: MismatchedPrisonerLocationBookings.Type,
      nomisBookingId: Long = 12345,
      dpsSeriesId: UUID = seriesId,
      nomisValue: String,
      dpsValue: String,
    ) {
      verifyReconciliationEndpoint(
        MismatchedPrisonerLocationBookings(
          offenderNo = offenderNo,
          type = type,
          nomisBookingId = nomisBookingId,
          dpsSeriesId = dpsSeriesId,
          nomisValue = nomisValue,
          dpsValue = dpsValue,
        ),
      )
    }
  }

  @Nested
  inner class PrisonerStatus {
    private val dpsResponse = reconciliationResponse()

    // the default NOMIS booking's last movement is CRT OUT, so the status must be OUT to be consistent
    private val validDpsStatus = dpsResponse.status.copy(expectedLegacyInOut = "OUT")
    private val validBookingLocations = offenderPersonLocationsResponse().bookings[0].let { it.copy(booking = it.booking.copy(inOutStatus = "OUT")) }
    private val validBooking = validBookingLocations.booking

    fun verifyTelemetry(
      type: MismatchedPrisonerLocationStatus.Type,
      nomisBookingId: Long? = 12345,
      suspectedCorruption: String? = null,
      latestMovementDate: String? = "2024-01-11",
    ) = verify(telemetryClient).trackEvent(
      eq("person-location-reconciliation-mismatch"),
      eq(
        buildMap {
          put("offenderNo", "A0001TZ")
          put("type", type.name)
          put("nomisBookingId", "$nomisBookingId")
          put("latestMovementDate", "$latestMovementDate")
          suspectedCorruption?.let { put("suspectedCorruption", it) }
        },
      ),
      isNull(),
    )

    fun verifyNoStatusTelemetry() = verify(telemetryClient, never()).trackEvent(
      eq("person-location-reconciliation-mismatch"),
      check { assertThat(it["type"]).isIn(STATUS_ACTIVE.name, STATUS_IN_OUT.name, STATUS_PRISON_CODE.name) },
      isNull(),
    )

    fun stubAndRunReport(nomisBookings: List<BookingPersonLocations> = listOf(validBookingLocations), dpsStatus: ReconciliationPrisonerStatus = validDpsStatus, dpsSeries: List<ReconciliationSeries> = dpsResponse.series) = runTest {
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(bookings = nomisBookings),
      )
      dpsApi.stubReconciliation(
        personIdentifier = "A0001TZ",
        response = dpsResponse.copy(series = dpsSeries, status = dpsStatus),
      )
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()
    }

    @BeforeEach
    fun `stub prisoner and mappings`() {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )
      mappingApi.stubGetPersonLocationMappings(
        response = listOf(
          PersonLocationBookingMappingDto(
            bookingId = 12345L,
            dpsCustodialSeriesId = dpsResponse.series[0].series.dpsId!!,
            movements = dpsResponse.series[0].movements.mapIndexed { i, movement ->
              PersonLocationMovementMappingDto(nomisMovementSeq = i + 1, dpsExternalMovementId = movement.dpsId!!)
            },
          ),
        ),
      )
    }

    @Test
    fun `should report no status mismatches if matching`() {
      stubAndRunReport()

      verifyNoStatusTelemetry()
    }

    @Test
    fun `active different`() {
      stubAndRunReport(dpsStatus = validDpsStatus.copy(expectedLegacyActive = "INACTIVE"))

      verifyTelemetry(STATUS_ACTIVE)
      verifyReconciliationEndpointStatus(STATUS_ACTIVE, nomisValue = "ACTIVE", dpsValue = "INACTIVE")
    }

    @Test
    fun `in out different`() {
      stubAndRunReport(dpsStatus = validDpsStatus.copy(expectedLegacyInOut = "IN"))

      verifyTelemetry(STATUS_IN_OUT)
      verifyReconciliationEndpointStatus(STATUS_IN_OUT, nomisValue = "OUT", dpsValue = "IN")
    }

    @Test
    fun `prison code different`() {
      stubAndRunReport(dpsStatus = validDpsStatus.copy(prisonCode = "MDI"))

      verifyTelemetry(STATUS_PRISON_CODE)
      verifyReconciliationEndpointStatus(STATUS_PRISON_CODE, nomisValue = "BXI", dpsValue = "MDI")
    }

    @ParameterizedTest
    @ValueSource(strings = ["OUT", "TRN"])
    fun `should expect no DPS prison code when NOMIS prison is not a prison`(nomisPrison: String) {
      stubAndRunReport(
        nomisBookings = listOf(validBookingLocations.copy(booking = validBooking.copy(prison = nomisPrison))),
        dpsStatus = validDpsStatus.copy(prisonCode = null),
      )

      verifyNoStatusTelemetry()
    }

    @ParameterizedTest
    @ValueSource(strings = ["OUT", "TRN"])
    fun `should report DPS prison code when NOMIS prison is not a prison`(nomisPrison: String) {
      stubAndRunReport(
        nomisBookings = listOf(validBookingLocations.copy(booking = validBooking.copy(prison = nomisPrison))),
      )

      // the last movement CRT OUT is from BXI, so it conflicts with the NOMIS prison
      verifyTelemetry(STATUS_PRISON_CODE, suspectedCorruption = "STATUS_CONFLICTS_WITH_LAST_MOVEMENT")
    }

    @Test
    fun `should expect OUT status when NOMIS has no bookings`() {
      stubAndRunReport(nomisBookings = emptyList(), dpsStatus = noBookingsStatus, dpsSeries = emptyList())

      verifyNoStatusTelemetry()
    }

    @Test
    fun `should report DPS status when NOMIS has no bookings`() {
      stubAndRunReport(nomisBookings = emptyList(), dpsStatus = validDpsStatus.copy(expectedLegacyInOut = "IN"), dpsSeries = emptyList())

      verifyTelemetry(STATUS_ACTIVE, nomisBookingId = null, latestMovementDate = null)
      verifyTelemetry(STATUS_IN_OUT, nomisBookingId = null, latestMovementDate = null)
      verifyTelemetry(STATUS_PRISON_CODE, nomisBookingId = null, latestMovementDate = null)
      verifyReconciliationEndpointStatus(STATUS_ACTIVE, nomisValue = null, dpsValue = "ACTIVE", nomisBookingId = null, latestMovementDate = null)
    }

    @Test
    fun `should use the active booking rather than an older inactive booking`() {
      val oldBooking = validBooking.copy(bookingId = 1, activeBooking = false, latestBooking = false, prison = "OUT", inOutStatus = "OUT")
      stubAndRunReport(
        nomisBookings = listOf(
          BookingPersonLocations(booking = oldBooking, movements = emptyList()),
          BookingPersonLocations(booking = validBooking, movements = emptyList()),
        ),
      )

      verifyNoStatusTelemetry()
    }

    @Test
    fun `should use the latest booking when no booking is active`() {
      val oldBooking = validBooking.copy(bookingId = 1, activeBooking = false, latestBooking = false)
      val latestBooking = validBooking.copy(bookingId = 2, activeBooking = false, prison = "OUT", inOutStatus = "OUT")
      stubAndRunReport(
        nomisBookings = listOf(
          BookingPersonLocations(booking = oldBooking, movements = emptyList()),
          BookingPersonLocations(booking = latestBooking, movements = emptyList()),
        ),
        dpsStatus = validDpsStatus.copy(expectedLegacyActive = "ACTIVE", expectedLegacyInOut = "IN"),
      )

      verifyTelemetry(STATUS_ACTIVE, nomisBookingId = 2, latestMovementDate = null)
      verifyTelemetry(STATUS_IN_OUT, nomisBookingId = 2, latestMovementDate = null)
      verifyTelemetry(STATUS_PRISON_CODE, nomisBookingId = 2, latestMovementDate = null)
    }

    @Nested
    inner class InactiveTransferInNomis {
      private val inactiveTransfer = validBooking.copy(activeBooking = false, inOutStatus = "TRN", prison = "TRN")
      private val inactiveOutDpsStatus = validDpsStatus.copy(expectedLegacyActive = "INACTIVE", expectedLegacyInOut = "OUT", prisonCode = null)

      private fun stubAndRunReport(
        booking: PersonLocationBooking = inactiveTransfer,
        dpsStatus: ReconciliationPrisonerStatus = inactiveOutDpsStatus,
      ) = stubAndRunReport(
        nomisBookings = listOf(BookingPersonLocations(booking = booking, movements = emptyList())),
        dpsStatus = dpsStatus,
      )

      @Test
      fun `should not report in out mismatch if both inactive and NOMIS TRN and DPS OUT`() {
        stubAndRunReport()

        verifyNoStatusTelemetry()
      }

      @Test
      fun `should not report in out mismatch if both inactive and both TRN`() {
        stubAndRunReport(dpsStatus = inactiveOutDpsStatus.copy(expectedLegacyInOut = "TRN"))

        verifyNoStatusTelemetry()
      }

      @Test
      fun `should report in out mismatch if DPS is active`() {
        stubAndRunReport(dpsStatus = inactiveOutDpsStatus.copy(expectedLegacyActive = "ACTIVE"))

        verifyTelemetry(STATUS_ACTIVE, latestMovementDate = null)
        verifyTelemetry(STATUS_IN_OUT, latestMovementDate = null)
      }

      @Test
      fun `should report in out mismatch if NOMIS is active`() {
        stubAndRunReport(booking = inactiveTransfer.copy(activeBooking = true), dpsStatus = inactiveOutDpsStatus.copy(expectedLegacyActive = "ACTIVE"))

        verifyTelemetry(STATUS_IN_OUT, latestMovementDate = null)
      }

      @Test
      fun `should report in out mismatch if DPS is IN`() {
        stubAndRunReport(dpsStatus = inactiveOutDpsStatus.copy(expectedLegacyInOut = "IN"))

        verifyTelemetry(STATUS_IN_OUT, latestMovementDate = null)
      }
    }

    @Nested
    inner class SuspectedCorruptNomisData {
      private val admissionIn = validBookingLocations.movements[0]
      private val courtOut = validBookingLocations.movements[1]

      private fun lastMovement(type: MovementType, direction: DirectionCode, sequence: Int) = when (direction) {
        IN -> admissionIn
        OUT -> courtOut
      }.copy(movementType = type, sequence = sequence, movementTime = courtOut.movementTime.plusDays(1))

      private fun movementsEndingWith(type: MovementType, direction: DirectionCode) = when (direction) {
        IN -> listOf(admissionIn, courtOut, lastMovement(type, direction, sequence = 3))
        OUT -> listOf(admissionIn, lastMovement(type, direction, sequence = 2))
      }

      private fun stubAndRunReport(
        movements: List<PersonLocationMovement>,
        booking: PersonLocationBooking = validBooking,
        dpsStatus: ReconciliationPrisonerStatus = validDpsStatus.copy(expectedLegacyActive = if (booking.activeBooking) "INACTIVE" else "ACTIVE"),
      ) = stubAndRunReport(nomisBookings = listOf(BookingPersonLocations(booking = booking, movements = movements)), dpsStatus = dpsStatus)

      @ParameterizedTest
      @CsvSource(
        "ADM, IN, true, IN, BXI",
        "TAP, IN, true, IN, BXI",
        "CRT, IN, true, IN, BXI",
        "TRN, IN, true, IN, BXI",
        "TAP, OUT, true, OUT, BXI",
        "CRT, OUT, true, OUT, BXI",
        "TRN, OUT, true, TRN, TRN",
        "REL, OUT, false, OUT, OUT",
      )
      fun `should not report suspected corruption if status is consistent with the last movement`(type: MovementType, direction: DirectionCode, active: Boolean, inOutStatus: String, prison: String) {
        stubAndRunReport(
          movements = movementsEndingWith(type, direction),
          booking = validBooking.copy(activeBooking = active, inOutStatus = inOutStatus, prison = prison),
        )

        verifyTelemetry(STATUS_ACTIVE, latestMovementDate = "2024-01-12")
      }

      @ParameterizedTest
      @CsvSource(
        "CRT, OUT, true, IN, BXI",
        "TAP, OUT, true, OUT, MDI",
        "TRN, OUT, true, OUT, BXI",
        "REL, OUT, true, OUT, OUT",
        "ADM, IN, true, OUT, BXI",
        "ADM, IN, false, IN, BXI",
      )
      fun `should report suspected corruption if status conflicts with the last movement`(type: MovementType, direction: DirectionCode, active: Boolean, inOutStatus: String, prison: String) {
        stubAndRunReport(
          movements = movementsEndingWith(type, direction),
          booking = validBooking.copy(activeBooking = active, inOutStatus = inOutStatus, prison = prison),
        )

        verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "STATUS_CONFLICTS_WITH_LAST_MOVEMENT", latestMovementDate = "2024-01-12")
      }

      @Test
      fun `should return suspected corruption from the reconciliation endpoint`() {
        stubAndRunReport(movements = validBookingLocations.movements, booking = validBooking.copy(inOutStatus = "IN"))

        verifyReconciliationEndpointStatus(
          STATUS_ACTIVE,
          nomisValue = "ACTIVE",
          dpsValue = "INACTIVE",
          suspectedCorruption = "STATUS_CONFLICTS_WITH_LAST_MOVEMENT",
          latestMovementDate = LocalDate.parse("2024-01-11"),
        )
      }

      @Test
      fun `should report suspected corruption if movements are out of order`() {
        stubAndRunReport(movements = listOf(admissionIn, courtOut.copy(movementTime = admissionIn.movementTime.minusDays(1))))

        verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "MOVEMENTS_OUT_OF_ORDER", latestMovementDate = "2024-01-01")
      }

      @Test
      fun `should not report suspected corruption if movements have the same time`() {
        stubAndRunReport(movements = listOf(admissionIn, courtOut.copy(movementTime = admissionIn.movementTime)))

        verifyTelemetry(STATUS_ACTIVE, latestMovementDate = "2024-01-01")
      }

      @Test
      fun `should report suspected corruption if a movement is missing`() {
        stubAndRunReport(movements = listOf(admissionIn, courtOut.copy(sequence = 2, movementType = TAP), courtOut.copy(sequence = 3, movementTime = courtOut.movementTime.plusDays(1))))

        verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "MISSING_MOVEMENT", latestMovementDate = "2024-01-12")
      }

      @Test
      fun `should report all reasons for suspected corruption`() {
        stubAndRunReport(
          movements = listOf(admissionIn.copy(movementTime = courtOut.movementTime.plusDays(1)), courtOut, courtOut.copy(sequence = 3, movementTime = courtOut.movementTime.plusDays(2))),
          booking = validBooking.copy(inOutStatus = "IN"),
        )

        verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "STATUS_CONFLICTS_WITH_LAST_MOVEMENT,MOVEMENTS_OUT_OF_ORDER,MISSING_MOVEMENT", latestMovementDate = "2024-01-13")
      }

      @Nested
      inner class OtherBookings {
        private val oldBooking = validBooking.copy(bookingId = 1, activeBooking = false, latestBooking = false, prison = "TRN", inOutStatus = "TRN")
        private val oldAdmissionIn = admissionIn.copy(bookingId = 1, movementTime = admissionIn.movementTime.minusYears(1))

        private fun stubAndRunReport(oldBookingMovements: List<PersonLocationMovement>, latestBookingMovements: List<PersonLocationMovement> = validBookingLocations.movements) = stubAndRunReport(
          nomisBookings = listOf(
            BookingPersonLocations(booking = oldBooking, movements = oldBookingMovements),
            BookingPersonLocations(booking = validBooking, movements = latestBookingMovements),
          ),
          dpsStatus = validDpsStatus.copy(expectedLegacyActive = "INACTIVE"),
        )

        private fun oldTransferOut(movementTime: LocalDateTime) = courtOut.copy(bookingId = 1, movementType = TRN, movementTime = movementTime)

        @Test
        fun `should report suspected corruption if the latest movement is on another booking`() {
          stubAndRunReport(oldBookingMovements = listOf(oldAdmissionIn, oldTransferOut(movementTime = courtOut.movementTime.plusDays(1))))

          verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "LATEST_MOVEMENT_ON_OTHER_BOOKING", latestMovementDate = "2024-01-12")
        }

        @Test
        fun `should report suspected corruption if the booking has no movements but another booking does`() {
          stubAndRunReport(oldBookingMovements = listOf(oldAdmissionIn), latestBookingMovements = emptyList())

          verifyTelemetry(STATUS_ACTIVE, suspectedCorruption = "LATEST_MOVEMENT_ON_OTHER_BOOKING", latestMovementDate = "2023-01-01")
        }

        @Test
        fun `should not report suspected corruption if other bookings have earlier movements`() {
          stubAndRunReport(oldBookingMovements = listOf(oldAdmissionIn, oldTransferOut(movementTime = oldAdmissionIn.movementTime.plusDays(1))))

          verifyTelemetry(STATUS_ACTIVE)
        }

        @Test
        fun `should not report suspected corruption if another booking has a movement at the same time as the latest movement`() {
          stubAndRunReport(oldBookingMovements = listOf(oldAdmissionIn, oldTransferOut(movementTime = courtOut.movementTime)))

          verifyTelemetry(STATUS_ACTIVE)
        }
      }
    }

    private fun verifyReconciliationEndpointStatus(
      type: MismatchedPrisonerLocationStatus.Type,
      nomisValue: String?,
      dpsValue: String?,
      nomisBookingId: Long? = 12345,
      suspectedCorruption: String? = null,
      latestMovementDate: LocalDate? = LocalDate.parse("2024-01-11"),
    ) {
      verifyReconciliationEndpoint(
        MismatchedPrisonerLocationStatus(
          offenderNo = "A0001TZ",
          type = type,
          nomisBookingId = nomisBookingId,
          nomisValue = nomisValue,
          dpsValue = dpsValue,
          suspectedCorruption = suspectedCorruption,
          latestMovementDate = latestMovementDate,
        ),
      )
    }
  }

  @Nested
  inner class GhostPrison {
    private val validBookingLocations = offenderPersonLocationsResponse().bookings[0]
    private val validBooking = validBookingLocations.booking

    private fun runReport(nomisBookings: List<BookingPersonLocations>) = runTest {
      reset(telemetryClient)
      prisonerApi.stubGetAllPrisoners(offenderId = 0, pageSize = 100, prisoners = listOf(generateOffenderNo(sequence = 1)))
      nomisApi.stubGetOffenderPersonLocations(
        offenderNo = "A0001TZ",
        response = offenderPersonLocationsResponse(bookings = nomisBookings),
      )
      dpsApi.stubReconciliation(personIdentifier = "A0001TZ", response = reconciliationResponse(series = emptyList(), status = noBookingsStatus))
      mappingApi.stubGetPersonLocationMappings(response = emptyList())
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()
    }

    @Test
    fun `should ignore prisoner whose latest booking is in the ghost prison`() {
      runReport(listOf(validBookingLocations.copy(booking = validBooking.copy(prison = "ZZGHI"))))

      verify(telemetryClient, never()).trackEvent(eq("person-location-reconciliation-mismatch"), any(), isNull())
    }

    @Test
    fun `should reconcile prisoner who has left the ghost prison`() {
      val oldGhostBooking = validBooking.copy(bookingId = 1, activeBooking = false, latestBooking = false, prison = "ZZGHI")
      runReport(
        listOf(
          BookingPersonLocations(booking = oldGhostBooking, movements = emptyList()),
          validBookingLocations,
        ),
      )

      verify(telemetryClient, atLeastOnce()).trackEvent(eq("person-location-reconciliation-mismatch"), any(), isNull())
    }
  }

  @Nested
  inner class ReconciliationEndpoint {

    @Nested
    inner class Validation {
      @Test
      fun `should return error for unknown offender`() {
        webTestClient.get().uri("/external-movements/person-locations/UNKNOWN/reconciliation")
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().is5xxServerError
      }
    }

    @Nested
    inner class Security {
      @Test
      fun `access forbidden when no role`() {
        webTestClient.get().uri("/external-movements/person-locations/A0001TZ/reconciliation")
          .headers(setAuthorisation(roles = listOf()))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access forbidden with wrong role`() {
        webTestClient.get().uri("/external-movements/person-locations/A0001TZ/reconciliation")
          .headers(setAuthorisation(roles = listOf("ROLE_BANANAS")))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access unauthorised with no auth token`() {
        webTestClient.get().uri("/external-movements/person-locations/A0001TZ/reconciliation")
          .exchange()
          .expectStatus().isUnauthorized
      }
    }
  }

  private fun stubEmptyResponses() {
    nomisApi.stubGetOffenderPersonLocations(
      offenderNo = "A0001TZ",
      response = offenderPersonLocationsResponse(bookings = emptyList()),
    )

    dpsApi.stubReconciliation(
      personIdentifier = "A0001TZ",
      response = reconciliationResponse(series = emptyList(), status = noBookingsStatus),
    )

    mappingApi.stubGetPersonLocationMappings(response = emptyList())
  }

  private fun verifyReconciliationEndpointIds(
    offenderNo: String = "A0001TZ",
    type: MismatchedPrisonerLocationIds.Type,
    nomisCount: Int = 0,
    dpsCount: Int = 0,
    unexpectedNomisIds: String = "[]",
    unexpectedDpsIds: String = "[]",
  ) {
    verifyReconciliationEndpoint(
      MismatchedPrisonerLocationIds(
        offenderNo = offenderNo,
        type = type,
        nomisCount = nomisCount,
        dpsCount = dpsCount,
        unexpectedNomisIds = unexpectedNomisIds,
        unexpectedDpsIds = unexpectedDpsIds,
      ),
    )
  }

  private fun verifyReconciliationEndpoint(
    mismatch: MismatchedPrisonerLocations,
  ) {
    reset(telemetryClient)

    webTestClient.get()
      .uri("/external-movements/person-locations/${mismatch.offenderNo}/reconciliation")
      .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
      .exchange()
      .expectStatus().isOk()
      .expectBodyList(mismatch.javaClass)
      .returnResult().responseBody!!
      .apply {
        assertThat(this)
          .withFailMessage(
            """
            Expected mismatch does not match any actual response:
            $mismatch
            $this
            """.trimIndent(),
          )
          .usingRecursiveFieldByFieldElementComparator()
          .contains(mismatch)
      }

    verify(telemetryClient, never()).trackEvent(any(), any(), any())
  }

  private fun awaitReportFinished() {
    await untilAsserted { verify(telemetryClient).trackEvent(eq("person-location-reconciliation-report"), any(), isNull()) }
  }
}
