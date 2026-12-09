package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.kotlin.check
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.verify
import software.amazon.awssdk.services.sns.model.MessageAttributeValue
import software.amazon.awssdk.services.sns.model.PublishRequest
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration.SqsIntegrationTestBase
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.wiremock.NomisApiExtension.Companion.jsonMapper
import java.util.UUID

class LegalStatusToNomisIntTest : SqsIntegrationTestBase() {
  private val dpsImprisonmentStatusId: UUID = UUID.fromString("c88a6c48-97e2-4c04-93b5-98619966447b")
  private val offenderNo = "A1234BC"

  @Nested
  @DisplayName("imprisonment-status.created")
  inner class ImprisonmentStatusCreated {
    @BeforeEach
    fun setUp() {
      publishImprisonmentStatusEvent("imprisonment-status.created")
      waitForAnyProcessingToComplete()
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verifyTelemetry("imprisonment-status-create-not-implemented")
    }
  }

  @Nested
  @DisplayName("imprisonment-status.updated")
  inner class ImprisonmentStatusUpdated {
    @BeforeEach
    fun setUp() {
      publishImprisonmentStatusEvent("imprisonment-status.updated")
      waitForAnyProcessingToComplete()
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verifyTelemetry("imprisonment-status-update-not-implemented")
    }
  }

  @Nested
  @DisplayName("imprisonment-status.deleted")
  inner class ImprisonmentStatusDeleted {
    @BeforeEach
    fun setUp() {
      publishImprisonmentStatusEvent("imprisonment-status.deleted")
      waitForAnyProcessingToComplete()
    }

    @Test
    fun `will send telemetry showing the event was received`() {
      verifyTelemetry("imprisonment-status-delete-not-implemented")
    }
  }

  private fun verifyTelemetry(name: String) {
    verify(telemetryClient).trackEvent(
      eq(name),
      check {
        assertThat(it).containsEntry("dpsImprisonmentStatusId", dpsImprisonmentStatusId.toString())
        assertThat(it).containsEntry("offenderNo", offenderNo)
        assertThat(it).containsEntry("source", "DPS")
      },
      isNull(),
    )
  }

  private fun publishImprisonmentStatusEvent(eventType: String) {
    awsSnsClient.publish(
      PublishRequest.builder().topicArn(topicArn)
        .message(
          jsonMapper.writeValueAsString(
            ImprisonmentStatusEvent(
              eventType = eventType,
              personReference = PersonReference(listOf(PersonReference.Identifier(type = "NOMS", value = offenderNo))),
              additionalInformation = ImprisonmentStatusAdditionalInformation(
                imprisonmentStatusId = dpsImprisonmentStatusId,
                source = "DPS",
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
