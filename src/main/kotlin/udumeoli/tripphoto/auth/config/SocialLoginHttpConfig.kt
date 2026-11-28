package udumeoli.tripphoto.auth.config

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient

@Configuration(proxyBeanMethods = false)
class SocialLoginHttpConfig {
    @Bean(defaultCandidate = false)
    fun socialLoginRestClient(
        builder: RestClient.Builder,
        settings: ClientHttpRequestFactorySettings,
    ): RestClient =
        builder
            // Uses spring.http.client connect/read timeouts with the native-compatible request factory.
            .requestFactory(ClientHttpRequestFactoryBuilder.simple().build(settings))
            .build()
}
