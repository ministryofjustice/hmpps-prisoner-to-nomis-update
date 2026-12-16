package uk.gov.justice.digital.hmpps.prisonertonomisupdate.integration

import org.assertj.core.api.Assertions.assertThat
import org.awaitility.kotlin.await
import org.awaitility.kotlin.untilAsserted
import org.junit.jupiter.api.BeforeEach
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.json.AutoConfigureJson
import software.amazon.awssdk.services.sqs.SqsAsyncClient
import software.amazon.awssdk.services.sqs.model.PurgeQueueRequest
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.readValue
import uk.gov.justice.digital.hmpps.prisonertonomisupdate.listeners.SQSMessage
import uk.gov.justice.hmpps.sqs.HmppsQueue
import uk.gov.justice.hmpps.sqs.HmppsQueueService
import uk.gov.justice.hmpps.sqs.HmppsTopic
import uk.gov.justice.hmpps.sqs.countAllMessagesOnQueue

@AutoConfigureJson
abstract class SqsIntegrationTestBase : IntegrationTestBase() {

  @Autowired
  private lateinit var hmppsQueueService: HmppsQueueService

  @Autowired
  private lateinit var jsonMapper: JsonMapper

  private inline fun <reified T> String.fromJson(): T = jsonMapper.readValue(this)

  internal val topic by lazy { hmppsQueueService.findByTopicId("domainevents") as HmppsTopic }

  internal val visitQueue by lazy { hmppsQueueService.findByQueueId("visit") as HmppsQueue }

  internal val awsSqsVisitClient by lazy { visitQueue.sqsClient }
  internal val awsSqsVisitDlqClient by lazy { visitQueue.sqsDlqClient }
  internal val visitQueueUrl by lazy { visitQueue.queueUrl }
  internal val visitDlqUrl by lazy { visitQueue.dlqUrl }

  internal val incentiveQueue by lazy { hmppsQueueService.findByQueueId("incentive") as HmppsQueue }

  internal val awsSqsIncentiveClient by lazy { incentiveQueue.sqsClient }
  internal val awsSqsIncentiveDlqClient by lazy { incentiveQueue.sqsDlqClient }
  internal val incentiveQueueUrl by lazy { incentiveQueue.queueUrl }
  internal val incentiveDlqUrl by lazy { incentiveQueue.dlqUrl }

  internal val activityQueue by lazy { hmppsQueueService.findByQueueId("activity") as HmppsQueue }

  internal val awsSqsActivityClient by lazy { activityQueue.sqsClient }
  internal val awsSqsActivityDlqClient by lazy { activityQueue.sqsDlqClient as SqsAsyncClient }
  internal val activityQueueUrl by lazy { activityQueue.queueUrl }
  internal val activityDlqUrl by lazy { activityQueue.dlqUrl as String }

  internal val appointmentQueue by lazy { hmppsQueueService.findByQueueId("appointment") as HmppsQueue }

  internal val awsSqsAppointmentClient by lazy { appointmentQueue.sqsClient }
  internal val awsSqsAppointmentDlqClient by lazy { appointmentQueue.sqsDlqClient }
  internal val appointmentQueueUrl by lazy { appointmentQueue.queueUrl }
  internal val appointmentDlqUrl by lazy { appointmentQueue.dlqUrl }

  internal val nonAssociationQueue by lazy { hmppsQueueService.findByQueueId("nonassociation") as HmppsQueue }

  internal val awsSqsNonAssociationClient by lazy { nonAssociationQueue.sqsClient }
  internal val awsSqsNonAssociationDlqClient by lazy { nonAssociationQueue.sqsDlqClient }
  internal val nonAssociationQueueUrl by lazy { nonAssociationQueue.queueUrl }
  internal val nonAssociationDlqUrl by lazy { nonAssociationQueue.dlqUrl }

  internal val locationQueue by lazy { hmppsQueueService.findByQueueId("location") as HmppsQueue }

  internal val awsSqsLocationClient by lazy { locationQueue.sqsClient }
  internal val awsSqsLocationDlqClient by lazy { locationQueue.sqsDlqClient }
  internal val locationQueueUrl by lazy { locationQueue.queueUrl }
  internal val locationDlqUrl by lazy { locationQueue.dlqUrl }

  internal val sentencingQueue by lazy { hmppsQueueService.findByQueueId("sentencing") as HmppsQueue }

