package udumeoli.tripphoto.auth.config

import com.sun.net.httpserver.HttpServer
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.time.Duration

class SocialLoginHttpConfigTest {
    @Test
    fun `인증 HTTP 클라이언트는 설정된 응답 읽기 제한을 적용한다`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try {
                Thread.sleep(500)
                exchange.sendResponseHeaders(200, -1)
            } finally {
                exchange.close()
            }
        }
        server.start()
        try {
            val settings =
                ClientHttpRequestFactorySettings
                    .defaults()
                    .withConnectTimeout(Duration.ofSeconds(1))
                    .withReadTimeout(Duration.ofMillis(100))
            val client = SocialLoginHttpConfig().socialLoginRestClient(RestClient.builder(), settings)
            assertThatThrownBy {
                client
                    .get()
                    .uri("http://127.0.0.1:${server.address.port}/")
                    .retrieve()
                    .toBodilessEntity()
            }.isInstanceOf(ResourceAccessException::class.java)
                .hasRootCauseInstanceOf(SocketTimeoutException::class.java)
        } finally {
            server.stop(0)
        }
    }
}
