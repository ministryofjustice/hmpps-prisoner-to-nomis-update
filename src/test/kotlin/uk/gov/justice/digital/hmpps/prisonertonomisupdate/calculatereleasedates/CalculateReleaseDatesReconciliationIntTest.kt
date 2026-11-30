package uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.calculateReleaseDatesDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesDpsApiExtension.Companion.legacySentenceCalculationDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.calculatereleasedates.CalculateReleaseDatesNomisApiMockServer.Companion.offenderSentenceCalculationResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ACTIVE_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingIdsWithLast
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.nomisApi
import java.time.LocalDate

class CalculateReleaseDatesReconciliationIntTest(
  @Autowired private val reconciliationService: CalculateReleaseDatesReconciliationService,
  @Autowired private val nomisSentenceCalculationApi: CalculateReleaseDatesNomisApiMockServer,
) : IntegrationTestBase() {
  private val dpsApi = calculateReleaseDatesDpsApi
  private val offenderNo = "A1234KT"

  @BeforeEach
  fun resetTelemetry() {
    reset(telemetryClient)
  }

  @DisplayName("Check prisoner matches")
  @Nested
  inner class CheckPrisonersMatch {
    @Nested
    inner class WhenCalculationsMatch {
      @BeforeEach
      fun setUp() {
        nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations(
          offenderNo,
          listOf(offenderSentenceCalculationResponse(offenderNo, id = 1), offenderSentenceCalculationResponse(offenderNo, id = 2)),
        )
        dpsApi.stubGetLegacySentenceCalculations(
          offenderNo,
          listOf(legacySentenceCalculationDto(offenderNo, nomisCalculationId = 2), legacySentenceCalculationDto(offenderNo, nomisCalculationId = 1)),
        )
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
      }

      @Test
      fun `will not track mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo)

        verify(telemetryClient, never()).trackEvent(eq("calculate-release-dates-reconciliation-mismatch"), any(), anyOrNull())
      }
    }

    @Nested
    inner class WhenNoCalculationsExist {
      @BeforeEach
      fun setUp() {
        nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations(offenderNo, listOf())
        dpsApi.stubGetLegacySentenceCalculations(offenderNo, listOf())
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(offenderNo)).isEmpty()
      }
    }

    @Nested
    inner class WhenCalculationMissingFromDps {
      @BeforeEach
      fun setUp() {
        nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations(
          offenderNo,
          listOf(offenderSentenceCalculationResponse(offenderNo, id = 1), offenderSentenceCalculationResponse(offenderNo, id = 2)),
        )
        dpsApi.stubGetLegacySentenceCalculations(offenderNo, listOf(legacySentenceCalculationDto(offenderNo, nomisCalculationId = 1)))
      }

      @Test
      fun `will return the mismatch`() = runTest {
        val mismatches = reconciliationService.checkPrisonersMatch(offenderNo)

        assertThat(mismatches).hasSize(1)
        with(mismatches.first()) {
          assertThat(nomisCalculationId).isEqualTo(2)
          assertThat(reason).isEqualTo("calculation-missing-from-dps")
          assertThat(nomis).isEqualTo(offenderSentenceCalculationResponse(offenderNo, id = 2).toSentenceCalculation())
          assertThat(dps).isNull()
        }
      }

      @Test
      fun `will track mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo)

        verify(telemetryClient).trackEvent(
          eq("calculate-release-dates-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("offenderNo", offenderNo)
            assertThat(it).containsEntry("nomisCalculationId", "2")
            assertThat(it).containsEntry("reason", "calculation-missing-from-dps")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenCalculationMissingFromNomis {
      @BeforeEach
      fun setUp() {
        nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations(offenderNo, listOf())
        dpsApi.stubGetLegacySentenceCalculations(offenderNo, listOf(legacySentenceCalculationDto(offenderNo, nomisCalculationId = 3)))
      }

      @Test
      fun `will return the mismatch`() = runTest {
        val mismatches = reconciliationService.checkPrisonersMatch(offenderNo)

        assertThat(mismatches).hasSize(1)
        with(mismatches.first()) {
          assertThat(nomisCalculationId).isEqualTo(3)
          assertThat(reason).isEqualTo("calculation-missing-from-nomis")
          assertThat(nomis).isNull()
          assertThat(dps).isEqualTo(legacySentenceCalculationDto(offenderNo, nomisCalculationId = 3).toSentenceCalculation())
        }
      }

      @Test
      fun `will track mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo)

        verify(telemetryClient).trackEvent(
          eq("calculate-release-dates-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("nomisCalculationId", "3")
            assertThat(it).containsEntry("reason", "calculation-missing-from-nomis")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenCalculationDetailsDiffer {
      @BeforeEach
      fun setUp() {
        nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations(
          offenderNo,
          listOf(offenderSentenceCalculationResponse(offenderNo, id = 1).copy(crdOverridedDate = LocalDate.parse("2026-08-01"))),
        )
        dpsApi.stubGetLegacySentenceCalculations(
          offenderNo,
          listOf(legacySentenceCalculationDto(offenderNo, nomisCalculationId = 1).copy(sedCalculatedDate = LocalDate.parse("2027-04-01"))),
        )
      }

      @Test
      fun `will return the mismatch with the differences`() = runTest {
        val mismatches = reconciliationService.checkPrisonersMatch(offenderNo)

        assertThat(mismatches).hasSize(1)
        with(mismatches.first()) {
          assertThat(nomisCalculationId).isEqualTo(1)
          assertThat(reason).isEqualTo("calculation-different")
          assertThat(differences).containsExactly("crdOverriddenDate", "sedCalculatedDate")
          assertThat(nomis!!.crdOverriddenDate).isEqualTo(LocalDate.parse("2026-08-01"))
          assertThat(dps!!.sedCalculatedDate).isEqualTo(LocalDate.parse("2027-04-01"))
        }
      }

      @Test
      fun `will track mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo)

        verify(telemetryClient).trackEvent(
          eq("calculate-release-dates-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("nomisCalculationId", "1")
            assertThat(it).containsEntry("reason", "calculation-different")
            assertThat(it).containsEntry("differences", "crdOverriddenDate, sedCalculatedDate")
          },
          isNull(),
        )
      }

      @Test
      fun `will not track mismatch telemetry when suppressed`() = runTest {
        reconciliationService.checkPrisonersMatch(offenderNo, suppressTelemetry = true)

        verify(telemetryClient, never()).trackEvent(eq("calculate-release-dates-reconciliation-mismatch"), any(), anyOrNull())
      }
    }
  }

  @DisplayName("Generate reconciliation report - active prisoners")
  @Nested
  inner class GenerateReconciliationReportActivePrisoners {
    @BeforeEach
    fun setUp() {
      nomisApi.stubGetAllLatestBookings(
        bookingId = 0,
        response = BookingIdsWithLast(
          lastBookingId = 2,
          prisonerIds = listOf(PrisonerIds(1, "A0001TZ"), PrisonerIds(2, "A0002TZ")),
        ),
      )
      nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations("A0001TZ", listOf(offenderSentenceCalculationResponse("A0001TZ", id = 1)))
      dpsApi.stubGetLegacySentenceCalculations("A0001TZ", listOf(legacySentenceCalculationDto("A0001TZ", nomisCalculationId = 1)))
      nomisSentenceCalculationApi.stubGetOffenderSentenceCalculations("A0002TZ", listOf(offenderSentenceCalculationResponse("A0002TZ", id = 2)))
      dpsApi.stubGetLegacySentenceCalculations("A0002TZ", listOf())
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("calculate-release-dates-reconciliation-requested"),
        check { assertThat(it).containsEntry("TYPE", "ACTIVE_PRISONERS") },
        isNull(),
      )
    }

    @Test
    fun `will output mismatch telemetry`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("calculate-release-dates-reconciliation-mismatch"),
        check {
          assertThat(it).containsEntry("offenderNo", "A0002TZ")
          assertThat(it).containsEntry("nomisCalculationId", "2")
          assertThat(it).containsEntry("reason", "calculation-missing-from-dps")
        },
        isNull(),
      )
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("calculate-release-dates-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "2")
          assertThat(it).containsEntry("mismatch-count", "1")
        },
        isNull(),
      )
    }
  }

  private fun awaitReportFinished() {
    await untilAsserted { verify(telemetryClient).trackEvent(eq("calculate-release-dates-reconciliation-report"), any(), isNull()) }
  }
}
