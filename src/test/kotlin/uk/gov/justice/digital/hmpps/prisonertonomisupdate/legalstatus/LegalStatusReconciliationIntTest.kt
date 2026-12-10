package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.never
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR
import org.springframework.http.HttpStatus.NOT_FOUND
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ACTIVE_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.helpers.PrisonerSelection.ALL_PRISONERS
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.legalStatusDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.BookingIdsWithLast
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.PrisonerIds
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.imprisonmentStatusResponse as nomisImprisonmentStatus

class LegalStatusReconciliationIntTest(
  @Autowired private val reconciliationService: LegalStatusReconciliationService,
  @Autowired private val nomisApi: LegalStatusNomisApiMockServer,
) : IntegrationTestBase() {

  private val nomisPrisonerApi = NomisApiExtension.nomisApi

  @DisplayName("Generate reconciliation report - all prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchAllPrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      nomisPrisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )
      stubMatchingStatuses(OFFENDER_NO)
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-requested"),
        check {
          assertThat(it["TYPE"]).isEqualTo("ALL_PRISONERS")
        },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
        },
        isNull(),
      )
    }
  }

  @DisplayName("Generate reconciliation report - mismatches and failures")
  @Nested
  inner class GenerateReconciliationReportMismatches {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      nomisPrisonerApi.stubGetAllPrisoners(
        offenderId = 0,
        pageSize = 100,
        prisoners = listOf(generateOffenderNo(sequence = 1)),
      )
    }

    @Test
    fun `will output mismatch telemetry and include prisoner in report`() = runTest {
      nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, statusCode = "REM"))
      legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO)

      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-mismatch"),
        check {
          assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
          assertThat(it).containsEntry("reason", "imprisonment-status-different")
          assertThat(it).containsEntry("differences", "status")
        },
        isNull(),
      )
      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-report"),
        check {
          assertThat(it).containsEntry("mismatch-count", "1")
          assertThat(it).containsEntry("offenderNos", OFFENDER_NO)
        },
        isNull(),
      )
    }

    @Test
    fun `will report failure to reconcile prisoner`() = runTest {
      nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, INTERNAL_SERVER_ERROR)
      legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO)

      reconciliationService.generateReport(ALL_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-mismatch-error"),
        check {
          assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
        },
        isNull(),
      )
    }
  }

  @DisplayName("Check prisoner matches")
  @Nested
  inner class CheckPrisonerMatches {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
    }

    @Nested
    inner class WhenBothMatch {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, comment = "Remanded", prisonId = "LEI"))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus(comment = "Remanded", prisonId = "LEI")))
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(OFFENDER_NO)).isEmpty()
      }

      @Test
      fun `will not output mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        verify(telemetryClient, never()).trackEvent(eq("legal-status-reconciliation-mismatch"), any(), isNull())
      }
    }

    @Nested
    inner class WhenNeitherHasStatus {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, NOT_FOUND)
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, emptyList())
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(OFFENDER_NO)).isEmpty()
      }
    }

    @Nested
    inner class WhenMissingFromNomis {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, NOT_FOUND)
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus()))
      }

      @Test
      fun `will return a missing from NOMIS mismatch`() = runTest {
        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-missing-from-nomis")
        assertThat(mismatch.nomis).isNull()
        assertThat(mismatch.dps).isEqualTo(ImprisonmentStatusDetails(status = "SENT", comment = null, prisonId = "MDI"))
      }

      @Test
      fun `will output mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        verify(telemetryClient).trackEvent(
          eq("legal-status-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
            assertThat(it).containsEntry("reason", "imprisonment-status-missing-from-nomis")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenMissingFromDps {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, emptyList())
      }

      @Test
      fun `will return a missing from DPS mismatch`() = runTest {
        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-missing-from-dps")
        assertThat(mismatch.nomis).isEqualTo(ImprisonmentStatusDetails(status = "SENT", comment = null, prisonId = "MDI"))
        assertThat(mismatch.dps).isNull()
      }
    }

    @Nested
    inner class WhenFieldsDiffer {
      @Test
      fun `will report a different status`() = runTest {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, statusCode = "REM"))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus(status = "SENT")))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-different")
        assertThat(mismatch.differences).containsExactly("status")
      }

      @Test
      fun `will report a different comment`() = runTest {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, comment = "NOMIS comment"))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus(comment = null)))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-different")
        assertThat(mismatch.differences).containsExactly("comment")
      }

      @Test
      fun `will report a different prison`() = runTest {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, prisonId = "LEI"))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus(prisonId = "MDI")))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-different")
        assertThat(mismatch.differences).containsExactly("prisonId")
      }

      @Test
      fun `will report all differences`() = runTest {
        nomisApi.stubGetLatestImprisonmentStatus(OFFENDER_NO, nomisImprisonmentStatus(offenderNo = OFFENDER_NO, statusCode = "REM", comment = "NOMIS comment", prisonId = "LEI"))
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsImprisonmentStatus(status = "SENT", comment = "DPS comment", prisonId = "MDI")))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.differences).containsExactly("comment", "prisonId", "status")
        assertThat(mismatch.nomis).isEqualTo(ImprisonmentStatusDetails(status = "REM", comment = "NOMIS comment", prisonId = "LEI"))
        assertThat(mismatch.dps).isEqualTo(ImprisonmentStatusDetails(status = "SENT", comment = "DPS comment", prisonId = "MDI"))
      }
    }
  }

  @DisplayName("Generate reconciliation report - active prisoners")
  @Nested
  inner class GenerateReconciliationReportBatchActivePrisoners {
    @BeforeEach
    fun setUp() {
      reset(telemetryClient)
      nomisPrisonerApi.stubGetAllLatestBookings(
        bookingId = 0,
        response = BookingIdsWithLast(
          lastBookingId = 12345,
          prisonerIds = listOf(PrisonerIds(12345L, generateOffenderNo(sequence = 1))),
        ),
      )
      stubMatchingStatuses(OFFENDER_NO)
    }

    @Test
    fun `will output report requested telemetry`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-requested"),
        check {
          assertThat(it["TYPE"]).isEqualTo("ACTIVE_PRISONERS")
        },
        isNull(),
      )

      awaitReportFinished()
    }

    @Test
    fun `will output report`() = runTest {
      reconciliationService.generateReport(ACTIVE_PRISONERS)
      awaitReportFinished()

      verify(telemetryClient).trackEvent(
        eq("legal-status-reconciliation-report"),
        check {
          assertThat(it).containsEntry("prisoners-count", "1")
          assertThat(it).containsEntry("mismatch-count", "0")
        },
        isNull(),
      )
    }
  }

  @DisplayName("GET /legal-status/{offenderNo}/reconciliation")
  @Nested
  inner class SinglePrisonerReconciliation {
    private val url = "/legal-status/A1234BC/reconciliation"

    @Nested
    inner class Security {
      @Test
      fun `access unauthorised with no auth token`() {
        webTestClient.get().uri(url)
          .exchange()
          .expectStatus().isUnauthorized
      }

      @Test
      fun `access forbidden when no role`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf()))
          .exchange()
          .expectStatus().isForbidden
      }

      @Test
      fun `access forbidden with wrong role`() {
        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("ROLE_BANANAS")))
          .exchange()
          .expectStatus().isForbidden
      }
    }

    @Nested
    inner class HappyPath {
      @Test
      fun `will return mismatches without telemetry`() {
        reset(telemetryClient)
        nomisApi.stubGetLatestImprisonmentStatus("A1234BC", nomisImprisonmentStatus(offenderNo = "A1234BC", statusCode = "REM"))
        legalStatusDpsApi.stubGetImprisonmentStatuses("A1234BC", listOf(dpsImprisonmentStatus(prisonNumber = "A1234BC")))

        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(1)
          .jsonPath("$[0].offenderNo").isEqualTo("A1234BC")
          .jsonPath("$[0].reason").isEqualTo("imprisonment-status-different")
          .jsonPath("$[0].differences[0]").isEqualTo("status")
          .jsonPath("$[0].nomis.status").isEqualTo("REM")
          .jsonPath("$[0].dps.status").isEqualTo("SENT")

        verify(telemetryClient, never()).trackEvent(eq("legal-status-reconciliation-mismatch"), any(), isNull())
      }

      @Test
      fun `will return no mismatches`() {
        stubMatchingStatuses("A1234BC")

        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(0)
      }
    }
  }

  private fun stubMatchingStatuses(offenderNo: String) {
    nomisApi.stubGetLatestImprisonmentStatus(offenderNo, nomisImprisonmentStatus(offenderNo = offenderNo))
    legalStatusDpsApi.stubGetImprisonmentStatuses(offenderNo, listOf(dpsImprisonmentStatus(prisonNumber = offenderNo)))
  }

  private fun dpsImprisonmentStatus(
    prisonNumber: String = OFFENDER_NO,
    status: String = "SENT",
    comment: String? = null,
    prisonId: String = "MDI",
  ) = LegalStatusDpsApiExtension.imprisonmentStatusResponse(prisonNumber = prisonNumber, status = status, comment = comment, prisonId = prisonId)

  private fun awaitReportFinished() {
    await untilAsserted { verify(telemetryClient).trackEvent(eq("legal-status-reconciliation-report"), any(), isNull()) }
  }

  private companion object {
    const val OFFENDER_NO = "A0001TZ"
  }
}
