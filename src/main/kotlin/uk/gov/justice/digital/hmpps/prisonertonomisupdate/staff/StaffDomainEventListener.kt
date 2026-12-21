package uk.gov.justice.digital.hmpps.prisonertonomisupdate.staff

import com.fasterxml.jackson.annotation.JsonProperty
import com.microsoft.applicationinsights.TelemetryClient
import io.awspring.cloud.sqs.annotation.SqsListener
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import tools.jackson.databind.json.JsonMapper
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.listeners.EventFeatureSwitch
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.services.DomainEventListenerNoMapping
import java.util.concurrent.CompletableFuture

@Service
class StaffDomainEventListener(
  jsonMapper: JsonMapper,
  eventFeatureSwitch: EventFeatureSwitch,
  private val service: StaffSynchronisationService,
  telemetryClient: TelemetryClient,
) : DomainEventListenerNoMapping(
  jsonMapper = jsonMapper,
  eventFeatureSwitch = eventFeatureSwitch,
  telemetryClient = telemetryClient,
  domain = "staff",
) {
  private companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  @SqsListener("staff", factory = "hmppsQueueContainerFactoryProxy")
  fun onMessage(
    rawMessage: String,
  ): CompletableFuture<Void?> = onDomainEvent(rawMessage) { eventType, message ->
    val sqsMessage: SQSMessage = rawMessage.fromJson()
    // TODO - Will this be set - check
    // val eventSource: EventSource? = sqsMessage.messageAttributes?.eventSource
    when (eventType) {
      "prison-users.user.accessible.caseloads.updated" -> service.accessibleCaseloadsUpdated(message.fromJson())
      "prison-users.user.account.locked" -> service.accountLocked(message.fromJson())
      "prison-users.user.account.unlocked" -> service.accountUnlocked(message.fromJson())
      "prison-users.user.active.caseload.updated" -> service.activeCaseloadUpdated(message.fromJson())
      "prison-users.user.created" -> service.userCreated(message.fromJson())
      "prison-users.user.email.updated" -> service.emailUpdated(message.fromJson())
      "prison-users.user.logon.date.recorded" -> service.logonDateRecorded(message.fromJson())
      "prison-users.user.name.updated" -> service.usernameUpdated(message.fromJson())
      else -> log.info("Received a message I wasn't expecting: {}", eventType)
    }
  }
}

data class SQSMessage(
  @field:JsonProperty("MessageAttributes")
  val messageAttributes: MessageAttributes? = null,
)

// event source is actually lower case here
data class MessageAttributes(val eventSource: EventSource?)

data class EventSource(
  @field:JsonProperty("Value")
  val value: String,
  @field:JsonProperty("Type")
  val type: String,
)

fun EventSource?.didOriginateInCpr() = this?.value != "nomis"
