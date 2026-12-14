package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.boot.test.system.CapturedOutput
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import java.util.UUID

class ReleaseScheduleSyncIntTest : SqsIntegrationTestBase() {

  // TODO SDIT-4541 replace with proper tests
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
  fun `will consume release schedule events`(eventType: String, output: CapturedOutput) {
    publishReleaseDomainEvent(eventType = eventType, id = UUID.randomUUID(), prisonerNumber = "A1234BC")

    await untilAsserted {
      assertThat(output.out).contains("Ignoring release schedule event: $eventType")
    }
  }

  private fun publishReleaseDomainEvent(eventType: String, id: UUID, prisonerNumber: String, source: String = "DPS") {
    awsSnsClient.publish(
      PublishRequest.builder().topicArn(topicArn)
        .message(messagePayload(eventType = eventType, id = id, prisonerNumber = prisonerNumber, source = source))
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