  internal val awsSqsSentencingClient by lazy { sentencingQueue.sqsClient }
  internal val awsSqsSentencingDlqClient by lazy { sentencingQueue.sqsDlqClient }
  internal val sentencingQueueUrl by lazy { sentencingQueue.queueUrl }
  internal val sentencingDlqUrl by lazy { sentencingQueue.dlqUrl }

  internal val adjudicationQueue by lazy { hmppsQueueService.findByQueueId("adjudication") as HmppsQueue }

  internal val awsSqsAdjudicationClient by lazy { adjudicationQueue.sqsClient }
  internal val awsSqsAdjudicationDlqClient by lazy { adjudicationQueue.sqsDlqClient }
  internal val adjudicationQueueUrl by lazy { adjudicationQueue.queueUrl }
  internal val adjudicationDlqUrl by lazy { adjudicationQueue.dlqUrl }

  internal val courtSentencingQueue by lazy { hmppsQueueService.findByQueueId("courtsentencing") as HmppsQueue }

  internal val awsSqsCourtSentencingClient by lazy { courtSentencingQueue.sqsClient }
  internal val awsSqsCourtSentencingDlqClient by lazy { courtSentencingQueue.sqsDlqClient }
  internal val courtSentencingQueueUrl by lazy { courtSentencingQueue.queueUrl }
  internal val courtSentencingDlqUrl by lazy { courtSentencingQueue.dlqUrl }

  internal val fromNomisCourtSentencingQueue by lazy { hmppsQueueService.findByQueueId("fromnomiscourtsentencing") as HmppsQueue }

  internal val alertsQueue by lazy { hmppsQueueService.findByQueueId("alerts") as HmppsQueue }

  internal val awsSqsAlertsClient by lazy { alertsQueue.sqsClient }
  internal val awsSqsAlertsDlqClient by lazy { alertsQueue.sqsDlqClient }
  internal val alertsQueueUrl by lazy { alertsQueue.queueUrl }
  internal val alertsDlqUrl by lazy { alertsQueue.dlqUrl }

  internal val caseNotesQueue by lazy { hmppsQueueService.findByQueueId("casenotes") as HmppsQueue }

  internal val awsSqsCaseNotesClient by lazy { caseNotesQueue.sqsClient }
  internal val awsSqsCaseNotesDlqClient by lazy { caseNotesQueue.sqsDlqClient }
  internal val caseNotesQueueUrl by lazy { caseNotesQueue.queueUrl }
  internal val caseNotesDlqUrl by lazy { caseNotesQueue.dlqUrl }

  internal val csipQueue by lazy { hmppsQueueService.findByQueueId("csip") as HmppsQueue }

  internal val awsSqsCSIPClient by lazy { csipQueue.sqsClient }
  internal val awsSqsCSIPDlqClient by lazy { csipQueue.sqsDlqClient }
  internal val csipQueueUrl by lazy { csipQueue.queueUrl }
  internal val csipDlqUrl by lazy { csipQueue.dlqUrl }

  internal val incidentsQueue by lazy { hmppsQueueService.findByQueueId("incidents") as HmppsQueue }
  internal val incidentsQueueClient by lazy { incidentsQueue.sqsClient }
  internal val incidentsDlqClient by lazy { incidentsQueue.sqsDlqClient }
  internal val incidentsQueueUrl by lazy { incidentsQueue.queueUrl }
  internal val incidentsDlqUrl by lazy { visitBalanceQueue.dlqUrl }

  internal val personalRelationshipsQueue by lazy { hmppsQueueService.findByQueueId("personalrelationships") as HmppsQueue }
  internal val personalRelationshipsQueueClient by lazy { personalRelationshipsQueue.sqsClient }
  internal val personalRelationshipsDlqClient by lazy { personalRelationshipsQueue.sqsDlqClient }
  internal val personalRelationshipsQueueUrl by lazy { personalRelationshipsQueue.queueUrl }
  internal val personalRelationshipsDlqUrl by lazy { personalRelationshipsQueue.dlqUrl }

  internal val propertyQueue by lazy { hmppsQueueService.findByQueueId("property") as HmppsQueue }
  internal val awsSqsPropertyClient by lazy { propertyQueue.sqsClient }
  internal val awsSqsPropertyDlqClient by lazy { propertyQueue.sqsDlqClient }
  internal val propertyQueueUrl by lazy { propertyQueue.queueUrl }
  internal val propertyDlqUrl by lazy { propertyQueue.dlqUrl }

  internal val staffQueue by lazy { hmppsQueueService.findByQueueId("staff") as HmppsQueue }

