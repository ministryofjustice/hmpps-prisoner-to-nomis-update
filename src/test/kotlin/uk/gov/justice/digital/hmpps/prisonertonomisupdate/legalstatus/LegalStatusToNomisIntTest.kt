package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.github.tomakehurst.wiremock.client.WireMock.anyUrl
import com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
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
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.countAllMessagesOnDLQQueue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.imprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusDpsApiExtension.Companion.legalStatusDpsApi
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusMappingApiMockServer.Companion.imprisonmentStatusMapping
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus.LegalStatusNomisApiMockServer.Companion.createImprisonmentStatusResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.jsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.withRequestBodyJsonPath
import java.util.UUID

class LegalStatusToNomisIntTest : SqsIntegrationTestBase() {
  @Autowired
  private lateinit var nomisApi: LegalStatusNomisApiMockServer

  @Autowired
  private lateinit var mappingApi: LegalStatusMappingApiMockServer

  private val dpsImprisonmentStatusId: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b")
  private val offenderNo = "A1234BC"
  private val bookingId = 54321L
  private val sequence = 3L

  @Nested
  @DisplayName("imprisonment-status.created")
  inner class ImprisonmentStatusCreated {
    @Nested
    @DisplayName("when the imprisonment status was created in NOMIS")
    inner class WhenCreatedInNomis {
      @BeforeEach
      fun setUp() {
        publishImprisonmentStatusEvent("imprisonment-status.created", source = "NOMIS")
        waitForAnyProcessingToComplete()
      }

      @Test
      fun `will send telemetry showing the event was ignored`() {
        verifyTelemetry("imprisonment-status-create-ignored", source = "NOMIS")
      }

      @Test
      fun `will not create the imprisonment status in NOMIS`() {
        nomisApi.verify(0, postRequestedFor(anyUrl()))
      }
    }

    @Nested
    @DisplayName("when the imprisonment status was created in DPS")
    inner class WhenCreatedInDps {
      @Nested
      @DisplayName("happy path")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          stubCreateHappyPath()
          mappingApi.stubPostMapping()
          publishImprisonmentStatusEvent("imprisonment-status.created")
          waitForAnyProcessingToComplete()
        }

        @Test
        fun `will retrieve the imprisonment status from DPS`() {
          legalStatusDpsApi.verify(getRequestedFor(urlPathEqualTo("/sync/imprisonment-status/$dpsImprisonmentStatusId")))
        }

        @Test
        fun `will create the imprisonment status in NOMIS`() {
          nomisApi.verify(
            postRequestedFor(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses"))
              .withRequestBodyJsonPath("statusCode", "TRL")
              .withRequestBodyJsonPath("effectiveDateTime", "2026-01-02T10:15:30")
              .withRequestBodyJsonPath("prisonId", "LEI")
              .withRequestBodyJsonPath("active", "true")
              .withRequestBodyJsonPath("comment", "Awaiting trial"),
          )
        }

        @Test
        fun `will create a mapping between the DPS and NOMIS records`() {
          mappingApi.verify(
            postRequestedFor(urlPathEqualTo("/mapping/legal-status"))
              .withRequestBodyJsonPath("dpsId", dpsImprisonmentStatusId.toString())
              .withRequestBodyJsonPath("nomisBookingId", "$bookingId")
              .withRequestBodyJsonPath("nomisSequenceNumber", "$sequence")
              .withRequestBodyJsonPath("mappingType", "DPS_CREATED"),
          )
        }

        @Test
        fun `will send telemetry showing the create succeeded`() {
          verify(telemetryClient).trackEvent(
            eq("imprisonment-status-create-success"),
            check {
              assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
              assertThat(it).containsEntry("offenderNo", offenderNo)
              assertThat(it).containsEntry("nomisBookingId", "$bookingId")
              assertThat(it).containsEntry("nomisSequenceNumber", "$sequence")
            },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when the mapping already exists")
      inner class MappingAlreadyExists {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(dpsImprisonmentStatusId)
          publishImprisonmentStatusEvent("imprisonment-status.created")
          waitForAnyProcessingToComplete()
        }

        @Test
        fun `will send telemetry showing a duplicate event`() {
          verifyTelemetry("imprisonment-status-create-duplicate")
        }

        @Test
        fun `will not create the imprisonment status in NOMIS`() {
          nomisApi.verify(0, postRequestedFor(anyUrl()))
        }
      }

      @Nested
      @DisplayName("when NOMIS fails to create the imprisonment status")
      inner class NomisCreateFails {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(HttpStatus.NOT_FOUND)
          legalStatusDpsApi.stubGetImprisonmentStatus(dpsImprisonmentStatusId, dpsImprisonmentStatus())
          nomisApi.stubCreateImprisonmentStatus(offenderNo, HttpStatus.INTERNAL_SERVER_ERROR)
          publishImprisonmentStatusEvent("imprisonment-status.created")
          waitForMessageOnDlq()
        }

        @Test
        fun `will send telemetry showing the create failed for each attempt`() {
          verify(telemetryClient, times(2)).trackEvent(
            eq("imprisonment-status-create-failed"),
            check {
              assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
              assertThat(it["reason"]).contains("500 Internal Server Error")
            },
            isNull(),
          )
        }

        @Test
        fun `will not create a mapping`() {
          mappingApi.verify(0, postRequestedFor(anyUrl()))
        }
      }

      @Nested
      @DisplayName("when the mapping fails to be created")
      inner class MappingCreateFails {
        @Nested
        @DisplayName("when the error is temporary")
        inner class TemporaryError {
          @BeforeEach
          fun setUp() {
            stubCreateHappyPath()
            mappingApi.stubPostMappingErrorFollowedBySuccess(HttpStatus.SERVICE_UNAVAILABLE)
            publishImprisonmentStatusEvent("imprisonment-status.created")
            waitForAnyProcessingToComplete("imprisonment-status-mapping-create-success")
          }

          @Test
          fun `will create the imprisonment status in NOMIS only once`() {
            nomisApi.verify(1, postRequestedFor(urlPathEqualTo("/prisoners/$offenderNo/imprisonment-statuses")))
          }

          @Test
          fun `will try to create the mapping twice`() {
            mappingApi.verify(2, postRequestedFor(urlPathEqualTo("/mapping/legal-status")))
          }

          @Test
          fun `will send telemetry showing the mapping failed and was retried`() {
            verify(telemetryClient).trackEvent(eq("imprisonment-status-mapping-create-failed"), any(), isNull())
            verify(telemetryClient).trackEvent(eq("legalstatus-create-mapping-retry"), any(), isNull())
          }

          @Test
          fun `will send telemetry showing the mapping was eventually created`() {
            verify(telemetryClient).trackEvent(
              eq("imprisonment-status-mapping-create-success"),
              check {
                assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
                assertThat(it).containsEntry("nomisBookingId", "$bookingId")
                assertThat(it).containsEntry("nomisSequenceNumber", "$sequence")
              },
              isNull(),
            )
          }
        }

        @Nested
        @DisplayName("when the mapping already exists")
        inner class DuplicateMapping {
          @BeforeEach
          fun setUp() {
            stubCreateHappyPath()
            mappingApi.stubPostMappingDuplicate(
              duplicate = imprisonmentStatusMapping(dpsId = dpsImprisonmentStatusId, nomisBookingId = bookingId, nomisSequenceNumber = sequence.toInt()),
              existing = imprisonmentStatusMapping(dpsId = dpsImprisonmentStatusId, nomisBookingId = bookingId, nomisSequenceNumber = 1),
            )
            publishImprisonmentStatusEvent("imprisonment-status.created")
            waitForAnyProcessingToComplete("to-nomis-synch-imprisonment-status-duplicate")
          }

          @Test
          fun `will send telemetry showing the duplicate`() {
            verify(telemetryClient).trackEvent(
              eq("to-nomis-synch-imprisonment-status-duplicate"),
              check {
                assertThat(it).containsEntry("duplicateNomisSequenceNumber", "$sequence")
                assertThat(it).containsEntry("existingNomisSequenceNumber", "1")
              },
              isNull(),
            )
          }

          @Test
          fun `will not retry creating the mapping`() {
            verify(telemetryClient, never()).trackEvent(eq("legalstatus-create-mapping-retry"), any(), anyOrNull())
            mappingApi.verify(1, postRequestedFor(urlPathEqualTo("/mapping/legal-status")))
          }
        }
      }
    }
  }

