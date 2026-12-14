package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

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
class ReleaseScheduleDomainEventListener(
  jsonMapper: JsonMapper,
  eventFeatureSwitch: EventFeatureSwitch,
  telemetryClient: TelemetryClient,
) : DomainEventListenerNoMapping(
  jsonMapper = jsonMapper,
  eventFeatureSwitch = eventFeatureSwitch,
  telemetryClient = telemetryClient,
  domain = "releaseschedules",
) {

  private companion object {
    val log: Logger = LoggerFactory.getLogger(this::class.java)
  }

  @SqsListener("releaseschedules", factory = "hmppsQueueContainerFactoryProxy")
  fun onMessage(
    rawMessage: String,
  ): CompletableFuture<Void?> = onDomainEvent(rawMessage) { eventType, _ ->
    when (eventType) {
      "person.release.pending",
      "person.release.scheduled",
      "person.release.unscheduled",
      "person.release.verified",
      "person.release.unverified",
      "person.release.completed",
      // TODO SDIT-4541 sync release schedule to NOMIS
      -> log.info("Ignoring release schedule event: {}", eventType)

      else -> log.info("Received a message I wasn't expecting: {}", eventType)
    }
  }
}
