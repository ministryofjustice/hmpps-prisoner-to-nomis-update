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
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.legalStatusDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.generateOffenderNo
import java.time.LocalDateTime
import java.util.UUID
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.imprisonmentStatusResponse as nomisImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.model.ImprisonmentStatusResponse as DpsImprisonmentStatus
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.ImprisonmentStatusResponse as NomisImprisonmentStatus

class LegalStatusHistoryReconciliationIntTest(
  @Autowired private val reconciliationService: LegalStatusHistoryReconciliationService,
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
    }

    @Nested
    inner class WhenHistoriesMatch {
      @BeforeEach
      fun setUp() {
        stubHistories(nomis = listOf(nomisStatus(day = 1), nomisStatus(day = 2)), dps = listOf(dpsStatus(day = 1), dpsStatus(day = 2)))
      }

      @Test
      fun `will output report requested telemetry`() = runTest {
        reconciliationService.generateReport()

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-requested"),
          check {
            assertThat(it["TYPE"]).isEqualTo("ALL_PRISONERS")
          },
          isNull(),
        )

        awaitReportFinished()
      }

      @Test
      fun `will output report`() = runTest {
        reconciliationService.generateReport()
        awaitReportFinished()

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-report"),
          check {
            assertThat(it).containsEntry("prisoners-count", "1")
            assertThat(it).containsEntry("mismatch-count", "0")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenHistoriesDiffer {
      @BeforeEach
      fun setUp() {
        stubHistories(nomis = listOf(nomisStatus(day = 1)), dps = listOf(dpsStatus(day = 1), dpsStatus(day = 2)))
      }

      @Test
      fun `will output mismatch telemetry`() = runTest {
        reconciliationService.generateReport()
        awaitReportFinished()

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
            assertThat(it).containsEntry("reason", "imprisonment-status-count-different")
            assertThat(it).containsEntry("nomisCount", "1")
            assertThat(it).containsEntry("dpsCount", "2")
          },
          isNull(),
        )
      }

      @Test
      fun `will include prisoner in report`() = runTest {
        reconciliationService.generateReport()
        awaitReportFinished()

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-report"),
          check {
            assertThat(it).containsEntry("mismatch-count", "1")
            assertThat(it).containsEntry("offenderNos", OFFENDER_NO)
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenPrisonerFailsToReconcile {
      @BeforeEach
      fun setUp() {
        nomisApi.stubGetImprisonmentStatuses(OFFENDER_NO, INTERNAL_SERVER_ERROR)
        legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, listOf(dpsStatus(day = 1)))
      }

      @Test
      fun `will report failure to reconcile prisoner`() = runTest {
        reconciliationService.generateReport()
        awaitReportFinished()

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-mismatch-error"),
          check {
            assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
          },
          isNull(),
        )
      }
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
    inner class WhenHistoriesMatch {
      @BeforeEach
      fun setUp() {
        stubHistories(
          nomis = listOf(nomisStatus(day = 1, statusCode = "RECEP_REM", comment = "Remanded", prisonId = "LEI"), nomisStatus(day = 2)),
          dps = listOf(dpsStatus(day = 1, status = "RECEP_REM", comment = "Remanded", prisonId = "LEI"), dpsStatus(day = 2)),
        )
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(OFFENDER_NO)).isEmpty()
      }

      @Test
      fun `will not output mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        verify(telemetryClient, never()).trackEvent(eq("legal-status-history-reconciliation-mismatch"), any(), isNull())
      }
    }

    @Nested
    inner class WhenNeitherHasHistory {
      @BeforeEach
      fun setUp() {
        stubHistories(nomis = emptyList(), dps = emptyList())
      }

      @Test
      fun `will return no mismatches`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(OFFENDER_NO)).isEmpty()
      }
    }

    @Nested
    inner class WhenHistoriesReturnedInDifferentOrder {
      @BeforeEach
      fun setUp() {
        stubHistories(
          nomis = listOf(nomisStatus(day = 2, statusCode = "SENT"), nomisStatus(day = 1, statusCode = "RECEP_REM")),
          dps = listOf(dpsStatus(day = 1, status = "RECEP_REM"), dpsStatus(day = 2, status = "SENT")),
        )
      }

      @Test
      fun `will match records ordered by creation time`() = runTest {
        assertThat(reconciliationService.checkPrisonersMatch(OFFENDER_NO)).isEmpty()
      }
    }

    @Nested
    inner class WhenCountsDiffer {
      @BeforeEach
      fun setUp() {
        stubHistories(
          nomis = listOf(nomisStatus(day = 1, statusCode = "REM"), nomisStatus(day = 2), nomisStatus(day = 3)),
          dps = listOf(dpsStatus(day = 1), dpsStatus(day = 2)),
        )
      }

      @Test
      fun `will return a single count mismatch without comparing records`() = runTest {
        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-count-different")
        assertThat(mismatch.nomisCount).isEqualTo(3)
        assertThat(mismatch.dpsCount).isEqualTo(2)
        assertThat(mismatch.index).isNull()
        assertThat(mismatch.differences).isEmpty()
      }

      @Test
      fun `will output mismatch telemetry`() = runTest {
        reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
            assertThat(it).containsEntry("reason", "imprisonment-status-count-different")
            assertThat(it).containsEntry("nomisCount", "3")
            assertThat(it).containsEntry("dpsCount", "2")
            assertThat(it).doesNotContainKeys("index", "differences")
          },
          isNull(),
        )
      }
    }

    @Nested
    inner class WhenMissingFromOneSystem {
      @Test
      fun `will return a count mismatch when DPS has no history`() = runTest {
        stubHistories(nomis = listOf(nomisStatus(day = 1)), dps = emptyList())

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-count-different")
        assertThat(mismatch.nomisCount).isEqualTo(1)
        assertThat(mismatch.dpsCount).isEqualTo(0)
      }

      @Test
      fun `will return a count mismatch when NOMIS has no history`() = runTest {
        stubHistories(nomis = emptyList(), dps = listOf(dpsStatus(day = 1)))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-count-different")
        assertThat(mismatch.nomisCount).isEqualTo(0)
        assertThat(mismatch.dpsCount).isEqualTo(1)
      }
    }

    @Nested
    inner class WhenRecordsDiffer {
      @Test
      fun `will report a different status`() = runTest {
        stubHistories(nomis = listOf(nomisStatus(day = 1, statusCode = "REM")), dps = listOf(dpsStatus(day = 1, status = "SENT")))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.reason).isEqualTo("imprisonment-status-different")
        assertThat(mismatch.differences).containsExactly("status")
      }

      @Test
      fun `will report a different comment`() = runTest {
        stubHistories(nomis = listOf(nomisStatus(day = 1, comment = "NOMIS comment")), dps = listOf(dpsStatus(day = 1, comment = null)))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.differences).containsExactly("comment")
      }

      @Test
      fun `will report a different prison`() = runTest {
        stubHistories(nomis = listOf(nomisStatus(day = 1, prisonId = "LEI")), dps = listOf(dpsStatus(day = 1, prisonId = "MDI")))

        val mismatch = reconciliationService.checkPrisonersMatch(OFFENDER_NO).single()

        assertThat(mismatch.differences).containsExactly("prisonId")
      }

      @Test
      fun `will report each differing record with its position`() = runTest {
        stubHistories(
          nomis = listOf(
            nomisStatus(day = 1, statusCode = "REM", comment = "NOMIS comment", prisonId = "LEI"),
            nomisStatus(day = 2),
            nomisStatus(day = 3, statusCode = "REM"),
          ),
          dps = listOf(
            dpsStatus(day = 1, status = "SENT", comment = "DPS comment", prisonId = "MDI"),
            dpsStatus(day = 2),
            dpsStatus(day = 3, status = "SENT"),
          ),
        )

        val mismatches = reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        assertThat(mismatches).hasSize(2)
        with(mismatches[0]) {
          assertThat(index).isEqualTo(0)
          assertThat(differences).containsExactly("comment", "prisonId", "status")
          assertThat(nomis).isEqualTo(ImprisonmentStatusDetails(status = "REM", comment = "NOMIS comment", prisonId = "LEI"))
          assertThat(dps).isEqualTo(ImprisonmentStatusDetails(status = "SENT", comment = "DPS comment", prisonId = "MDI"))
        }
        with(mismatches[1]) {
          assertThat(index).isEqualTo(2)
          assertThat(differences).containsExactly("status")
        }
      }

      @Test
      fun `will output mismatch telemetry for each differing record`() = runTest {
        stubHistories(
          nomis = listOf(nomisStatus(day = 1), nomisStatus(day = 2, statusCode = "REM")),
          dps = listOf(dpsStatus(day = 1), dpsStatus(day = 2, status = "SENT")),
        )

        reconciliationService.checkPrisonersMatch(OFFENDER_NO)

        verify(telemetryClient).trackEvent(
          eq("legal-status-history-reconciliation-mismatch"),
          check {
            assertThat(it).containsEntry("offenderNo", OFFENDER_NO)
            assertThat(it).containsEntry("reason", "imprisonment-status-different")
            assertThat(it).containsEntry("nomisCount", "2")
            assertThat(it).containsEntry("dpsCount", "2")
            assertThat(it).containsEntry("index", "1")
            assertThat(it).containsEntry("differences", "status")
          },
          isNull(),
        )
      }
    }
  }

  @DisplayName("GET /legal-status/{offenderNo}/history/reconciliation")
  @Nested
  inner class SinglePrisonerReconciliation {
    private val url = "/legal-status/$OFFENDER_NO/history/reconciliation"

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
      @BeforeEach
      fun setUp() {
        reset(telemetryClient)
      }

      @Test
      fun `will return no mismatches`() {
        stubHistories(nomis = listOf(nomisStatus(day = 1)), dps = listOf(dpsStatus(day = 1)))

        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(0)
      }

      @Test
      fun `will return mismatches without telemetry`() {
        stubHistories(nomis = listOf(nomisStatus(day = 1, statusCode = "REM")), dps = listOf(dpsStatus(day = 1, status = "SENT")))

        webTestClient.get().uri(url)
          .headers(setAuthorisation(roles = listOf("PRISONER_TO_NOMIS__UPDATE__RW")))
          .exchange()
          .expectStatus().isOk
          .expectBody()
          .jsonPath("$.length()").isEqualTo(1)
          .jsonPath("$[0].offenderNo").isEqualTo(OFFENDER_NO)
          .jsonPath("$[0].reason").isEqualTo("imprisonment-status-different")
          .jsonPath("$[0].index").isEqualTo(0)
          .jsonPath("$[0].differences[0]").isEqualTo("status")
          .jsonPath("$[0].nomis.status").isEqualTo("REM")
          .jsonPath("$[0].dps.status").isEqualTo("SENT")

        verify(telemetryClient, never()).trackEvent(eq("legal-status-history-reconciliation-mismatch"), any(), isNull())
      }
    }
  }

  private fun stubHistories(nomis: List<NomisImprisonmentStatus>, dps: List<DpsImprisonmentStatus>) {
    nomisApi.stubGetImprisonmentStatuses(OFFENDER_NO, nomis)
    legalStatusDpsApi.stubGetImprisonmentStatuses(OFFENDER_NO, dps)
  }

  private fun nomisStatus(day: Int, statusCode: String = "SENT", comment: String? = null, prisonId: String = "MDI") = nomisImprisonmentStatusResponse(
    offenderNo = OFFENDER_NO,
    sequence = day.toLong(),
    statusCode = statusCode,
    comment = comment,
    prisonId = prisonId,
    createdAt = createdAt(day),
  )

  private fun dpsStatus(day: Int, status: String = "SENT", comment: String? = null, prisonId: String = "MDI") = LegalStatusDpsApiExtension.imprisonmentStatusResponse(
    id = UUID.randomUUID(),
    prisonNumber = OFFENDER_NO,
    status = status,
    comment = comment,
    prisonId = prisonId,
    createdAt = createdAt(day),
  )

  private fun createdAt(day: Int) = LocalDateTime.parse("2026-01-01T10:00:00").plusDays(day.toLong())

  private fun awaitReportFinished() {
    await untilAsserted { verify(telemetryClient).trackEvent(eq("legal-status-history-reconciliation-report"), any(), isNull()) }
  }

  private companion object {
    const val OFFENDER_NO = "A0001TZ"
  }
}
