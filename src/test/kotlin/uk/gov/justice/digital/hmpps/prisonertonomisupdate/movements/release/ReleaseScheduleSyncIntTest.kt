package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.matches
import org.awaitility.kotlin.untilCallTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.ArgumentMatchers.eq
import org.mockito.kotlin.check
import org.mockito.kotlin.isNull
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.CONFLICT
import org.springframework.http.HttpStatus.NOT_FOUND
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.releaseScheduleDpsApiServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiMockServer.Companion.syncReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.DuplicateErrorContentObject
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.DuplicateMappingErrorResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingMockServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiMockServer
import uk.gov.justice.hmpps.sqs.countAllMessagesOnQueue
import java.time.LocalDate
import java.util.UUID

class ReleaseScheduleSyncIntTest(
  @Autowired private val mappingApi: ReleaseScheduleMappingApiMockServer,
  @Autowired private val nomisApi: ReleaseScheduleNomisApiMockServer,
) : SqsIntegrationTestBase() {

  private val dpsApi = releaseScheduleDpsApiServer

  @Nested
  inner class ReleaseScheduleChanged {
    private val prisonerNumber = "A1234BC"
    private val dpsReleaseId = UUID.randomUUID()
    private val nomisBookingId = 12345L

    @Nested
    inner class WhenDpsCreated {

      @Nested
      inner class HappyPath {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)
          dpsApi.stubGetRelease(id = dpsReleaseId, response = syncReleaseResponse(id = dpsReleaseId, statusCode = "EXP"))
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber, response = UpsertReleaseDetailsResponse(bookingId = nomisBookingId))
          mappingApi.stubUpsertReleaseDetailsMapping()

          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber)
          waitForAnyProcessingToComplete("release-schedule-create-success")
        }

        @Test
        fun `will check for existing mapping`() {
          mappingApi.verify(getRequestedFor(urlEqualTo("/mapping/release-schedule/dps-id/$dpsReleaseId")))
        }

        @Test
        fun `will get DPS release`() {
          dpsApi.verify(getRequestedFor(urlEqualTo("/sync/releases/$dpsReleaseId")))
        }

        @Test
        fun `will upsert NOMIS release details`() {
          NomisApiMockServer.getRequestBody<UpsertReleaseDetails>(
            putRequestedFor(urlEqualTo("/movements/$prisonerNumber/release")),
          ).also { request ->
            with(request) {
              assertThat(bookingId).isNull()
              assertThat(releaseDate).isEqualTo(LocalDate.parse("2027-01-15"))
              assertThat(movementReasonCode).isEqualTo("CR")
              assertThat(comment).isEqualTo("Some release comment")
              assertThat(verified).isTrue
              assertThat(eventStatus).isEqualTo("EXP")
              assertThat(username).isEqualTo("DPS_USER")
            }
          }
        }

        @Test
        fun `will create mapping`() {
          MappingMockServer.getRequestBody<ReleaseDetailsMappingDto>(
            putRequestedFor(urlEqualTo("/mapping/release-schedule")),
          ).also { request ->
            assertThat(request.nomisBookingId).isEqualTo(nomisBookingId)
            assertThat(request.dpsId).isEqualTo(dpsReleaseId)
            assertThat(request.mappingType).isEqualTo(ReleaseDetailsMappingDto.MappingType.DPS_CREATED)
          }
        }

        @Test
        fun `will publish success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("release-schedule-create-success"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("bookingId", "$nomisBookingId")
            },
            isNull(),
          )
        }
      }

      @Nested
      inner class HappyPathUpdated {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, mapping = releaseDetailsMapping(nomisBookingId = nomisBookingId, dpsId = dpsReleaseId))
          dpsApi.stubGetRelease(id = dpsReleaseId)
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber, response = UpsertReleaseDetailsResponse(bookingId = nomisBookingId))

          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber)
          waitForAnyProcessingToComplete("release-schedule-update-success")
        }

        @Test
        fun `will check for existing mapping`() {
          mappingApi.verify(getRequestedFor(urlEqualTo("/mapping/release-schedule/dps-id/$dpsReleaseId")))
        }

        @Test
        fun `will get DPS release`() {
          dpsApi.verify(getRequestedFor(urlEqualTo("/sync/releases/$dpsReleaseId")))
        }

        @Test
        fun `will upsert NOMIS release details for the mapped booking`() {
          NomisApiMockServer.getRequestBody<UpsertReleaseDetails>(
            putRequestedFor(urlEqualTo("/movements/$prisonerNumber/release")),
          ).also { request ->
            assertThat(request.bookingId).isEqualTo(nomisBookingId)
          }
        }

        @Test
        fun `will NOT create mapping`() {
          mappingApi.verify(
            count = 0,
            putRequestedFor(urlEqualTo("/mapping/release-schedule")),
          )
        }

        @Test
        fun `will publish success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("release-schedule-update-success"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("bookingId", "$nomisBookingId")
            },
            isNull(),
          )
        }
      }

      @Nested
      inner class MappingFailure {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)
          dpsApi.stubGetRelease(id = dpsReleaseId)
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber, response = UpsertReleaseDetailsResponse(bookingId = nomisBookingId))
          mappingApi.stubUpsertReleaseDetailsMappingFailureFollowedBySuccess()

          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber)
          waitForAnyProcessingToComplete("release-schedule-create-success")
        }

        @Test
        fun `will send telemetry for initial failure`() {
          verify(telemetryClient).trackEvent(
            eq("release-schedule-mapping-create-error"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("bookingId", "$nomisBookingId")
            },
            isNull(),
          )
        }

        @Test
        fun `will upsert NOMIS release details only once`() {
          nomisApi.verify(1, putRequestedFor(urlEqualTo("/movements/$prisonerNumber/release")))
        }

        @Test
        fun `will create mapping on the 2nd call`() {
          mappingApi.verify(2, putRequestedFor(urlEqualTo("/mapping/release-schedule")))
        }

        @Test
        fun `will publish success telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("release-schedule-create-success"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("bookingId", "$nomisBookingId")
            },
            isNull(),
          )
        }
      }

      @Nested
      inner class DuplicateMapping {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)
          dpsApi.stubGetRelease(id = dpsReleaseId)
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber, response = UpsertReleaseDetailsResponse(bookingId = nomisBookingId))
          mappingApi.stubUpsertReleaseDetailsMapping(
            status = CONFLICT,
            error = DuplicateMappingErrorResponse(
              moreInfo = DuplicateErrorContentObject(
                existing = releaseDetailsMapping(nomisBookingId = 99999L, dpsId = dpsReleaseId),
                duplicate = releaseDetailsMapping(nomisBookingId = nomisBookingId, dpsId = dpsReleaseId),
              ),
              errorCode = 1409,
              status = DuplicateMappingErrorResponse.Status._409_CONFLICT,
              userMessage = "Duplicate mapping",
            ),
          )

          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber)
          waitForAnyProcessingToComplete("to-nomis-synch-release-schedule-duplicate")
        }

        @Test
        fun `will upsert NOMIS release details`() {
          nomisApi.verify(putRequestedFor(urlEqualTo("/movements/$prisonerNumber/release")))
        }

        @Test
        fun `will NOT retry the mapping`() {
          mappingApi.verify(1, putRequestedFor(urlEqualTo("/mapping/release-schedule")))
        }

        @Test
        fun `will publish duplicate telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("to-nomis-synch-release-schedule-duplicate"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("existingNomisBookingId", "99999")
              assertThat(it).containsEntry("duplicateNomisBookingId", "$nomisBookingId")
            },
            isNull(),
          )
        }
      }

      @Nested
      inner class SyncFails {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)
          dpsApi.stubGetRelease(id = dpsReleaseId)
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber, status = BAD_REQUEST)

          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber)
          waitForDlqMessage()
        }

        @Test
        fun `will NOT create mapping`() {
          mappingApi.verify(0, putRequestedFor(urlEqualTo("/mapping/release-schedule")))
        }

        @Test
        fun `will publish error telemetry`() {
          verify(telemetryClient).trackEvent(
            eq("release-schedule-create-error"),
            check {
              assertThat(it).containsEntry("offenderNo", prisonerNumber)
              assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
              assertThat(it).containsEntry("error", "400 Bad Request from PUT http://localhost:8082/movements/$prisonerNumber/release")
            },
            isNull(),
          )
        }
      }

      @Nested
      inner class EventTypes {

        @BeforeEach
        fun setUp() {
          mappingApi.stubGetReleaseDetailsMapping(dpsId = dpsReleaseId, status = NOT_FOUND)
          dpsApi.stubGetRelease(id = dpsReleaseId)
          nomisApi.stubUpsertReleaseDetails(offenderNo = prisonerNumber)
          mappingApi.stubUpsertReleaseDetailsMapping()
        }

        @ParameterizedTest
        @ValueSource(
          strings = [
            "person.release.pending",
            "person.release.scheduled",
            "person.release.unscheduled",
            "person.release.verified",
            "person.release.unverified",
            "person.release.completed",
          ],
        )
        fun `will sync release schedule for event`(eventType: String) {
          publishReleaseDomainEvent(dpsReleaseId, prisonerNumber, eventType = eventType)

          waitForAnyProcessingToComplete("release-schedule-create-success")
        }
      }
    }

    @Nested
    inner class WhenNomisCreated {

      @BeforeEach
      fun setUp() {
        publishReleaseDomainEvent(dpsReleaseId, prisonerNumber, source = "NOMIS")
        waitForAnyProcessingToComplete("release-schedule-ignored")
      }

      @Test
      fun `will NOT check for existing mapping`() {
        mappingApi.verify(0, getRequestedFor(urlEqualTo("/mapping/release-schedule/dps-id/$dpsReleaseId")))
      }

      @Test
      fun `will NOT update NOMIS`() {
        nomisApi.verify(0, putRequestedFor(urlEqualTo("/movements/$prisonerNumber/release")))
      }

      @Test
      fun `will publish ignored telemetry`() {
        verify(telemetryClient).trackEvent(
          eq("release-schedule-ignored"),
          check {
            assertThat(it).containsEntry("offenderNo", prisonerNumber)
            assertThat(it).containsEntry("dpsReleaseId", "$dpsReleaseId")
          },
          isNull(),
        )
      }
    }
  }

  private fun waitForDlqMessage() = await untilCallTo {
    releaseSchedulesQueue.sqsDlqClient!!.countAllMessagesOnQueue(releaseSchedulesQueue.dlqUrl!!).get()
  } matches { it == 1 }

  private fun publishReleaseDomainEvent(
    dpsId: UUID,
    prisonerNumber: String,
    source: String = "DPS",
    eventType: String = "person.release.scheduled",
  ) {
    awsSnsClient.publish(
      PublishRequest.builder().topicArn(topicArn)
        .message(messagePayload(eventType = eventType, id = dpsId, prisonerNumber = prisonerNumber, source = source))
        .messageAttributes(
          mapOf(
            "eventType" to MessageAttributeValue.builder().dataType("String").stringValue(eventType).build(),
          ),
        ).build(),
    ).get()
  }

  private fun messagePayload(eventType: String, id: UUID, prisonerNumber: String, source: String) = //language=JSON
    """
    {
      "description": "Some event",
      "eventType": "$eventType",
      "additionalInformation": {
        "id": "$id",
        "source": "$source"
      },
      "personReference": {
        "identifiers": [
          {
            "type": "NOMS",
            "value": "$prisonerNumber"
          }
        ]
      }
    }
    """
}