  internal val visitBalanceQueue by lazy { hmppsQueueService.findByQueueId("visitbalance") as HmppsQueue }
  internal val visitBalanceQueueClient by lazy { visitBalanceQueue.sqsClient }
  internal val visitBalanceDlqClient by lazy { visitBalanceQueue.sqsDlqClient }
  internal val visitBalanceQueueUrl by lazy { visitBalanceQueue.queueUrl }
  internal val visitBalanceDlqUrl by lazy { visitBalanceQueue.dlqUrl }

  internal val movementsQueue by lazy { hmppsQueueService.findByQueueId("externalmovements") as HmppsQueue }
  internal val movementsQueueClient by lazy { movementsQueue.sqsClient }
  internal val movementsDlqClient by lazy { movementsQueue.sqsDlqClient }
  internal val movementsQueueUrl by lazy { movementsQueue.queueUrl }
  internal val movementsDlqUrl by lazy { movementsQueue.dlqUrl }

  internal val courtMovementsQueue by lazy { hmppsQueueService.findByQueueId("courtmovements") as HmppsQueue }
  internal val courtMovementsQueueClient by lazy { courtMovementsQueue.sqsClient }
  internal val courtMovementsDlqClient by lazy { courtMovementsQueue.sqsDlqClient }
  internal val courtMovementsQueueUrl by lazy { courtMovementsQueue.queueUrl }
  internal val courtMovementsDlqUrl by lazy { courtMovementsQueue.dlqUrl }

  internal val transferMovementsQueue by lazy { hmppsQueueService.findByQueueId("transfermovements") as HmppsQueue }
  internal val transferMovementsQueueClient by lazy { transferMovementsQueue.sqsClient }
  internal val transferMovementsDlqClient by lazy { transferMovementsQueue.sqsDlqClient!! }
  internal val transferMovementsQueueUrl by lazy { transferMovementsQueue.queueUrl }
  internal val transferMovementsDlqUrl by lazy { transferMovementsQueue.dlqUrl!! }

  internal val releaseSchedulesQueue by lazy { hmppsQueueService.findByQueueId("releaseschedules") as HmppsQueue }

  internal val agencyRegistersQueue by lazy { hmppsQueueService.findByQueueId("agencyregisters") as HmppsQueue }

  internal val legalStatusQueue by lazy { hmppsQueueService.findByQueueId("legalstatus") as HmppsQueue }

  internal val awsSnsClient by lazy { topic.snsClient }
  internal val topicArn by lazy { topic.arn }

