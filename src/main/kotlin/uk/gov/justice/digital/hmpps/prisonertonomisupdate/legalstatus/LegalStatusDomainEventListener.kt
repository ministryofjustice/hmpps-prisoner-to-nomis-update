package uk.gov.justice.digital.hmpps.prisonertonomisupdate.legalstatus

import com.microsoft.applicationinsights.TelemetryClient
import io.awspring.cloud.sqs.annotation.SqsListener
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.listeners.EventFeatureSwitch
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.DomainEventListener
import java.util.UUID
import java.util.concurrent.CompletableFuture

@Service
class LegalStatusDomainEventListener(
  jsonMapper: JsonMapper,
  eventFeatureSwitch: EventFeatureSwitch,
  private val legalStatusService: LegalStatusService,
  telemetryClient: TelemetryClient,
) : DomainEventListener(
  service = legalStatusService,
  jsonMapper = jsonMapper,
  eventFeatureSwitch = eventFeatureSwitch,
  telemetryClient = telemetryClient,
  domain = "legalstatus",
) {
  private companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  @SqsListener("legalstatus", factory = "hmppsQueueContainerFactoryProxy")
  fun onMessage(
    rawMessage: String,
  ): CompletableFuture<Void?> = onDomainEvent(rawMessage) { eventType, message ->
    when (eventType) {
      "imprisonment-status.created" -> legalStatusService.imprisonmentStatusCreated(message.fromJson())
      "imprisonment-status.updated" -> legalStatusService.imprisonmentStatusUpdated(message.fromJson())
      "imprisonment-status.deleted" -> legalStatusService.imprisonmentStatusDeleted(message.fromJson())
      else -> log.info("Received a legal status message I wasn't expecting: {}", eventType)
    }
  }
}

data class ImprisonmentStatusEvent(
  val eventType: String,
  val personReference: PersonReference? = null,
  val additionalInformation: ImprisonmentStatusAdditionalInformation,
)

data class ImprisonmentStatusAdditionalInformation(
  val imprisonmentStatusId: UUID,
  val source: String? = null,
)

data class PersonReference(val identifiers: List<Identifier> = listOf()) {
  fun findNomsNumber() = identifiers.find { it.type == NOMS_NUMBER_TYPE }?.value

  companion object {
    const val NOMS_NUMBER_TYPE = "NOMS"
  }

  data class Identifier(val type: String, val value: String)
}
