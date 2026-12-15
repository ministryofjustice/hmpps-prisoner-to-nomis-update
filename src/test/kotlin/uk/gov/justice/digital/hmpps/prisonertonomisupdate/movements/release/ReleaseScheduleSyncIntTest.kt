package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import org.assertj.core.api.Assertions.assertThat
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
import org.springframework.http.HttpStatus.NOT_FOUND
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiExtension.Companion.releaseScheduleDpsApiServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release.ReleaseScheduleDpsApiMockServer.Companion.syncReleaseResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomismappings.model.ReleaseDetailsMappingDto
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetails
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.nomisprisoner.model.UpsertReleaseDetailsResponse
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.MappingMockServer
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiMockServer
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
  }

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