  @BeforeEach
  fun cleanQueue() {
    Mockito.reset(telemetryClient)
    awsSqsVisitClient.purgeQueue(visitQueueUrl).get()
    awsSqsVisitDlqClient?.purgeQueue(visitDlqUrl)?.get()

    awsSqsIncentiveClient.purgeQueue(incentiveQueueUrl).get()
    awsSqsIncentiveDlqClient?.purgeQueue(incentiveDlqUrl)?.get()

    awsSqsActivityClient.purgeQueue(activityQueueUrl).get()
    awsSqsActivityDlqClient.purgeQueue(activityDlqUrl)?.get()

    awsSqsAppointmentClient.purgeQueue(appointmentQueueUrl).get()
    awsSqsAppointmentDlqClient?.purgeQueue(appointmentDlqUrl)?.get()

    awsSqsNonAssociationClient.purgeQueue(nonAssociationQueueUrl).get()
    awsSqsNonAssociationDlqClient?.purgeQueue(nonAssociationDlqUrl)?.get()

    awsSqsLocationClient.purgeQueue(locationQueueUrl).get()
    awsSqsLocationDlqClient?.purgeQueue(locationDlqUrl)?.get()

    awsSqsSentencingClient.purgeQueue(sentencingQueueUrl).get()
    awsSqsSentencingDlqClient?.purgeQueue(sentencingDlqUrl)?.get()

    awsSqsAdjudicationClient.purgeQueue(adjudicationQueueUrl).get()
    awsSqsAdjudicationDlqClient?.purgeQueue(adjudicationDlqUrl)?.get()

    awsSqsCourtSentencingClient.purgeQueue(courtSentencingQueueUrl).get()
    awsSqsCourtSentencingDlqClient?.purgeQueue(courtSentencingDlqUrl)?.get()

    awsSqsAlertsClient.purgeQueue(alertsQueueUrl).get()
    awsSqsAlertsDlqClient?.purgeQueue(alertsDlqUrl)?.get()

    awsSqsCaseNotesClient.purgeQueue(caseNotesQueueUrl).get()
    awsSqsCaseNotesDlqClient?.purgeQueue(caseNotesDlqUrl)?.get()

    awsSqsCSIPClient.purgeQueue(csipQueueUrl).get()
    awsSqsCSIPDlqClient?.purgeQueue(csipDlqUrl)?.get()

    incidentsQueueClient.purgeQueue(incidentsQueueUrl).get()
    incidentsDlqClient?.purgeQueue(incidentsDlqUrl)?.get()

    personalRelationshipsQueueClient.purgeQueue(personalRelationshipsQueueUrl).get()
    personalRelationshipsDlqClient?.purgeQueue(personalRelationshipsDlqUrl)?.get()

    visitBalanceQueueClient.purgeQueue(visitBalanceQueueUrl).get()
    visitBalanceDlqClient?.purgeQueue(visitBalanceDlqUrl)?.get()

    movementsQueueClient.purgeQueue(movementsQueueUrl).get()
    movementsDlqClient?.purgeQueue(movementsDlqUrl)?.get()

    courtMovementsQueueClient.purgeQueue(courtMovementsQueueUrl).get()
    courtMovementsDlqClient?.purgeQueue(courtMovementsDlqUrl)?.get()

    transferMovementsQueueClient.purgeQueue(transferMovementsQueueUrl).get()
    transferMovementsDlqClient.purgeQueue(transferMovementsDlqUrl)?.get()

    releaseSchedulesQueue.purgeQueue().get()
    releaseSchedulesQueue.sqsDlqClient?.purgeQueue(releaseSchedulesQueue.dlqUrl)?.get()

    agencyRegistersQueue.purgeQueue().get()
    agencyRegistersQueue.sqsDlqClient?.purgeQueue(agencyRegistersQueue.dlqUrl)?.get()

    legalStatusQueue.purgeQueue().get()
    legalStatusQueue.sqsDlqClient?.purgeQueue(legalStatusQueue.dlqUrl)?.get()

    staffQueue.purgeQueue().get()
    staffQueue.sqsDlqClient?.purgeQueue(staffQueue.dlqUrl)?.get()

    fromNomisCourtSentencingQueue.purgeQueue().get()

    awsSqsPropertyClient.purgeQueue(propertyQueueUrl).get()
    awsSqsPropertyDlqClient?.purgeQueue(propertyDlqUrl)?.get()
  }

  internal fun waitForAnyProcessingToComplete(times: Int = 1) {
    await untilAsserted { verify(telemetryClient, times(times)).trackEvent(any(), any(), isNull()) }
  }
  internal fun waitForAnyProcessingToComplete(name: String) {
    await untilAsserted { verify(telemetryClient).trackEvent(eq(name), any(), isNull()) }
  }
  fun HmppsQueue.waitForMessageOfType(type: String, count: Int = 1): List<SQSMessage> {
    var messages: List<SQSMessage> = emptyList()
    await untilAsserted {
      val rawMessages = readAtMost10RawMessages()
      messages = rawMessages.map { it.fromJson<SQSMessage>() }.filter { it.Type == type }
      assertThat(messages.size).withFailMessage { "Expected $count messages of type $type, but found ${messages.size}" }.isEqualTo(count)
    }
    return messages
  }
}
private fun HmppsQueue.purgeQueue() = this.sqsClient.purgeQueue(PurgeQueueRequest.builder().queueUrl(this.queueUrl).build())

private fun SqsAsyncClient.purgeQueue(queueUrl: String?) = purgeQueue(PurgeQueueRequest.builder().queueUrl(queueUrl!!).build())
fun HmppsQueue.countAllMessagesOnDLQQueue(): Int = this.sqsDlqClient!!.countAllMessagesOnQueue(dlqUrl!!).get()
fun HmppsQueue.countAllMessagesOnQueue(): Int = this.sqsClient.countAllMessagesOnQueue(queueUrl).get()
fun HmppsQueue.readRawMessages(): List<String> {
  val messageResult = this.sqsClient.receiveMessage(
    ReceiveMessageRequest.builder().queueUrl(this.queueUrl).build(),
  ).get()
  return messageResult
    .messages()
    .stream()
    .map { it.body() }
    .toList()
}
fun HmppsQueue.readAtMost10RawMessages(): List<String> {
  val messageResult = this.sqsClient.receiveMessage(
    ReceiveMessageRequest.builder().queueUrl(this.queueUrl).maxNumberOfMessages(10).build(),
  ).get()
  return messageResult
    .messages()
    .stream()
    .map { it.body() }
    .toList()
}