  @Nested
  @DisplayName("imprisonment-status.updated")
  inner class ImprisonmentStatusUpdated {
    @Nested
    @DisplayName("when the imprisonment status was updated in NOMIS")
    inner class WhenUpdatedInNomis {
      @BeforeEach
      fun setUp() {
        publishImprisonmentStatusEvent("imprisonment-status.updated", source = "NOMIS")
        waitForAnyProcessingToComplete()
      }

      @Test
      fun `will send telemetry showing the event was ignored`() {
        verifyTelemetry("imprisonment-status-update-ignored", source = "NOMIS")
      }

      @Test
      fun `will not update the imprisonment status in NOMIS`() {
        nomisApi.verify(0, putRequestedFor(anyUrl()))
      }
    }

    @Nested
    @DisplayName("when the imprisonment status was updated in DPS")
    inner class WhenUpdatedInDps {
      @Nested
      @DisplayName("happy path")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(dpsImprisonmentStatusId, mapping())
          legalStatusDpsApi.stubGetImprisonmentStatus(dpsImprisonmentStatusId, dpsImprisonmentStatus())
          nomisApi.stubUpdateImprisonmentStatus(bookingId, sequence)
          publishImprisonmentStatusEvent("imprisonment-status.updated")
          waitForAnyProcessingToComplete()
        }

        @Test
        fun `will update the imprisonment status in NOMIS`() {
          nomisApi.verify(
            putRequestedFor(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence"))
              .withRequestBodyJsonPath("statusCode", "TRL")
              .withRequestBodyJsonPath("effectiveDateTime", "2026-01-02T10:15:30")
              .withRequestBodyJsonPath("prisonId", "LEI")
              .withRequestBodyJsonPath("active", "true")
              .withRequestBodyJsonPath("comment", "Awaiting trial"),
          )
        }

        @Test
        fun `will send telemetry showing the update succeeded`() {
          verifyTelemetry("imprisonment-status-update-success", withMapping = true)
        }
      }

      @Nested
      @DisplayName("when there is no mapping")
      inner class NoMapping {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(HttpStatus.NOT_FOUND)
          publishImprisonmentStatusEvent("imprisonment-status.updated")
          waitForMessageOnDlq()
        }

        @Test
        fun `will send telemetry showing the update failed for each attempt`() {
          verify(telemetryClient, times(2)).trackEvent(
            eq("imprisonment-status-update-failed"),
            check {
              assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
              assertThat(it).containsEntry("reason", "Tried to update an imprisonment status that has never been created")
            },
            isNull(),
          )
        }

        @Test
        fun `will not update the imprisonment status in NOMIS`() {
          nomisApi.verify(0, putRequestedFor(anyUrl()))
        }
      }
    }
  }

  @Nested
  @DisplayName("imprisonment-status.deleted")
  inner class ImprisonmentStatusDeleted {
    @Nested
    @DisplayName("when the imprisonment status was deleted in NOMIS")
    inner class WhenDeletedInNomis {
      @BeforeEach
      fun setUp() {
        publishImprisonmentStatusEvent("imprisonment-status.deleted", source = "NOMIS")
        waitForAnyProcessingToComplete()
      }

      @Test
      fun `will send telemetry showing the event was ignored`() {
        verifyTelemetry("imprisonment-status-delete-ignored", source = "NOMIS")
      }

      @Test
      fun `will not delete the imprisonment status in NOMIS`() {
        nomisApi.verify(0, deleteRequestedFor(anyUrl()))
      }
    }

    @Nested
    @DisplayName("when the imprisonment status was deleted in DPS")
    inner class WhenDeletedInDps {
      @Nested
      @DisplayName("happy path")
      inner class HappyPath {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(dpsImprisonmentStatusId, mapping())
          nomisApi.stubDeleteImprisonmentStatus(bookingId, sequence)
          mappingApi.stubDeleteByDpsId(dpsImprisonmentStatusId)
          publishImprisonmentStatusEvent("imprisonment-status.deleted")
          waitForAnyProcessingToComplete()
        }

        @Test
        fun `will delete the imprisonment status in NOMIS`() {
          nomisApi.verify(deleteRequestedFor(urlPathEqualTo("/prisoners/booking-id/$bookingId/imprisonment-statuses/$sequence")))
        }

        @Test
        fun `will delete the mapping`() {
          mappingApi.verify(deleteRequestedFor(urlPathEqualTo("/mapping/legal-status/dps-id/$dpsImprisonmentStatusId")))
        }

        @Test
        fun `will send telemetry showing the delete succeeded`() {
          verifyTelemetry("imprisonment-status-delete-success", withMapping = true)
        }
      }

      @Nested
      @DisplayName("when the mapping fails to be deleted")
      inner class MappingDeleteFails {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(dpsImprisonmentStatusId, mapping())
          nomisApi.stubDeleteImprisonmentStatus(bookingId, sequence)
          mappingApi.stubDeleteByDpsId(dpsImprisonmentStatusId, HttpStatus.INTERNAL_SERVER_ERROR)
          publishImprisonmentStatusEvent("imprisonment-status.deleted")
          waitForAnyProcessingToComplete(times = 2)
        }

        @Test
        fun `will still report the delete as a success`() {
          verifyTelemetry("imprisonment-status-delete-success", withMapping = true)
        }

        @Test
        fun `will send telemetry showing the mapping delete failed`() {
          verify(telemetryClient).trackEvent(
            eq("imprisonment-status-mapping-delete-failed"),
            check { assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString()) },
            isNull(),
          )
        }
      }

      @Nested
      @DisplayName("when there is no mapping")
      inner class NoMapping {
        @BeforeEach
        fun setUp() {
          mappingApi.stubGetByDpsId(HttpStatus.NOT_FOUND)
          publishImprisonmentStatusEvent("imprisonment-status.deleted")
          waitForAnyProcessingToComplete()
        }

        @Test
        fun `will send telemetry showing the delete was skipped`() {
          verifyTelemetry("imprisonment-status-delete-skipped")
        }

        @Test
        fun `will not delete the imprisonment status in NOMIS`() {
          nomisApi.verify(0, deleteRequestedFor(anyUrl()))
        }
      }
    }
  }

  private fun waitForMessageOnDlq() = await untilAsserted {
    assertThat(legalStatusQueue.countAllMessagesOnDLQQueue()).isEqualTo(1)
  }

  private fun stubCreateHappyPath() {
    mappingApi.stubGetByDpsId(HttpStatus.NOT_FOUND)
    legalStatusDpsApi.stubGetImprisonmentStatus(dpsImprisonmentStatusId, dpsImprisonmentStatus())
    nomisApi.stubCreateImprisonmentStatus(offenderNo, createImprisonmentStatusResponse(bookingId = bookingId, sequence = sequence))
  }

  private fun dpsImprisonmentStatus() = imprisonmentStatusResponse(
    id = dpsImprisonmentStatusId,
    prisonNumber = offenderNo,
    prisonId = "LEI",
    status = "TRL",
    comment = "Awaiting trial",
  )

  private fun mapping() = imprisonmentStatusMapping(
    dpsId = dpsImprisonmentStatusId,
    nomisBookingId = bookingId,
    nomisSequenceNumber = sequence.toInt(),
  )

  private fun verifyTelemetry(name: String, source: String = "DPS", withMapping: Boolean = false) {
    verify(telemetryClient).trackEvent(
      eq(name),
      check {
        assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
        assertThat(it).containsEntry("offenderNo", offenderNo)
        assertThat(it).containsEntry("source", source)
        if (withMapping) {
          assertThat(it).containsEntry("nomisBookingId", "$bookingId")
          assertThat(it).containsEntry("nomisSequenceNumber", "$sequence")
        }
      },
      isNull(),
    )
  }

  private fun publishImprisonmentStatusEvent(eventType: String, source: String = "DPS") {
    awsSnsClient.publish(
      PublishRequest.builder().topicArn(topicArn)
        .message(
          jsonMapper.writeValueAsString(
            ImprisonmentStatusEvent(
              eventType = eventType,
              personReference = PersonReference(listOf(PersonReference.Identifier(type = "NOMS", value = offenderNo))),
              additionalInformation = ImprisonmentStatusAdditionalInformation(
                imprisonmentStatusId = dpsImprisonmentStatusId,
                source = source,
              ),
            ),
          ),
        )
        .messageAttributes(
          mapOf(
            "eventType" to MessageAttributeValue.builder().dataType("String").stringValue(eventType).build(),
          ),
        ).build(),
    ).get()
  }
}
