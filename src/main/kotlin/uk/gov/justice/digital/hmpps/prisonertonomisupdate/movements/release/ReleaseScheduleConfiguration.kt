package uk.gov.justice.digital.hmpps.prisonertonomisupdate.movements.release

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClient
import uk.gov.justice.hmpps.kotlin.auth.reactiveAuthorisedWebClient
import uk.gov.justice.hmpps.kotlin.auth.reactiveHealthWebClient
import uk.gov.justice.hmpps.kotlin.health.ReactiveHealthPingCheck
import java.time.Duration

@Configuration
class ReleaseScheduleConfiguration(
  @Value("\${api.base.url.release-schedules}") val releaseSchedulesUrl: String,
  @Value("\${api.health-timeout:2s}") val healthTimeout: Duration,
  @Value("\${api.release-schedules-timeout:10s}") val timeout: Duration,
) {

  @Bean
  fun releaseSchedulesApiHealthWebClient(builder: WebClient.Builder): WebClient = builder.reactiveHealthWebClient(releaseSchedulesUrl, healthTimeout)

  @Bean
  fun releaseSchedulesApiWebClient(authorizedClientManager: ReactiveOAuth2AuthorizedClientManager, builder: WebClient.Builder): WebClient = builder.reactiveAuthorisedWebClient(
    authorizedClientManager = authorizedClientManager,
    registrationId = "release-schedules-api",
    url = releaseSchedulesUrl,
    timeout = timeout,
  )

  @Component("releaseSchedulesApi")
  class ReleaseSchedulesApiHealth(@Qualifier("releaseSchedulesApiHealthWebClient") webClient: WebClient) : ReactiveHealthPingCheck(webClient)
}
